package io.legado.app.ui.main

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button as AndroidButton
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import io.legado.app.R
import io.legado.app.help.config.AppConfig

private const val DoneMinWidth = 56
private const val DonePadding = 14
private const val DoneFill = .12f
private const val DoneDisabledFill = .05f
private const val DoneDisabledInk = .42f

/** One completion action for headers and inline management, with a scalable label and hit target. */
@Composable
internal fun InkDoneButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    saving: Boolean = false,
    accent: Color = Jade,
    lightweight: Boolean = false
) {
    val eink = AppConfig.isEInkMode
    val active = enabled && !saving
    val tone = if (eink) Color.Black else accent
    val foreground = tone.copy(alpha = if (active) 1f else DoneDisabledInk)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = if (lightweight) {
        if (active && pressed) {
            if (eink) Color(0xffeeeeee) else tone.copy(alpha = DoneFill)
        } else Color.Transparent
    } else if (eink) Color.White else tone.copy(alpha = if (active) DoneFill else DoneDisabledFill)
    val view = LocalView.current
    Box(
        modifier.widthIn(min = DoneMinWidth.dp).heightIn(min = InkGlass.actionHeight.dp)
            .clip(CircleShape).background(fill)
            .then(if (eink && !lightweight) Modifier.border(1.dp, foreground, CircleShape) else Modifier)
            .inkPress(interaction)
            .clickable(enabled = active, role = Role.Button, interactionSource = interaction, indication = null) {
                view.inkTick()
                onClick()
            }
            .padding(horizontal = if (lightweight) 8.dp else DonePadding.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (lightweight && !saving) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null,
                    modifier = Modifier.size(16.dp), tint = foreground)
            }
            Text(if (saving) "保存中" else "完成", color = foreground, fontSize = 15.sp,
                fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Fixed action area. Keep it outside the scrollable, weighted body of an InkSheet. */
@Composable
internal fun InkSheetFooter(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(color = Ink.copy(if (AppConfig.isEInkMode) 1f else .10f))
        content()
    }
}

/** Primary sheet action, separate from lightweight header completion. */
@Composable
internal fun InkSheetPrimaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(onClick, modifier.heightIn(min = InkGlass.actionHeight.dp), enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Jade, contentColor = Paper)) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
internal fun InkSheetSecondaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    TextButton(onClick, modifier.heightIn(min = InkGlass.actionHeight.dp), enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (AppConfig.isEInkMode) Color.Transparent else Jade.copy(DoneFill),
            contentColor = Jade)) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Android View equivalent for dialogs that do not use Compose. Layout stays WRAP_CONTENT. */
internal fun TextView.inkDoneAction() {
    val eink = AppConfig.isEInkMode
    val accent = if (eink) android.graphics.Color.BLACK else InkPalette.accent
    fun tint(alpha: Float) = ColorUtils.setAlphaComponent(accent, (alpha * 255).toInt())
    val disabled = intArrayOf(-android.R.attr.state_enabled)
    val pressed = intArrayOf(android.R.attr.state_pressed)
    fun surface(enabled: Boolean, down: Boolean = false) = GradientDrawable().apply {
        cornerRadius = context.dp(100).toFloat()
        setColor(if (eink) {
            if (down) 0xffeeeeee.toInt() else android.graphics.Color.WHITE
        } else tint(if (!enabled) DoneDisabledFill else if (down) .2f else DoneFill))
        if (eink) setStroke(context.dp(1), if (enabled) accent else tint(DoneDisabledInk))
    }
    background = StateListDrawable().apply {
        addState(disabled, surface(false))
        addState(pressed, surface(true, true))
        addState(intArrayOf(), surface(true))
    }
    setTextColor(ColorStateList(arrayOf(disabled, intArrayOf()), intArrayOf(tint(DoneDisabledInk), accent)))
    gravity = Gravity.CENTER
    textSize = 15f
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setSingleLine(true)
    ellipsize = TextUtils.TruncateAt.END
    minimumWidth = context.dp(DoneMinWidth)
    minimumHeight = context.dp(InkGlass.actionHeight)
    setPadding(context.dp(DonePadding), context.dp(8), context.dp(DonePadding), context.dp(8))
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = AndroidButton::class.java.name
        }
    }
}
