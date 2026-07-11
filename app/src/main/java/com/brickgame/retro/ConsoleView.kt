package com.brickgame.retro

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.brickgame.retro.engine.*
import com.brickgame.retro.games.*
import kotlin.math.hypot

/**
 * The whole handheld console: yellow shell, green LCD with the 10x20
 * brick matrix and 7-segment sidebar, D-pad, rotate button and the four
 * little function buttons. Also owns the game loop and input routing.
 */
class ConsoleView(context: Context) : View(context), Choreographer.FrameCallback {

    private enum class Mode { OFF, MENU, PLAYING, PAUSED, OVER }

    // ---------------------------------------------------------------- state

    private val prefs = Prefs(context)
    private val beeper = Beeper(context).also { it.enabled = prefs.sound }
    private val ctx = GameContext(playSfx = { beeper.play(it) }, onGameOver = { triggerGameOver() })

    private val games: List<BrickGame> = listOf(
        TetrisGame(ctx), SnakeGame(ctx), RacingGame(ctx), ShooterGame(ctx), BreakoutGame(ctx)
    )
    private var gameIndex = prefs.lastGame.coerceIn(0, games.size - 1)
    private var startLevel = prefs.lastLevel.coerceIn(1, 10)
    private val game: BrickGame get() = games[gameIndex]

    private var mode = Mode.MENU
    private var clock = 0f       // global ms clock (blink phases, menu animation)
    private var overTimer = 0f   // game-over curtain animation

    private val held = mutableSetOf<Btn>()
    private val pointerBtn = HashMap<Int, Btn>()

    // ------------------------------------------------------------- geometry

    private var glass = RectF()
    private var lcd = RectF()
    private var matrix = RectF()
    private var cellS = 0f
    private var sidebarL = 0f
    private var sidebarR = 0f

    private class ButtonSpec(
        val btn: Btn, val cx: Float, val cy: Float,
        val r: Float, val hitR: Float, val label: String, val accent: Boolean = false
    )

    private val buttons = mutableListOf<ButtonSpec>()

