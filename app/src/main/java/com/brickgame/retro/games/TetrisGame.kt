package com.brickgame.retro.games

import com.brickgame.retro.engine.*

/** Game A — BRICKS. The one everybody bought the console for. */
class TetrisGame(ctx: GameContext) : BrickGame(ctx) {

    override val id = "bricks"
    override val letter = 'A'
    override val title = "BRICKS"
    override val icon = arrayOf(
        ".##.",
        ".#..",
        ".#..",
        "....."
    )

    private enum class State { FALLING, CLEARING, DEAD }

    // Rotation states per piece, drawn in a 4x4 box.
    private val shapeDefs = arrayOf(
        arrayOf( // I
            arrayOf("....", "####", "....", "...."),
            arrayOf("..#.", "..#.", "..#.", "..#.")
        ),
        arrayOf( // O
            arrayOf(".##.", ".##.", "....", "....")
        ),
        arrayOf( // T
            arrayOf("....", "###.", ".#..", "...."),
            arrayOf(".#..", "##..", ".#..", "...."),
            arrayOf(".#..", "###.", "....", "...."),
            arrayOf(".#..", ".##.", ".#..", "....")
        ),
        arrayOf( // S
            arrayOf("....", ".##.", "##..", "...."),
            arrayOf("#...", "##..", ".#..", "....")
        ),
        arrayOf( // Z
            arrayOf("....", "##..", ".##.", "...."),
            arrayOf(".#..", "##..", "#...", "....")
        ),
        arrayOf( // L
            arrayOf("....", "###.", "#...", "...."),
            arrayOf("##..", ".#..", ".#..", "...."),
            arrayOf("..#.", "###.", "....", "...."),
            arrayOf(".#..", ".#..", ".##.", "....")
        ),
        arrayOf( // J
            arrayOf("....", "###.", "..#.", "...."),
            arrayOf(".#..", ".#..", "##..", "...."),
            arrayOf("#...", "###.", "....", "...."),
            arrayOf(".##.", ".#..", ".#..", "....")
        )
    )

    // shapes[piece][rot] = list of (x, y) offsets
    private val shapes: Array<Array<Array<IntArray>>> = Array(shapeDefs.size) { p ->
        Array(shapeDefs[p].size) { r ->
            val cells = mutableListOf<IntArray>()
            for (y in 0..3) for (x in 0..3) {
                if (shapeDefs[p][r][y][x] == '#') cells.add(intArrayOf(x, y))
            }
            cells.toTypedArray()
        }
    }

    private val board = Array(ROWS) { IntArray(COLS) }
    private var piece = 0
    private var rot = 0
    private var px = 3
    private var py = 0
    private var next = 0
    private var state = State.FALLING
    private var startLevel = 1
    private var lines = 0

    private val fallTimer = StepTimer()
    private var clearTimer = 0f
    private val clearingRows = mutableListOf<Int>()

    private val leftRepeat = HoldRepeat()
    private val rightRepeat = HoldRepeat()
    private val downRepeat = HoldRepeat(delay = 90f, rate = 40f)

    private fun fallInterval(): Float = (750f - (ctx.level - 1) * 72f).coerceAtLeast(95f)

    override fun reset(startLevel: Int) {
        this.startLevel = startLevel
        ctx.level = startLevel
        lines = 0
        for (row in board) row.fill(0)
        state = State.FALLING
        next = shapes.indices.random()
        fallTimer.reset()
        spawn()
    }

    private fun spawn() {
        piece = next
        next = shapes.indices.random()
        rot = 0
        px = 3
        py = -1
        if (collides(px, py, rot)) {
            state = State.DEAD
            ctx.onGameOver()
        }
    }

    private fun collides(nx: Int, ny: Int, nr: Int): Boolean {
        for (c in shapes[piece][nr]) {
            val x = nx + c[0]
            val y = ny + c[1]
            if (x < 0 || x >= COLS || y >= ROWS) return true
            if (y >= 0 && board[y][x] != 0) return true
        }
        return false
    }

    private fun tryMove(dx: Int, dy: Int): Boolean {
        if (!collides(px + dx, py + dy, rot)) {
            px += dx
            py += dy
            return true
        }
        return false
    }

