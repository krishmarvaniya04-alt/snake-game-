package com.kk.snakeverse

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

private enum class Screen { MENU, PLAYING, PAUSED, GAME_OVER, SETTINGS, STATS, ACHIEVEMENTS }
private enum class GameMode(val title: String, val subtitle: String) {
    CLASSIC("CLASSIC", "Walls are dangerous"),
    ZEN("ZEN", "Wrap around the edges"),
    MAZE("MAZE", "Avoid the obstacles"),
    RUSH("RUSH", "Score before time runs out")
}
private enum class Direction { UP, DOWN, LEFT, RIGHT }
private enum class PowerType(val title: String, val symbol: String) {
    SHIELD("SHIELD", "S"), SLOW("SLOW TIME", "T"), DOUBLE("2X SCORE", "2X")
}
private data class Cell(val x: Int, val y: Int)
private data class Target(val id: String, val rect: RectF)

class SnakeGameView(context: Context) : View(context) {
    companion object {
        private const val DESIGN_W = 420f
        private const val DESIGN_H = 840f
        private const val COLS = 21
        private const val ROWS = 24
        private const val CELL = 16f
        private const val BOARD_X = 42f
        private const val BOARD_Y = 184f
        private const val BOARD_W = COLS * CELL
        private const val BOARD_H = ROWS * CELL
    }

    private val prefs = context.getSharedPreferences("snakeverse_save", Context.MODE_PRIVATE)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private val random = Random(System.currentTimeMillis())
    private val targets = mutableListOf<Target>()
    private val snake = mutableListOf<Cell>()
    private val obstacles = mutableSetOf<Cell>()

    private var screen = Screen.MENU
    private var selectedMode = GameMode.CLASSIC
    private var direction = Direction.RIGHT
    private var queuedDirection = Direction.RIGHT
    private var food = Cell(COLS / 2 + 3, ROWS / 2)
    private var powerCell: Cell? = null
    private var powerType: PowerType? = null
    private var powerExpiry = 0L
    private var nextPowerAt = 5
    private var score = 0
    private var apples = 0
    private var gamesPlayed = prefs.getInt("games", 0)
    private var totalApples = prefs.getInt("apples", 0)
    private var totalScore = prefs.getInt("total_score", 0)
    private var bestOverall = prefs.getInt("best_overall", 0)
    private var remainingTime = 60_000L
    private var lastClock = 0L
    private var shieldReady = false
    private var slowUntil = 0L
    private var doubleUntil = 0L
    private var soundEnabled = prefs.getBoolean("sound", true)
    private var vibrationEnabled = prefs.getBoolean("vibration", true)
    private var gridEnabled = prefs.getBoolean("grid", true)
    private var difficulty = prefs.getInt("difficulty", 2).coerceIn(1, 3)
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var frame = 0L
    private var toneGenerator: ToneGenerator? = null

    private val gameLoop = object : Runnable {
        override fun run() {
            if (screen != Screen.PLAYING) return
            tick()
            invalidate()
            if (screen == Screen.PLAYING) handler.postDelayed(this, stepDuration())
        }
    }

