begin;
create schema if not exists leaderboard_private;
revoke all on schema leaderboard_private from public, anon, authenticated;

create table leaderboard_private.games (
    id text primary key,
    enabled boolean not null default true
);
create table leaderboard_private.boards (
    game_id text references leaderboard_private.games(id),
    mode_id text not null,
    rules_version integer not null,
    max_score bigint not null,
    enabled boolean not null default true,
    primary key (game_id, mode_id, rules_version)
);
create table leaderboard_private.players (
    game_id text references leaderboard_private.games(id),
    user_id uuid references auth.users(id) on delete cascade,
    public_id uuid not null default gen_random_uuid() unique,
    display_name text not null,
    name_changed_at timestamptz,
    last_seen_at timestamptz not null default now(),
    banned boolean not null default false,
    primary key (game_id, user_id)
);
create table leaderboard_private.submissions (
    game_id text not null,
    user_id uuid not null,
    match_id uuid not null,
    mode_id text not null,
    rules_version integer not null,
    score bigint not null check (score >= 0),
    received_at timestamptz not null default now(),
    validation_level text not null default 'basic',
    primary key (game_id, user_id, match_id),
    foreign key (game_id, user_id) references leaderboard_private.players on delete cascade,
    foreign key (game_id, mode_id, rules_version) references leaderboard_private.boards
);
create table leaderboard_private.best_scores (
    game_id text not null,
    mode_id text not null,
    rules_version integer not null,
    period_id text not null,
    user_id uuid not null,
    score bigint not null check (score >= 0),
    achieved_at timestamptz not null,
    primary key (game_id, mode_id, rules_version, period_id, user_id),
    foreign key (game_id, user_id) references leaderboard_private.players on delete cascade,
    foreign key (game_id, mode_id, rules_version) references leaderboard_private.boards
);
create index best_scores_ranking on leaderboard_private.best_scores
    (game_id, mode_id, rules_version, period_id, score desc, achieved_at, user_id);
create table leaderboard_private.request_limits (
    scope text primary key,
    window_start timestamptz not null,
    hits integer not null
);
create table leaderboard_private.audit (
    id bigint generated always as identity primary key,
    created_at timestamptz not null default now(),
    game_id text not null,
    public_id uuid,
    action text not null,
    reason text not null
);

-- Defense in depth: none of these tables is accessible through client roles.
alter table leaderboard_private.games enable row level security;
alter table leaderboard_private.boards enable row level security;
alter table leaderboard_private.players enable row level security;
alter table leaderboard_private.submissions enable row level security;
alter table leaderboard_private.best_scores enable row level security;
alter table leaderboard_private.request_limits enable row level security;
alter table leaderboard_private.audit enable row level security;

insert into leaderboard_private.games values ('ceramic_hex', true);
-- Scoring is 10 * cleared tiles * wave, so every completed score is a multiple of 10.
-- Bounds are conservative abuse limits, not proof of legitimate gameplay.
insert into leaderboard_private.boards values
    ('ceramic_hex', 'classic', 1, 100000000, true),
    ('ceramic_hex', 'sprint', 1, 1000000, true);

create function leaderboard_private.take_limit(p_scope text, p_max integer)
returns boolean language plpgsql set search_path = '' as $$
declare n integer;
begin
    insert into leaderboard_private.request_limits as l values (p_scope, date_trunc('minute', now()), 1)
    on conflict (scope) do update set
        hits = case when l.window_start = excluded.window_start then l.hits + 1 else 1 end,
        window_start = excluded.window_start
    returning hits into n;
    return n <= p_max;
end;
$$;

-- Only the Edge Function may call this entry point. p_user comes from Auth.getUser.
create function public.leaderboard_api(p_user uuid, p_action text, p_game text, p_data jsonb default '{}')
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    player leaderboard_private.players;
    board leaderboard_private.boards;
    prior leaderboard_private.submissions;
    v_mode text := p_data->>'mode_id';
    v_rules integer;
    v_score bigint;
    v_match uuid;
    v_match_time timestamptz;
    v_period text;
    v_name text;
    v_now timestamptz := now();
    v_week timestamptz := date_trunc('week', now() at time zone 'UTC') at time zone 'UTC';
    v_rows jsonb;
    v_me jsonb;
