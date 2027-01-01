package io.legado.app.ui.main

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.util.Base64
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.*
import io.legado.app.R
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.utils.getPrefInt
import org.json.JSONObject
import splitties.init.appCtx
import java.io.*
import java.util.Calendar
import java.util.UUID

internal val Scene.image get() = when (this) {
    Scene.JADE -> R.drawable.ink_scene_jade
    Scene.PAPER -> R.drawable.ink_scene_paper
    Scene.BAMBOO -> R.drawable.ink_scene_bamboo
    Scene.SUNSET -> R.drawable.ink_scene_sunset
    Scene.RAIN -> R.drawable.ink_scene_rain
    Scene.MOON -> R.drawable.ink_scene_moon
}

internal object InkThemes {
    const val fileName = "mozhou-themes.json"
    private val prefs = appCtx.getSharedPreferences("inkThemes", Context.MODE_PRIVATE)
    private val photos = File(appCtx.filesDir, "themePhotos")
    private val initial = runCatching { JSONObject(prefs.getString("styles", "{}")!!) }.getOrDefault(JSONObject())
    private fun read(key: String, default: Scene) = runCatching {
        decode(initial.getJSONObject(key), false)
    }.getOrElse {
        InkStyle(default, strength = when (appCtx.getPrefInt("inkLandscape", 0)) {
            1 -> 48
            2 -> 0
            else -> 100
        }, transparency = appCtx.getPrefInt("inkTransparency", 10).coerceIn(0, 40),
            blur = appCtx.getPrefInt("inkBlur", 100).coerceIn(0, 180))
    }

    private var day by mutableStateOf(read("day", Scene.JADE))
    private var night by mutableStateOf(read("night", Scene.MOON))
    var saved by mutableStateOf(readSaved(initial, false))
        private set
    var savedPairs by mutableStateOf(runCatching { readSavedPairs(initial, false, saved.keys) }.getOrDefault(emptyMap()))
        private set
    val savedCount get() = saved.size + savedPairs.size
    fun hasSavedName(name: String) = name in saved || name in savedPairs
    var follow by mutableStateOf(initial.optBoolean("follow"))
    var dawn by mutableIntStateOf(initial.optInt("dawn", 420))
    var dusk by mutableIntStateOf(initial.optInt("dusk", 1140))
    fun style(dark: Boolean) = if (dark) night else day
    val current get() = style(AppConfig.isNightTheme)
    val lightColors by derivedStateOf { day.scheme(false) }
    val darkColors by derivedStateOf { night.scheme(true) }
    val colors get() = if (AppConfig.isNightTheme) darkColors else lightColors

    fun select(dark: Boolean, value: InkStyle, persist: Boolean = true) {
        if (dark) night = value else day = value
        if (persist) {
            save()
            // Editing the inactive period must not repaint the currently running theme.
            if (dark == AppConfig.isNightTheme) ThemeConfig.applyTheme(appCtx)
        }
    }

    // Reset only the selected active presets; saved themes and mode/times remain intact.
    fun resetAppearance(scope: AppearanceResetScope) {
        val dark = AppConfig.isNightTheme
        val previous = style(dark)
        val (newDay, newNight) = resetAppearanceStyles(scope, day, night)
        if (newDay == day && newNight == night) return
        day = newDay
        night = newNight
        save()
        if (!AppConfig.isEInkMode && style(dark) != previous) ThemeConfig.applyTheme(appCtx)
    }

    fun snapshotPair() = AppearanceThemePair(day, night)

    fun selectPair(value: AppearanceThemePair) {
        val dark = AppConfig.isNightTheme
        val previous = style(dark)
        if (value == snapshotPair()) return
        day = value.day
        night = value.night
        save()
        if (!AppConfig.isEInkMode && style(dark) != previous) ThemeConfig.applyTheme(appCtx)
    }

    fun bookmark(name: String, style: InkStyle?) {
        if (style == null) {
            saved = saved - name
            savedPairs = savedPairs - name
        } else {
            require(name !in savedPairs && (name in saved || savedCount < 8))
            saved = saved + (name to style)
        }
        save()
    }

    fun bookmarkPair(name: String, pair: AppearanceThemePair) {
        require(name !in saved && (name in savedPairs || savedCount < 8))
        savedPairs = savedPairs + (name to pair)
        save()
    }

    // Leave in-flight imports alone and retain photos referenced by either mode or a saved preset.
    fun cleanPhotos() {
        val keep = ((saved.values + day + night).map { it.photo } +
            savedPairs.values.flatMap { it.photos }).toSet()
        val yesterday = System.currentTimeMillis() - 86_400_000L
        photos.listFiles()?.filter { it.name !in keep && it.lastModified() < yesterday }
            ?.forEach { it.delete() }
    }

    fun bitmap(id: String, sample: Int = 1): Bitmap? = if (id.isEmpty()) null else
        BitmapFactory.decodeFile(File(photos, id).path, BitmapFactory.Options().apply { inSampleSize = sample })

    fun drawable(context: Context, dark: Boolean) = if (AppConfig.isEInkMode) null else
        bitmap(style(dark).photo)?.let { BitmapDrawable(context.resources, it) }
            ?: context.getDrawable(style(dark).scene.image)?.mutate()

