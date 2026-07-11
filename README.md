# Brick Game 9999 in 1

A faithful Android recreation of the classic 90s "Brick Game" handheld console —
the yellow one with the green LCD. Pure Kotlin + Canvas, no game engine.

![genre](https://img.shields.io/badge/genre-retro%20handheld-yellow)

## The console

The whole screen is the handheld: yellow shell, dark screen bezel, green LCD with
a 10x20 brick matrix, 7-segment SCORE / HI-SCORE / LEVEL displays, a NEXT preview
box, speaker + pause indicators, D-pad, big ROTATE button, and the four little
function buttons (ON/OFF, SOUND, START, RESET). Unlit LCD cells render as faint
ghost segments, like the real thing.

## Games on the cartridge

| # | Game | Description |
|---|--------|-------------|
| A | BRICKS | Tetris. 7 pieces, wall kicks, soft/hard drop, line-clear blink, next preview |
| B | SNAKE  | Blinking food, walls kill, hold ROTATE to dash |
| C | RACE   | Dodge oncoming cars between scrolling dashed borders, hold ROTATE/UP for turbo |
| D | SHOOT  | Blast the descending wall before it crushes your gun |
| E | WALL   | Breakout — 3-wide paddle, 4 lives (shown in preview box), stages get denser |

## Controls

- **Menu**: LEFT/RIGHT pick game, UP/DOWN set starting speed level (1-10),
  START or ROTATE to play
- **In game**: D-pad moves, ROTATE is the action button (rotate / dash / turbo /
  fire / launch), START pauses
- **ON/OFF** powers the LCD down (yes, really), **SOUND** toggles the beeper,
  **RESET** returns to the menu
- Game over plays the classic bottom-up curtain fill animation

Hi-scores persist per game. Sounds are square-wave chirps synthesized at first
launch — no bundled audio assets.

## Build & run

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requires Android SDK 35, min SDK 24 (Android 7.0+).

## Architecture

```
com.brickgame.retro
├── MainActivity.kt        fullscreen shell
├── ConsoleView.kt         console rendering, game loop (Choreographer), input
├── Beeper.kt              square-wave WAV synthesis + SoundPool
├── Prefs.kt               hi-scores / settings persistence
├── engine/
│   ├── Types.kt           grid constants, buttons, HoldRepeat / StepTimer helpers
│   ├── GameContext.kt     shared 10x20 grid + preview + score/level
│   └── BrickGame.kt       base class every game implements
└── games/
    ├── TetrisGame.kt      A — BRICKS
    ├── SnakeGame.kt       B — SNAKE
    ├── RacingGame.kt      C — RACE
    ├── ShooterGame.kt     D — SHOOT
    └── BreakoutGame.kt    E — WALL
```

Every game runs on the same 10x20 cell grid (`CELL_OFF` / `CELL_ON` /
`CELL_BLINK`); the console shell owns rendering, timing, sound, pause,
the select screen, and the game-over curtain. Adding game F is one file:
extend `BrickGame`, implement `reset` / `update` / `render`, add it to the
list in `ConsoleView`.
