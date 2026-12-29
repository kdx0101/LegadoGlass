package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.dao.sameBodyRules
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource
import kotlinx.coroutines.*
import android.media.MediaPlayer
import android.media.AudioManager
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import androidx.media.AudioAttributesCompat
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import io.legado.app.service.BaseReadAloudService
import io.legado.app.service.SpeechPlayback
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.legado.app.data.entities.RssReadRecord
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.model.EdgeSpeech
import io.legado.app.model.EdgeVoices
import io.legado.app.model.ReadAloud
import io.legado.app.model.rss.Rss
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Composable
internal fun ArticlePage(host: MainActivity, article: RssArticle, source: RssSource?, starred: Boolean,
                         close: () -> Unit, webMode: Boolean, changeWebMode: (Boolean) -> Unit,
                         favorite: (RssArticle) -> Unit) {
    val prefs = remember { host.getSharedPreferences("rss_reader", 0) }
    val id = recordKey(article.origin, article.link)
    val webUrl = rssArticleWebUrl(article.origin, article.link, source)
    val webBase = webUrl ?: rssWebUrl(article.origin)
    val scope = rememberCoroutineScope()
    var webReady by remember(id) { mutableStateOf(false) }
    var content by remember { mutableStateOf(article.content) }
    var blocks by remember { mutableStateOf(emptyList<ArticleBlock>()) }
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var layout by rememberSaveable { mutableStateOf(false) }
    var zoom by rememberSaveable { mutableStateOf<String?>(null) }
    var size by remember { mutableIntStateOf(prefs.getInt("size", 18)) }
    var spacing by remember { mutableIntStateOf(prefs.getInt("spacing", 12)) }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 0)) }
    var paper by remember { mutableIntStateOf(prefs.getInt("paper", 0)) }
    val state = rememberLazyListState(prefs.getInt("index$id", 0), prefs.getInt("offset$id", 0))
    var speaking by remember { mutableStateOf(false) }
    var activeSpeechJob by remember { mutableStateOf<Job?>(null) }
    var cursor by rememberSaveable(id) { mutableIntStateOf(-1) }
    var resumeMs by rememberSaveable(id) { mutableIntStateOf(0) }
    var part by rememberSaveable(id) { mutableIntStateOf(0) }
    var audioError by remember { mutableStateOf(false) }
    LifecycleResumeEffect(id) {
        onPauseOrDispose {
            speaking = false
            activeSpeechJob?.cancel()
            // Do not leave webpage media running after the reader leaves the foreground.
            changeWebMode(false)
            if (blocks.isNotEmpty()) prefs.edit().putInt("index$id", state.firstVisibleItemIndex)
                .putInt("offset$id", state.firstVisibleItemScrollOffset).apply()
        }
    }
    LaunchedEffect(attempt, source?.sourceUrl, webUrl) {
        loading = true
        failed = false
        val rule = source?.ruleContent
        try {
            if (content.isNullOrBlank() && source != null && !rule.isNullOrBlank()) {
                content = withContext(Dispatchers.IO) {
                    val target = if (source.singleUrl && webUrl != null) article.copy(link = webUrl) else article
                    Rss.getContentAwait(target, rule, source)
                }
                failed = content.isNullOrBlank()
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            failed = true
        }
        val raw = content?.takeIf { it.isNotBlank() } ?: article.description
        blocks = withContext(Dispatchers.Default) { articleBlocks(raw, webBase ?: article.link) }
        loading = false
        if (!failed && blocks.isNotEmpty()) withContext(Dispatchers.IO) {
            appDb.rssReadRecordDao.recordRead(RssReadRecord(id, article.title, System.currentTimeMillis()))
            if (article.content.isNullOrBlank() && !content.isNullOrBlank()) {
                appDb.runInTransaction {
                    val current = appDb.rssSourceDao.getByKey(article.origin)
                    if (source != null && current?.sameBodyRules(source) == true) {
                        appDb.rssArticleDao.saveBody(article.origin, article.link, content!!)
                    }
                }
            }
        }
    }
    LaunchedEffect(id, webMode) {
        if (!webMode) return@LaunchedEffect
        // Stop the article TTS before creating WebView or enabling its inline media.
        speaking = false
        activeSpeechJob?.cancelAndJoin()
        val owner = Any()
        val novelPaused = runCatching { BaseReadAloudService.pauseForArticle() }.isSuccess
        if (!novelPaused || !SpeechPlayback.gate.tryAcquire(owner)) {
            android.widget.Toast.makeText(host, "朗读尚未暂停，请重试", android.widget.Toast.LENGTH_SHORT).show()
            changeWebMode(false)
            return@LaunchedEffect
        }
        webReady = true
        try { awaitCancellation() } finally {
            webReady = false
            SpeechPlayback.gate.release(owner)
        }
    }
    LaunchedEffect(id, speaking) {
        if (!speaking || webMode) return@LaunchedEffect
        audioError = false
        val owner = Any()
        val playbackJob = currentCoroutineContext()[Job]!!
        val manager = host.getSystemService(AudioManager::class.java)
        val attributes = AudioAttributesCompat.Builder()
            .setUsage(AudioAttributesCompat.USAGE_MEDIA)
            .setContentType(AudioAttributesCompat.CONTENT_TYPE_SPEECH)
            .build()
        val focus = AudioFocusRequestCompat.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                if (change != AudioManager.AUDIOFOCUS_GAIN && SpeechPlayback.gate.isOwner(owner)) {
                    speaking = false
                    playbackJob.cancel()
                }
            }, Handler(Looper.getMainLooper()))
            .build()
        // A paused novel stays paused. The shared lease also protects users who ignore
        // system audio focus for novel playback, and blocks simultaneous start/resume.
        val novelPaused = runCatching { BaseReadAloudService.pauseForArticle() }.isSuccess
        if (!novelPaused || !SpeechPlayback.gate.tryAcquire(owner)) {
            speaking = false
            android.widget.Toast.makeText(host, "小说朗读尚未暂停，请重试", android.widget.Toast.LENGTH_SHORT).show()
            return@LaunchedEffect
        }
        activeSpeechJob = playbackJob
        var focusGranted = false
        try {
            focusGranted = manager != null && AudioManagerCompat.requestAudioFocus(manager, focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!focusGranted) {
                android.widget.Toast.makeText(host, "未获取到音频焦点", android.widget.Toast.LENGTH_SHORT).show()
                return@LaunchedEffect
            }
            val voices = EdgeVoices.parse(ReadAloud.ttsEngine) ?: EdgeVoices()
            if (cursor !in blocks.indices) cursor = (state.firstVisibleItemIndex - 1).coerceAtLeast(0)
            for (i in cursor until blocks.size) {
                val block = blocks[i]
                cursor = i
                if (block.image || block.value.isBlank()) continue
                for (chunk in block.value.chunked(180).drop(part)) {
                    val bytes = withContext(Dispatchers.IO) { EdgeSpeech.render(voices, chunk, AppConfig.speechRatePlay + 5) }
                    currentCoroutineContext().ensureActive()
                    val activePart = part
                    playClip(host.cacheDir, bytes, resumeMs) { ms ->
                        if (cursor == i && part == activePart) resumeMs = ms
                    }
                    resumeMs = 0
                    currentCoroutineContext().ensureActive()
                    part++
                }
                part = 0
            }
            cursor = -1
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            audioError = true
        } finally {
            // playClip releases its player before this lease is released. Never resume
            // the novel automatically (or resume an article following a focus loss).
            try {
                if (focusGranted && manager != null) AudioManagerCompat.abandonAudioFocusRequest(manager, focus)
            } finally {
                SpeechPlayback.gate.release(owner)
            }
            // A canceled previous effect must not reset a newer user-requested session.
            if (activeSpeechJob === playbackJob) {
                activeSpeechJob = null
                if (playbackJob.isActive) speaking = false
            }
        }
    }
    val text = when (paper) {
        1 -> Color(0xff352f28)
        2 -> Color(ReadBookConfig.durConfig.curTextColor())
        else -> Ink
    }
    Box(Modifier.fillMaxSize().background(Paper)) {
        PageFrame("文章", { if (webMode) changeWebMode(false) else close() }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton({ favorite(article.copy(content = content)) }, enabled = starred || (!loading && !failed)) {
                    Icon(painterResource(if (starred) R.drawable.ic_ink_bookmark_filled else R.drawable.ic_bookmark),
                        if (starred) "取消收藏" else "收藏文章", tint = if (loading && !starred) Ink.copy(.4f) else Jade)
                }
                if (!webMode) {
                    TextButton({ layout = true }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                        Text("排版", color = Jade, maxLines = 1)
                    }
                    if (EdgeSpeech.supported) TextButton({
                        if (speaking) {
                            speaking = false
                            activeSpeechJob?.cancel()
                        } else speaking = true
                    }, modifier = Modifier.weight(1f), enabled = blocks.any { !it.image }, contentPadding = PaddingValues(0.dp)) {
                        Text(if (speaking) "暂停" else if (cursor >= 0) "续播" else "朗读", color = Jade, maxLines = 1)
                    }
                }
                webUrl?.let { url ->
                    TextButton({ openRssExternal(host, url) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                        Text("原文", color = Jade, maxLines = 1)
                    }
                }
                TextButton({
                    if (!webMode) {
                        speaking = false
                        activeSpeechJob?.cancel()
                    }
                    changeWebMode(!webMode)
                }, Modifier.weight(1.5f), contentPadding = PaddingValues(0.dp)) {
                    Text(if (webMode) "水墨阅读" else "网页模式", color = Jade, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (webMode) {
                if (!webReady || (loading && webUrl == null && content.isNullOrBlank() && article.description.isNullOrBlank())) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InkRipple() }
                } else RssWebPane(host, content?.takeIf(String::isNotBlank) ?: article.description,
                    webUrl, webBase, source) {
                    scope.launch(Dispatchers.IO) {
                        appDb.rssReadRecordDao.recordRead(RssReadRecord(id, article.title, System.currentTimeMillis()))
                    }
                }
            } else {
                if (cursor >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (audioError) "朗读失败，点续播重试" else "朗读位置 · ${cursor + 1} / ${blocks.size}",
                        Modifier.weight(1f), color = Jade, fontSize = 13.sp)
                    TextButton({ speaking = false; activeSpeechJob?.cancel(); cursor = -1; part = 0; resumeMs = 0; audioError = false }) { Text("停止") }
                }
                if (loading) InkRipple() else {
                    if (failed) RssNotice("未能获取全文", "重试") { attempt++ }
                    Box(Modifier.fillMaxSize().navigationBarsPadding().background(if (paper == 1) Color(0xfff6f0df) else Paper)) {
                        if (paper == 2) {
                            var bounds by remember { mutableStateOf(IntSize.Zero) }
                            val bg by produceState<android.graphics.drawable.Drawable?>(null, bounds) {
                                if (bounds != IntSize.Zero) value = withContext(Dispatchers.IO) {
                                    ReadBookConfig.durConfig.curBgDrawable(bounds.width, bounds.height)
                                }
                            }
                            AndroidView({ android.view.View(it) }, Modifier.matchParentSize().onSizeChanged { bounds = it },
                                update = { it.background = bg })
                        }
                        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(vertical = 16.dp, horizontal = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            item {
                                Text(article.title, fontSize = 24.sp, lineHeight = 34.sp, fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Bold, color = text)
                                Text(listOfNotNull(source?.sourceName, article.pubDate).joinToString(" · "),
                                    Modifier.padding(top = 8.dp), color = text.copy(.7f), fontSize = 13.sp)
                            }
                            if (blocks.isEmpty()) item { Text("此订阅未提供正文，请切换网页模式或打开原文阅读。", color = text) }
                            itemsIndexed(blocks) { index, block ->
                                if (block.image) FeedImage(block.value, Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 500.dp)
                                    .clickable(onClickLabel = "放大图片") { zoom = block.value }, true)
                                else Text(block.value, Modifier.background(if (cursor == index) Jade.copy(.14f) else Color.Transparent, RoundedCornerShape(8.dp)), fontSize = size.sp, lineHeight = (size + spacing).sp, color = text,
                                    fontFamily = listOf(FontFamily.Serif, FontFamily.SansSerif, FontFamily.Monospace)[font])
                            }
                        }
                    }
                }
            }
        }
    }
    if (layout && !webMode) InkSheet({ layout = false }) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("文章排版", color = Ink, fontFamily = FontFamily.Serif, fontSize = 21.sp)
            PersonalTabs(listOf("衬线", "无衬线", "等宽"), font, {
                font = it; prefs.edit().putInt("font", it).apply()
            })
            PersonalTabs(listOf("水墨", "暖纸", "小说背景"), paper, {
                paper = it; prefs.edit().putInt("paper", it).apply()
            })
            Text("字号  $size", color = Ink)
            Slider(size.toFloat(), { size = it.toInt() }, valueRange = 14f..32f, steps = 17,
                onValueChangeFinished = { prefs.edit().putInt("size", size).apply() })
            Text("行间距  $spacing", color = Ink)
            Slider(spacing.toFloat(), { spacing = it.toInt() }, valueRange = 4f..24f, steps = 19,
                onValueChangeFinished = { prefs.edit().putInt("spacing", spacing).apply() })
        }
    }
    zoom?.takeIf { !webMode }?.let { image ->
        Dialog({ zoom = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            var scale by remember { mutableFloatStateOf(1f) }
            var pan by remember { mutableStateOf(Offset.Zero) }
            val transform = rememberTransformableState { factor, offset, _ ->
                scale = (scale * factor).coerceIn(1f, 5f)
                pan = if (scale == 1f) Offset.Zero else pan + offset
            }
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { zoom = null }.transformable(transform)) {
                FeedImage(image, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y
                }, true)
            }
        }
    }
}

