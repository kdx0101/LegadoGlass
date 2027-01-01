package io.legado.app.ui.book.read

import android.graphics.*
import android.util.Base64
import io.legado.app.help.config.ReadBookConfig.Config
import io.legado.app.ui.font.ImportedFontReferences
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

internal fun ReadingPreset.json(portable: Boolean, backedFonts: Set<String>? = null): JSONObject = JSONObject().apply {
    put("format", "mozhou-reading-2")
    put("id", id)
    val copy = if (portable && backedFonts != null)
        ImportedFontReferences.forBackup(appCtx, config, backedFonts, keepExternal = false)
    else config.copy()
    if (portable) {
        // A standalone theme still never exports device paths or font files.
        // Only the full backup may reference names present in its font archive.
        if (backedFonts == null) {
            if (copy.textFont != "serif") copy.textFont = ""
            copy.titleCustomFont = ""
            copy.commonTipAppearance = copy.commonTipAppearance?.copy(customFont = "")
            copy.headerTipAppearance = copy.headerTipAppearance?.copy(customFont = "")
            copy.footerTipAppearance = copy.footerTipAppearance?.copy(customFont = "")
        }
        for (night in listOf(false, true)) {
            val type = if (night) copy.bgTypeNight else copy.bgType
            if (type != 2) continue
            val file = File(requireNotNull(config.getBgPath(if (night) 1 else 0)))
            val key = if (night) "photoNight" else "photoDay"
            val fallback = if (androidx.core.graphics.ColorUtils.calculateLuminance(config.textColorForPeriod(night)) > .45)
                "#13212C" else "#F7F8F4"
            val photo = if (file.isFile) photoData(file) else null
            if (photo != null) put(key, photo)
            if (night) {
                copy.bgTypeNight = if (photo != null) 2 else 0
                copy.bgStrNight = if (photo != null) "" else fallback
            } else {
                copy.bgType = if (photo != null) 2 else 0
                copy.bgStr = if (photo != null) "" else fallback
            }
        }
        copy.bgTypeEInk = 0
        copy.bgStrEInk = "#FFFFFF"
    }
    put("layout", JSONObject(GSON.toJson(copy)))
    put("highlight", JSONArray(highlights.map { it.encodeRule() }))
    nightHighlights?.let { put("highlightNight", JSONArray(it.map { style -> style.encodeRule() })) }
    put("matches", matches)
    put("adaptive", protection.adaptive)
    put("contrast", protection.level)
    put("shadow", protection.shadow)
}

internal fun validPortableTextWeight(value: Number): Boolean =
    value.toDouble() == value.toInt().toDouble() && (value.toInt() == 0 || value.toInt() in 100..900)

