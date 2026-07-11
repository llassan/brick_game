package com.brickgame.retro.games

import com.brickgame.retro.engine.*

/** Game E — WALL. Breakout: paddle, ball, and rows of bricks. */
class BreakoutGame(ctx: GameContext) : BrickGame(ctx) {

    override val id = "wall"
    override val title = "WALL"
    override val letter = 'E'
    override val icon = arrayOf(
        "####",
        "####",
        "....",
        ".##."
    )

    private enum class State { SERVE, PLAYING, LOST_BALL, DEAD }

    private val bricks = Array(ROWS) { IntArray(COLS) }
    private var paddleX = 3          // left column of 3-wide paddle, row 19
    private var ballX = 4
    private var ballY = ROWS - 2
    private var dirX = 1
    private var dirY = -1
    private var lives = 4
    private var stage = 1
    private var startLevel = 1
    private var state = State.SERVE
    private var lostTimer = 0f

    private val ballTimer = StepTimer()
    private val moveLeft = HoldRepeat(delay = 130f, rate = 50f)
    private val moveRight = HoldRepeat(delay = 130f, rate = 50f)

    private fun ballInterval(): Float =
        (210f - (ctx.level - 1) * 14f - (stage - 1) * 8f).coerceAtLeast(70f)

    override fun reset(startLevel: Int) {
        this.startLevel = startLevel
        ctx.level = startLevel
        lives = 4
        stage = 1
        buildWall()
        paddleX = 3
        state = State.SERVE
        ballTimer.reset()
        stickBallToPaddle()
    }

    private fun buildWall() {
        for (row in bricks) row.fill(0)
        // rows of bricks with a small gap pattern that thickens by stage
        val rows = (3 + (stage - 1)).coerceAtMost(6)
        for (y in 1..rows) {
            for (x in 0 until COLS) {
                val hole = when (stage % 3) {
                    1 -> (x + y) % 5 == 0
                    2 -> x % 4 == y % 4
                    else -> false
                }
                bricks[y][x] = if (hole) 0 else 1
            }
        }
    }

    private fun stickBallToPaddle() {
        ballX = (paddleX + 1).coerceIn(0, COLS - 1)
        ballY = ROWS - 2
        dirX = if (paddleX < COLS / 2) 1 else -1
        dirY = -1
    }

    private fun tryMove(dir: Int) {
        if (state == State.DEAD) return
        val nx = (paddleX + dir).coerceIn(0, COLS - 3)
        if (nx != paddleX) {
            paddleX = nx
            if (state == State.SERVE) stickBallToPaddle()
            ctx.playSfx(Sfx.MOVE)
        }
    }

    override fun onDown(b: Btn) {
        when (b) {
            Btn.LEFT -> tryMove(-1)
            Btn.RIGHT -> tryMove(1)
            Btn.ROTATE, Btn.UP -> if (state == State.SERVE) {
                state = State.PLAYING
                ctx.playSfx(Sfx.ROTATE)
            }
            else -> {}
        }
    }

    override fun update(dt: Float, held: Set<Btn>) {
        when (state) {
            State.DEAD -> return
            State.LOST_BALL -> {
                lostTimer -= dt
                if (lostTimer <= 0f) {
                    if (lives <= 0) {
                        state = State.DEAD
                        ctx.onGameOver()
                    } else {
                        state = State.SERVE
                        stickBallToPaddle()
                    }
                }
                return
            }
            else -> {}
        }

        if (moveLeft.update(dt, Btn.LEFT in held)) tryMove(-1)
        if (moveRight.update(dt, Btn.RIGHT in held)) tryMove(1)

        if (state == State.PLAYING) {
            repeat(ballTimer.steps(dt, ballInterval())) { stepBall() }
        }
    }

    private fun onPaddle(x: Int): Boolean = x in paddleX..paddleX + 2

    private fun stepBall() {
        if (state != State.PLAYING) return

        // horizontal wall bounce
        var nx = ballX + dirX
        if (nx < 0 || nx >= COLS) {
            dirX = -dirX
            nx = ballX + dirX
            ctx.playSfx(Sfx.MOVE)
        }
        // ceiling bounce
        var ny = ballY + dirY
        if (ny < 0) {
            dirY = 1
            ny = ballY + dirY
            ctx.playSfx(Sfx.MOVE)
        }

        // brick hit: clear it and bounce back
        if (ny in 0 until ROWS && bricks[ny][nx] != 0) {
            bricks[ny][nx] = 0
            ctx.addScore(5 * ctx.level)
            ctx.playSfx(Sfx.EAT)
            dirY = -dirY
            if (bricks.all { row -> row.all { it == 0 } }) {
                stage++
                ctx.playSfx(Sfx.LEVELUP)
                ctx.addScore(100)
                buildWall()
                state = State.SERVE
                stickBallToPaddle()
            }
            return // ball stays in place this step (absorbed the impact)
        }

        // paddle bounce
        if (ny == ROWS - 1) {
            if (onPaddle(nx)) {
                dirY = -1
                // edge hits steer the ball
                when (nx) {
                    paddleX -> dirX = -1
                    paddleX + 2 -> dirX = 1
                }
                ny = ballY - 1
                ctx.playSfx(Sfx.DROP)
            } else {
                // missed
                lives--
                state = State.LOST_BALL
                lostTimer = 900f
                ctx.playSfx(Sfx.CRASH)
                return
            }
        }

        ballX = nx
        ballY = ny.coerceIn(0, ROWS - 1)
    }

    override fun render() {
        ctx.clearGrid()
        for (y in 0 until ROWS) for (x in 0 until COLS) {
            if (bricks[y][x] != 0) ctx.grid[y][x] = CELL_ON
        }
        for (i in 0..2) ctx.set(paddleX + i, ROWS - 1, CELL_ON)
        val ballCell = when (state) {
            State.LOST_BALL -> CELL_BLINK
            State.SERVE -> CELL_BLINK
            else -> CELL_ON
        }
        if (state != State.DEAD) ctx.set(ballX, ballY, ballCell)
        // preview: remaining lives as blocks
        ctx.clearPreview()
        for (i in 0 until lives.coerceIn(0, 4)) ctx.preview[3][i] = CELL_ON
    }
}
