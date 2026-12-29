package io.legado.app.ui.main

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.*
import androidx.recyclerview.widget.*
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.ui.config.ConfigActivity
import io.legado.app.ui.config.ConfigTag
import io.legado.app.utils.startActivity
import io.legado.app.utils.applyTint

private const val FULL = -1
private const val AUTO = -2

internal fun showGlassSettings(host: Context) {
        AlertDialog.Builder(host).setTitle("设置").setItems(
            arrayOf("书源管理", "备份与恢复", "封面设置")
        ) { _, index ->
            when (index) {
                0 -> if (host is MainActivity) host.sourceManagerVisible = true
                    else host.startActivity<io.legado.app.ui.book.source.manage.BookSourceActivity>()
                else -> host.startActivity<ConfigActivity> {
                    putExtra("configTag", if (index == 1) ConfigTag.BACKUP_CONFIG else ConfigTag.COVER_CONFIG)
                }
            }
        }.show().applyTint()
    }


internal fun glassTabs(host: Context, shelf: () -> Unit): LinearLayout {
    val bar = LinearLayout(host).apply { frost(36) }
    fun tab(title: String, icon: Int, selected: Boolean, action: () -> Unit) {
        val color = if (selected) Color.rgb(0,119,111) else Color.rgb(24,41,43)
        val button = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isSelected = selected
            addView(ImageView(host).apply {
                setImageResource(icon)
                setColorFilter(color)
            }, host.dp(23), host.dp(23))
            addView(TextView(host).apply {
                gravity = Gravity.CENTER
                text = title
                textSize = 13f
                setTextColor(color)
            })
            setOnClickListener { action() }
        }
        bar.addView(button, LinearLayout.LayoutParams(0, FULL, 1f))
    }
    tab("书架", R.drawable.ic_bottom_books, false, shelf)
    tab("设置", R.drawable.ic_settings, false) { showGlassSettings(host) }
    return bar
}