    override fun onDown(b: Btn) {
        if (state != State.FALLING) return
        when (b) {
            Btn.LEFT -> if (tryMove(-1, 0)) ctx.playSfx(Sfx.MOVE)
            Btn.RIGHT -> if (tryMove(1, 0)) ctx.playSfx(Sfx.MOVE)
            Btn.DOWN -> if (tryMove(0, 1)) ctx.playSfx(Sfx.MOVE)
            Btn.ROTATE -> {
                val nr = (rot + 1) % shapes[piece].size
                // classic wall-kick: try in place, then one step left/right
                val kick = intArrayOf(0, -1, 1).firstOrNull { !collides(px + it, py, nr) }
                if (kick != null) {
                    px += kick
                    rot = nr
                    ctx.playSfx(Sfx.ROTATE)
                }
            }
            Btn.UP -> { // hard drop
                var fell = 0
                while (tryMove(0, 1)) fell++
                if (fell > 0) ctx.addScore(fell)
                ctx.playSfx(Sfx.DROP)
                lock()
            }
            else -> {}
        }
    }

    override fun update(dt: Float, held: Set<Btn>) {
        when (state) {
            State.DEAD -> return
            State.CLEARING -> {
                clearTimer -= dt
                if (clearTimer <= 0f) finishClear()
                return
            }
            State.FALLING -> {}
        }

        if (leftRepeat.update(dt, Btn.LEFT in held) && tryMove(-1, 0)) ctx.playSfx(Sfx.MOVE)
        if (rightRepeat.update(dt, Btn.RIGHT in held) && tryMove(1, 0)) ctx.playSfx(Sfx.MOVE)
        if (downRepeat.update(dt, Btn.DOWN in held)) {
            if (tryMove(0, 1)) ctx.addScore(1) else lock()
        }

        repeat(fallTimer.steps(dt, fallInterval())) {
            if (state == State.FALLING && !tryMove(0, 1)) lock()
        }
    }

    private fun lock() {
        for (c in shapes[piece][rot]) {
            val x = px + c[0]
            val y = py + c[1]
            if (y < 0) { // locked above the ceiling
                state = State.DEAD
                ctx.onGameOver()
                return
            }
            board[y][x] = 1
        }
        clearingRows.clear()
        for (y in 0 until ROWS) {
            if (board[y].all { it != 0 }) clearingRows.add(y)
        }
        if (clearingRows.isNotEmpty()) {
            state = State.CLEARING
            clearTimer = 420f
            ctx.playSfx(Sfx.LINE)
        } else {
            ctx.playSfx(Sfx.DROP)
            spawn()
        }
    }

    private fun finishClear() {
        // collapse cleared rows
        for (y in clearingRows) {
            for (yy in y downTo 1) board[yy] = board[yy - 1].copyOf()
            board[0] = IntArray(COLS)
        }
        val n = clearingRows.size
        ctx.addScore(intArrayOf(100, 300, 700, 1500)[(n - 1).coerceIn(0, 3)])
        lines += n
        val newLevel = (startLevel + lines / 10).coerceAtMost(10)
        if (newLevel > ctx.level) {
            ctx.level = newLevel
            ctx.playSfx(Sfx.LEVELUP)
        }
        clearingRows.clear()
        state = State.FALLING
        spawn()
    }

    override fun render() {
        ctx.clearGrid()
        for (y in 0 until ROWS) for (x in 0 until COLS) {
            if (board[y][x] != 0) ctx.grid[y][x] = CELL_ON
        }
        if (state == State.CLEARING) {
            for (y in clearingRows) for (x in 0 until COLS) ctx.grid[y][x] = CELL_BLINK
        }
        if (state == State.FALLING) {
            for (c in shapes[piece][rot]) {
                ctx.set(px + c[0], py + c[1], CELL_ON)
            }
        }
        // next piece preview
        ctx.clearPreview()
        val def = shapeDefs[next][0]
        for (y in 0..3) for (x in 0..3) {
            if (def[y][x] == '#') ctx.preview[y][x] = CELL_ON
        }
    }
}
