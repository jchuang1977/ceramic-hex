package com.jchuang1977.ceramichex.data

import android.content.SharedPreferences
import com.jchuang1977.ceramichex.game.CAPACITY
import com.jchuang1977.ceramichex.game.GameState
import com.jchuang1977.ceramichex.game.GameMode
import com.jchuang1977.ceramichex.game.SPRINT_TICKS
import com.jchuang1977.ceramichex.game.Glaze
import com.jchuang1977.ceramichex.game.IncomingTile
import com.jchuang1977.ceramichex.game.SIDE_COUNT
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class GameStore(private val preferences: SharedPreferences) {
    val bestScore: Int get() = preferences.getInt("best_score", 0)
    val haptics: Boolean get() = preferences.getBoolean("haptics", true)
    val sprintBestScore: Int get() = preferences.getInt("sprint_best_score", 0)
    val music: Boolean get() = preferences.getBoolean("music", true)
    val sound: Boolean get() = preferences.getBoolean("sound", true)

    fun saveMusic(enabled: Boolean) { preferences.edit().putBoolean("music", enabled).apply() }
    fun saveSound(enabled: Boolean) { preferences.edit().putBoolean("sound", enabled).apply() }

    fun saveHaptics(enabled: Boolean) {
        preferences.edit().putBoolean("haptics", enabled).apply()
    }

    fun save(state: GameState?, bestScore: Int, sprintBestScore: Int) {
        val editor = preferences.edit().putInt("best_score", bestScore)
            .putInt("sprint_best_score", sprintBestScore)
        if (state == null) editor.remove("classic_run")
        else editor.putString("classic_run", encode(state).toString())
        editor.apply()
    }

    fun restore(): GameState? {
        val raw = preferences.getString("classic_run", null) ?: return null
        return try {
            decode(JSONObject(raw))
        } catch (_: JSONException) {
            null
        }
    }

    private fun encode(state: GameState): JSONObject = JSONObject().apply {
        put("version", 1)
        put("stacks", JSONArray(state.stacks.map { stack -> JSONArray(stack.map { it.name }) }))
        put("incoming", JSONArray(state.incoming.map { tile ->
            JSONObject().apply {
                put("lane", tile.lane)
                put("glaze", tile.glaze.name)
                put("left", tile.ticksLeft)
                put("travel", tile.travelTicks)
            }
        }))
        put("turns", state.turns)
        put("score", state.score)
        put("placed", state.tilesPlaced)
        put("cleared", state.tilesCleared)
        put("bestChain", state.bestChain)
        put("spawnIn", state.spawnIn)
        put("spawned", state.spawned)
        put("seed", state.randomState)
        put("mode", state.mode.name)
        put("ticksRemaining", state.ticksRemaining)
        put("overflows", state.overflows)
    }

    private fun decode(json: JSONObject): GameState? {
        if (json.getInt("version") != 1) return null
        val stackArray = json.getJSONArray("stacks")
        if (stackArray.length() != SIDE_COUNT) return null
        val stacks = ArrayList<List<Glaze>>(SIDE_COUNT)
        for (side in 0 until SIDE_COUNT) {
            val stack = stackArray.getJSONArray(side)
            if (stack.length() > CAPACITY) return null
            val colors = List(stack.length()) { layer ->
                readGlaze(stack.getString(layer)) ?: return null
            }
            stacks.add(colors)
        }

        val incomingArray = json.getJSONArray("incoming")
        if (incomingArray.length() > SIDE_COUNT) return null
        val incoming = List(incomingArray.length()) { index ->
            val tile = incomingArray.getJSONObject(index)
            val lane = tile.getInt("lane")
            val left = tile.getInt("left")
            val travel = tile.getInt("travel")
            if (lane !in 0 until SIDE_COUNT || travel !in 1..110 || left !in 1..travel) return null
            IncomingTile(lane, readGlaze(tile.getString("glaze")) ?: return null, left, travel)
        }
        if (incoming.map { it.lane }.distinct().size != incoming.size) return null

        val score = json.getInt("score")
        val placed = json.getInt("placed")
        val cleared = json.getInt("cleared")
        val bestChain = json.getInt("bestChain")
        val spawnIn = json.getInt("spawnIn")
        val spawned = json.getInt("spawned")
        if (score < 0 || placed < cleared || cleared < 0 || bestChain < 0 ||
            spawnIn !in 1..112 || spawned - placed != incoming.size
        ) return null

        val mode = GameMode.entries.firstOrNull { it.name == json.optString("mode", "CLASSIC") } ?: return null
        val remaining = json.optInt("ticksRemaining", SPRINT_TICKS)
        val overflows = json.optInt("overflows", 0)
        if (remaining !in 1..SPRINT_TICKS || overflows < 0) return null
        return GameState(stacks, incoming, json.getInt("turns"), score, placed, cleared,
            bestChain, spawnIn, spawned, json.getInt("seed"),
            mode = mode, ticksRemaining = remaining, overflows = overflows)
    }

    private fun readGlaze(name: String): Glaze? = Glaze.entries.firstOrNull { it.name == name }
}
