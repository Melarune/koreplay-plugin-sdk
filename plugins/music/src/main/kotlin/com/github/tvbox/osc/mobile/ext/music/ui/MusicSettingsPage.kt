package com.github.tvbox.osc.mobile.ext.music.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality
import com.github.tvbox.osc.mobile.ext.music.store.DownloadItem
import com.github.tvbox.osc.mobile.ext.music.store.DownloadStatus

/** 设置页（同时作为设置 → 其他 → 音乐的独立 ExtensionPage）。 */
@Composable
internal fun MusicSettingsPage(state: MusicAppState, onBack: () -> Unit) {
    val palette = musicPalette()
    val context = LocalContext.current
    LaunchedEffect(Unit) { state.refreshSettings() }

    var hywApi by remember { mutableStateOf(state.settings.hywApi) }
    var hywKey by remember { mutableStateOf(state.settings.hywKey) }
    var vkeysApi by remember { mutableStateOf(state.settings.vkeysApi) }
    var cyapiApi by remember { mutableStateOf(state.settings.cyapiApi) }
    var kwMobiApi by remember { mutableStateOf(state.settings.kwMobiApi) }
    var importUrl by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }
    val scriptFilePicker = rememberLauncherForActivityResult(PickLxScriptFiles) { uris ->
        if (uris.isNotEmpty()) state.importLxFromUris(context, uris)
    }

    MusicBackdrop(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "返回", onClick = onBack)
                Spacer(Modifier.width(8.dp))
                Text(
                    "音乐设置",
                    color = palette.label,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-1).sp,
                    maxLines = 1,
                )
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    SettingsGroup("播放") {
                        Text("音质", color = palette.label, fontSize = MusicTokens.Body, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Quality.entries.forEach { value ->
                                MusicSelectPill(value.label, state.quality == value, { state.updateQuality(value) })
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Hi-Res / 母带需要音源支持；实际音质以取链结果为准，未达档位时自动降级。",
                            color = palette.tertiary,
                            fontSize = MusicTokens.Tiny,
                        )
                        Spacer(Modifier.height(8.dp))
                        SettingsSwitchRow(
                            title = "锁屏与通知栏控制",
                            subtitle = "开启后显示常驻媒体通知，支持锁屏进度与暂停/切歌；关闭则仅应用内播放",
                            checked = state.mediaSessionEnabled,
                            onCheckedChange = { state.updateMediaSession(it) },
                        )
                    }
                }

                item {
                    SettingsGroup("默认平台") {
                        Text("进入首页与搜索时默认选中的平台", color = palette.secondary, fontSize = MusicTokens.Footnote)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Platform.entries.forEach { platform ->
                                MusicSelectPill(platform.label, state.homePlatform == platform, { state.updateDefaultPlatform(platform) })
                            }
                        }
                    }
                }

                item {
                    SettingsGroup("音源管理") {
                        Text(
                            "默认启用全部 4 个内置音源，可按需单独关闭；取链时所有已启用音源同时并行竞速，首个返回有效直链的音源立即播放。导入的每个 LX 脚本都会追加为独立音源，可单独开关或移除。",
                            color = palette.secondary,
                            fontSize = MusicTokens.Footnote,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        state.audioSources.forEachIndexed { index, source ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            source.name,
                                            color = if (source.hasScript) palette.label else palette.tertiary,
                                            fontSize = MusicTokens.Body,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        MusicTag(source.kindLabel, color = if (source.custom) palette.secondary else null)
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        "${source.platformsLabel} · ${source.detail}",
                                        color = palette.secondary,
                                        fontSize = MusicTokens.Tiny,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        source.description,
                                        color = palette.tertiary,
                                        fontSize = MusicTokens.Tiny,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    val statusFailed = source.status.startsWith("初始化失败")
                                    Text(
                                        source.status,
                                        color = if (statusFailed) Color(0xFFE5534B) else palette.tertiary,
                                        fontSize = MusicTokens.Tiny,
                                        lineHeight = 15.sp,
                                        maxLines = if (statusFailed) 4 else 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val probe = state.sourceProbes[source.id]
                                    if (probe != null) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            probe.displayText,
                                            color = if (probe.ok) palette.accent else Color(0xFFE5534B),
                                            fontSize = MusicTokens.Tiny,
                                            lineHeight = 15.sp,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                MusicPillButton(
                                    text = if (source.id in state.sourceProbing) "检测中…" else "检测",
                                    onClick = { state.probeSource(source.id) },
                                    filled = false,
                                    enabled = source.id !in state.sourceProbing,
                                    height = 28.dp,
                                )
                                if (source.custom) {
                                    Spacer(Modifier.width(6.dp))
                                    MusicPillButton(
                                        text = "移除",
                                        onClick = { state.removeImportedScript(source.id) },
                                        filled = false,
                                        enabled = !state.lxImportBusy,
                                        height = 28.dp,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                MusicSwitch(
                                    checked = source.enabled && source.hasScript,
                                    onCheckedChange = { state.updateSourceEnabled(source.id, it) },
                                    enabled = source.hasScript,
                                )
                            }
                            if (index != state.audioSources.lastIndex) MusicDivider()
                        }
                        Spacer(Modifier.height(8.dp))
                        MusicDivider()
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("运行状态：${state.lxStatusText.ifBlank { "未检查" }}", color = palette.label, fontSize = MusicTokens.Footnote, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(2.dp))
                                Text("LX 运行时在首次取链时按需加载，关闭音源会立即释放对应运行时。", color = palette.tertiary, fontSize = MusicTokens.Tiny)
                            }
                            Spacer(Modifier.width(8.dp))
                            MusicPillButton("重建运行时", onClick = { state.reloadLxNow() }, filled = false, height = 32.dp)
                        }
                        if (state.lxErrors.isNotEmpty() || state.lxLogs.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            MusicDivider()
                            Spacer(Modifier.height(8.dp))
                            if (state.lxErrors.isNotEmpty()) {
                                Text(
                                    "初始化失败详情",
                                    color = Color(0xFFE5534B),
                                    fontSize = MusicTokens.Footnote,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(4.dp))
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.bg)
                                        .border(0.5.dp, Color(0xFFE5534B).copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    state.lxErrors.forEach { error ->
                                        Text(
                                            error,
                                            color = Color(0xFFE5534B),
                                            fontSize = MusicTokens.Tiny,
                                            lineHeight = 16.sp,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            if (state.lxLogs.isNotEmpty()) {
                                Text(
                                    "LX 运行日志（最近 ${state.lxLogs.size} 条，可上下滚动查看完整报错）",
                                    color = palette.secondary,
                                    fontSize = MusicTokens.Footnote,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.bg)
                                        .border(0.5.dp, palette.glassBorder, RoundedCornerShape(10.dp))
                                        .verticalScroll(rememberScrollState())
                                        .padding(10.dp),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        state.lxLogs.forEach { log ->
                                            Text(
                                                log,
                                                color = if (log.startsWith("[error]")) Color(0xFFE5534B) else palette.secondary,
                                                fontSize = 10.sp,
                                                lineHeight = 15.sp,
                                                fontFamily = FontFamily.Monospace,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsGroup("导入 LX 脚本") {
                        Text(
                            "支持洛雪音乐（LX）.js 脚本（单个 ≤2MB），可多选文件或按 URL 导入；每个脚本会作为独立音源加入上方音源管理，可单独开关或移除。",
                            color = palette.secondary,
                            fontSize = MusicTokens.Footnote,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "已导入 ${state.importedScripts.size} 个脚本：${if (state.importedScripts.isEmpty()) "暂无" else state.importedScripts.joinToString("、") { it.displayName() }}",
                            color = palette.label,
                            fontSize = MusicTokens.Footnote,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MusicPillButton(
                                text = if (state.lxImportBusy) "导入中…" else "从文件导入（可多选）",
                                onClick = { scriptFilePicker.launch(Unit) },
                                enabled = !state.lxImportBusy,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        MusicDivider()
                        Spacer(Modifier.height(12.dp))
                        MusicLabeledField(
                            label = "从 URL 导入脚本",
                            value = importUrl,
                            onValueChange = { importUrl = it },
                            placeholder = "https://example.com/lx-music-source.js",
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MusicPillButton(
                                text = if (state.lxImportBusy) "导入中…" else "导入并启用",
                                onClick = { state.importLxFromUrl(importUrl) },
                                filled = false,
                                enabled = !state.lxImportBusy,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("每次导入都会新增一个独立音源", color = palette.tertiary, fontSize = MusicTokens.Tiny)
                        }
                    }
                }

                item {
                    SettingsGroup("下载管理") {
                        val dir = remember { state.downloadDir() }
                        Text(
                            "下载目录：$dir",
                            color = palette.label,
                            fontSize = MusicTokens.Footnote,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "按当前音质「${state.quality.label}」从已启用音源逐个尝试取链下载；文件保存在应用外部私有目录，可在文件管理器中查看。",
                            color = palette.secondary,
                            fontSize = MusicTokens.Tiny,
                            lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (state.downloads.isEmpty()) {
                            Text(
                                "暂无下载任务：在歌曲行或播放页点击「下载」即可开始。",
                                color = palette.tertiary,
                                fontSize = MusicTokens.Tiny,
                            )
                        } else {
                            state.downloads.take(12).forEachIndexed { index, item ->
                                DownloadTaskRow(
                                    item = item,
                                    onCancel = { state.cancelDownload(item.key) },
                                    onRetry = { state.downloadSong(item.song) },
                                )
                                if (index != minOf(state.downloads.size, 12) - 1) MusicDivider()
                            }
                        }
                    }
                }

                item {
                    SettingsGroup("高级取链配置") {
                        SettingsSwitchRow(
                            title = "启用内置直连兜底",
                            subtitle = "默认关闭。开启后并行加入 HYW、vkeys、收集聚合、酷我官方、网易官方、咪咕官方等内置直连接口；关闭时仅使用上方已启用的音源（LX/API）取链",
                            checked = state.directEnabled,
                            onCheckedChange = { state.updateDirectEnabled(it) },
                        )
                        Spacer(Modifier.height(4.dp))
                        MusicDivider()
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().rowClick { showAdvanced = !showAdvanced },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("内置直连兜底接口", color = palette.label, fontSize = MusicTokens.Body, fontWeight = FontWeight.SemiBold)
                                Text("与启用的音源同时参与并行竞速；内置值来自原参考网页，可替换为自己部署的接口", color = palette.secondary, fontSize = MusicTokens.Tiny)
                            }
                            Text(if (showAdvanced) "收起" else "展开", color = palette.accent, fontSize = MusicTokens.Footnote, fontWeight = FontWeight.SemiBold)
                        }
                        if (showAdvanced) {
                            Spacer(Modifier.height(12.dp))
                            MusicLabeledField("HYW 公益接口", hywApi, { hywApi = it }, "http://103.79.184.97/api/music/url")
                            Spacer(Modifier.height(10.dp))
                            MusicLabeledField("HYW 卡密（X-Card-Key）", hywKey, { hywKey = it }, "6C1F-53W0-GRKI-EVFG")
                            Spacer(Modifier.height(10.dp))
                            MusicLabeledField("vkeys 腾讯直链接口", vkeysApi, { vkeysApi = it }, "https://api.vkeys.cn/music/tencent/song/link")
                            Spacer(Modifier.height(10.dp))
                            MusicLabeledField("收集聚合 cyapi 接口（含 apikey）", cyapiApi, { cyapiApi = it }, "https://cyapi.top/API/qq_music.php?...", maxLines = 3, singleLine = false)
                            Spacer(Modifier.height(10.dp))
                            MusicLabeledField("酷我 mobi 接口", kwMobiApi, { kwMobiApi = it }, "http://nmobi.kuwo.cn/mobi.s?...", maxLines = 3, singleLine = false)
                            Spacer(Modifier.height(10.dp))
                            SettingsSwitchRow(
                                title = "网易云官方取链",
                                subtitle = "仅免费曲目可用；关闭后网易云不再尝试内置直连兜底",
                                checked = state.wyOfficial,
                                onCheckedChange = { state.updateWyOfficial(it) },
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MusicPillButton("保存取链配置", onClick = {
                                    val settings = state.settings
                                    settings.hywApi = hywApi
                                    settings.hywKey = hywKey
                                    settings.vkeysApi = vkeysApi
                                    settings.cyapiApi = cyapiApi
                                    settings.kwMobiApi = kwMobiApi
                                    state.notify("取链配置已保存")
                                })
                                Spacer(Modifier.width(10.dp))
                                MusicPillButton("恢复默认", onClick = {
                                    state.resetResolverDefaults()
                                    val settings = state.settings
                                    hywApi = settings.hywApi
                                    hywKey = settings.hywKey
                                    vkeysApi = settings.vkeysApi
                                    cyapiApi = settings.cyapiApi
                                    kwMobiApi = settings.kwMobiApi
                                }, filled = false)
                            }
                        }
                    }
                }

                item {
                    MusicCard(Modifier.fillMaxWidth()) {
                        Column {
                            Text("说明", color = palette.label, fontSize = MusicTokens.Subhead, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "音频内容来自第三方公开接口，仅供学习交流，请支持正版。插件不新增系统权限与前台服务，后台播放依赖进程存活与已授予的通知权限。",
                                color = palette.secondary,
                                fontSize = MusicTokens.Tiny,
                                lineHeight = 16.sp,
                                textAlign = TextAlign.Start,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

/**
 * 自带的「选择一个或多个文件」契约。
 * 不使用宿主 ActivityResultContracts.GetMultipleContents：不同宿主打包的 androidx.activity 版本里
 * 该契约可能不可实例化（InstantiationError 导致进入设置页即闪退）。
 */
private object PickLxScriptFiles : ActivityResultContract<Unit, List<Uri>>() {
    override fun createIntent(context: Context, input: Unit): Intent =
        Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        val clip = intent.clipData
        if (clip != null && clip.itemCount > 0) {
            return (0 until clip.itemCount).mapNotNull { index -> clip.getItemAt(index).uri }
        }
        return listOfNotNull(intent.data)
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    val palette = musicPalette()
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            color = palette.secondary,
            fontSize = MusicTokens.Footnote,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        MusicCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = musicPalette()
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.label, fontSize = MusicTokens.Body, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = palette.secondary, fontSize = MusicTokens.Tiny)
        }
        Spacer(Modifier.width(10.dp))
        MusicSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DownloadTaskRow(
    item: DownloadItem,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val palette = musicPalette()
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    color = palette.label,
                    fontSize = MusicTokens.Footnote,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    downloadStatusText(item),
                    color = if (item.status == DownloadStatus.FAILED) Color(0xFFE5534B) else palette.secondary,
                    fontSize = MusicTokens.Tiny,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (item.status == DownloadStatus.RESOLVING || item.status == DownloadStatus.DOWNLOADING) {
                MusicPillButton("取消", onClick = onCancel, filled = false, height = 26.dp)
            } else if (item.status == DownloadStatus.FAILED || item.status == DownloadStatus.CANCELLED) {
                MusicPillButton("重试", onClick = onRetry, filled = false, height = 26.dp)
            }
        }
        if (item.status == DownloadStatus.DOWNLOADING) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.tertiary.copy(alpha = 0.25f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(item.progress.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.accent),
                )
            }
        }
    }
}

private fun downloadStatusText(item: DownloadItem): String = when (item.status) {
    DownloadStatus.RESOLVING -> "正在从音源取链…"
    DownloadStatus.DOWNLOADING -> "下载中 ${(item.progress * 100).toInt()}% · ${item.error.ifBlank { item.qualityLabel }}"
    DownloadStatus.DONE -> "已完成 · ${item.qualityLabel} · ${formatBytes(item.bytes)} · ${item.path}"
    DownloadStatus.FAILED -> "失败 · ${item.error}"
    DownloadStatus.CANCELLED -> "已取消"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
