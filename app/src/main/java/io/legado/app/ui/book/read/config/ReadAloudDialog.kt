package io.legado.app.ui.book.read.config

import android.content.DialogInterface
import android.os.Bundle
import androidx.compose.ui.draw.drawWithContent
import android.view.View
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.base.BaseDialogFragment
import io.legado.app.help.config.AppConfig
import io.legado.app.model.ReadAloud
import io.legado.app.model.ReadBook
import io.legado.app.service.BaseReadAloudService
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.read.InkSlider
import io.legado.app.ui.book.read.page.provider.ChapterProvider
import io.legado.app.ui.main.*
import kotlinx.coroutines.*
import io.legado.app.model.EdgeSpeech
import io.legado.app.model.EdgeVoices

class ReadAloudDialog : BaseDialogFragment(R.layout.dialog_read_aloud), SpeakEngineDialog.CallBack {
    private val callBack get() = activity as? CallBack
    private var revision by mutableIntStateOf(0)
    override fun upSpeakEngineSummary() { revision++ }

    override fun getTheme() = android.R.style.Theme_Material_NoActionBar

    @Suppress("DEPRECATION")
    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(this, false)
            statusBarColor = android.graphics.Color.TRANSPARENT
            navigationBarColor = android.graphics.Color.TRANSPARENT
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                isStatusBarContrastEnforced = false
                isNavigationBarContrastEnforced = false
            }
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                attributes = attributes.apply {
                    layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            androidx.core.view.WindowCompat.getInsetsController(this, decorView).apply {
                isAppearanceLightStatusBars = !AppConfig.isNightTheme
                isAppearanceLightNavigationBars = !AppConfig.isNightTheme
            }
            decorView.setPadding(0, 0, 0, 0)
            setLayout(-1, -1)
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        (activity as? ReadBookActivity)?.let { it.bottomDialog-- }
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        if ((activity as ReadBookActivity).bottomDialog++ > 0) {
            dismiss()
            return
        }
        view.background = null
        view.clipToOutline = false
        (view as ComposeView).setContent { MaterialTheme { Player() } }
    }

    @Composable
    private fun Player() {
        val ctx = requireContext()
        var sheet by remember { mutableStateOf("") }
        var playing by remember { mutableStateOf(false) }
        var chapter by remember { mutableStateOf(ReadBook.curTextChapter) }
        var position by remember { mutableIntStateOf(ReadBook.durChapterPos) }
        var index by remember { mutableIntStateOf(ReadBook.durChapterIndex) }
        var timer by remember { mutableIntStateOf(AppConfig.ttsTimer) }
        var left by remember { mutableIntStateOf(BaseReadAloudService.chaptersLeft) }
        var ready by remember { mutableStateOf(false) }
        val cue by BaseReadAloudService.currentCue.collectAsState()
        LaunchedEffect(revision) {
            while (true) {
                playing = BaseReadAloudService.isPlay()
                left = BaseReadAloudService.chaptersLeft
                timer = if (BaseReadAloudService.isRun) BaseReadAloudService.timeMinute else AppConfig.ttsTimer
                chapter = ReadBook.curTextChapter
                ready = chapter?.isCompleted == true
                index = ReadBook.durChapterIndex
                position = ReadBook.durChapterPos
                delay(300)
            }
        }
        val book = ReadBook.book ?: return
        val total = book.totalChapterNum
        val text = remember(chapter, ready) { if (ready) chapter?.getContent().orEmpty() else "" }
        val currentCue = cue?.takeIf { it.bookUrl == book.bookUrl && it.chapterIndex == index }
        val pos = position.coerceIn(0, (text.length - 1).coerceAtLeast(0))
        val start = text.lastIndexOf('\n', pos - 1) + 1
        val lines = remember(text, start, currentCue) {
            if (currentCue != null) (listOf(currentCue.text) + currentCue.following)
                .map { it.replace(ChapterProvider.reviewChar, "").replace(ChapterProvider.srcReplaceChar, "").trim() }
            else text.substring(start, minOf(start + 600, text.length))
            .replace(ChapterProvider.reviewChar, "").replace(ChapterProvider.srcReplaceChar, "")
            .lineSequence().filter { it.isNotBlank() }.take(3).toList() }
        var drag by remember(chapter) { mutableStateOf<Float?>(null) }
        val fraction = drag ?: (pos.toFloat() / (text.length - 1).coerceAtLeast(1))
        val jade = Jade
        BoxWithConstraints(Modifier.fillMaxSize().background(Paper)) {
            LakeArt(Modifier.fillMaxWidth().height(280.dp))
            val height = maxHeight / androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
            val cover = (height * .175f).coerceIn(80.dp, 164.dp)
            val scroll = if (height < 620.dp) Modifier.verticalScroll(rememberScrollState()) else Modifier
            Column(Modifier.fillMaxSize().safeDrawingPadding().then(scroll).padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Bubble(R.drawable.ic_arrow_back, "返回") { dismiss() }
                    Spacer(Modifier.weight(1f))
                    Bubble(R.drawable.ic_more, "朗读设置") { ReadAloudConfigDialog().show(childFragmentManager, "config") }
                    Spacer(Modifier.width(10.dp))
                    Bubble(R.drawable.ic_baseline_close, "停止朗读") { ReadAloud.stop(ctx); dismiss() }
                }
                val previewScroll = rememberScrollState()
                val paper = Paper
                val body = if (height < 620.dp) Modifier else Modifier.weight(1f)
                    .drawWithContent {
                        drawContent()
                        if (previewScroll.canScrollForward) {
                            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(paper.copy(alpha = 0f), paper),
                                startY = size.height - 28.dp.toPx(), endY = size.height))
                        }
                    }.verticalScroll(previewScroll)
                Column(body.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size(cover * 1.54f)) {
                            repeat(3) {
                                drawCircle(jade.copy(.24f), size.width * (.49f - it * .035f),
                                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 12f))))
                            }
                        }
                        Jacket(book.name, book.author, book.getDisplayCover(), book.origin, Modifier.width(cover))
                    }
                    Caption(book.name, 21, true)
                    Caption(listOf(book.author, "共 $total 章").filter { it.isNotBlank() }.joinToString("   ·   "), 13)
                    Caption(chapter?.title.orEmpty(), 18, true)
                    Spacer(Modifier.height(8.dp))
                    val voices = EdgeVoices.parse(ReadAloud.ttsEngine)
                    if (voices?.dialogue != null) {
                        Caption("旁白 ${EdgeVoices.names[voices.narrator]}   ·   对白 ${EdgeVoices.names[voices.dialogue]}", 12)
                    }
                    androidx.compose.animation.Crossfade(lines, animationSpec = androidx.compose.animation.core.tween(
                        if (io.legado.app.ui.main.InkAppearance.motionEnabled) 180 else 0), label = "逐句跟读") { paragraphs ->
                        Column {
                            paragraphs.forEachIndexed { i, line ->
                                Text(line, Modifier.fillMaxWidth().background(jade.copy(if (i == 0) .12f else 0f),
                                    RoundedCornerShape(14.dp)).padding(12.dp, 8.dp),
                                    color = if (i == 0) Ink else Ink.copy(.58f), fontSize = 16.sp,
                                    lineHeight = 24.sp, maxLines = if (i == 0) 4 else 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Tool(R.drawable.ic_timer_black_24dp, "定时关闭", if (left > 0) "剩余 $left 章" else if (timer > 0) "$timer 分钟" else "未设置") { sheet = "定时关闭" }
                    Tool(R.drawable.ic_read_aloud, "朗读音色", EdgeVoices.parse(ReadAloud.ttsEngine)?.title ?: ReadAloud.httpTTS?.name ?: "系统引擎") {
                        sheet = "朗读引擎"
                    }
                    Tool(R.drawable.ic_reader_speed, "语速", if (AppConfig.ttsFlowSys) "默认速度" else "${(AppConfig.ttsSpeechRate + 5) / 10f}×") { sheet = "语速" }
                }
                MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = jade)) {
                    CompositionLocalProvider(LocalContentColor provides Ink) {
                        InkSlider(fraction, 1, Modifier.fillMaxWidth(), text.isNotEmpty(), { drag = it }) {
                            val current = chapter
                            if (current != null && current === ReadBook.curTextChapter && text.isNotEmpty()) {
                                val target = (fraction * (text.length - 1)).toInt()
                                val page = current.getPageIndexByCharIndex(target).coerceAtLeast(0)
                                ReadBook.durChapterPos = target
                                if (!BaseReadAloudService.isRun) ReadAloud.upReadAloudClass()
                                ReadAloud.play(ctx, true, page, target - current.getReadLength(page))
                            }
                            drag = null
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Caption("本章进度  ${(fraction * 100).toInt()}%", 12)
                    Caption("第 ${index + 1} / $total 章", 12)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Action(R.drawable.ic_lake_open_book, "原文") { dismiss() }
                    Action(R.drawable.ic_skip_previous, "上一句", currentCue?.previous == true) { ReadAloud.prevParagraph(ctx) }
                    Box(Modifier.size(68.dp).background(jade, CircleShape).inkClick(true) { callBack?.onClickReadAloud() },
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(if (playing) R.drawable.ic_pause_24dp else R.drawable.ic_play_24dp),
                            if (playing) "暂停" else "播放", Modifier.size(34.dp), tint = Paper)
                    }
                    Action(R.drawable.ic_skip_next, "下一句", currentCue?.next == true) { ReadAloud.nextParagraph(ctx) }
                    Action(R.drawable.ic_toc, "目录") { dismiss(); callBack?.openChapterList() }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Text("上一章", Modifier.inkClick(index > 0) {
                        if (index > 0) ReadBook.moveToPrevChapter(true, false)
                    }.padding(horizontal = 20.dp, vertical = 8.dp), color = Ink.copy(if (index > 0) .72f else .3f), fontSize = 13.sp)
                    Text("下一章", Modifier.inkClick(index + 1 < total) {
                        if (index + 1 < total) ReadBook.moveToNextChapter(true)
                    }.padding(horizontal = 20.dp, vertical = 8.dp), color = Ink.copy(if (index + 1 < total) .72f else .3f), fontSize = 13.sp)
                }
            }
        }
        if (sheet.isNotEmpty()) Options(sheet) { sheet = ""; revision++ }
    }

    @Composable
    private fun Caption(label: String, size: Int, bold: Boolean = false) {
        Text(label, Modifier.padding(vertical = 3.dp), color = Ink.copy(if (bold) 1f else .68f),
            fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center, maxLines = if (bold) 2 else 1, overflow = TextOverflow.Ellipsis)
    }

    @Composable
    private fun RowScope.Tool(icon: Int, title: String, value: String, click: () -> Unit) {
        GlassPane(Modifier.weight(1f).inkClick(true, click), 19.dp, dark = isSystemInDarkTheme()) {
            Column(Modifier.fillMaxWidth().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(icon), null, Modifier.size(21.dp), tint = Jade)
                Caption(title, 13)
                Text(value, color = Ink.copy(.76f), fontSize = 12.sp, lineHeight = 16.sp,
                    maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    @Composable
    private fun RowScope.Action(icon: Int, name: String, enabled: Boolean = true, click: () -> Unit) {
        val color = Ink.copy(if (enabled) .94f else .3f)
        Column(Modifier.weight(1f).heightIn(min = 54.dp).then(if (enabled) Modifier.inkClick(true, click) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = color)
            Text(name, color = color, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }

    @Composable
    private fun Options(sheet: String, close: () -> Unit) {
        val ctx = requireContext()
        InkSheet(close) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Caption(sheet, 19, true)
                when (sheet) {
                    "朗读引擎" -> VoicePanel(close)
                    "定时关闭" -> listOf(0, -1, -3, 10, 15, 30, 45, 60, 90, 120, 180).forEach { minute ->
                        Choice(when (minute) {
                            -1 -> "读完本章"
                            -3 -> "读完三章（含本章）"
                            0 -> "关闭定时"
                            else -> "$minute 分钟"
                        }, minute == when {
                            BaseReadAloudService.chaptersLeft > 0 -> -BaseReadAloudService.chaptersLeft
                            BaseReadAloudService.isRun -> BaseReadAloudService.timeMinute
                            else -> AppConfig.ttsTimer
                        }) {
                            if (BaseReadAloudService.isRun) ReadAloud.setTimer(ctx, minute) else {
                                BaseReadAloudService.chapterTimer(-minute)
                                AppConfig.ttsTimer = minute.coerceAtLeast(0)
                            }
                            close()
                        }
                    }
                    "语速" -> listOf(0, 5, 8, 10, 12, 15, 18, 20, 25, 30).forEach { rate ->
                        Choice(if (rate == 0) "默认速度" else "${rate / 10f}×",
                            rate == (if (AppConfig.ttsFlowSys) 0 else AppConfig.ttsSpeechRate + 5)) {
                            AppConfig.ttsFlowSys = rate == 0
                            if (rate > 0) AppConfig.ttsSpeechRate = rate - 5
                            if (BaseReadAloudService.isRun) ReadAloud.upTtsSpeechRate(ctx)
                            close()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun VoicePanel(close: () -> Unit) {
        val ctx = requireContext()
        val current = EdgeVoices.parse(ReadAloud.ttsEngine)
        var narrator by remember { mutableStateOf(current?.narrator ?: "Yunxi") }
        var dialogue by remember { mutableStateOf(current?.dialogue ?: if (narrator == "Xiaoxiao") "Yunxi" else "Xiaoxiao") }
        var dual by remember { mutableStateOf(current?.dialogue != null) }
        val voices = EdgeVoices(narrator,dialogue.takeIf { dual })
        val scope = rememberCoroutineScope()
        var status by remember { mutableStateOf("") }
        var preview by remember { mutableStateOf<Job?>(null) }
        fun stopPreview() {
            preview?.cancel()
            preview = null
            status = ""
        }
        DisposableEffect(Unit) { onDispose { preview?.cancel() } }
        fun applyVoice(local: Boolean) {
            stopPreview()
            if (local) ReadAloud.setBookEngine(voices.key) else {
                ReadAloud.setBookEngine(null)
                AppConfig.ttsEngine = voices.key
            }
            ReadAloud.upReadAloudClass()
            close()
        }
        if (ReadBook.book?.getTtsEngine() != null) {
            Choice("本书恢复跟随默认") {
                stopPreview()
                ReadAloud.setBookEngine(null)
                ReadAloud.upReadAloudClass()
                close()
            }
        }
        Choice("系统与自定义引擎",current == null) {
            stopPreview()
            close()
            SpeakEngineDialog().show(childFragmentManager,"engines")
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp,vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_read_aloud),null,Modifier.size(20.dp),tint = Jade)
            Text("微软在线 · Edge TTS",Modifier.weight(1f).padding(start = 8.dp),color = Ink,fontWeight = FontWeight.Bold)
            if (current == voices) Text("使用中",color = Jade,fontSize = 12.sp)
        }
        if (!EdgeSpeech.supported) {
            Text("当前设备不支持内置在线语音，请使用系统或自定义引擎。",color = Ink)
            return
        }
        Text("联网合成，朗读时将所选正文发送至微软。试听仅使用示例句。",Modifier.padding(horizontal = 6.dp),
            color = Ink.copy(.7f),fontSize = 12.sp,lineHeight = 18.sp)
        Row(Modifier.padding(vertical = 7.dp)) {
            listOf("单人朗读","双人朗读").forEachIndexed { i,label ->
                Box(Modifier.weight(1f)) { Choice(label,dual == (i == 1)) {
                    stopPreview()
                    dual = i == 1
                    if (dual && dialogue == narrator) dialogue = if (narrator == "Xiaoxiao") "Yunxi" else "Xiaoxiao"
                } }
            }
        }
        @Composable fun voicesFor(label: String, selected: String, choose: (String) -> Unit) {
            Text(label,Modifier.fillMaxWidth().padding(start = 6.dp,top = 6.dp,bottom = 3.dp),color = Jade,fontSize = 13.sp)
            EdgeVoices.names.entries.groupBy { it.key.startsWith("Xiao") }.forEach { (female, row) ->
                Row {
                    row.forEach { (id,name) ->
                        Box(Modifier.weight(1f)) { Choice(name + if (female) " · 女" else " · 男",selected == id) { stopPreview(); choose(id) } }
                    }
                }
            }
        }
        voicesFor(if (dual) "旁白" else "朗读音色",narrator) {
            if (dual && it == dialogue) dialogue = narrator
            narrator = it
        }
        if (dual) voicesFor("对白 · 按引号识别",dialogue) {
            if (it == narrator) narrator = dialogue
            dialogue = it
        }
        Choice(if (preview == null) "试听 · ${voices.title}" else "$status · 点击停止",true) {
            if (preview != null) stopPreview() else {
                if (BaseReadAloudService.isPlay()) ReadAloud.pause(ctx)
                status = "正在合成"
                preview = scope.launch {
                    val player = android.media.MediaPlayer()
                    val file = java.io.File.createTempFile("voice-", ".mp3",ctx.cacheDir)
                    try {
                        val bytes = EdgeSpeech.render(voices,"风吹过湖面。“欢迎使用墨舟朗读。”",AppConfig.speechRatePlay + 5)
                        withContext(Dispatchers.IO) {
                            file.writeBytes(bytes)
                            player.setDataSource(file.path)
                            player.prepare()
                        }
                        status = "正在试听"
                        player.start()
                        delay(player.duration.toLong() + 150)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(ctx,"试听失败，请检查网络后重试",android.widget.Toast.LENGTH_SHORT).show()
                    } finally {
                        player.release()
                        file.delete()
                        if (isActive) preview = null
                    }
                }
            }
        }
        Row(Modifier.padding(top = 6.dp)) {
            Box(Modifier.weight(1f)) { Choice("仅用于本书") { applyVoice(true) } }
            Text("设为默认",Modifier.weight(1f).padding(3.dp).background(Jade,RoundedCornerShape(16.dp))
                .inkClick(true) { applyVoice(false) }.padding(vertical = 12.dp),color = Paper,textAlign = TextAlign.Center)
        }
    }

    @Composable
    private fun Choice(label: String, active: Boolean = false, click: () -> Unit) {
        Text(label, Modifier.fillMaxWidth().padding(3.dp).background(Jade.copy(if (active) .17f else .05f),
            RoundedCornerShape(16.dp)).inkClick(true, click).padding(vertical = 12.dp),
            color = if (active) Jade else Ink, textAlign = TextAlign.Center)
    }

    interface CallBack {
        fun showMenuBar()
        fun openChapterList()
        fun onClickReadAloud()
        fun finish()
    }
}