    init {
        isFocusable = true
        contentDescription = "SnakeVerse game"
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = min(width / DESIGN_W, height / DESIGN_H)
        val offsetX = (width - DESIGN_W * scale) / 2f
        val offsetY = (height - DESIGN_H * scale) / 2f
        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)
        targets.clear()
        drawBackground(canvas)
        when (screen) {
            Screen.MENU -> drawMenu(canvas)
            Screen.PLAYING -> drawGame(canvas)
            Screen.PAUSED -> {
                drawGame(canvas)
                drawPauseOverlay(canvas)
            }
            Screen.GAME_OVER -> drawGameOver(canvas)
            Screen.SETTINGS -> drawSettings(canvas)
            Screen.STATS -> drawStats(canvas)
            Screen.ACHIEVEMENTS -> drawAchievements(canvas)
        }
        canvas.restore()
    }

    private fun drawBackground(canvas: Canvas) {
        paint.shader = LinearGradient(0f, 0f, DESIGN_W, DESIGN_H, Color.rgb(8, 15, 29), Color.rgb(11, 28, 38), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, DESIGN_W, DESIGN_H, paint)
        paint.shader = null
        paint.color = Color.argb(20, 63, 222, 165)
        canvas.drawCircle(390f, 90f, 125f, paint)
        paint.color = Color.argb(16, 59, 153, 225)
        canvas.drawCircle(10f, 690f, 150f, paint)
        paint.color = Color.argb(18, 255, 255, 255)
        for (i in 0..34) {
            val x = ((i * 67) % 420).toFloat()
            val y = ((i * 113) % 840).toFloat()
            canvas.drawCircle(x, y, if (i % 4 == 0) 1.6f else 0.8f, paint)
        }
    }

    private fun drawMenu(canvas: Canvas) {
        drawText(canvas, "SNAKE", 210f, 100f, 42f, C_TEXT, true, Paint.Align.CENTER)
        drawText(canvas, "V E R S E", 210f, 132f, 16f, C_GREEN, true, Paint.Align.CENTER)
        drawText(canvas, "THE CLASSIC GAME. REIMAGINED.", 210f, 158f, 10f, C_MUTED, false, Paint.Align.CENTER)
        drawSnakeLogo(canvas)

        rounded(canvas, 28f, 260f, 392f, 337f, 20f, C_PANEL, C_BORDER)
        drawText(canvas, "YOUR BEST RUN", 48f, 290f, 11f, C_MUTED, true)
        drawText(canvas, bestOverall.toString(), 48f, 338f, 38f, C_TEXT, true)
        drawText(canvas, "POINTS", 50f, 357f, 9f, C_GREEN, true)
        drawDivider(canvas, 210f, 280f, 210f, 317f)
        drawText(canvas, gamesPlayed.toString(), 246f, 326f, 25f, C_TEXT, true)
        drawText(canvas, "GAMES PLAYED", 246f, 347f, 9f, C_MUTED, true)
        drawText(canvas, totalApples.toString(), 246f, 376f, 20f, C_GREEN, true)
        drawText(canvas, "APPLES COLLECTED", 246f, 393f, 9f, C_MUTED, true)

        drawText(canvas, "CHOOSE YOUR MODE", 32f, 435f, 11f, C_MUTED, true)
        val modes = GameMode.values()
        val modeW = 86f
        modes.forEachIndexed { index, mode ->
            val x = 28f + index * 91f
            val selected = selectedMode == mode
            rounded(canvas, x, 451f, x + modeW, 506f, 12f, if (selected) C_GREEN_DARK else C_PANEL, if (selected) C_GREEN else C_BORDER)
            drawText(canvas, mode.title, x + modeW / 2f, 474f, 10f, if (selected) C_GREEN else C_TEXT, true, Paint.Align.CENTER)
            drawText(canvas, when (mode) { GameMode.CLASSIC -> "WALLS"; GameMode.ZEN -> "RELAX"; GameMode.MAZE -> "TRAPS"; GameMode.RUSH -> "60 SEC" }, x + modeW / 2f, 491f, 8f, C_MUTED, false, Paint.Align.CENTER)
            addTarget("mode_${mode.name}", x, 451f, x + modeW, 506f)
        }

        drawButton(canvas, "START GAME", 28f, 531f, 392f, 596f, C_GREEN, C_DARK_TEXT, 15f)
        addTarget("start", 28f, 531f, 392f, 596f)

        drawNavItem(canvas, "SETTINGS", 78f, 684f, "settings")
        drawNavItem(canvas, "STATISTICS", 210f, 684f, "stats")
        drawNavItem(canvas, "AWARDS", 342f, 684f, "achievements")
        drawText(canvas, "Swipe or use the direction pad to move", 210f, 790f, 10f, C_MUTED, false, Paint.Align.CENTER)
    }

    private fun drawSnakeLogo(canvas: Canvas) {
        val baseX = 144f
        val baseY = 184f
        val points = listOf(
            RectF(baseX, baseY, baseX + 34f, baseY + 24f),
            RectF(baseX + 26f, baseY, baseX + 60f, baseY + 24f),
            RectF(baseX + 52f, baseY + 18f, baseX + 86f, baseY + 42f),
            RectF(baseX + 78f, baseY + 18f, baseX + 112f, baseY + 42f),
            RectF(baseX + 104f, baseY + 18f, baseX + 138f, baseY + 42f)
        )
        points.forEachIndexed { index, rect ->
            paint.color = if (index == 0) C_GREEN_BRIGHT else C_GREEN
            canvas.drawRoundRect(rect, 8f, 8f, paint)
        }
        paint.color = C_DARK_TEXT
        canvas.drawCircle(baseX + 10f, baseY + 8f, 2.5f, paint)
        canvas.drawCircle(baseX + 10f, baseY + 16f, 2.5f, paint)
        paint.color = C_RED
        canvas.drawCircle(baseX + 139f, baseY + 30f, 8f, paint)
    }

    private fun drawGame(canvas: Canvas) {
        drawText(canvas, "SNAKEVERSE", 28f, 45f, 18f, C_TEXT, true)
        drawText(canvas, selectedMode.title, 28f, 65f, 9f, C_GREEN, true)
        drawText(canvas, "SCORE", 30f, 105f, 9f, C_MUTED, true)
        drawText(canvas, score.toString(), 30f, 139f, 29f, C_TEXT, true)
        drawText(canvas, "BEST  ${bestForMode(selectedMode)}", 174f, 119f, 10f, C_MUTED, true, Paint.Align.CENTER)
        if (selectedMode == GameMode.RUSH) {
            val secs = (remainingTime / 1000L).coerceAtLeast(0L)
            drawText(canvas, "TIME  ${secs}s", 385f, 119f, 11f, if (secs <= 10) C_RED else C_GREEN, true, Paint.Align.RIGHT)
        } else {
            drawText(canvas, "${snake.size} SEGMENTS", 385f, 119f, 10f, C_MUTED, true, Paint.Align.RIGHT)
        }
        drawIconButton(canvas, "Ⅱ", 358f, 31f, "pause")

        rounded(canvas, BOARD_X - 6f, BOARD_Y - 6f, BOARD_X + BOARD_W + 6f, BOARD_Y + BOARD_H + 6f, 16f, C_BOARD, C_BORDER)
        paint.color = Color.argb(18, 120, 230, 190)
        canvas.drawRoundRect(BOARD_X, BOARD_Y, BOARD_X + BOARD_W, BOARD_Y + BOARD_H, 9f, 9f, paint)
        if (gridEnabled) {
            paint.color = Color.argb(24, 173, 235, 220)
            paint.strokeWidth = 0.7f
            for (x in 0..COLS) canvas.drawLine(BOARD_X + x * CELL, BOARD_Y, BOARD_X + x * CELL, BOARD_Y + BOARD_H, paint)
            for (y in 0..ROWS) canvas.drawLine(BOARD_X, BOARD_Y + y * CELL, BOARD_X + BOARD_W, BOARD_Y + y * CELL, paint)
        }
        obstacles.forEach { cell ->
            val r = cellRect(cell, 1.5f)
            rounded(canvas, r.left, r.top, r.right, r.bottom, 4f, C_OBSTACLE, Color.argb(120, 255, 255, 255))
        }
        drawFood(canvas)
        powerCell?.let { drawPowerUp(canvas, it) }
        snake.forEachIndexed { index, cell ->
            val r = cellRect(cell, 1.3f)
            val color = when {
                index == 0 -> C_GREEN_BRIGHT
                index < 4 -> C_GREEN
                else -> C_GREEN_TAIL
            }
            paint.color = color
            canvas.drawRoundRect(r, if (index == 0) 5f else 4f, if (index == 0) 5f else 4f, paint)
            if (index == 0) drawSnakeEyes(canvas, cell)
        }
        drawPowerStatus(canvas)
        drawControls(canvas)
    }

    private fun drawFood(canvas: Canvas) {
        val centerX = BOARD_X + food.x * CELL + CELL / 2f
        val centerY = BOARD_Y + food.y * CELL + CELL / 2f
        val pulse = 1f + 0.09f * kotlin.math.sin(frame / 3.0).toFloat()
        paint.color = Color.argb(48, 255, 94, 111)
        canvas.drawCircle(centerX, centerY, 10f * pulse, paint)
        paint.color = C_RED
        canvas.drawCircle(centerX, centerY, 6.4f * pulse, paint)
        paint.color = Color.rgb(255, 194, 146)
        canvas.drawCircle(centerX - 1.8f, centerY - 2f, 1.8f, paint)
        paint.color = C_GREEN
        canvas.drawLine(centerX + 1f, centerY - 5f, centerX + 3f, centerY - 8f, paint)
        paint.strokeWidth = 2f
    }

    private fun drawPowerUp(canvas: Canvas, cell: Cell) {
        val x = BOARD_X + cell.x * CELL + CELL / 2f
        val y = BOARD_Y + cell.y * CELL + CELL / 2f
        val type = powerType ?: return
        paint.color = Color.argb(45, 94, 169, 255)
        canvas.drawCircle(x, y, 12f, paint)
        paint.color = C_BLUE
        canvas.drawCircle(x, y, 7.5f, paint)
        drawText(canvas, type.symbol, x, y + 3f, 7f, Color.WHITE, true, Paint.Align.CENTER)
    }

    private fun drawSnakeEyes(canvas: Canvas, cell: Cell) {
        val cx = BOARD_X + cell.x * CELL + CELL / 2f
        val cy = BOARD_Y + cell.y * CELL + CELL / 2f
        paint.color = C_DARK_TEXT
        when (direction) {
            Direction.RIGHT -> { canvas.drawCircle(cx + 3f, cy - 3f, 1.5f, paint); canvas.drawCircle(cx + 3f, cy + 3f, 1.5f, paint) }
            Direction.LEFT -> { canvas.drawCircle(cx - 3f, cy - 3f, 1.5f, paint); canvas.drawCircle(cx - 3f, cy + 3f, 1.5f, paint) }
            Direction.UP -> { canvas.drawCircle(cx - 3f, cy - 3f, 1.5f, paint); canvas.drawCircle(cx + 3f, cy - 3f, 1.5f, paint) }
            Direction.DOWN -> { canvas.drawCircle(cx - 3f, cy + 3f, 1.5f, paint); canvas.drawCircle(cx + 3f, cy + 3f, 1.5f, paint) }
        }
    }

    private fun drawPowerStatus(canvas: Canvas) {
        var label = ""
        val now = System.currentTimeMillis()
        if (shieldReady) label = "SHIELD READY"
        else if (doubleUntil > now) label = "2X SCORE  ${((doubleUntil - now) / 1000L)}s"
        else if (slowUntil > now) label = "SLOW TIME  ${((slowUntil - now) / 1000L)}s"
        if (label.isNotEmpty()) {
            rounded(canvas, 135f, 590f, 285f, 615f, 10f, C_GREEN_DARK, C_GREEN)
            drawText(canvas, label, 210f, 607f, 9f, C_GREEN_BRIGHT, true, Paint.Align.CENTER)
        }
    }

    private fun drawControls(canvas: Canvas) {
        drawText(canvas, "SWIPE TO MOVE", 210f, 649f, 9f, C_MUTED, true, Paint.Align.CENTER)
        val cx = 210f
        val cy = 725f
        drawDirectionButton(canvas, cx, cy - 49f, "up", "↑")
        drawDirectionButton(canvas, cx - 49f, cy, "left", "←")
        drawDirectionButton(canvas, cx + 49f, cy, "right", "→")
        drawDirectionButton(canvas, cx, cy + 49f, "down", "↓")
        rounded(canvas, 34f, 798f, 386f, 824f, 10f, Color.argb(40, 255, 255, 255), Color.argb(24, 255, 255, 255))
        drawText(canvas, when (selectedMode) {
            GameMode.CLASSIC -> "CLASSIC  •  COLLECT APPLES  •  AVOID WALLS"
            GameMode.ZEN -> "ZEN  •  NO WALL COLLISIONS"
            GameMode.MAZE -> "MAZE  •  DODGE THE BLOCKS"
            GameMode.RUSH -> "RUSH  •  60 SECONDS  •  MAX YOUR SCORE"
        }, 210f, 813f, 8f, C_MUTED, true, Paint.Align.CENTER)
    }

    private fun drawDirectionButton(canvas: Canvas, cx: Float, cy: Float, id: String, symbol: String) {
        rounded(canvas, cx - 21f, cy - 21f, cx + 21f, cy + 21f, 11f, C_PANEL_ALT, C_BORDER)
        drawText(canvas, symbol, cx, cy + 8f, 25f, C_TEXT, true, Paint.Align.CENTER)
        addTarget(id, cx - 23f, cy - 23f, cx + 23f, cy + 23f)
    }

    private fun drawPauseOverlay(canvas: Canvas) {
        paint.color = Color.argb(190, 3, 8, 16)
        canvas.drawRect(0f, 0f, DESIGN_W, DESIGN_H, paint)
        rounded(canvas, 34f, 286f, 386f, 552f, 24f, C_PANEL, C_BORDER)
        drawText(canvas, "PAUSED", 210f, 349f, 28f, C_TEXT, true, Paint.Align.CENTER)
        drawText(canvas, "Take a breath. Your run is safe.", 210f, 377f, 11f, C_MUTED, false, Paint.Align.CENTER)
        drawButton(canvas, "RESUME", 60f, 410f, 360f, 464f, C_GREEN, C_DARK_TEXT, 13f)
        addTarget("resume", 60f, 410f, 360f, 464f)
        drawButton(canvas, "RESTART", 60f, 478f, 200f, 522f, C_PANEL_ALT, C_TEXT, 10f)
        addTarget("restart", 60f, 478f, 200f, 522f)
        drawButton(canvas, "HOME", 214f, 478f, 360f, 522f, C_PANEL_ALT, C_TEXT, 10f)
        addTarget("home", 214f, 478f, 360f, 522f)
    }

    private fun drawGameOver(canvas: Canvas) {
        // Retain the board behind a darkened result panel.
        drawGame(canvas)
        paint.color = Color.argb(205, 3, 8, 16)
        canvas.drawRect(0f, 0f, DESIGN_W, DESIGN_H, paint)
        rounded(canvas, 28f, 240f, 392f, 615f, 24f, C_PANEL, C_BORDER)
        drawText(canvas, if (selectedMode == GameMode.RUSH && remainingTime <= 0L) "TIME'S UP" else "GAME OVER", 210f, 304f, 26f, C_TEXT, true, Paint.Align.CENTER)
        drawText(canvas, "NICE RUN — KEEP GOING", 210f, 332f, 10f, C_MUTED, true, Paint.Align.CENTER)
        drawText(canvas, score.toString(), 210f, 414f, 58f, C_GREEN_BRIGHT, true, Paint.Align.CENTER)
        drawText(canvas, "FINAL SCORE", 210f, 440f, 10f, C_MUTED, true, Paint.Align.CENTER)
        drawDivider(canvas, 210f, 462f, 210f, 498f)
        drawText(canvas, "BEST  ${bestForMode(selectedMode)}", 115f, 482f, 11f, C_TEXT, true, Paint.Align.CENTER)
        drawText(canvas, "APPLES  $apples", 304f, 482f, 11f, C_TEXT, true, Paint.Align.CENTER)
        drawButton(canvas, "PLAY AGAIN", 54f, 520f, 366f, 574f, C_GREEN, C_DARK_TEXT, 13f)
        addTarget("again", 54f, 520f, 366f, 574f)
        drawText(canvas, "HOME", 210f, 604f, 10f, C_MUTED, true, Paint.Align.CENTER)
        addTarget("home", 150f, 582f, 270f, 627f)
    }

    private fun drawSettings(canvas: Canvas) {
        drawHeader(canvas, "SETTINGS", "MAKE THE GAME YOURS")
        drawSettingRow(canvas, "Sound effects", "Food, power-ups and game events", soundEnabled, 220f, "sound")
        drawSettingRow(canvas, "Vibration", "Light feedback while playing", vibrationEnabled, 310f, "vibration")
        drawSettingRow(canvas, "Grid lines", "Show the board grid", gridEnabled, 400f, "grid")

        rounded(canvas, 28f, 492f, 392f, 622f, 18f, C_PANEL, C_BORDER)
        drawText(canvas, "DIFFICULTY", 50f, 526f, 12f, C_TEXT, true)
        drawText(canvas, "Controls how quickly the snake moves", 50f, 546f, 9f, C_MUTED)
        drawText(canvas, when (difficulty) { 1 -> "EASY"; 2 -> "NORMAL"; else -> "FAST" }, 210f, 589f, 15f, C_GREEN, true, Paint.Align.CENTER)
        drawButton(canvas, "−", 54f, 563f, 112f, 610f, C_PANEL_ALT, C_TEXT, 19f)
        drawButton(canvas, "+", 308f, 563f, 366f, 610f, C_PANEL_ALT, C_TEXT, 19f)
        addTarget("difficulty_down", 54f, 563f, 112f, 610f)
        addTarget("difficulty_up", 308f, 563f, 366f, 610f)
        drawButton(canvas, "BACK TO HOME", 28f, 682f, 392f, 742f, C_GREEN, C_DARK_TEXT, 12f)
        addTarget("home", 28f, 682f, 392f, 742f)
    }

    private fun drawSettingRow(canvas: Canvas, title: String, description: String, enabled: Boolean, top: Float, id: String) {
        rounded(canvas, 28f, top, 392f, top + 72f, 15f, C_PANEL, C_BORDER)
        drawText(canvas, title, 48f, top + 29f, 13f, C_TEXT, true)
        drawText(canvas, description, 48f, top + 48f, 9f, C_MUTED)
        rounded(canvas, 333f, top + 23f, 370f, top + 49f, 13f, if (enabled) C_GREEN_DARK else C_PANEL_ALT, if (enabled) C_GREEN else C_BORDER)
        paint.color = if (enabled) C_GREEN_BRIGHT else C_MUTED
        canvas.drawCircle(if (enabled) 356f else 346f, top + 36f, 8f, paint)
        addTarget(id, 28f, top, 392f, top + 72f)
    }

    private fun drawStats(canvas: Canvas) {
        drawHeader(canvas, "STATISTICS", "YOUR SNAKEVERSE RECORD")
        val cards = listOf(
            Triple("BEST SCORE", bestOverall.toString(), "ALL MODES"),
            Triple("GAMES PLAYED", gamesPlayed.toString(), "TOTAL RUNS"),
            Triple("APPLES", totalApples.toString(), "COLLECTED"),
            Triple("TOTAL POINTS", totalScore.toString(), "LIFETIME SCORE")
        )
        cards.forEachIndexed { i, item ->
            val col = i % 2
            val row = i / 2
            val x = if (col == 0) 28f else 216f
            val y = 225f + row * 130f
            rounded(canvas, x, y, x + 176f, y + 108f, 17f, C_PANEL, C_BORDER)
            drawText(canvas, item.first, x + 16f, y + 27f, 9f, C_MUTED, true)
            drawText(canvas, item.second, x + 16f, y + 68f, 27f, C_GREEN_BRIGHT, true)
            drawText(canvas, item.third, x + 16f, y + 88f, 8f, C_MUTED)
        }
        drawText(canvas, "MODE RECORDS", 32f, 510f, 11f, C_MUTED, true)
        GameMode.values().forEachIndexed { i, mode ->
            val y = 544f + i * 39f
            drawText(canvas, mode.title, 42f, y, 10f, C_TEXT, true)
            drawText(canvas, bestForMode(mode).toString(), 378f, y, 11f, C_GREEN, true, Paint.Align.RIGHT)
            if (i < 3) drawDivider(canvas, 40f, y + 13f, 380f, y + 13f)
        }
        drawButton(canvas, "BACK TO HOME", 28f, 738f, 392f, 794f, C_GREEN, C_DARK_TEXT, 12f)
        addTarget("home", 28f, 738f, 392f, 794f)
    }

    private fun drawAchievements(canvas: Canvas) {
        drawHeader(canvas, "ACHIEVEMENTS", "SMALL MILESTONES. BIG RUNS.")
        val achievements = listOf(
            Triple("FIRST BITE", "Collect your first apple", totalApples >= 1),
            Triple("GETTING LONGER", "Reach a 10-segment snake", bestOverall >= 70),
            Triple("CENTURY CLUB", "Score 100 points in one run", bestOverall >= 100),
            Triple("SCORE HUNTER", "Reach 250 points in one run", bestOverall >= 250),
            Triple("REGULAR PLAYER", "Play 10 complete runs", gamesPlayed >= 10),
            Triple("APPLE FAN", "Collect 100 apples overall", totalApples >= 100)
        )
        achievements.forEachIndexed { i, item ->
            val y = 208f + i * 82f
            rounded(canvas, 28f, y, 392f, y + 66f, 14f, C_PANEL, if (item.third) C_GREEN else C_BORDER)
            paint.color = if (item.third) C_GREEN_DARK else C_PANEL_ALT
            canvas.drawCircle(62f, y + 33f, 17f, paint)
            drawText(canvas, if (item.third) "✓" else "★", 62f, y + 39f, 17f, if (item.third) C_GREEN_BRIGHT else C_MUTED, true, Paint.Align.CENTER)
            drawText(canvas, item.first, 91f, y + 27f, 11f, C_TEXT, true)
            drawText(canvas, item.second, 91f, y + 45f, 9f, C_MUTED)
            drawText(canvas, if (item.third) "UNLOCKED" else "LOCKED", 371f, y + 37f, 7f, if (item.third) C_GREEN else C_MUTED, true, Paint.Align.RIGHT)
        }
        drawButton(canvas, "BACK TO HOME", 28f, 728f, 392f, 786f, C_GREEN, C_DARK_TEXT, 12f)
        addTarget("home", 28f, 728f, 392f, 786f)
    }

    private fun drawHeader(canvas: Canvas, title: String, subtitle: String) {
        drawText(canvas, title, 28f, 92f, 24f, C_TEXT, true)
        drawText(canvas, subtitle, 30f, 117f, 9f, C_GREEN, true)
        drawDivider(canvas, 28f, 145f, 392f, 145f)
    }

    private fun drawNavItem(canvas: Canvas, label: String, cx: Float, y: Float, id: String) {
        paint.color = C_PANEL_ALT
        canvas.drawCircle(cx, y, 25f, paint)
        drawText(canvas, when (id) { "settings" -> "⚙"; "stats" -> "▥"; else -> "★" }, cx, y + 7f, 21f, C_GREEN, true, Paint.Align.CENTER)
        drawText(canvas, label, cx, y + 42f, 8f, C_MUTED, true, Paint.Align.CENTER)
        addTarget(id, cx - 48f, y - 28f, cx + 48f, y + 52f)
    }

    private fun drawIconButton(canvas: Canvas, symbol: String, cx: Float, cy: Float, id: String) {
        rounded(canvas, cx - 23f, cy - 21f, cx + 23f, cy + 21f, 11f, C_PANEL_ALT, C_BORDER)
        drawText(canvas, symbol, cx, cy + 7f, 20f, C_GREEN_BRIGHT, true, Paint.Align.CENTER)
        addTarget(id, cx - 28f, cy - 26f, cx + 28f, cy + 26f)
    }

    private fun drawButton(canvas: Canvas, label: String, left: Float, top: Float, right: Float, bottom: Float, fill: Int, textColor: Int, size: Float) {
        rounded(canvas, left, top, right, bottom, 14f, fill, if (fill == C_GREEN) C_GREEN_BRIGHT else C_BORDER)
        drawText(canvas, label, (left + right) / 2f, (top + bottom) / 2f + size * 0.34f, size, textColor, true, Paint.Align.CENTER)
    }

    private fun rounded(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, fill: Int, stroke: Int? = null) {
        paint.color = fill
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
        if (stroke != null) {
            paint.color = stroke
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun drawText(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        paint.shader = null
        paint.color = color
        paint.textSize = size
        paint.textAlign = align
        paint.typeface = if (bold) android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD) else android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        paint.style = Paint.Style.FILL
        canvas.drawText(text, x, y, paint)
    }

    private fun drawDivider(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        paint.color = C_BORDER
        paint.strokeWidth = 1f
        canvas.drawLine(x1, y1, x2, y2, paint)
    }

    private fun cellRect(cell: Cell, inset: Float): RectF {
        val left = BOARD_X + cell.x * CELL + inset
        val top = BOARD_Y + cell.y * CELL + inset
        return RectF(left, top, left + CELL - inset * 2f, top + CELL - inset * 2f)
    }

    private fun addTarget(id: String, left: Float, top: Float, right: Float, bottom: Float) {
        targets.add(Target(id, RectF(left, top, right, bottom)))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val scale = min(width / DESIGN_W, height / DESIGN_H)
        val offsetX = (width - DESIGN_W * scale) / 2f
        val offsetY = (height - DESIGN_H * scale) / 2f
        val x = (event.x - offsetX) / scale
        val y = (event.y - offsetY) / scale
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = x
                touchDownY = y
                return true
            }
            MotionEvent.ACTION_UP -> {
                val target = targets.asReversed().firstOrNull { it.rect.contains(x, y) }
                if (target != null) {
                    performTarget(target.id)
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    return true
                }
                if (screen == Screen.PLAYING) {
                    val dx = x - touchDownX
                    val dy = y - touchDownY
                    if (abs(dx) > 22f || abs(dy) > 22f) {
                        if (abs(dx) > abs(dy)) setDirection(if (dx > 0) Direction.RIGHT else Direction.LEFT)
                        else setDirection(if (dy > 0) Direction.DOWN else Direction.UP)
                    }
                    return true
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }

    private fun performTarget(id: String) {
        when {
            id.startsWith("mode_") -> {
                selectedMode = GameMode.valueOf(id.removePrefix("mode_"))
                playSound(ToneGenerator.TONE_PROP_ACK)
            }
            id == "start" || id == "again" -> startGame()
            id == "pause" -> pauseGame()
            id == "resume" -> resumeGame()
            id == "restart" -> startGame()
            id == "home" -> goHome()
            id == "settings" -> screen = Screen.SETTINGS
            id == "stats" -> screen = Screen.STATS
            id == "achievements" -> screen = Screen.ACHIEVEMENTS
            id == "sound" -> { soundEnabled = !soundEnabled; prefs.edit().putBoolean("sound", soundEnabled).apply(); playSound(ToneGenerator.TONE_PROP_ACK) }
            id == "vibration" -> { vibrationEnabled = !vibrationEnabled; prefs.edit().putBoolean("vibration", vibrationEnabled).apply() }
            id == "grid" -> { gridEnabled = !gridEnabled; prefs.edit().putBoolean("grid", gridEnabled).apply() }
            id == "difficulty_down" -> { difficulty = (difficulty - 1).coerceAtLeast(1); prefs.edit().putInt("difficulty", difficulty).apply() }
            id == "difficulty_up" -> { difficulty = (difficulty + 1).coerceAtMost(3); prefs.edit().putInt("difficulty", difficulty).apply() }
            id == "up" -> setDirection(Direction.UP)
            id == "down" -> setDirection(Direction.DOWN)
            id == "left" -> setDirection(Direction.LEFT)
            id == "right" -> setDirection(Direction.RIGHT)
        }
        invalidate()
    }

    private fun startGame() {
        handler.removeCallbacks(gameLoop)
        score = 0
        apples = 0
        remainingTime = 60_000L
        shieldReady = false
        slowUntil = 0L
        doubleUntil = 0L
        powerCell = null
        powerType = null
        nextPowerAt = 5
        snake.clear()
        obstacles.clear()
        val startX = COLS / 2
        val startY = ROWS / 2
        snake.add(Cell(startX, startY))
        snake.add(Cell(startX - 1, startY))
        snake.add(Cell(startX - 2, startY))
        direction = Direction.RIGHT
        queuedDirection = Direction.RIGHT
        if (selectedMode == GameMode.MAZE) createMaze()
        spawnFood()
        lastClock = System.currentTimeMillis()
        screen = Screen.PLAYING
        playSound(ToneGenerator.TONE_PROP_ACK)
        invalidate()
        handler.postDelayed(gameLoop, stepDuration())
    }

    private fun createMaze() {
        // Two offset obstacle clusters keep clear corridors around the board.
        for (x in 5..8) for (y in 5..7) obstacles.add(Cell(x, y))
        for (x in 12..15) for (y in 16..18) obstacles.add(Cell(x, y))
        for (x in 3..5) obstacles.add(Cell(x, 14))
        for (x in 15..17) obstacles.add(Cell(x, 9))
    }

    private fun spawnFood() {
        var candidate: Cell
        var attempts = 0
        do {
            candidate = Cell(random.nextInt(COLS), random.nextInt(ROWS))
            attempts++
        } while ((snake.contains(candidate) || obstacles.contains(candidate) || candidate == powerCell) && attempts < 1500)
        food = candidate
    }

    private fun spawnPowerUp() {
        var candidate: Cell
        var attempts = 0
        do {
            candidate = Cell(random.nextInt(COLS), random.nextInt(ROWS))
            attempts++
        } while ((snake.contains(candidate) || obstacles.contains(candidate) || candidate == food) && attempts < 1500)
        powerCell = candidate
        powerType = PowerType.values()[random.nextInt(PowerType.values().size)]
        powerExpiry = System.currentTimeMillis() + 9000L
    }

    private fun setDirection(newDirection: Direction) {
        val opposite = when (queuedDirection) {
            Direction.UP -> Direction.DOWN
            Direction.DOWN -> Direction.UP
            Direction.LEFT -> Direction.RIGHT
            Direction.RIGHT -> Direction.LEFT
        }
        if (newDirection != opposite) queuedDirection = newDirection
    }

    private fun tick() {
        frame++
        val now = System.currentTimeMillis()
        if (selectedMode == GameMode.RUSH) {
            remainingTime -= (now - lastClock).coerceAtLeast(0L)
            if (remainingTime <= 0L) {
                remainingTime = 0L
                finishGame()
                return
            }
        }
        lastClock = now
        if (powerCell != null && now > powerExpiry) {
            powerCell = null
            powerType = null
        }
        direction = queuedDirection
        val head = snake.first()
        var nx = head.x
        var ny = head.y
        when (direction) {
            Direction.UP -> ny--
            Direction.DOWN -> ny++
            Direction.LEFT -> nx--
            Direction.RIGHT -> nx++
        }
        if (selectedMode == GameMode.ZEN) {
            nx = (nx + COLS) % COLS
            ny = (ny + ROWS) % ROWS
        } else if (nx !in 0 until COLS || ny !in 0 until ROWS) {
            if (useShield()) return
            finishGame()
            return
        }
        val next = Cell(nx, ny)
        val ateFood = next == food
        val bodyToCheck = if (ateFood) snake else snake.dropLast(1)
        if (bodyToCheck.contains(next) || obstacles.contains(next)) {
            if (useShield()) return
            finishGame()
            return
        }
        snake.add(0, next)
        if (ateFood) {
            apples++
            val multiplier = if (doubleUntil > now) 2 else 1
            score += 10 * multiplier
            totalApples++
            totalScore += 10 * multiplier
            playSound(ToneGenerator.TONE_PROP_BEEP)
            if (selectedMode == GameMode.RUSH) remainingTime = (remainingTime + 1500L).coerceAtMost(75_000L)
            spawnFood()
            if (apples >= nextPowerAt && powerCell == null) {
                spawnPowerUp()
                nextPowerAt = apples + random.nextInt(4) + 4
            }
            updateBestDuringRun()
        } else {
            snake.removeAt(snake.lastIndex)
        }
        if (next == powerCell) collectPowerUp()
    }

    private fun collectPowerUp() {
        when (powerType) {
            PowerType.SHIELD -> shieldReady = true
            PowerType.SLOW -> slowUntil = System.currentTimeMillis() + 8000L
            PowerType.DOUBLE -> doubleUntil = System.currentTimeMillis() + 8000L
            null -> Unit
        }
        powerCell = null
        powerType = null
        playSound(ToneGenerator.TONE_PROP_ACK)
        vibrate(45L)
    }

    private fun useShield(): Boolean {
        if (!shieldReady) return false
        shieldReady = false
        val sx = COLS / 2
        val sy = ROWS / 2
        snake.clear()
        snake.add(Cell(sx, sy))
        snake.add(Cell(sx - 1, sy))
        snake.add(Cell(sx - 2, sy))
        direction = Direction.RIGHT
        queuedDirection = Direction.RIGHT
        playSound(ToneGenerator.TONE_PROP_ACK)
        vibrate(90L)
        return true
    }

    private fun updateBestDuringRun() {
        val modeBest = bestForMode(selectedMode)
        if (score > modeBest) {
            prefs.edit().putInt(bestKey(selectedMode), score).apply()
        }
        if (score > bestOverall) {
            bestOverall = score
            prefs.edit().putInt("best_overall", bestOverall).apply()
        }
    }

    private fun finishGame() {
        handler.removeCallbacks(gameLoop)
        updateBestDuringRun()
        gamesPlayed++
        prefs.edit()
            .putInt("games", gamesPlayed)
            .putInt("apples", totalApples)
            .putInt("total_score", totalScore)
            .apply()
        screen = Screen.GAME_OVER
        playSound(ToneGenerator.TONE_PROP_NACK)
        vibrate(120L)
        invalidate()
    }

    private fun pauseGame() {
        if (screen != Screen.PLAYING) return
        handler.removeCallbacks(gameLoop)
        screen = Screen.PAUSED
        invalidate()
    }

    private fun resumeGame() {
        if (screen != Screen.PAUSED) return
        screen = Screen.PLAYING
        lastClock = System.currentTimeMillis()
        handler.postDelayed(gameLoop, stepDuration())
        invalidate()
    }

    private fun goHome() {
        handler.removeCallbacks(gameLoop)
        screen = Screen.MENU
        invalidate()
    }

    fun pauseForLifecycle() {
        if (screen == Screen.PLAYING) pauseGame()
    }

    fun handleBack(): Boolean {
        when (screen) {
            Screen.PLAYING -> pauseGame()
            Screen.PAUSED, Screen.SETTINGS, Screen.STATS, Screen.ACHIEVEMENTS, Screen.GAME_OVER -> goHome()
            Screen.MENU -> return false
        }
        return true
    }

    private fun stepDuration(): Long {
        val base = when (difficulty) { 1 -> 165L; 2 -> 125L; else -> 92L }
        val modeAdjusted = if (selectedMode == GameMode.RUSH) (base - 10L) else base
        return if (slowUntil > System.currentTimeMillis()) modeAdjusted + 75L else modeAdjusted
    }

    private fun bestKey(mode: GameMode) = "best_${mode.name.lowercase()}"
    private fun bestForMode(mode: GameMode) = prefs.getInt(bestKey(mode), 0)

    private fun playSound(tone: Int) {
        if (!soundEnabled) return
        try {
            if (toneGenerator == null) toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 45)
            toneGenerator?.startTone(tone, 65)
        } catch (_: Exception) {
            // Audio is optional; gameplay continues without it.
        }
    }

    private fun vibrate(duration: Long) {
        if (!vibrationEnabled) return
        try {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(duration)
            }
        } catch (_: Exception) {
            // Haptics are optional.
        }
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(gameLoop)
        try { toneGenerator?.release() } catch (_: Exception) { }
        toneGenerator = null
        super.onDetachedFromWindow()
    }


    private fun intColor(hex: String): Int = Color.parseColor(hex)

    private val C_TEXT = intColor("#F3F8FA")
    private val C_MUTED = intColor("#8CA2B0")
    private val C_GREEN = intColor("#44D9A0")
    private val C_GREEN_BRIGHT = intColor("#70F0B7")
    private val C_GREEN_DARK = intColor("#123F3A")
    private val C_DARK_TEXT = intColor("#07221D")
    private val C_RED = intColor("#FF6B78")
    private val C_BLUE = intColor("#5FA8FF")
    private val C_PANEL = intColor("#132337")
    private val C_PANEL_ALT = intColor("#1A3045")
    private val C_BORDER = intColor("#2A4354")
    private val C_BOARD = intColor("#0B1925")
    private val C_OBSTACLE = intColor("#45586B")
    private val C_GREEN_TAIL = intColor("#27AE84")
}
