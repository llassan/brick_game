package com.brickgame.retro.games

import com.brickgame.retro.engine.*

/** Game D — SHOOT. Blast the descending wall before it crushes you. */
class ShooterGame(ctx: GameContext) : BrickGame(ctx) {

    override val id = "shoot"
    override val letter = 'D'
    override val title = "SHOOT"
    override val icon = arrayOf(
        "####",
        "....",
        ".#..",
        "###."
    )

    private enum class State { ALIVE, DYING, DEAD }

    private val wall = Array(ROWS) { IntArray(COLS) }
    private var gunX = COLS / 2
    private val bullets = mutableListOf<IntArray>() // (x, y)
    private var destroyed = 0
    private var startLevel = 1
    private var state = State.ALIVE
    private var dieTimer = 0f

    private val descendTimer = StepTimer()
    private val bulletTimer = StepTimer()
    private val moveLeft = HoldRepeat(delay = 140f, rate = 55f)
    private val moveRight = HoldRepeat(delay = 140f, rate = 55f)
    private val autoFire = HoldRepeat(delay = 200f, rate = 160f)

    private fun descendInterval(): Float = (700f - (ctx.level - 1) * 55f).coerceAtLeast(190f)

    private fun rowDensity(): Int = (3 + ctx.level / 2).coerceAtMost(7)

    override fun reset(startLevel: Int) {
        this.startLevel = startLevel
        ctx.level = startLevel
        for (row in wall) row.fill(0)
        gunX = COLS / 2
        bullets.clear()
        destroyed = 0
        state = State.ALIVE
        descendTimer.reset()
        bulletTimer.reset()
        // seed a few rows so there's something to shoot right away
        repeat(4) { descend() }
    }

    private fun newTopRow() {
        val row = IntArray(COLS)
        val cols = (0 until COLS).shuffled().take(rowDensity())
        for (c in cols) row[c] = 1
        wall[0] = row
    }

    private fun descend() {
        for (y in ROWS - 1 downTo 1) wall[y] = wall[y - 1]
        newTopRow()
        // wall reached the gun row -> crushed
        if (wall[ROWS - 1].any { it != 0 }) {
            state = State.DYING
            dieTimer = 1000f
            ctx.playSfx(Sfx.CRASH)
        }
    }

    private fun tryMove(dir: Int) {
        if (state != State.ALIVE) return
        val nx = (gunX + dir).coerceIn(0, COLS - 1)
        if (nx != gunX) {
            gunX = nx
            ctx.playSfx(Sfx.MOVE)
        }
    }

    private fun fire() {
        if (state != State.ALIVE) return
        if (bullets.size >= 6) return
        bullets.add(intArrayOf(gunX, ROWS - 2))
        ctx.playSfx(Sfx.ROTATE)
        hitCheck()
    }

    override fun onDown(b: Btn) {
        when (b) {
            Btn.LEFT -> tryMove(-1)
            Btn.RIGHT -> tryMove(1)
            Btn.ROTATE, Btn.UP -> fire()
            else -> {}
        }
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

        if (moveLeft.update(dt, Btn.LEFT in held)) tryMove(-1)
        if (moveRight.update(dt, Btn.RIGHT in held)) tryMove(1)
        if (autoFire.update(dt, Btn.ROTATE in held || Btn.UP in held)) fire()

        repeat(bulletTimer.steps(dt, 35f)) { stepBullets() }
        repeat(descendTimer.steps(dt, descendInterval())) { descend() }
    }

    private fun stepBullets() {
        val it = bullets.iterator()
        while (it.hasNext()) {
            val b = it.next()
            b[1]--
            if (b[1] < 0) it.remove()
        }
        hitCheck()
    }

    private fun hitCheck() {
        val it = bullets.iterator()
        while (it.hasNext()) {
            val b = it.next()
            if (b[1] >= 0 && wall[b[1]][b[0]] != 0) {
                wall[b[1]][b[0]] = 0
                it.remove()
                destroyed++
                ctx.addScore(5)
                ctx.playSfx(Sfx.EAT)
                val newLevel = (startLevel + destroyed / 25).coerceAtMost(10)
                if (newLevel > ctx.level) {
                    ctx.level = newLevel
                    ctx.playSfx(Sfx.LEVELUP)
                }
            }
        }
    }

    override fun render() {
        ctx.clearGrid()
        for (y in 0 until ROWS) for (x in 0 until COLS) {
            if (wall[y][x] != 0) ctx.grid[y][x] = CELL_ON
        }
        for (b in bullets) ctx.set(b[0], b[1], CELL_ON)
        ctx.set(gunX, ROWS - 1, if (state == State.DYING) CELL_BLINK else CELL_ON)
        ctx.previewPattern(arrayOf(".#..", ".#..", "....", ".#.."))
    }
}