internal fun decodePreset(root: JSONObject, portable: Boolean, restoredFonts: Map<String, String>? = null): ReadingPreset {
    val legacy = root.getString("format") == "mozhou-reading-1"
    require(legacy || root.getString("format") == "mozhou-reading-2")
    val data = root.getJSONObject("layout")
    require(data.toString().length <= 100_000)
    if (portable) {
        val safe = JSONObject(GSON.toJson(Config()))
        data.keys().asSequence().toList().forEach { key ->
            val v = data.get(key)
            if (key in setOf("commonTipAppearance", "headerTipAppearance", "footerTipAppearance")) {
                require(v is JSONObject)
                val keys = setOf("size", "opacity", "radius", "face", "weight",
                    "colorDay", "colorNight", "colorEInk", "dividerDay", "dividerNight", "dividerEInk")
                val font = v.optString("customFont")
                v.remove("customFont") // validate the existing numeric style fields first
                v.keys().asSequence().forEach { field ->
                    val number = v.get(field)
                    require(field in keys && number is Number &&
                        number.toDouble() == number.toInt().toDouble())
                }
                if (restoredFonts != null) v.put("customFont",
                    ImportedFontReferences.restoredName(font, restoredFonts, keepLegacy = false))
                return@forEach
            }
            when (safe.opt(key)) {
                is Number -> {
                    require(v is Number)
                    if (key == "textWeight") {
                        require(validPortableTextWeight(v))
                    } else if (key !in setOf("commentTint", "tipDividerColor", "tipColor")) {
                        require(v.toDouble() in -100.0..600.0)
                    }
                }
                is Boolean -> require(v is Boolean)
                is String -> require(v is String)
                else -> require(key in setOf("letteringDay", "letteringNight", "letteringEInk", "underlineStyle") && v is String)
            }
        }
        data.put("textFont", ImportedFontReferences.restoredBody(appCtx, data.optString("textFont"),
            restoredFonts, keepExternal = false))
        data.put("titleCustomFont", ImportedFontReferences.restoredName(data.optString("titleCustomFont"),
            restoredFonts, keepLegacy = false))
        data.put("bgTypeEInk", 0).put("bgStrEInk", "#FFFFFF")
    }
    val c = GSON.fromJsonObject<Config>(data.toString()).getOrThrow()
    val matches = root.getString("matches")
    val stops = root.getJSONArray("highlight")
    val styles = List(3) { decodeRule(stops.getString(it), 2, 0..5) }
    val nightStyles = if (root.has("highlightNight")) {
        val night = root.getJSONArray("highlightNight")
        require(night.length() == 3)
        List(3) { index -> decodeRule(night.getString(index), 2, 0..5) }
    } else null
    if (portable) {
        require(matches.length <= 32_768 && c.name.length <= 128)
        require(c.textSize in 5..60 && c.titleSize in -20..60 && c.textSize + c.titleSize > 0)
        require(c.letterSpacing in -1f..2f && c.lineSpacingExtra in 0..100 && c.paragraphSpacing in 0..100)
        require(c.paragraphIndent.length <= 40 && c.textBold in 0..2 && c.titleMode in 0..2)
        require(c.textWeight == 0 || c.textWeight in 100..900)
        require(TitleDecorationStyle.isValid(c.inkTitleStyle))
        require(c.headerMode in 0..2 && c.footerMode in 0..2)
        require(listOfNotNull(c.commonTipAppearance, c.headerTipAppearance, c.footerTipAppearance).all { it.isValid() })
        require(c.inkBlur in 0..25 && c.inkBrightness in 50..150 && c.inkMask in 0..100 && c.bgAlpha in 0..100)
        require(c.inkBlurNight == -1 || c.inkBlurNight in 0..25)
        require(c.inkBrightnessNight == -1 || c.inkBrightnessNight in 50..150)
        require(c.inkMaskNight == -1 || c.inkMaskNight in 0..100)
        require(c.bgAlphaNight == -1 || c.bgAlphaNight in 0..100)
        if (legacy) require(c.bgType == c.bgTypeNight && c.bgStr == c.bgStrNight)
        c.curTextColor()
        // Validate both periods before writing any imported image to disk. V1 used one shared photo.
        fun validateBackground(night: Boolean): ByteArray? {
            val type = if (night) c.bgTypeNight else c.bgType
            val source = if (night) c.bgStrNight else c.bgStr
            when (type) {
                0 -> Color.parseColor(source)
                1 -> require(source in appCtx.assets.list("bg").orEmpty())
                2 -> {
                    val key = if (legacy) "photo" else if (night) "photoNight" else "photoDay"
                    val encoded = root.getString(key)
                    require(encoded.length <= 3_200_000)
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    require(bytes.size <= 2_400_000)
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    require(opts.outMimeType == "image/jpeg" && opts.outWidth in 1..1920 && opts.outHeight in 1..1920)
                    return bytes
                }
                3 -> Scene.valueOf(source)
                else -> error("未知背景类型")
            }
            return null
        }
        val dayPhoto = validateBackground(false)
        val nightPhoto = if (legacy) dayPhoto else validateBackground(true)
        val created = mutableListOf<File>()
        fun savePhoto(bytes: ByteArray): String {
            val file = File(File(appCtx.externalFiles, "bg").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
            created.add(file)
            file.writeBytes(bytes)
            return file.name
        }
        try {
            if (dayPhoto != null) c.bgStr = savePhoto(dayPhoto)
            if (nightPhoto != null) c.bgStrNight = if (legacy || dayPhoto?.contentEquals(nightPhoto) == true)
                c.bgStr else savePhoto(nightPhoto)
        } catch (e: Exception) {
            created.forEach { it.delete() }
            throw e
        }
    }
    return ReadingPreset(root.getString("id"), c, styles, matches,
        ReaderHighlight.Protection(root.optBoolean("adaptive", true),
            root.optInt("contrast", 2).coerceIn(0, 3), root.optBoolean("shadow", true)), nightStyles)
}
