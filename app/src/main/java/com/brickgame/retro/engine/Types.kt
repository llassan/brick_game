package com.brickgame.retro.engine

/** The classic Brick Game LCD is a 10x20 dot matrix. */
const val COLS = 10
const val ROWS = 20

/** Cell states written into the LCD grid. */
const val CELL_OFF = 0
const val CELL_ON = 1
const val CELL_BLINK = 2

/** Physical console buttons. */
enum class Btn {
    LEFT, RIGHT, UP, DOWN, ROTATE,
    START, SOUND, ONOFF, RESET
}

/** Beeper sound effects (square-wave tones, like the real thing). */
enum class Sfx {
    CLICK, MOVE, ROTATE, DROP, LINE,
    EAT, CRASH, LEVELUP, GAMEOVER, START_GAME
}

/**
 * Auto-repeat helper for held buttons. The initial press is handled by
 * the game's onDown(); this only fires repeats after [delay] ms, then
 * every [rate] ms while the button stays held.
 */
class HoldRepeat(private val delay: Float = 170f, private val rate: Float = 55f) {
    private var armed = false
    private var timer = 0f

    fun update(dt: Float, held: Boolean): Boolean {
        if (!held) {
            armed = false
            return false
        }
        if (!armed) {
            armed = true
            timer = delay
            return false
        }
        timer -= dt
        if (timer <= 0f) {
            timer = rate
            return true
        }
        return false
    }
}

/** Fixed-interval step timer; returns how many steps elapsed this frame. */
class StepTimer {
    private var acc = 0f

    fun steps(dt: Float, interval: Float): Int {
        acc += dt
        var n = 0
        while (acc >= interval && n < 4) {
            acc -= interval
            n++
        }
        if (n == 4) acc = 0f // don't spiral after a long frame
        return n
    }

    fun reset() {
        acc = 0f
    }
}