    // Only app-generated file names are persisted. Portable packs contain pixels, never paths.
    fun photo(open: () -> InputStream): Pair<String, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth in 1..32000 && options.outHeight in 1..32000)
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1440) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        options.inJustDecodeBounds = false
        val bitmap = requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })
        val id = UUID.randomUUID().toString()
        photos.mkdirs()
        val file = File(photos, id)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 83, it)) }
        val sample = Bitmap.createScaledBitmap(bitmap, 12, 12, true)
        val pixels = IntArray(144)
        sample.getPixels(pixels, 0, 12, 0, 0, 12, 12)
        val vivid = pixels.sortedByDescending {
            val rgb = listOf(it shr 16 and 255, it shr 8 and 255, it and 255)
            rgb.max() - rgb.min()
        }.take(36)
        return id to vivid.reduceIndexed { i, a, b -> mixInk(a, b, 1f / (i + 1)) }
    }

    fun encode(s: InkStyle, portable: Boolean = true) = JSONObject().apply {
        put("scene", s.scene.name)
        put("color", s.color)
        put("strength", s.strength)
        put("transparency", s.transparency)
        put("blur", s.blur)
        put("radius", s.radius)
        put("shadow", s.shadow)
        put("material", s.material.name)
        if (s.photo.isNotBlank()) put("photo", if (portable)
            Base64.encodeToString(File(photos, s.photo).readBytes(), Base64.NO_WRAP) else s.photo)
    }

    fun decode(json: JSONObject, portable: Boolean = true): InkStyle {
        val scene = Scene.valueOf(json.getString("scene"))
        val raw = json.optString("photo")
        val id = when {
            raw.isBlank() -> ""
            !portable -> UUID.fromString(raw).toString()
            else -> {
                require(raw.length <= 4_000_000)
                val data = Base64.decode(raw, Base64.DEFAULT)
                photo { data.inputStream() }.first
            }
        }
        return InkStyle(scene, if (json.has("color")) json.getInt("color") or -0x1000000 else null,
            id, json.optInt("strength", 100).coerceIn(0, 100),
            json.optInt("transparency", 10).coerceIn(0, 40),
            json.optInt("blur", 100).coerceIn(0, 180),
            json.optInt("radius", 100).coerceIn(0, 140),
            json.optInt("shadow", 100).coerceIn(0, 180),
            GlassMaterial.fromName(json.optString("material")))
    }

    const val PAIR_FORMAT = "mozhou-app-theme-pair-1"

    fun encodePair(pair: AppearanceThemePair, portable: Boolean = true) = JSONObject().apply {
        put("format", PAIR_FORMAT)
        put("day", encode(pair.day, portable))
        put("night", encode(pair.night, portable))
    }

    fun decodePair(root: JSONObject, portable: Boolean = true): AppearanceThemePair {
        require(root.getString("format") == PAIR_FORMAT)
        return AppearanceThemePair(decode(root.getJSONObject("day"), portable),
            decode(root.getJSONObject("night"), portable))
    }

    private fun readSavedPairs(root: JSONObject, portable: Boolean, used: Set<String>): Map<String, AppearanceThemePair> {
        val list = root.optJSONObject("savedPairs") ?: return emptyMap()
        return list.keys().asSequence().filter { it.take(16) !in used }.take((8 - used.size).coerceAtLeast(0))
            .associate { it.take(16) to decodePair(list.getJSONObject(it), portable) }
    }

    private fun readSaved(root: JSONObject, portable: Boolean): Map<String, InkStyle> {
        val list = root.optJSONObject("saved") ?: return emptyMap()
        return list.keys().asSequence().take(8).associate {
            it.take(16) to decode(list.getJSONObject(it), portable)
        }
    }

    private fun pack(portable: Boolean) = JSONObject().apply {
        put("day", encode(day, portable))
        put("night", encode(night, portable))
        put("dawn", dawn)
        put("dusk", dusk)
        put("follow", follow)
        put("saved", JSONObject().also { list -> saved.forEach { (k, v) -> list.put(k, encode(v, portable)) } })
        put("savedPairs", JSONObject().also { list -> savedPairs.forEach { (k, v) -> list.put(k, encodePair(v, portable)) } })
    }.toString()

    fun save() = prefs.edit().putString("styles", pack(false)).apply()
    fun backup(file: File) = file.writeText(pack(true))
    fun restore(file: File) {
        // Up to eight paired presets plus the current pair, each image bounded to 4 MB.
        require(file.length() <= 80_000_000)
        val root = JSONObject(file.readText())
        val light = decode(root.getJSONObject("day"))
        val dark = decode(root.getJSONObject("night"))
        val custom = readSaved(root, true)
        val pairs = readSavedPairs(root, true, custom.keys)
        day = light
        night = dark
        saved = custom
        savedPairs = pairs
        follow = root.optBoolean("follow")
        dawn = root.optInt("dawn", 420).coerceIn(0, 1439)
        dusk = root.optInt("dusk", 1140).coerceIn(0, 1439)
        if (dawn == dusk) dusk = (dawn + 720) % 1440
        save()
    }

    fun scheduled() = Calendar.getInstance().run {
        scheduledNight(get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE), dawn, dusk)
    }

    fun checkClock() {
        if (AppConfig.themeMode != "4") return
        val mode = if (scheduled()) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        if (AppCompatDelegate.getDefaultNightMode() != mode) ThemeConfig.applyDayNight(appCtx)
    }

    fun observeClock() {
        appCtx.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = checkClock()
        }, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
    }
}