private suspend fun playClip(cache: File, bytes: ByteArray, resumeMs: Int, save: (Int) -> Unit) {
    var started = false
    val file = File.createTempFile("rss", ".mp3", cache)
    var player: MediaPlayer? = null
    try {
        withContext(Dispatchers.IO) { file.writeBytes(bytes) }
        val clip = MediaPlayer().also { player = it }
        clip.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build())
        suspendCancellableCoroutine<Unit> { continuation ->
            fun start() {
                if (continuation.isActive) {
                    clip.start()
                    started = true
                }
            }
            clip.setOnPreparedListener {
                if (resumeMs in 1 until it.duration) {
                    it.setOnSeekCompleteListener { start() }
                    it.seekTo(resumeMs)
                } else start()
            }
            clip.setOnCompletionListener { if (continuation.isActive) continuation.resume(Unit) }
            clip.setOnErrorListener { _, _, _ ->
                if (continuation.isActive) continuation.resumeWithException(java.io.IOException())
                true
            }
            clip.setDataSource(file.absolutePath)
            clip.prepareAsync()
        }
    } finally {
        if (started && !currentCoroutineContext().isActive) {
            runCatching { player?.currentPosition }.getOrNull()?.let(save)
        }
        try { player?.release() } finally { file.delete() }
    }
}
