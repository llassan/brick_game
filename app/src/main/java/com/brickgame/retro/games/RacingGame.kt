package com.brickgame.retro.games

import com.brickgame.retro.engine.*

/** Game C — RACE. Dodge oncoming cars, hold ROTATE (or UP) for turbo. */
class RacingGame(ctx: GameContext) : BrickGame(ctx) {

    override val id = "race"
    override val letter = 'C'
    override val title = "RACE"
    override val icon = arrayOf(
        ".##.",
        "####",
        ".##.",
        "#..#"
    )

    private enum class State { DRIVING, CRASHING, DEAD }

    // The iconic brick-game car: 3 wide, 4 tall.
    private val carShape = arrayOf(
        ".#.",
        "###",
        ".#.",
        "#.#"
    )
    private val carCells: List<IntArray> = buildList {
        for (y in carShape.indices) for (x in 0..2) {
            if (carShape[y][x] == '#') add(intArrayOf(x, y))
        }
    }

    private val carTop = ROWS - 5 // player car top row (rows 15..18)
    private var carX = 3          // left column of the car, 1..6

    private class Enemy(var x: Int, var y: Int) // y = top row, may be negative

    private val enemies = mutableListOf<Enemy>()
    private var rowsSinceSpawn = 0
    private var borderPhase = 0
    private var passed = 0
    private var startLevel = 1
    private var state = State.DRIVING
    private var crashTimer = 0f
    private var crashX = 0
    private var crashY = 0

    private val stepTimer = StepTimer()
    private val leftRepeat = HoldRepeat(delay = 140f, rate = 65f)
    private val rightRepeat = HoldRepeat(delay = 140f, rate = 65f)

    private fun interval(): Float = (215f - (ctx.level - 1) * 16f).coerceAtLeast(55f)

    private fun spawnGap(): Int = (9 - ctx.level / 2).coerceAtLeast(6)

    override fun reset(startLevel: Int) {
        this.startLevel = startLevel
        ctx.level = startLevel
        carX = 3
        enemies.clear()
        rowsSinceSpawn = 99
        borderPhase = 0
        passed = 0
        state = State.DRIVING
        stepTimer.reset()
    }

    private fun tryMove(dir: Int) {
        if (state != State.DRIVING) return
        val nx = (carX + dir).coerceIn(1, COLS - 4)
        if (nx != carX) {
            carX = nx
            ctx.playSfx(Sfx.MOVE)
            checkCrash()
        }
    }

    override fun onDown(b: Btn) {
        when (b) {
            Btn.LEFT -> tryMove(-1)
            Btn.RIGHT -> tryMove(1)
            else -> {}
        }
    }

    override fun update(dt: Float, held: Set<Btn>) {
        when (state) {
            State.DEAD -> return
            State.CRASHING -> {
                crashTimer -= dt
                if (crashTimer <= 0f) {
                    state = State.DEAD
                    ctx.onGameOver()
                }
                return
            }
            State.DRIVING -> {}
        }

        if (leftRepeat.update(dt, Btn.LEFT in held)) tryMove(-1)
        if (rightRepeat.update(dt, Btn.RIGHT in held)) tryMove(1)

        val turbo = Btn.ROTATE in held || Btn.UP in held
        val stepInterval = if (turbo) interval() * 0.35f else interval()
        repeat(stepTimer.steps(dt, stepInterval)) { step(turbo) }
    }

    private fun step(turbo: Boolean) {
        if (state != State.DRIVING) return
        borderPhase++
        rowsSinceSpawn++

        val it = enemies.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.y++
            if (e.y >= ROWS) {
                it.remove()
                passed++
                ctx.addScore(if (turbo) 15 else 10)
                ctx.playSfx(Sfx.MOVE)
                val newLevel = (startLevel + passed / 10).coerceAtMost(10)
                if (newLevel > ctx.level) {
                    ctx.level = newLevel
                    ctx.playSfx(Sfx.LEVELUP)
                }
            }
        }

        if (rowsSinceSpawn >= spawnGap()) {
            rowsSinceSpawn = 0
            enemies.add(Enemy((1..COLS - 4).random(), -4))
        }

        checkCrash()
    }

    private fun checkCrash() {
        for (e in enemies) {
            for (c in carCells) {
                val cx = carX + c[0]
                val cy = carTop + c[1]
                for (ec in carCells) {
                    if (e.x + ec[0] == cx && e.y + ec[1] == cy) {
                        crash(cx, cy)
                        return
                    }
                }
            }
        }
    }

    private fun crash(x: Int, y: Int) {
        state = State.CRASHING
        crashTimer = 1000f
        crashX = x
        crashY = y
        ctx.playSfx(Sfx.CRASH)
    }

    private fun drawCar(x: Int, top: Int, v: Int) {
        for (c in carCells) ctx.set(x + c[0], top + c[1], v)
    }

    override fun render() {
        ctx.clearGrid()
        // scrolling dashed borders: 3 on, 1 off
        for (y in 0 until ROWS) {
            val on = (y + borderPhase) % 4 != 0
            if (on) {
                ctx.grid[y][0] = CELL_ON
                ctx.grid[y][COLS - 1] = CELL_ON
            }
        }
        for (e in enemies) drawCar(e.x, e.y, CELL_ON)
        if (state == State.CRASHING) {
            drawCar(carX, carTop, CELL_BLINK)
            // explosion burst around the impact point
            for (d in arrayOf(-2 to 0, 2 to 0, 0 to -2, 0 to 2, -1 to -1, 1 to -1, -1 to 1, 1 to 1)) {
                ctx.set(crashX + d.first, crashY + d.second, CELL_BLINK)
            }
        } else {
            drawCar(carX, carTop, CELL_ON)
        }
        // preview: little car icon
        ctx.previewPattern(arrayOf(".#..", "###.", ".#..", "#.#."))
    }
}
