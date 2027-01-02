-- Mirrors the confirmed hosted migration version. Requires Supabase's pg_cron support.
create extension if not exists pg_cron with schema pg_catalog;
select cron.schedule('leaderboard-cleanup','17 3 * * *','select public.leaderboard_cleanup()');
