package com.brickgame.retro.games

import com.brickgame.retro.engine.*

/** Game B — SNAKE. Walls are deadly, food blinks, ROTATE is a dash. */
class SnakeGame(ctx: GameContext) : BrickGame(ctx) {

    override val id = "snake"
    override val letter = 'B'
    override val title = "SNAKE"
    override val icon = arrayOf(
        "####",
        "...#",
        "####",
        "#..."
    )

    private enum class State { ALIVE, DYING, DEAD }

    // body cells, head first, encoded y * COLS + x
    private val body = ArrayDeque<Int>()
    private var dx = 1
    private var dy = 0
    private var nextDx = 1
    private var nextDy = 0
    private var foodX = 0
    private var foodY = 0
    private var eaten = 0
    private var startLevel = 1
    private var state = State.ALIVE
    private var dieTimer = 0f
    private val stepTimer = StepTimer()

    private fun interval(): Float {
        val base = (400f - (ctx.level - 1) * 32f).coerceAtLeast(90f)
        return base
    }

    override fun reset(startLevel: Int) {
        this.startLevel = startLevel
        ctx.level = startLevel
        body.clear()
        // start horizontal in the middle, moving right
        for (x in 5 downTo 2) body.addLast(10 * COLS + x)
        dx = 1; dy = 0; nextDx = 1; nextDy = 0
        eaten = 0
        state = State.ALIVE
        stepTimer.reset()
        placeFood()
    }

    private fun placeFood() {
        while (true) {
            val x = (0 until COLS).random()
            val y = (0 until ROWS).random()
            if (y * COLS + x !in body) {
                foodX = x
                foodY = y
                return
            }
        }
    }

    override fun onDown(b: Btn) {
        if (state != State.ALIVE) return
        val (ndx, ndy) = when (b) {
            Btn.LEFT -> -1 to 0
            Btn.RIGHT -> 1 to 0
            Btn.UP -> 0 to -1
            Btn.DOWN -> 0 to 1
            else -> return
        }
        // can't reverse into yourself
        if (ndx == -dx && ndy == -dy) return
        nextDx = ndx
        nextDy = ndy
    }

    override fun update(dt: Float, held: Set<Btn>) {
        when (state) {
            State.DEAD -> return
            State.DYING -> {
                dieTimer -= dt
                if (dieTimer <= 0f) {
                    state = State.DEAD
                    ctx.onGameOver()
                }
                return
            }
            State.ALIVE -> {}
        }

        val dash = Btn.ROTATE in held
        val stepInterval = if (dash) interval() * 0.4f else interval()
        repeat(stepTimer.steps(dt, stepInterval)) { step() }
    }

    private fun step() {
        if (state != State.ALIVE) return
        dx = nextDx
        dy = nextDy
        val head = body.first()
        val hx = head % COLS + dx
        val hy = head / COLS + dy

        // wall or self collision (tail cell is fine — it moves away unless we grow)
        val hitWall = hx !in 0 until COLS || hy !in 0 until ROWS
        val newHead = hy * COLS + hx
        val growing = hx == foodX && hy == foodY
        val selfHit = if (growing) newHead in body else newHead in body && newHead != body.last()
        if (hitWall || selfHit) {
            state = State.DYING
            dieTimer = 900f
            ctx.playSfx(Sfx.CRASH)
            return
        }

        body.addFirst(newHead)
        if (growing) {
            eaten++
            ctx.addScore(10 * ctx.level)
            ctx.playSfx(Sfx.EAT)
            val newLevel = (startLevel + eaten / 5).coerceAtMost(10)
            if (newLevel > ctx.level) {
                ctx.level = newLevel
                ctx.playSfx(Sfx.LEVELUP)
            }
            placeFood()
        } else {
            body.removeLast()
        }
    }

    override fun render() {
        ctx.clearGrid()
        val v = if (state == State.DYING) CELL_BLINK else CELL_ON
        for (cell in body) ctx.grid[cell / COLS][cell % COLS] = v
        if (state == State.ALIVE) ctx.grid[foodY][foodX] = CELL_BLINK
        // preview: how fat the snake has grown this run (dots per food, wraps)
        ctx.clearPreview()
        for (i in 0 until (eaten % 17)) {
            if (i < 16) ctx.preview[i / 4][i % 4] = CELL_ON
        }
    }
}
