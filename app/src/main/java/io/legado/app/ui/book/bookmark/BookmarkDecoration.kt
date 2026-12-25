package io.legado.app.ui.book.bookmark

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.text.TextPaint
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.lib.theme.accentColor
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.utils.dpToPx
import io.legado.app.utils.spToPx
import splitties.init.appCtx
import android.text.TextUtils

class BookmarkDecoration(val adapter: BookmarkAdapter) : RecyclerView.ItemDecoration() {

    private val headerLeft = 16f.dpToPx()
    private val headerHeight = 32f.dpToPx()

    private val headerPaint = Paint().apply {
        color = appCtx.backgroundColor
    }
    private val textPaint = TextPaint().apply {
        textSize = 16f.spToPx()
        color = appCtx.accentColor
        isAntiAlias = true
    }
    private val textRect = Rect()

    override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val first = (parent.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        if (first !in 0 until adapter.itemCount) return
        var stickyTop = parent.paddingTop.toFloat()
        for (i in 0 until parent.childCount) {
            val view = parent.getChildAt(i)
            val position = parent.getChildAdapterPosition(view)
            if (position !in first until adapter.itemCount || !adapter.isItemHeader(position)) continue
            val top = view.top - headerHeight
            if (position == first) {
                stickyTop = maxOf(stickyTop, top)
            } else {
                stickyTop = minOf(stickyTop, top - headerHeight)
                drawHeader(c, parent, position, top)
            }
        }
        drawHeader(c, parent, first, stickyTop)
    }

    private fun drawHeader(c: Canvas, parent: RecyclerView, position: Int, top: Float) {
        val title = TextUtils.ellipsize(
            adapter.getHeaderText(position), textPaint,
            (parent.width - 2 * headerLeft).coerceAtLeast(1f), TextUtils.TruncateAt.END
        ).toString()
        c.drawRect(0f, top, parent.width.toFloat(), top + headerHeight, headerPaint)
        textPaint.getTextBounds(title, 0, title.length, textRect)
        c.drawText(title, headerLeft, top + (headerHeight + textRect.height()) / 2, textPaint)
    }

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        val position = parent.getChildLayoutPosition(view)
        val isHeader = position in 0 until adapter.itemCount && adapter.isItemHeader(position)
        if (isHeader) {
            outRect.top = headerHeight.toInt()
        }
    }

}