begin
    if p_user is null or not exists(select 1 from auth.users where id = p_user) then
        return jsonb_build_object('error', 'unauthorized');
    end if;
    if not exists(select 1 from leaderboard_private.games where id = p_game and enabled) then
        return jsonb_build_object('error', 'game_unavailable');
    end if;
    -- Serialize player mutations and all per-player limits across Edge instances.
    perform pg_advisory_xact_lock(hashtextextended(p_game || ':' || p_user::text, 0));
    if not leaderboard_private.take_limit('global', 600) then
        return jsonb_build_object('error', 'rate_limited', 'retry_after', 60);
    end if;
    if not leaderboard_private.take_limit(p_game || ':' || p_user || ':all', 30) then
        return jsonb_build_object('error', 'rate_limited', 'retry_after', 60);
    end if;
    select * into player from leaderboard_private.players where game_id = p_game and user_id = p_user;
    if player.banned then return jsonb_build_object('error', 'blocked'); end if;
    if p_action = 'delete' then
        delete from leaderboard_private.players where game_id = p_game and user_id = p_user;
        return jsonb_build_object('deleted', true);
    end if;
    if player.user_id is null then
        insert into leaderboard_private.players(game_id, user_id, display_name)
        values (p_game, p_user, '玩家' || substr(replace(gen_random_uuid()::text, '-', ''), 1, 6))
        returning * into player;
    end if;
    update leaderboard_private.players set last_seen_at = v_now where game_id = p_game and user_id = p_user;
    if p_action = 'rename' then
        -- Grapheme count and control characters are checked in the trusted Edge handler.
        v_name := p_data->>'display_name';
        if v_name is null or char_length(v_name) not between 2 and 128 then
            return jsonb_build_object('error', 'invalid_name');
        end if;
        if player.name_changed_at > v_now - interval '24 hours' then
            return jsonb_build_object('error', 'name_cooldown');
        end if;
        update leaderboard_private.players set display_name = v_name, name_changed_at = v_now
        where game_id = p_game and user_id = p_user returning * into player;
    end if;
    if p_action in ('player', 'rename') then
        return jsonb_build_object('public_id', player.public_id, 'display_name', player.display_name);
    end if;
    if p_action not in ('submit', 'board') then return jsonb_build_object('error', 'invalid_request'); end if;
    if coalesce(p_data->>'rules_version','') !~ '^[0-9]{1,6}$' then
        return jsonb_build_object('error', 'unsupported_rules');
    end if;
    v_rules := (p_data->>'rules_version')::integer;
    select * into board from leaderboard_private.boards
        where game_id = p_game and mode_id = v_mode and rules_version = v_rules and enabled;
    if board.game_id is null then return jsonb_build_object('error', 'unsupported_rules'); end if;
    v_period := to_char(v_week at time zone 'UTC', 'YYYY-MM-DD');
    if p_action = 'submit' then
        if not leaderboard_private.take_limit(p_game || ':' || p_user || ':submit', 6) then
            return jsonb_build_object('error', 'rate_limited', 'retry_after', 60);
        end if;
        if coalesce(p_data->>'score','') !~ '^[0-9]{1,15}$' or
           coalesce(p_data->>'match_id','') !~ '^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$' then
            return jsonb_build_object('error', 'invalid_score');
        end if;
        v_score := (p_data->>'score')::bigint;
        v_match := (p_data->>'match_id')::uuid;
        if v_score > board.max_score or (p_game = 'ceramic_hex' and v_score % 10 <> 0) then
            return jsonb_build_object('error', 'invalid_score');
        end if;
        v_match_time := to_timestamp(('x' || substr(replace(v_match::text,'-',''),1,12))::bit(48)::bigint / 1000.0);
        select * into prior from leaderboard_private.submissions
            where game_id = p_game and user_id = p_user and match_id = v_match;
        if prior.match_id is not null then
            if prior.score <> v_score or prior.mode_id <> v_mode or prior.rules_version <> v_rules then
                return jsonb_build_object('error', 'match_conflict');
            end if;
            return jsonb_build_object('accepted', true, 'duplicate', true, 'received_at', prior.received_at);
        end if;
        if v_match_time < v_now - interval '7 days' or v_match_time > v_now + interval '5 minutes' then
            return jsonb_build_object('error', 'match_expired');
        end if;
        insert into leaderboard_private.submissions(game_id,user_id,match_id,mode_id,rules_version,score)
            values (p_game,p_user,v_match,v_mode,v_rules,v_score);
        insert into leaderboard_private.best_scores as b
            (game_id,mode_id,rules_version,period_id,user_id,score,achieved_at)
        select p_game,v_mode,v_rules,period,p_user,v_score,v_now
            from unnest(array['all_time',v_period]) as period
        on conflict (game_id,mode_id,rules_version,period_id,user_id) do update
            set score = excluded.score, achieved_at = excluded.achieved_at where excluded.score > b.score;
        return jsonb_build_object('accepted',true,'duplicate',false,'received_at',v_now);
    end if;
    if not leaderboard_private.take_limit(p_game || ':' || p_user || ':board', 6) then
        return jsonb_build_object('error','rate_limited','retry_after',60);
    end if;
    if p_data->>'period' = 'all_time' then v_period := 'all_time';
    elsif p_data->>'period' is distinct from 'weekly' then
        return jsonb_build_object('error','invalid_request');
    end if;
    -- Rank only by score. Achievement time and public ID break display-order ties.
    with ranked as (
        select b.score, b.achieved_at, p.public_id, p.display_name,
            rank() over(order by b.score desc) as rank
        from leaderboard_private.best_scores b join leaderboard_private.players p
            on p.game_id=b.game_id and p.user_id=b.user_id
        where b.game_id=p_game and b.mode_id=v_mode and b.rules_version=v_rules
            and b.period_id=v_period and not p.banned
    ), top_rows as (select * from ranked order by score desc, achieved_at, public_id limit 50)
    select coalesce(jsonb_agg(to_jsonb(t) order by score desc, achieved_at, public_id),'[]') into v_rows from top_rows t;
    select jsonb_build_object('score',b.score,'rank',1 + (
        select count(*) from leaderboard_private.best_scores other
        join leaderboard_private.players p on p.game_id=other.game_id and p.user_id=other.user_id
        where other.game_id=p_game and other.mode_id=v_mode and other.rules_version=v_rules
            and other.period_id=v_period and other.score>b.score and not p.banned
    )) into v_me from leaderboard_private.best_scores b
        where b.game_id=p_game and b.mode_id=v_mode and b.rules_version=v_rules
            and b.period_id=v_period and b.user_id=p_user;
    return jsonb_build_object('entries',v_rows,'me',v_me,'as_of',v_now,'period_id',v_period,
        'week_start',v_week,'week_end',v_week+interval '7 days',
        'public_id',player.public_id,'display_name',player.display_name);
end;
$$;
revoke all on function public.leaderboard_api(uuid,text,text,jsonb) from public,anon,authenticated;
grant execute on function public.leaderboard_api(uuid,text,text,jsonb) to service_role;
revoke all on function leaderboard_private.take_limit(text,integer) from public,anon,authenticated;

create function public.leaderboard_cleanup() returns void
language plpgsql security definer set search_path = '' as $$
begin
    delete from leaderboard_private.submissions where received_at < now()-interval '30 days';
    delete from leaderboard_private.request_limits where window_start < now()-interval '1 day';
    delete from leaderboard_private.best_scores where period_id <> 'all_time'
        and period_id < to_char((date_trunc('week',now() at time zone 'UTC')-interval '11 weeks'),'YYYY-MM-DD');
    delete from leaderboard_private.players p where last_seen_at < now()-interval '90 days'
        and not banned and not exists(select 1 from leaderboard_private.best_scores b
            where b.game_id=p.game_id and b.user_id=p.user_id);
end;
$$;
revoke all on function public.leaderboard_cleanup() from public,anon,authenticated;
grant execute on function public.leaderboard_cleanup() to service_role;
commit;
