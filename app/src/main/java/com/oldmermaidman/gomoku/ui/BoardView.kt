package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Bundle
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.model.Coordinates
import com.oldmermaidman.gomoku.model.GomokuGame
import com.oldmermaidman.gomoku.model.Move
import com.oldmermaidman.gomoku.model.Stone
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the board, stones, move numbers and the last-move highlight, and reports
 * taps as zero-based (x, y) grid coordinates.
 *
 * The board is one view, which is exactly why TalkBack loses the game on it: the
 * 15×15 grid is exposed as virtual nodes (one per cell, named «H8, black stone»)
 * through [BoardAccessibility], so a screen-reader user can walk the position and
 * activate a cell (UI_REVIEW §7.2). The root view's own contentDescription carries
 * the state line, set by the screen.
 */
class BoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    companion object {
        /** The only supported board size: Rapfi plays 15×15. */
        private const val MAX_BOARD = GomokuGame.BOARD_SIZE

        /** Star points of the 15×15 board, stored flat as x,y pairs. */
        private val HOSHI = intArrayOf(3, 3, 3, 11, 11, 3, 11, 11, 7, 7)

        /**
         * Every ghost is the same light blue and semi-transparent. It is deliberately not
         * the colour of the stone that was taken back: on a light theme a white ghost and
         * on a dark one a black ghost would be lost against the board.
         */
        private val GHOST_COLOR = 0xFF4FC3F7.toInt()

        /** Opacity of the ghost; clearly fainter than a real stone, still easy to see. */
        private const val GHOST_ALPHA = 150