    // --------------------------------------------------------------- paints

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#C89400")
    }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#23281D")
    }
    private val lcdPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9FAB77")
    }
    private val cellFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cellStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val lcdText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#39402C")
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.LEFT
    }
    private val bodyText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4A3B00")
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val btnFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val btnStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#A87800")
    }
    private val btnGlyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7A5800")
        style = Paint.Style.FILL
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#7A5800")
        strokeCap = Paint.Cap.ROUND
    }

    private val onColor = Color.parseColor("#222A1D")
    private val ghostColor = Color.parseColor("#92A06B")

    // ------------------------------------------------------------ lifecycle

    private var lastFrameNs = 0L

    init {
        isHapticFeedbackEnabled = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this)
        super.onDetachedFromWindow()
    }

    fun destroy() {
        beeper.release()
    }

    /** Called by the activity when it loses foreground. */
    fun autoPause() {
        if (mode == Mode.PLAYING) mode = Mode.PAUSED
    }

    override fun doFrame(frameTimeNanos: Long) {
        val dt = if (lastFrameNs == 0L) 16f
        else ((frameTimeNanos - lastFrameNs) / 1_000_000f).coerceIn(0f, 50f)
        lastFrameNs = frameTimeNanos
        update(dt)
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    // ------------------------------------------------------------ game loop

    private fun update(dt: Float) {
        clock += dt
        when (mode) {
            Mode.OFF, Mode.PAUSED -> {}
            Mode.MENU -> renderMenu()
            Mode.PLAYING -> {
                game.update(dt, held)
                if (mode == Mode.PLAYING) game.render()
            }
            Mode.OVER -> {
                overTimer += dt
                if (overTimer >= CURTAIN_TOTAL) mode = Mode.MENU
            }
        }
    }

    private fun triggerGameOver() {
        prefs.submitScore(game.id, ctx.score)
        overTimer = 0f
        mode = Mode.OVER
        beeper.play(Sfx.GAMEOVER)
    }

    private fun startGame() {
        ctx.clearAll()
        game.reset(startLevel)
        mode = Mode.PLAYING
        beeper.play(Sfx.START_GAME)
        prefs.lastGame = gameIndex
        prefs.lastLevel = startLevel
    }

    // -------------------------------------------------------------- menu

    // 3x5 pixel font for the game letters, drawn at 2x scale on the matrix
    private val letterFont = mapOf(
        'A' to arrayOf(".#.", "#.#", "###", "#.#", "#.#"),
        'B' to arrayOf("##.", "#.#", "##.", "#.#", "##."),
        'C' to arrayOf(".##", "#..", "#..", "#..", ".##"),
        'D' to arrayOf("##.", "#.#", "#.#", "#.#", "##."),
        'E' to arrayOf("###", "#..", "##.", "#..", "###")
    )

    private fun renderMenu() {
        ctx.clearGrid()
        ctx.resetScore()
        ctx.level = startLevel

        // big game letter, 6x10 cells, roughly centered
        letterFont[game.letter]?.let { font ->
            for (fy in 0..4) for (fx in 0..2) {
                if (font[fy][fx] == '#') {
                    val x = 2 + fx * 2
                    val y = 2 + fy * 2
                    ctx.set(x, y); ctx.set(x + 1, y); ctx.set(x, y + 1); ctx.set(x + 1, y + 1)
                }
            }
        }

        // game icon below the letter
        ctx.stamp(3, 14, game.icon)

        // marching ants along the bottom row
        val phase = (clock / 220f).toInt()
        for (x in 0 until COLS) {
            if ((x + phase) % 2 == 0) ctx.grid[ROWS - 1][x] = CELL_ON
        }

        ctx.previewPattern(game.icon)
    }

    // -------------------------------------------------------------- input

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                hitButton(e.getX(i), e.getY(i))?.let { press(e.getPointerId(i), it) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                release(e.getPointerId(e.actionIndex))
            }
            MotionEvent.ACTION_CANCEL -> {
                pointerBtn.keys.toList().forEach { release(it) }
            }
        }
        return true
    }

    private fun hitButton(x: Float, y: Float): Btn? {
        var best: ButtonSpec? = null
        var bestD = Float.MAX_VALUE
        for (b in buttons) {
            val d = hypot(x - b.cx, y - b.cy)
            if (d <= b.hitR && d < bestD) {
                best = b
                bestD = d
            }
        }
        return best?.btn
    }

    private fun press(pointerId: Int, btn: Btn) {
        pointerBtn[pointerId] = btn
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        when (btn) {
            Btn.ONOFF -> {
                mode = if (mode == Mode.OFF) Mode.MENU else Mode.OFF
                beeper.play(Sfx.CLICK)
            }
            Btn.SOUND -> {
                prefs.sound = !prefs.sound
                beeper.enabled = prefs.sound
                beeper.play(Sfx.CLICK)
            }
            Btn.RESET -> {
                if (mode != Mode.OFF) {
                    if (mode == Mode.PLAYING || mode == Mode.PAUSED) {
                        prefs.submitScore(game.id, ctx.score)
                    }
                    mode = Mode.MENU
                    beeper.play(Sfx.CLICK)
                }
            }
            Btn.START -> when (mode) {
                Mode.MENU -> startGame()
                Mode.PLAYING -> { mode = Mode.PAUSED; beeper.play(Sfx.CLICK) }
                Mode.PAUSED -> { mode = Mode.PLAYING; beeper.play(Sfx.CLICK) }
                Mode.OVER -> { overTimer = CURTAIN_TOTAL; mode = Mode.MENU }
                Mode.OFF -> {}
            }
            else -> when (mode) {
                Mode.MENU -> menuButton(btn)
                Mode.PLAYING -> {
                    held.add(btn)
                    game.onDown(btn)
                }
                else -> {}
            }
        }
    }

    private fun menuButton(btn: Btn) {
        when (btn) {
            Btn.LEFT -> {
                gameIndex = (gameIndex + games.size - 1) % games.size
                beeper.play(Sfx.MOVE)
            }
            Btn.RIGHT -> {
                gameIndex = (gameIndex + 1) % games.size
                beeper.play(Sfx.MOVE)
            }
            Btn.UP -> {
                startLevel = if (startLevel >= 10) 1 else startLevel + 1
                beeper.play(Sfx.CLICK)
            }
            Btn.DOWN -> {
                startLevel = if (startLevel <= 1) 10 else startLevel - 1
                beeper.play(Sfx.CLICK)
            }
            Btn.ROTATE -> startGame()
            else -> {}
        }
    }

    private fun release(pointerId: Int) {
        val btn = pointerBtn.remove(pointerId) ?: return
        if (btn !in pointerBtn.values) {
            if (held.remove(btn) && mode == Mode.PLAYING) game.onUp(btn)
        }
    }

    // -------------------------------------------------------------- layout

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val fw = w.toFloat()
        val fh = h.toFloat()

        bodyPaint.shader = LinearGradient(
            0f, 0f, 0f, fh,
            Color.parseColor("#FFD84D"), Color.parseColor("#F0B400"), Shader.TileMode.CLAMP
        )
        bodyStroke.strokeWidth = fw * 0.008f

        glass = RectF(fw * 0.065f, fh * 0.022f, fw * 0.935f, fh * 0.545f)
        val inset = fw * 0.024f
        // extra room at the bottom of the glass for the printed CLASSIC label
        lcd = RectF(glass.left + inset, glass.top + inset, glass.right - inset, glass.bottom - fw * 0.056f)

        val m = fw * 0.018f
        cellS = minOf((lcd.width() * 0.68f) / COLS, (lcd.height() - 2 * m) / ROWS)
        val mx = lcd.left + m
        val my = lcd.top + (lcd.height() - ROWS * cellS) / 2f
        matrix = RectF(mx, my, mx + COLS * cellS, my + ROWS * cellS)
        sidebarL = matrix.right + m * 1.8f
        sidebarR = lcd.right - m

        buttons.clear()
        // four small function buttons
        val smallY = fh * 0.60f
        val smallR = fw * 0.042f
        val labels = listOf(
            Btn.ONOFF to "ON/OFF", Btn.SOUND to "SOUND", Btn.START to "START", Btn.RESET to "RESET"
        )
        for ((i, p) in labels.withIndex()) {
            val cx = fw * (0.17f + 0.22f * i)
            buttons.add(ButtonSpec(p.first, cx, smallY, smallR, smallR * 1.9f, p.second, accent = p.first == Btn.RESET))
        }
        // D-pad
        val dc = fw * 0.285f
        val dy = fh * 0.79f
        val off = fw * 0.118f
        val dr = fw * 0.077f
        buttons.add(ButtonSpec(Btn.UP, dc, dy - off, dr, dr * 1.35f, ""))
        buttons.add(ButtonSpec(Btn.DOWN, dc, dy + off, dr, dr * 1.35f, ""))
        buttons.add(ButtonSpec(Btn.LEFT, dc - off, dy, dr, dr * 1.35f, ""))
        buttons.add(ButtonSpec(Btn.RIGHT, dc + off, dy, dr, dr * 1.35f, ""))
        // rotate
        buttons.add(ButtonSpec(Btn.ROTATE, fw * 0.74f, dy, fw * 0.13f, fw * 0.15f, "ROTATE"))
    }

    // ------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        val fw = width.toFloat()
        val fh = height.toFloat()

        // console body
        val r = fw * 0.10f
        canvas.drawRoundRect(0f, 0f, fw, fh, r, r, bodyPaint)
        canvas.drawRoundRect(
            bodyStroke.strokeWidth / 2, bodyStroke.strokeWidth / 2,
            fw - bodyStroke.strokeWidth / 2, fh - bodyStroke.strokeWidth / 2, r, r, bodyStroke
        )

        // screen glass + LCD
        canvas.drawRoundRect(glass, fw * 0.03f, fw * 0.03f, glassPaint)
        bodyText.textSize = fw * 0.032f
        bodyText.color = Color.parseColor("#D8E0A8")
        canvas.drawText("C L A S S I C", glass.centerX(), glass.bottom - fw * 0.012f, bodyText)
        bodyText.color = Color.parseColor("#4A3B00")
        canvas.drawRoundRect(lcd, fw * 0.012f, fw * 0.012f, lcdPaint)

        drawLcdContents(canvas)
        drawControls(canvas, fw, fh)
    }

    private fun drawLcdContents(canvas: Canvas) {
        val powered = mode != Mode.OFF
        val blinkOn = (clock / 180f).toInt() % 2 == 0

        // frame line around the matrix (printed on the glass, always visible)
        cellStroke.color = if (powered) onColor else ghostColor
        cellStroke.strokeWidth = cellS * 0.09f
        val fr = cellS * 0.18f
        canvas.drawRect(
            matrix.left - fr, matrix.top - fr, matrix.right + fr, matrix.bottom + fr, cellStroke
        )

        // curtain rows for the game-over animation
        val curtainRows = if (mode == Mode.OVER) curtainRows() else 0

        for (y in 0 until ROWS) {
            for (x in 0 until COLS) {
                val raw = if (powered) ctx.grid[y][x] else CELL_OFF
                val lit = when {
                    !powered -> false
                    y >= ROWS - curtainRows -> true
                    raw == CELL_ON -> true
                    raw == CELL_BLINK -> blinkOn
                    else -> false
                }
                drawCell(
                    canvas, matrix.left + x * cellS, matrix.top + y * cellS, cellS, lit, powered
                )
            }
        }

        drawSidebar(canvas, powered, blinkOn)
    }

    private fun drawCell(canvas: Canvas, left: Float, top: Float, s: Float, lit: Boolean, powered: Boolean) {
        if (!lit && !powered) return
        val color = if (lit) onColor else ghostColor
        if (!lit) {
            // ghost cells: only a faint outline, like an unlit LCD segment
            cellStroke.color = color
            cellStroke.strokeWidth = s * 0.07f
            val o = s * 0.12f
            canvas.drawRect(left + o, top + o, left + s - o, top + s - o, cellStroke)
            return
        }
        cellStroke.color = color
        cellStroke.strokeWidth = s * 0.10f
        val o = s * 0.10f
        canvas.drawRect(left + o, top + o, left + s - o, top + s - o, cellStroke)
        cellFill.color = color
        val i = s * 0.30f
        canvas.drawRect(left + i, top + i, left + s - i, top + s - i, cellFill)
    }

    // ---- sidebar: 7-seg numbers, preview, icons ----

    private val segMasks = intArrayOf(63, 6, 91, 79, 102, 109, 125, 7, 127, 111)

    private fun drawSevenSeg(canvas: Canvas, left: Float, top: Float, w: Float, h: Float, digit: Int, powered: Boolean) {
        val t = w * 0.24f
        fun hseg(cy: Float) = RectF(left + t * 0.60f, cy - t / 2, left + w - t * 0.60f, cy + t / 2)
        fun vseg(cx: Float, y1: Float, y2: Float) = RectF(cx - t / 2, y1 + t * 0.60f, cx + t / 2, y2 - t * 0.60f)
        val segs = arrayOf(
            hseg(top + t / 2),                          // a
            vseg(left + w - t / 2, top, top + h / 2),   // b
            vseg(left + w - t / 2, top + h / 2, top + h), // c
            hseg(top + h - t / 2),                      // d
            vseg(left + t / 2, top + h / 2, top + h),   // e
            vseg(left + t / 2, top, top + h / 2),       // f
            hseg(top + h / 2)                           // g
        )
        val mask = if (digit in 0..9) segMasks[digit] else 0
        for (i in 0..6) {
            val on = powered && (mask shr i) and 1 == 1
            if (!on && !powered) continue
            cellFill.color = if (on) onColor else ghostColor
            if (on) {
                canvas.drawRect(segs[i], cellFill)
            } else {
                cellFill.alpha = 70
                canvas.drawRect(segs[i], cellFill)
                cellFill.alpha = 255
            }
        }
    }

    /** Right-aligned number with unlit ghost digits filling the field. */
    private fun drawNumber(canvas: Canvas, value: Int, digits: Int, left: Float, top: Float, digitW: Float, digitH: Float, powered: Boolean) {
        val text = value.toString().takeLast(digits)
        val pad = digits - text.length
        for (i in 0 until digits) {
            val ch = if (i >= pad) text[i - pad] - '0' else -1
            drawSevenSeg(canvas, left + i * (digitW * 1.18f), top, digitW, digitH, ch, powered)
        }
    }

    private fun drawSidebar(canvas: Canvas, powered: Boolean, blinkOn: Boolean) {
        val sw = sidebarR - sidebarL
        val digitW = sw / 7.2f
        val digitH = digitW * 1.75f
        val labelSize = cellS * 0.62f
        lcdText.textSize = labelSize
        var y = matrix.top + labelSize

        canvas.drawText("SCORE", sidebarL, y, lcdText)
        y += cellS * 0.35f
        drawNumber(canvas, ctx.score, 6, sidebarL, y, digitW, digitH, powered)
        y += digitH + labelSize + cellS * 0.55f

        canvas.drawText("HI-SCORE", sidebarL, y, lcdText)
        y += cellS * 0.35f
        drawNumber(canvas, prefs.hiScore(game.id), 6, sidebarL, y, digitW, digitH, powered)
        y += digitH + labelSize + cellS * 0.55f

        canvas.drawText("LEVEL", sidebarL, y, lcdText)
        y += cellS * 0.35f
        val bigW = sw / 4.6f
        val bigH = bigW * 1.75f
        drawNumber(canvas, ctx.level, 2, sidebarL, y, bigW, bigH, powered)
        y += bigH + labelSize + cellS * 0.55f

        canvas.drawText("NEXT", sidebarL, y, lcdText)
        y += cellS * 0.35f
        val ps = cellS * 0.62f
        for (py in 0..3) for (px in 0..3) {
            val lit = powered && ctx.preview[py][px] != CELL_OFF
            drawCell(canvas, sidebarL + px * ps, y + py * ps, ps, lit, powered)
        }

        // status icons at the bottom of the sidebar
        if (powered) {
            val iconY = matrix.bottom - cellS * 1.6f
            drawSpeaker(canvas, sidebarL, iconY, cellS * 1.4f, prefs.sound)
            val pauseVisible = mode == Mode.PAUSED && blinkOn
            drawPauseIcon(canvas, sidebarL + cellS * 2.4f, iconY, cellS * 1.4f, pauseVisible)
        }
    }

    private fun drawSpeaker(canvas: Canvas, x: Float, y: Float, s: Float, lit: Boolean) {
        cellFill.color = if (lit) onColor else ghostColor
        if (!lit) cellFill.alpha = 90
        val body = Path().apply {
            moveTo(x, y + s * 0.32f)
            lineTo(x + s * 0.3f, y + s * 0.32f)
            lineTo(x + s * 0.55f, y + s * 0.05f)
            lineTo(x + s * 0.55f, y + s * 0.95f)
            lineTo(x + s * 0.3f, y + s * 0.68f)
            lineTo(x, y + s * 0.68f)
            close()
        }
        canvas.drawPath(body, cellFill)
        arcPaint.color = if (lit) onColor else ghostColor
        arcPaint.strokeWidth = s * 0.10f
        canvas.drawArc(x + s * 0.42f, y + s * 0.15f, x + s * 0.95f, y + s * 0.85f, -55f, 110f, false, arcPaint)
        cellFill.alpha = 255
        arcPaint.color = Color.parseColor("#7A5800")
    }

    private fun drawPauseIcon(canvas: Canvas, x: Float, y: Float, s: Float, lit: Boolean) {
        cellFill.color = if (lit) onColor else ghostColor
        if (!lit) cellFill.alpha = 90
        canvas.drawRect(x, y, x + s * 0.32f, y + s, cellFill)
        canvas.drawRect(x + s * 0.55f, y, x + s * 0.87f, y + s, cellFill)
        cellFill.alpha = 255
    }

    // ---- curtain animation ----

    private companion object {
        const val CURTAIN_ROW_MS = 36f
        const val CURTAIN_TOTAL = ROWS * CURTAIN_ROW_MS * 2 + 300f
    }

    private fun curtainRows(): Int {
        val fillEnd = ROWS * CURTAIN_ROW_MS
        val holdEnd = fillEnd + 300f
        return when {
            overTimer < fillEnd -> (overTimer / CURTAIN_ROW_MS).toInt()
            overTimer < holdEnd -> ROWS
            else -> (ROWS - (overTimer - holdEnd) / CURTAIN_ROW_MS).toInt().coerceAtLeast(0)
        }
    }

    // ---- shell controls ----

    private fun drawControls(canvas: Canvas, fw: Float, fh: Float) {
        for (b in buttons) {
            drawButton(canvas, b)
        }

        // button labels
        bodyText.textSize = fw * 0.026f
        for (b in buttons) {
            if (b.label.isNotEmpty()) {
                canvas.drawText(b.label, b.cx, b.cy - b.r - fw * 0.014f, bodyText)
            }
        }

        // title
        bodyText.textSize = fw * 0.068f
        canvas.drawText("BRICK GAME", fw * 0.5f, fh * 0.945f, bodyText)
        bodyText.textSize = fw * 0.034f
        canvas.drawText("9999 in 1", fw * 0.5f, fh * 0.975f, bodyText)
        drawStar(canvas, fw * 0.16f, fh * 0.955f, fw * 0.022f)
        drawStar(canvas, fw * 0.24f, fh * 0.935f, fw * 0.014f)
        drawStar(canvas, fw * 0.84f, fh * 0.955f, fw * 0.022f)
        drawStar(canvas, fw * 0.76f, fh * 0.935f, fw * 0.014f)
    }

    private fun drawButton(canvas: Canvas, b: ButtonSpec) {
        val pressed = b.btn in pointerBtn.values
        val top = if (b.accent) Color.parseColor("#F08060") else Color.parseColor("#FFE066")
        val bottom = if (b.accent) Color.parseColor("#D95535") else Color.parseColor("#E8A800")
        val topP = if (b.accent) Color.parseColor("#D96545") else Color.parseColor("#E8B830")
        val bottomP = if (b.accent) Color.parseColor("#B84020") else Color.parseColor("#C48800")
        btnFill.shader = LinearGradient(
            b.cx, b.cy - b.r, b.cx, b.cy + b.r,
            if (pressed) topP else top, if (pressed) bottomP else bottom, Shader.TileMode.CLAMP
        )
        // drop shadow
        cellFill.color = Color.parseColor("#B8860B")
        cellFill.alpha = 120
        canvas.drawCircle(b.cx, b.cy + b.r * 0.10f, b.r, cellFill)
        cellFill.alpha = 255
        canvas.drawCircle(b.cx, b.cy, b.r, btnFill)
        btnStroke.strokeWidth = b.r * 0.09f
        canvas.drawCircle(b.cx, b.cy, b.r, btnStroke)
        btnFill.shader = null

        when (b.btn) {
            Btn.UP -> drawArrow(canvas, b, 0f, -1f)
            Btn.DOWN -> drawArrow(canvas, b, 0f, 1f)
            Btn.LEFT -> drawArrow(canvas, b, -1f, 0f)
            Btn.RIGHT -> drawArrow(canvas, b, 1f, 0f)
            Btn.ROTATE -> drawRotateGlyph(canvas, b)
            else -> {}
        }
    }

    private fun drawArrow(canvas: Canvas, b: ButtonSpec, dx: Float, dy: Float) {
        val s = b.r * 0.42f
        val cx = b.cx + dx * b.r * 0.12f
        val cy = b.cy + dy * b.r * 0.12f
        val p = Path()
        // triangle pointing along (dx, dy); perpendicular is (-dy, dx)
        p.moveTo(cx + dx * s, cy + dy * s)
        p.lineTo(cx - dy * s * 0.8f - dx * s * 0.5f, cy + dx * s * 0.8f - dy * s * 0.5f)
        p.lineTo(cx + dy * s * 0.8f - dx * s * 0.5f, cy - dx * s * 0.8f - dy * s * 0.5f)
        p.close()
        canvas.drawPath(p, btnGlyph)
    }

    private fun drawRotateGlyph(canvas: Canvas, b: ButtonSpec) {
        val r = b.r * 0.42f
        arcPaint.strokeWidth = b.r * 0.13f
        canvas.drawArc(b.cx - r, b.cy - r, b.cx + r, b.cy + r, -35f, 280f, false, arcPaint)
        // arrowhead at the arc start
        val s = b.r * 0.22f
        val ax = b.cx + r * 0.82f
        val ay = b.cy - r * 0.57f
        val p = Path()
        p.moveTo(ax + s, ay - s * 0.4f)
        p.lineTo(ax - s * 0.5f, ay - s * 0.9f)
        p.lineTo(ax + s * 0.1f, ay + s * 0.8f)
        p.close()
        canvas.drawPath(p, btnGlyph)
    }

    private fun drawStar(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Path()
        p.moveTo(cx, cy - r)
        p.lineTo(cx + r * 0.28f, cy - r * 0.28f)
        p.lineTo(cx + r, cy)
        p.lineTo(cx + r * 0.28f, cy + r * 0.28f)
        p.lineTo(cx, cy + r)
        p.lineTo(cx - r * 0.28f, cy + r * 0.28f)
        p.lineTo(cx - r, cy)
        p.lineTo(cx - r * 0.28f, cy - r * 0.28f)
        p.close()
        canvas.drawPath(p, btnGlyph)
    }
}
