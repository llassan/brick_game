package com.brickgame.retro.engine

/**
 * Shared state between the console shell and the running game.
 * Games write the LCD grid + preview here every frame; the console
 * renders it and shows score/level on the 7-segment sidebar.
 */
class GameContext(
    val playSfx: (Sfx) -> Unit,
    val onGameOver: () -> Unit
) {
    /** Main 10x20 matrix. Values: CELL_OFF / CELL_ON / CELL_BLINK. */
    val grid = Array(ROWS) { IntArray(COLS) }

    /** 4x4 preview matrix (next piece, lives, game icon...). */
    val preview = Array(4) { IntArray(4) }

    var score = 0
        private set
    var level = 1

    fun clearAll() {
        for (row in grid) row.fill(CELL_OFF)
        clearPreview()
        score = 0
        level = 1
    }

    fun clearGrid() {
        for (row in grid) row.fill(CELL_OFF)
    }

    fun clearPreview() {
        for (row in preview) row.fill(CELL_OFF)
    }

    fun set(x: Int, y: Int, v: Int = CELL_ON) {
        if (x in 0 until COLS && y in 0 until ROWS) grid[y][x] = v
    }

    fun get(x: Int, y: Int): Int =
        if (x in 0 until COLS && y in 0 until ROWS) grid[y][x] else CELL_ON

    fun addScore(points: Int) {
        score = (score + points).coerceAtMost(999999)
    }

    fun resetScore() {
        score = 0
    }

    /** Stamp a pattern of '#' cells (rows of strings) at grid position. */
    fun stamp(x: Int, y: Int, pattern: Array<String>, v: Int = CELL_ON) {
        for ((dy, rowStr) in pattern.withIndex()) {
            for ((dx, c) in rowStr.withIndex()) {
                if (c == '#') set(x + dx, y + dy, v)
            }
        }
    }

    /** Stamp a 4x4 icon into the preview matrix. */
    fun previewPattern(pattern: Array<String>, v: Int = CELL_ON) {
        clearPreview()
        for (dy in 0 until minOf(4, pattern.size)) {
            for (dx in 0 until minOf(4, pattern[dy].length)) {
                if (pattern[dy][dx] == '#') preview[dy][dx] = v
            }
        }
    }
}
