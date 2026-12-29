package io.legado.app.model

import android.content.Context
import io.legado.app.R
import io.legado.app.constant.IntentAction
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.help.CacheManager
import io.legado.app.help.IntentData
import io.legado.app.service.CheckSourceService
import io.legado.app.utils.startService
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import splitties.init.appCtx

object CheckSource {
    var keyword = "我的"

    data class Progress(val running: Boolean = false, val message: String = "",
        val results: Map<String, String> = emptyMap())
    private val mutableProgress = MutableStateFlow(Progress())
    val progress = mutableProgress.asStateFlow()

    fun reportProgress(message: String) {
        mutableProgress.update { it.copy(running = true, message = message) }
    }

    fun reportSourceResult(url: String, result: String) {
        mutableProgress.update {
            if (it.running) it.copy(results = it.results + (url to result)) else it
        }
    }

    fun finishProgress() {
        mutableProgress.update {
            if (it.running) it.copy(running = false, message = "校验已结束，可按失效分组查看结果",
                results = it.results.mapValues { (_, result) -> if (result == "校验中") "校验未完成" else result })
            else it
        }
    }

    fun clearProgress() {
        mutableProgress.update { if (it.running) it else Progress() }
    }

    //校验设置
    var timeout = CacheManager.getLong("checkSourceTimeout") ?: 180000L
    var checkSearch = CacheManager.get("checkSearch")?.toBoolean() ?: true
    var checkDiscovery = CacheManager.get("checkDiscovery")?.toBoolean() ?: true
    var checkInfo = CacheManager.get("checkInfo")?.toBoolean() ?: true
    var checkCategory = CacheManager.get("checkCategory")?.toBoolean() ?: true
    var checkContent = CacheManager.get("checkContent")?.toBoolean() ?: true
    val summary get() = upSummary()

    @Synchronized
    fun start(context: Context, sources: List<BookSourcePart>) {
        if (sources.isEmpty()) return
        if (progress.value.running) {
            context.toastOnUi("已有书源在校验，请等待完成")
            return
        }
        val selectedIds = sources.map { it.bookSourceUrl }.distinct()
        mutableProgress.value = Progress(true, "准备校验 ${selectedIds.size} 个书源…")
        IntentData.put("checkSourceSelectedIds", selectedIds)
        try {
            context.startService<CheckSourceService> { action = IntentAction.start }
        } catch (e: Exception) {
            mutableProgress.value = Progress(false, "校验启动失败")
            throw e
        }
    }

    fun stop(context: Context) {
        context.startService<CheckSourceService> {
            action = IntentAction.stop
        }
    }

    fun resume(context: Context) {
        context.startService<CheckSourceService> {
            action = IntentAction.resume
        }
    }

    fun putConfig() {
        CacheManager.put("checkSourceTimeout", timeout)
        CacheManager.put("checkSearch", checkSearch)
        CacheManager.put("checkDiscovery", checkDiscovery)
        CacheManager.put("checkInfo", checkInfo)
        CacheManager.put("checkCategory", checkCategory)
        CacheManager.put("checkContent", checkContent)
    }

    private fun upSummary(): String {
        var checkItem = ""
        if (checkSearch) checkItem = "$checkItem ${appCtx.getString(R.string.search)}"
        if (checkDiscovery) checkItem = "$checkItem ${appCtx.getString(R.string.discovery)}"
        if (checkInfo) checkItem = "$checkItem ${appCtx.getString(R.string.source_tab_info)}"
        if (checkCategory) checkItem = "$checkItem ${appCtx.getString(R.string.chapter_list)}"
        if (checkContent) checkItem = "$checkItem ${appCtx.getString(R.string.main_body)}"
        return appCtx.getString(
            R.string.check_source_config_summary,
            (timeout / 1000).toString(),
            checkItem
        )
    }
}