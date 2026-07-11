package com.brickgame.retro.engine

/**
 * Base class for every game on the cartridge. Games run on the shared
 * 10x20 grid in [ctx]; the console shell drives update/render each frame
 * and forwards button events.
 */
abstract class BrickGame(protected val ctx: GameContext) {

    /** Stable id used for hi-score persistence. */
    abstract val id: String

    /** Game letter shown on the select screen (A, B, C...). */
    abstract val letter: Char

    /** Short name shown under the console title, purely decorative. */
    abstract val title: String

    /** 4x4 icon ('#' = on) shown in the preview box on the select screen. */
    abstract val icon: Array<String>

    /** Start a fresh run at the chosen speed level (1..10). */
    abstract fun reset(startLevel: Int)

    /**
     * Advance game logic. Called every frame while playing.
     * @param dt   frame delta in ms (clamped by the shell)
     * @param held direction/action buttons currently held
     */
    abstract fun update(dt: Float, held: Set<Btn>)

    /** Write the current state into ctx.grid / ctx.preview. */
    abstract fun render()

    /** Immediate button press (taps). Movement repeats go through update(). */
    open fun onDown(b: Btn) {}

    open fun onUp(b: Btn) {}
}
