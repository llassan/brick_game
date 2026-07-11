package com.brickgame.retro

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("brickgame", Context.MODE_PRIVATE)

    var sound: Boolean
        get() = sp.getBoolean("sound", true)
        set(v) = sp.edit().putBoolean("sound", v).apply()

    var lastGame: Int
        get() = sp.getInt("last_game", 0)
        set(v) = sp.edit().putInt("last_game", v).apply()

    var lastLevel: Int
        get() = sp.getInt("last_level", 1)
        set(v) = sp.edit().putInt("last_level", v).apply()

    fun hiScore(gameId: String): Int = sp.getInt("hi_$gameId", 0)

    fun submitScore(gameId: String, score: Int): Boolean {
        if (score > hiScore(gameId)) {
            sp.edit().putInt("hi_$gameId", score).apply()
            return true
        }
        return false
    }
}
