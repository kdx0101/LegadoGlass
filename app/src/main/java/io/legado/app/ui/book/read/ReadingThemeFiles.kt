package io.legado.app.ui.book.read

import android.graphics.*
import android.util.Base64
import io.legado.app.help.config.ReadBookConfig.Config
import io.legado.app.ui.main.Scene
import io.legado.app.ui.main.image
import io.legado.app.utils.GSON
import io.legado.app.utils.externalFiles
import io.legado.app.utils.fromJsonObject
import org.json.JSONArray
import org.json.JSONObject
import splitties.init.appCtx
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

// Keep the text column quiet. Mountains stay near the top and the paper fades to a solid tint.
internal fun readingPaper(name: String, w: Int, h: Int): Bitmap {
    val scene = Scene.valueOf(name)
    val base = sceneColor(scene).paper
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(base)
    val opts = BitmapFactory.Options().apply { inSampleSize = if (w < 420) 4 else 1 }
    val image = BitmapFactory.decodeResource(appCtx.resources, scene.image, opts) ?: return out
    val height = w.toFloat() * image.height / image.width
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = if (scene == Scene.MOON) 65 else 44 }
    canvas.drawBitmap(image, null, RectF(0f, 0f, w.toFloat(), height), paint)
    paint.alpha = 255
    paint.shader = LinearGradient(0f, 0f, 0f, height, base and 0xffffff, base, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, w.toFloat(), height, paint)
    image.recycle()
    return out
}

private fun photoData(file: File): String {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, opts)
    require(opts.outWidth > 0 && opts.outHeight > 0)
    opts.inSampleSize = 1
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 1920) opts.inSampleSize *= 2
    val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path, opts))
    val bytes = ByteArrayOutputStream()
    try {
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, bytes))
    } finally {
        bitmap.recycle()
    }
    require(bytes.size() <= 2_400_000)
    return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
}

internal fun ReadingPreset.json(portable: Boolean): JSONObject = JSONObject().apply {
    put("format", "mozhou-reading-1")
    put("id", id)
    val copy = config.copy()
    if (portable) {
        // Never export a device path, content URI or font file.
        if (copy.textFont != "serif") copy.textFont = ""
        if (copy.bgType == 2) {
            val file = File(requireNotNull(config.getBgPath(0)))
            if (file.isFile) {
                put("photo", photoData(file))
                copy.bgStr = ""
                copy.bgStrNight = ""
            } else {
                copy.bgType = 0
                copy.bgTypeNight = 0
                copy.bgStr = if (androidx.core.graphics.ColorUtils.calculateLuminance(copy.curTextColor()) > .45)
                    "#13212C" else "#F7F8F4"
                copy.bgStrNight = copy.bgStr
            }
        }
        copy.bgTypeEInk = 0
        copy.bgStrEInk = "#FFFFFF"
    }
    put("layout", JSONObject(GSON.toJson(copy)))
    put("highlight", JSONArray(highlights.map { it.encode() }))
    put("matches", matches)
    put("adaptive", protection.adaptive)
    put("contrast", protection.level)
    put("shadow", protection.shadow)
}

internal fun decodePreset(root: JSONObject, portable: Boolean): ReadingPreset {
    require(root.getString("format") == "mozhou-reading-1")
    val data = root.getJSONObject("layout")
    require(data.toString().length <= 100_000)
    if (portable) {
        val safe = JSONObject(GSON.toJson(Config()))
        data.keys().asSequence().toList().forEach { key ->
            val v = data.get(key)
            when (safe.opt(key)) {
                is Number -> {
                    require(v is Number)
                    if (key !in setOf("commentTint", "tipDividerColor", "tipColor")) {
                        require(v.toDouble() in -100.0..600.0)
                    }
                }
                is Boolean -> require(v is Boolean)
                is String -> require(v is String)
                else -> require(key in setOf("letteringDay", "letteringNight", "letteringEInk", "underlineStyle") && v is String)
            }
        }
        data.put("textFont", if (data.optString("textFont") == "serif") "serif" else "")
        data.put("bgTypeEInk", 0).put("bgStrEInk", "#FFFFFF")
    }
    val c = GSON.fromJsonObject<Config>(data.toString()).getOrThrow()
    val matches = root.getString("matches")
    val stops = root.getJSONArray("highlight")
    val styles = List(3) { HighlightStyle.decode(stops.getString(it), 2, 0..5) }
    if (portable) {
        require(matches.length <= 32_768 && c.name.length <= 128)
        require(c.textSize in 5..60 && c.titleSize in -20..60 && c.textSize + c.titleSize > 0)
        require(c.letterSpacing in -1f..2f && c.lineSpacingExtra in 0..100 && c.paragraphSpacing in 0..100)
        require(c.paragraphIndent.length <= 40 && c.textBold in 0..2 && c.titleMode in 0..2)
        require(c.headerMode in 0..2 && c.footerMode in 0..2)
        require(c.inkBlur in 0..25 && c.inkBrightness in 50..150 && c.inkMask in 0..100)
        require(c.bgType == c.bgTypeNight && c.bgStr == c.bgStrNight)
        c.curTextColor()
        when (c.bgType) {
            0 -> Color.parseColor(c.bgStr)
            1 -> require(c.bgStr in appCtx.assets.list("bg").orEmpty())
            2 -> {
                val bytes = Base64.decode(root.getString("photo"), Base64.DEFAULT)
                require(bytes.size <= 2_400_000)
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                require(opts.outMimeType == "image/jpeg" && opts.outWidth in 1..1920 && opts.outHeight in 1..1920)
                val file = File(File(appCtx.externalFiles, "bg").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
                file.writeBytes(bytes)
                c.bgStr = file.name
                c.bgStrNight = file.name
            }
            3 -> Scene.valueOf(c.bgStr)
            else -> error("未知背景类型")
        }
    }
    return ReadingPreset(root.getString("id"), c, styles, matches,
        ReaderHighlight.Protection(root.optBoolean("adaptive", true),
            root.optInt("contrast", 2).coerceIn(0, 3), root.optBoolean("shadow", true)))
}