        /** Opacity of the cell preview under the finger; lighter than the ghost. */
        private const val TOUCH_ALPHA = 90
    }

    var game: GomokuGame? = null
    var theme: GomokuTheme = Themes.LIGHT
    var showMoveNumbers: Boolean = true
    var onCellTapped: ((Int, Int) -> Unit)? = null

    /** Cells of the winning line; empty unless the game was won. */
    var winningLine: List<Move> = emptyList()

    /**
     * A stone an accepted online undo took back, drawn semi-transparent so its owner
     * can see which move was canceled (FEATURES.md, "the ghost of the undone stone").
     * Null for the opponent — the server does not even send it to them.
     */
    var ghost: Move? = null

    private val stonePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val winPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    /**
     * Reused move-number buffer. Allocating this inside [onDraw] would create a
     * garbage object on every frame (lint: DrawAllocation).
     */
    private val numbers = Array(MAX_BOARD) { IntArray(MAX_BOARD) }

    /** Grid cell of the most recent tap; consumed by [performClick]. */
    private var pendingX = -1
    private var pendingY = -1

    /** The cell under the finger while it is still down, or -1 (UI_REVIEW §8.1). */
    private var touchX = -1
    private var touchY = -1

    private val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private var cellSize = 0f
    private var originX = 0f
    private var originY = 0f
    private var stoneRadius = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val side = min(w, h)
        setMeasuredDimension(side, side)
    }

    override fun onDraw(canvas: Canvas) {
        val g = game ?: return
        computeGeometry()
        canvas.drawColor(theme.background)

        val size = g.size

        // Grid.
        linePaint.color = theme.boardLine
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = 1.5f
        val extent = cellSize * (size - 1)
        for (i in 0 until size) {
            val p = originX + i * cellSize
            val q = originY + i * cellSize
            canvas.drawLine(originX, q, originX + extent, q, linePaint)
            canvas.drawLine(p, originY, p, originY + extent, linePaint)
        }

        drawHoshi(canvas, size)
        drawCoordinates(canvas, size)

        // Move numbers map (1-based order), filled into the reused buffer.
        for (i in 0 until size) numbers[i].fill(0, 0, size)
        g.history.forEachIndexed { index, m -> numbers[m.y][m.x] = index + 1 }

        for (y in 0 until size) {
            for (x in 0 until size) {
                val s = g.board[y][x]
                if (s == Stone.EMPTY) continue
                drawStone(canvas, x, y, s, numbers[y][x])
            }
        }

        // The cell under the finger, before the stone is actually placed: at 26 dp
        // a mis-tap is normal, and seeing the target while sliding is what lets the
        // player correct it before lifting (UI_REVIEW §8.1). Stones draw over it,
        // so a corner cell never shows a ghost on top of a real stone.
        if (touchX in 0 until size && touchY in 0 until size &&
            g.board[touchY][touchX] == Stone.EMPTY && !g.gameOver
        ) {
            val hx = originX + touchX * cellSize
            val hy = originY + touchY * cellSize
            stonePaint.style = Paint.Style.FILL
            stonePaint.alpha = TOUCH_ALPHA
            stonePaint.color = if (g.currentTurn == Stone.BLACK) theme.blackStone else theme.whiteStone
            canvas.drawCircle(hx, hy, stoneRadius, stonePaint)
            stonePaint.alpha = 255
        }

        // Last move highlight.
        g.lastMove?.let { m ->
            val cx = originX + m.x * cellSize
            val cy = originY + m.y * cellSize
            ringPaint.color = theme.lastMoveRing
            ringPaint.strokeWidth = cellSize * 0.08f
            canvas.drawCircle(cx, cy, stoneRadius * 0.68f, ringPaint)
        }

        // Ghost of a move an accepted online undo took back. It is drawn only on an
        // empty cell: once the player places a new stone, the server clears the ghost.
        ghost?.let { m ->
            if (m.x in 0 until size && m.y in 0 until size && g.board[m.y][m.x] == Stone.EMPTY) {
                drawGhost(canvas, m)
            }
        }

        // Winning line, drawn over the stones so it reads on every theme.
        if (winningLine.size >= 2) {
            val first = winningLine.first()
            val last = winningLine.last()
            winPaint.color = theme.lastMoveRing
            winPaint.alpha = 150
            winPaint.strokeWidth = cellSize * 0.16f
            canvas.drawLine(
                originX + first.x * cellSize, originY + first.y * cellSize,
                originX + last.x * cellSize, originY + last.y * cellSize,
                winPaint
            )
        }
    }

    private fun drawStone(canvas: Canvas, x: Int, y: Int, stone: Stone, number: Int) {
        val cx = originX + x * cellSize
        val cy = originY + y * cellSize

        stonePaint.style = Paint.Style.FILL
        stonePaint.color = if (stone == Stone.BLACK) theme.blackStone else theme.whiteStone
        canvas.drawCircle(cx, cy, stoneRadius, stonePaint)

        if (stone == Stone.WHITE) {
            stonePaint.style = Paint.Style.STROKE
            stonePaint.strokeWidth = cellSize * 0.06f
            stonePaint.color = theme.whiteStoneBorder
            canvas.drawCircle(cx, cy, stoneRadius - stonePaint.strokeWidth / 2f, stonePaint)
        }

        if (showMoveNumbers && number > 0) {
            textPaint.color = if (stone == Stone.BLACK) theme.numberOnBlackStone else theme.numberOnWhiteStone
            textPaint.textSize = stoneRadius * 0.92f
            val baseline = cy - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(number.toString(), cx, baseline, textPaint)
        }
    }

    /**
     * The stone an undone move left behind: the same shape as a real one, but always the
     * same light blue and semi-transparent, so it reads as "not a stone" on every theme.
     */
    private fun drawGhost(canvas: Canvas, move: Move) {
        val cx = originX + move.x * cellSize
        val cy = originY + move.y * cellSize
        stonePaint.style = Paint.Style.FILL
        stonePaint.alpha = GHOST_ALPHA
        stonePaint.color = GHOST_COLOR
        canvas.drawCircle(cx, cy, stoneRadius, stonePaint)
        stonePaint.alpha = 255
    }

    private fun drawHoshi(canvas: Canvas, size: Int) {
        if (size != GomokuGame.BOARD_SIZE) return
        linePaint.color = theme.boardLine
        linePaint.style = Paint.Style.FILL
        var i = 0
        while (i < HOSHI.size) {
            val cx = originX + HOSHI[i] * cellSize
            val cy = originY + HOSHI[i + 1] * cellSize
            canvas.drawCircle(cx, cy, cellSize * 0.08f, linePaint)
            i += 2
        }
    }

    /**
     * Column letters A..O above the grid, row numbers 1..15 to its left, in the
     * names [Coordinates] uses for the move list — so a player can match a move
     * in history with a cell on the board (UI_REVIEW §8.1). Drawn before the
     * stones: where a corner stone reaches into the margin, it simply covers
     * the label rather than clashing with it.
     */
    private fun drawCoordinates(canvas: Canvas, size: Int) {
        coordPaint.color = ThemeSupport.dimmed(theme.statusText)
        coordPaint.textSize = cellSize * 0.36f
        val baseline = coordPaint.ascent() + coordPaint.descent()
        for (i in 0 until size) {
            val p = originX + i * cellSize
            canvas.drawText(Coordinates.column(i), p, originY - cellSize * 0.14f, coordPaint)
            canvas.drawText(
                (i + 1).toString(),
                originX - cellSize * 0.30f,
                originY + i * cellSize - baseline / 2f,
                coordPaint,
            )
        }
    }

    private fun computeGeometry() {
        val g = game ?: return
        val size = g.size
        val side = min(width, height).toFloat()
        cellSize = side / size
        originX = (width - cellSize * (size - 1)) / 2f
        originY = (height - cellSize * (size - 1)) / 2f
        stoneRadius = cellSize * 0.42f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                // Track the finger so the cell under it can be previewed (see onDraw).
                val g = game
                if (g != null) {
                    computeGeometry()
                    val x = ((event.x - originX) / cellSize).roundToInt()
                    val y = ((event.y - originY) / cellSize).roundToInt()
                    val nx = if (x in 0 until g.size) x else -1
                    val ny = if (y in 0 until g.size) y else -1
                    if (nx != touchX || ny != touchY) {
                        touchX = nx
                        touchY = ny
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                touchX = -1
                touchY = -1
                val g = game ?: return true
                computeGeometry()
                pendingX = ((event.x - originX) / cellSize).roundToInt()
                pendingY = ((event.y - originY) / cellSize).roundToInt()
                if (pendingX in 0 until g.size && pendingY in 0 until g.size) {
                    // Route the tap through performClick() so assistive services that
                    // invoke the click action reach the same code path
                    // (lint: ClickableViewAccessibility).
                    performClick()
                } else {
                    invalidate()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                touchX = -1
                touchY = -1
                invalidate()
            }
        }
        return true
    }

    /**
     * Performs the tap that [onTouchEvent] registered. Keeping the actual action
     * here — rather than only calling super — is what lets assistive services
     * activate the board, and it satisfies lint's EmptySuperCall check. Before the
     * first touch there is no cell to tap: the virtual nodes of
     * [BoardAccessibility] are what an assistive service uses to choose one.
     */
    override fun performClick(): Boolean {
        super.performClick()
        val g = game
        val tap = onCellTapped
        if (g != null && tap != null && pendingX in 0 until g.size && pendingY in 0 until g.size) {
            tap(pendingX, pendingY)
            // A short confirmation that the stone went down: at 26 dp cells the
            // tap is the feedback the eye cannot always give (UI_REVIEW §8.1).
            // The replay board has no callback, so it also never buzzes.
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        return true
    }

    /** The board as 15×15 virtual cells; id = y * size + x. */
    private val accessibility = BoardAccessibility(this)

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibility)
    }

    private inner class BoardAccessibility(view: View) : ExploreByTouchHelper(view) {

        private val cellRect = Rect()

        private fun cellOf(id: Int): Pair<Int, Int>? {
            val g = game ?: return null
            if (id == INVALID_ID || id < 0 || id >= g.size * g.size) return null
            return (id % g.size) to (id / g.size)
        }

        /** The cell under a point of the view, or [INVALID_ID] outside the grid. */
        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val g = game ?: return INVALID_ID
            computeGeometry()
            val col = ((x - originX) / cellSize).roundToInt()
            val row = ((y - originY) / cellSize).roundToInt()
            if (col !in 0 until g.size || row !in 0 until g.size) return INVALID_ID
            return row * g.size + col
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            val g = game ?: return
            for (id in 0 until g.size * g.size) virtualViewIds.add(id)
        }

        override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
            val g = game ?: return
            val cell = cellOf(virtualViewId) ?: return
            val (cx, cy) = cell
            computeGeometry()
            val px = originX + cx * cellSize
            val py = originY + cy * cellSize
            val half = cellSize / 2f
            cellRect.set(
                (px - half).toInt().coerceAtLeast(0),
                (py - half).toInt().coerceAtLeast(0),
                (px + half).toInt().coerceAtMost(width),
                (py + half).toInt().coerceAtMost(height),
            )
            node.setBoundsInScreen(cellRect)
            node.isClickable = true
            val stoneText = context.getString(
                when (g.board[cy][cx]) {
                    Stone.BLACK -> R.string.board_stone_black
                    Stone.WHITE -> R.string.board_stone_white
                    Stone.EMPTY -> R.string.board_cell_free
                }
            )
            node.contentDescription = "${Coordinates.label(cx, cy)}, $stoneText"
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        }

        override fun onPerformActionForVirtualView(
            virtualViewId: Int,
            action: Int,
            arguments: Bundle?,
        ): Boolean {
            val cell = cellOf(virtualViewId) ?: return false
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            pendingX = cell.first
            pendingY = cell.second
            performClick()
            return true
        }
    }
}
