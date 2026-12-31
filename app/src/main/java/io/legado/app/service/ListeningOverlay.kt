package io.legado.app.service

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import io.legado.app.constant.PreferKey
import io.legado.app.help.LifecycleHelp
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.read.page.provider.ChapterProvider
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefBoolean
import kotlin.math.abs

/** A service-owned, optional small non-focusable overlay. No input monitoring,
 * accessibility service, or screen access. All touches are confined to its view.
 * It is removed on app foreground, lockscreen, permission revocation or stop.
 */
internal class ListeningOverlay(
    private val context: Context,
    private val previous: () -> Unit,
    private val next: () -> Unit,
    private val toggle: () -> Unit,
    private val stop: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private var root: LinearLayout? = null
    private var handle: TextView? = null
    private var original: TextView? = null
    private var play: TextView? = null
    private var prev: TextView? = null
    private var nextButton: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var expanded = false
    private var closed = false
    private var right = true
    private var y = dp(160)
    private var dark = AppConfig.isNightTheme
    private val jade: Int get() = Color.parseColor(if (dark) "#9AD7C7" else "#286C67")
    private val ink: Int get() = Color.parseColor(if (dark) "#DDEBE6" else "#183A36")
    private val paper: Int get() = Color.parseColor(if (dark) "#F02B3936" else "#FAF1F8F5")

    private val tick = object : Runnable {
        override fun run() {
            if (closed || !context.getPrefBoolean(PreferKey.listeningOverlay, false)) {
                hide()
                return
            }
            val permitted = Build.VERSION.SDK_INT >= 23 && Settings.canDrawOverlays(context)
            val hasPlayer = BaseReadAloudService.nowPlaying.value != null
            if (!permitted || !hasPlayer || LifecycleHelp.inForeground || keyguard.isKeyguardLocked) {
                hide()
            } else {
                if (root == null) show()
                if (dark != AppConfig.isNightTheme) {
                    dark = AppConfig.isNightTheme
                    rebuild()
                }
                update()
            }
            handler.postDelayed(this, 500)
        }
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density + .5f).toInt()
    private fun background(color: Int, corner: Int, border: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(corner).toFloat()
            setStroke(dp(1), border)
        }

    fun refresh() {
        handler.removeCallbacks(tick)
        if (!closed && context.getPrefBoolean(PreferKey.listeningOverlay, false)) {
            handler.post(tick)
        } else hide()
    }

    fun update() {
        // Notification updates may arrive off main; avoid touching a removed view.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { if (!closed) update() }
            return
        }
        val cue = BaseReadAloudService.currentCue.value
        val player = BaseReadAloudService.nowPlaying.value
        if (root == null || player == null) return
        handle?.text = if (expanded) player.title + "  ‹" else if (player.playing) "♪" else "Ⅱ"
        handle?.contentDescription = if (expanded) "收起听书胶囊" else "展开听书胶囊"
        val sentence = cue?.takeIf { it.bookUrl == player.bookUrl }?.text
            ?.replace(ChapterProvider.reviewChar, "")
            ?.replace(ChapterProvider.srcReplaceChar, "")?.trim()
        original?.text = sentence?.takeIf { it.isNotBlank() } ?: player.chapter
        play?.text = if (player.playing) "暂停" else "播放"
        prev?.isEnabled = cue?.previous == true
        prev?.alpha = if (cue?.previous == true) 1f else .45f
        nextButton?.isEnabled = cue?.next == true
        nextButton?.alpha = if (cue?.next == true) 1f else .45f
    }

    @Suppress("DEPRECATION")
    private fun show() {
        if (closed || Build.VERSION.SDK_INT < 23 || !Settings.canDrawOverlays(context)) return
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = this@ListeningOverlay.background(paper, if (expanded) 20 else 26, jade)
            elevation = dp(6).toFloat()
        }
        val display = context.resources.displayMetrics
        val w = if (expanded) minOf(dp(300), display.widthPixels - dp(24)).coerceAtLeast(dp(120)) else dp(48)
        val lp = WindowManager.LayoutParams(
            w, WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or (if (right) Gravity.RIGHT else Gravity.LEFT)
            x = dp(4)
            y = this@ListeningOverlay.y.coerceIn(dp(24), (display.heightPixels - dp(210)).coerceAtLeast(dp(24)))
        }
        root = layout
        params = lp
        handle = label("♪", if (expanded) 14f else 20f, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            minHeight = dp(38)
            setOnClickListener {
                expanded = !expanded
                rebuild()
            }
            installDrag(this)
        }
        layout.addView(handle, LinearLayout.LayoutParams(-1, -2))
        if (expanded) {
            original = label("", 15f).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                maxLines = 5
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(9), dp(6), dp(9), dp(6))
            }
            layout.addView(original, LinearLayout.LayoutParams(-1, -2))
            val controls = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            prev = action("上一句", previous)
            play = action("播放", toggle)
            nextButton = action("下一句", next)
            listOfNotNull(prev, play, nextButton).forEach {
                controls.addView(it, LinearLayout.LayoutParams(0, dp(44), 1f))
            }
            layout.addView(controls, LinearLayout.LayoutParams(-1, -2))
            val extra = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            listOf(
                action("打开阅读") { openReader() },
                action("收起") { expanded = false; rebuild() },
                action("关闭悬浮") {
                    context.putPrefBoolean(PreferKey.listeningOverlay, false)
                    hide()
                }
            ).forEach { extra.addView(it, LinearLayout.LayoutParams(0, dp(40), 1f)) }
            layout.addView(extra, LinearLayout.LayoutParams(-1, -2))
            layout.addView(action("停止朗读", stop), LinearLayout.LayoutParams(-1, dp(37)))
        }
        try {
            wm.addView(layout, lp)
            update()
        } catch (_: Exception) {
            hide()
        }
    }

    private fun label(value: String, size: Float, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(ink)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun action(value: String, block: () -> Unit) = label(value, 12f, true).apply {
        setTextColor(jade)
        setOnClickListener { block() }
    }

    @Suppress("ClickableViewAccessibility")
    private fun installDrag(view: View) {
        var downX = 0f
        var downY = 0f
        var initialY = 0
        var dragging = false
        view.setOnTouchListener { v, event ->
            val lp = params ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    initialY = lp.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downX) > dp(8) || abs(event.rawY - downY) > dp(8)) dragging = true
                    if (dragging) {
                        val display = context.resources.displayMetrics
                        lp.y = (initialY + event.rawY - downY).toInt()
                            .coerceIn(dp(24), (display.heightPixels - (root?.height ?: dp(48)) - dp(24)).coerceAtLeast(dp(24)))
                        y = lp.y
                        right = event.rawX > display.widthPixels / 2
                        lp.gravity = Gravity.TOP or (if (right) Gravity.RIGHT else Gravity.LEFT)
                        root?.let { runCatching { wm.updateViewLayout(it, lp) } }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    private fun openReader() {
        val url = BaseReadAloudService.nowPlaying.value?.bookUrl ?: return
        val intent = Intent(context, ReadBookActivity::class.java)
            .putExtra("bookUrl", url)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching {
            PendingIntent.getActivity(context, 842, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE).send()
        }
    }

    private fun rebuild() {
        hide(reset = false)
        show()
    }

    private fun hide(reset: Boolean = true) {
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        handle = null
        original = null
        prev = null
        play = null
        nextButton = null
        params = null
        if (reset) expanded = false
    }

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        hide()
    }
}
