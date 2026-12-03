package com.lightnotes.app.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.lightnotes.app.R
import kotlin.math.roundToInt

/**
 * Lightweight, non-blocking overlay fast-scroll thumb for [RecyclerView].
 *
 * - Captures ACTION_DOWN only within a 24dp right-edge strip AND inside the visible
 *   thumb's vertical bounds; passes all other touches through to cards and normal scroll.
 * - Observes adapter data, layout, and scroll changes so it recalculates reliably across
 *   folder switches and filters.
 */
class RecyclerFastScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val idleWidthPx = 8f * density
    private val dragWidthPx = 10f * density
    private val thumbHeightPx = 68f * density
    private val rightMarginPx = 4f * density
    private val touchStripWidthPx = 24f * density
    private val verticalEdgeMarginPx = 8f * density
    private val cornerRadiusPx = 6f * density

    private val idleColor = 0xB38E8E93.toInt()
    private val dragColor = ContextCompat.getColor(context, R.color.brand_amber)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val thumbRect = RectF()

    private var attachedRecyclerView: RecyclerView? = null
    private var attachedAdapter: RecyclerView.Adapter<*>? = null

    private var thumbTopPx = 0f
    private var hasOverflow = false
    private var hasShownOnLaunch = false
    private var isDragging = false
    private var dragStartTouchY = 0f
    private var dragStartThumbTop = 0f

    private val fadeOutRunnable = Runnable {
        if (!isDragging) {
            animate().alpha(0f).setDuration(FADE_OUT_MS).start()
        }
    }

    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            if (!isDragging) {
                updateOverflowAndThumb(showThumb = dy != 0)
            }
        }
    }

    private val layoutChangeListener = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        if (!isDragging) {
            updateOverflowAndThumb(showThumb = false)
        }
    }

    private val dataObserver = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = scheduleRecalc()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = scheduleRecalc()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = scheduleRecalc()
        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = scheduleRecalc()
    }

    init {
        alpha = 0f
    }

    fun attachTo(recyclerView: RecyclerView) {
        detach()
        attachedRecyclerView = recyclerView
        recyclerView.addOnScrollListener(scrollListener)
        recyclerView.addOnLayoutChangeListener(layoutChangeListener)
        attachedAdapter = recyclerView.adapter?.also {
            it.registerAdapterDataObserver(dataObserver)
        }
        recyclerView.post { updateOverflowAndThumb(showThumb = false) }
    }

    fun detach() {
        removeCallbacks(fadeOutRunnable)
        animate().cancel()
        attachedRecyclerView?.removeOnScrollListener(scrollListener)
        attachedRecyclerView?.removeOnLayoutChangeListener(layoutChangeListener)
        attachedAdapter?.unregisterAdapterDataObserver(dataObserver)
        attachedRecyclerView = null
        attachedAdapter = null
        hasOverflow = false
        isDragging = false
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        detach()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!isDragging) {
            updateOverflowAndThumb(showThumb = false)
        }
    }

    private fun scheduleRecalc() {
        val rv = attachedRecyclerView ?: return
        rv.post {
            if (!isDragging) {
                updateOverflowAndThumb(showThumb = false)
            }
        }
    }

    private fun trackTopPx(): Float = paddingTop.toFloat()

    private fun trackBottomPx(): Float = (height - paddingBottom - verticalEdgeMarginPx - 10f).coerceAtLeast(trackTopPx() + thumbHeightPx)

    private fun updateOverflowAndThumb(showThumb: Boolean) {
        val rv = attachedRecyclerView ?: return
        if (height <= 0) return

        val range = rv.computeVerticalScrollRange()
        val extent = rv.computeVerticalScrollExtent()
        val maxScroll = (range - extent).coerceAtLeast(0)

        if (maxScroll <= 0 || extent <= 0) {
            hasOverflow = false
            isDragging = false
            removeCallbacks(fadeOutRunnable)
            animate().cancel()
            alpha = 0f
            invalidate()
            return
        }

        hasOverflow = true
        val offset = rv.computeVerticalScrollOffset().coerceIn(0, maxScroll)
        val fraction = offset.toFloat() / maxScroll.toFloat()

        val trackTop = trackTopPx()
        val scrollableTrack = (trackBottomPx() - trackTop - thumbHeightPx).coerceAtLeast(0f)
        thumbTopPx = trackTop + scrollableTrack * fraction

        if (showThumb || !hasShownOnLaunch) {
            hasShownOnLaunch = true
            showThumbAndScheduleFade()
        }
        invalidate()
    }

    private fun showThumbAndScheduleFade() {
        if (!hasOverflow) return
        removeCallbacks(fadeOutRunnable)
        animate().cancel()
        alpha = 1f
        if (!isDragging) {
            postDelayed(fadeOutRunnable, AUTO_HIDE_DELAY_MS)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!hasOverflow || width <= 0 || height <= 0) return

        val thumbW = if (isDragging) dragWidthPx else idleWidthPx
        val right = width - rightMarginPx
        val left = right - thumbW
        thumbRect.set(left, thumbTopPx, right, thumbTopPx + thumbHeightPx)
        paint.color = if (isDragging) dragColor else idleColor
        canvas.drawRoundRect(thumbRect, cornerRadiusPx, cornerRadiusPx, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val rv = attachedRecyclerView ?: return false
        if (!hasOverflow) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hitLeft = width - touchStripWidthPx
                if (event.x < hitLeft || event.y < thumbTopPx || event.y > thumbTopPx + thumbHeightPx) {
                    return false
                }
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                showThumbAndScheduleFade()
                dragStartTouchY = event.y
                dragStartThumbTop = thumbTopPx
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) return false
                val trackTop = trackTopPx()
                val scrollableTrack = (trackBottomPx() - trackTop - thumbHeightPx).coerceAtLeast(1f)
                val newThumbTop = (dragStartThumbTop + (event.y - dragStartTouchY))
                    .coerceIn(trackTop, trackTop + scrollableTrack)
                thumbTopPx = newThumbTop

                val fraction = ((newThumbTop - trackTop) / scrollableTrack).coerceIn(0f, 1f)
                val itemCount = rv.adapter?.itemCount ?: 0
                if (itemCount > 0) {
                    val targetPos = (fraction * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                    when (val lm = rv.layoutManager) {
                        is LinearLayoutManager -> lm.scrollToPositionWithOffset(targetPos, 0)
                        is StaggeredGridLayoutManager -> lm.scrollToPositionWithOffset(targetPos, 0)
                        else -> rv.scrollToPosition(targetPos)
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isDragging) return false
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                showThumbAndScheduleFade()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    companion object {
        private const val AUTO_HIDE_DELAY_MS = 2500L
        private const val FADE_OUT_MS = 250L
    }
}
