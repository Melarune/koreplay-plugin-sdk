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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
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

private val SOURCE_OK = Color(0xFF34C759)
private val SOURCE_OK_DARK = Color(0xFF30D158)
private val SOURCE_FAIL = Color(0xFFD70015)
private val SOURCE_FAIL_DARK = Color(0xFFFF6961)
private val SOURCE_TESTING = Color(0xFF007AFF)
private val SOURCE_TESTING_DARK = Color(0xFF64D2FF)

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
    var showAdvanced by remember { mutableStateOf(false) }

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

                item { SourceManagementSection(state, context) }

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
                            "在歌曲行或播放页点「下载」选择音质后，从已启用音源逐个尝试取链下载；文件写入公共下载目录 /Download/Music，可在文件管理器中直接查看。",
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

// ---------------------------------------------------------------- 音源管理（参考网页样式）

private enum class ChipTone { IDLE, OK, FAIL, TESTING }

@Composable
private fun SourceManagementSection(state: MusicAppState, context: Context) {
    val palette = musicPalette()
    var editingId by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<Triple<String, List<Platform>, String?>?>(null) }
    val scriptFilePicker = rememberLauncherForActivityResult(PickLxScriptFiles) { uris ->
        if (uris.isNotEmpty()) {
            val (name, platforms, replaceId) = pendingImport ?: Triple("", emptyList(), null)
            state.importLxFromUris(
                context,
                uris,
                name = name,
                platforms = platforms.ifEmpty { null },
                replaceId = replaceId,
            )
        }
        pendingImport = null
    }

    MusicCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Text("音源管理", color = palette.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text("可添加多个 · 指定平台 · 支持本地 JS", color = palette.tertiary, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            MusicDivider()

            state.audioSources.forEachIndexed { index, source ->
                SourceCard(
                    source = source,
                    canMoveUp = index > 0,
                    probing = source.id in state.sourceProbing,
                    probe = state.sourceProbes[source.id],
                    onToggle = { state.updateSourceEnabled(source.id, it) },
                    onProbe = { state.probeSource(source.id) },
                    onEdit = { editingId = source.id },
                    onDelete = { state.removeImportedScript(source.id) },
                    onMoveUp = { state.moveSourceUp(source.id) },
                )
                if (index != state.audioSources.lastIndex) MusicDivider()
            }

            SourceDiagnostics(state)
            MusicDivider()
            SourceAddPanel(
                state = state,
                onPickLocal = { name, platforms, replaceId ->
                    pendingImport = Triple(name, platforms, replaceId)
                    scriptFilePicker.launch(Unit)
                },
            )
        }
    }

    editingId?.let { id ->
        val source = state.audioSources.firstOrNull { it.id == id }
        if (source != null) {
            SourceEditorSheet(
                state = state,
                source = source,
                onDismiss = { editingId = null },
                onPickLocal = { name, platforms, replaceId ->
                    pendingImport = Triple(name, platforms, replaceId)
                    scriptFilePicker.launch(Unit)
                },
                onSaved = { editingId = null },
            )
        } else {
            LaunchedEffect(Unit) { editingId = null }
        }
    }
}

@Composable
private fun SourceCard(
    source: AudioSourceUiState,
    canMoveUp: Boolean,
    probing: Boolean,
    probe: com.github.tvbox.osc.mobile.ext.music.resolver.SourceProbeResult?,
    onToggle: (Boolean) -> Unit,
    onProbe: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
) {
    val palette = musicPalette()
    val dark = palette.dark
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Column(Modifier.weight(0.62f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceSwitch(checked = source.enabled && source.hasScript, enabled = source.hasScript, onCheckedChange = onToggle)
                Spacer(Modifier.width(10.dp))
                Text(
                    source.name,
                    color = if (source.enabled && source.hasScript) palette.label else palette.tertiary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                source.platforms.forEach { platform ->
                    val tone = when {
                        probing -> ChipTone.TESTING
                        probe != null && probe.platform == platform -> if (probe.ok) ChipTone.OK else ChipTone.FAIL
                        else ->ChipTone.IDLE
                    }
                    SourceChip(platformShort(platform), tone)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceActionButton("编辑", onClick = onEdit)
                SourceActionButton(if (probing) "测试中" else "测试", primary = true, enabled = !probing, onClick = onProbe)
                if (source.custom) SourceActionButton("删除", danger = true, onClick = onDelete)
                if (canMoveUp) SourceActionButton("上移", onClick = onMoveUp)
            }
            val failed = source.status.startsWith("初始化失败") || probe != null && !probe.ok
            if (failed) {
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        source.status.startsWith("初始化失败") -> source.status
                        probe != null -> probe.displayText
                        else -> ""
                    },
                    color = if (dark) SOURCE_FAIL_DARK else SOURCE_FAIL,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(0.38f), horizontalAlignment = Alignment.End) {
            val tone = when {
                probing -> ChipTone.TESTING
                probe != null -> if (probe.ok) ChipTone.OK else ChipTone.FAIL
                else -> ChipTone.IDLE
            }
            val text = when {
                probing -> "测试中…"
                probe != null -> if (probe.ok) "检测通过" else "检测失败"
                else -> "未测"
            }
            SourceChip(text, tone)
            Spacer(Modifier.height(4.dp))
            val statusTone = when {
                source.status == "运行中" -> ChipTone.OK
                source.status.startsWith("初始化失败") -> ChipTone.FAIL
                !source.enabled -> ChipTone.IDLE
                else -> ChipTone.IDLE
            }
            val statusText = when {
                source.status == "运行中" -> "运行中"
                source.status.startsWith("初始化失败") -> "初始化失败"
                !source.enabled -> "已关闭"
                source.kindLabel == "API 接口" -> "API"
                else -> "已启用"
            }
            SourceChip(statusText, statusTone)
        }
    }
}

@Composable
private fun SourceSwitch(checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = musicPalette()
    val dark = palette.dark
    val active = if (dark) SOURCE_OK_DARK else SOURCE_OK
    val track = when {
        !enabled -> palette.fillStrong
        checked -> active
        else -> palette.fillStrong
    }
    Box(
        Modifier
            .size(width = 42.dp, height = 26.dp)
            .musicClick(enabled = enabled, pressed = 0.96f, onClick = { onCheckedChange(!checked) })
            .clip(RoundedCornerShape(13.dp))
            .background(track),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .padding(start = 2.dp)
                .size(22.dp)
                .shadow(2.dp, RoundedCornerShape(11.dp))
                .clip(RoundedCornerShape(11.dp))
                .background(if (enabled) Color.White else Color.White.copy(alpha = 0.7f)),
        )
    }
}

@Composable
private fun SourceChip(text: String, tone: ChipTone) {
    val palette = musicPalette()
    val dark = palette.dark
    val fg: Color
    val bg: Color
    when (tone) {
        ChipTone.OK -> {
            fg = if (dark) SOURCE_OK_DARK else Color(0xFF1A9E42)
            bg = fg.copy(alpha = if (dark) 0.22f else 0.16f)
        }
        ChipTone.FAIL -> {
            fg = if (dark) SOURCE_FAIL_DARK else SOURCE_FAIL
            bg = fg.copy(alpha = if (dark) 0.22f else 0.12f)
        }
        ChipTone.TESTING -> {
            fg = if (dark) SOURCE_TESTING_DARK else SOURCE_TESTING
            bg = fg.copy(alpha = if (dark) 0.22f else 0.12f)
        }
        ChipTone.IDLE -> {
            fg = palette.secondary
            bg = palette.fill
        }
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, color = fg, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SourceActionButton(
    text: String,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = musicPalette()
    val bg = when {
        !enabled -> palette.fill
        primary -> palette.accent
        else -> palette.fill
    }
    val fg = when {
        !enabled -> palette.tertiary
        primary -> palette.onAccent
        danger -> palette.accent
        else -> palette.label
    }
    Box(
        Modifier
            .height(28.dp)
            .musicClick(enabled = enabled, pressed = 0.95f, onClick = onClick)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun SourceDiagnostics(state: MusicAppState) {
    val palette = musicPalette()
    var expanded by remember { mutableStateOf(false) }
    val hasErrors = state.lxErrors.isNotEmpty()
    LaunchedEffect(hasErrors) { if (hasErrors) expanded = true }
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().rowClick { expanded = !expanded },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "LX 运行诊断",
                color = if (hasErrors) Color(0xFFE5534B) else palette.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "运行状态：${state.lxStatusText.ifBlank { "未检查" }}",
                color = palette.tertiary,
                fontSize = MusicTokens.Tiny,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        SourceActionButton("重建运行时", onClick = { state.reloadLxNow() })
        Spacer(Modifier.width(6.dp))
        Text(if (expanded) "收起" else "展开", color = palette.accent, fontSize = 12.sp)
    }
    if (expanded) {
        Spacer(Modifier.height(8.dp))
        Text(
            "LX 运行时在首次取链时按需加载，关闭音源会立即释放对应运行时。",
            color = palette.tertiary,
            fontSize = MusicTokens.Tiny,
        )
        if (state.lxErrors.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("初始化失败详情", color = Color(0xFFE5534B), fontSize = MusicTokens.Footnote, fontWeight = FontWeight.SemiBold)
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
                    Text(error, color = Color(0xFFE5534B), fontSize = MusicTokens.Tiny, lineHeight = 15.sp)
                }
            }
        }
        if (state.lxLogs.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "LX 运行日志（最近 ${state.lxLogs.size} 条，可上下滚动）",
                color = palette.secondary,
                fontSize = MusicTokens.Footnote,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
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

@Composable
private fun SourceAddPanel(
    state: MusicAppState,
    onPickLocal: (String, List<Platform>, String?) -> Unit,
) {
    val palette = musicPalette()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var platforms by remember { mutableStateOf(listOf(Platform.QQ)) }
    Spacer(Modifier.height(14.dp))
    Text("添加音源", color = palette.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    SourceField(name, { name = it }, "名称，如：星河入梦 / 松间听雨 / 我的源")
    Spacer(Modifier.height(8.dp))
    Text("对接平台（可多选）", color = palette.secondary, fontSize = 12.sp)
    Spacer(Modifier.height(4.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Platform.entries.forEach { platform ->
            PlatformCheckChip(
                label = platformShort(platform),
                checked = platform in platforms,
                onClick = {
                    platforms = if (platform in platforms) platforms - platform else platforms + platform
                },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    SourceField(url, { url = it }, "JS 在线地址 https://…/xxx.js")
    Spacer(Modifier.height(6.dp))
    Text("在线 URL 拉取，或从本地选择 .js 音源文件", color = palette.tertiary, fontSize = 11.sp)
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SourceActionButton(
            text = if (state.lxImportBusy) "导入中…" else "在线导入",
            primary = true,
            enabled = !state.lxImportBusy && url.isNotBlank(),
            onClick = {
                state.importLxFromUrl(url, name = name, platforms = platforms)
                name = ""
                url = ""
            },
        )
        SourceActionButton(
            text = "本地文件",
            enabled = !state.lxImportBusy,
            onClick = {
                onPickLocal(name.trim(), platforms, null)
                name = ""
                url = ""
            },
        )
    }
}

@Composable
private fun SourceField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    maxLines: Int = 1,
) {
    val palette = musicPalette()
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.fill)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = maxLines == 1,
            maxLines = maxLines,
            textStyle = TextStyle(color = palette.label, fontSize = 14.sp),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, color = palette.tertiary, fontSize = 13.sp, maxLines = 1)
                    inner()
                }
            },
        )
    }
}

@Composable
private fun PlatformCheckChip(label: String, checked: Boolean, onClick: () -> Unit) {
    val palette = musicPalette()
    Row(
        Modifier
            .musicClick(pressed = 0.95f, onClick = onClick)
            .clip(RoundedCornerShape(8.dp))
            .background(if (checked) palette.accentSoft else palette.fill)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(15.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (checked) palette.accent else palette.fillStrong)
                .border(0.5.dp, if (checked) palette.accent else palette.tertiary, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(Icons.Rounded.Check, null, tint = palette.onAccent, modifier = Modifier.size(11.dp))
            }
        }
        Spacer(Modifier.width(5.dp))
        Text(label, color = if (checked) palette.label else palette.secondary, fontSize = 13.sp)
    }
}

/** 音源编辑面板：修改名称、对接平台，导入音源还可按 URL / 本地文件替换脚本。 */
@Composable
private fun SourceEditorSheet(
    state: MusicAppState,
    source: AudioSourceUiState,
    onDismiss: () -> Unit,
    onPickLocal: (String, List<Platform>, String?) -> Unit,
    onSaved: () -> Unit,
) {
    val palette = musicPalette()
    var name by remember(source.id) { mutableStateOf(source.name) }
    var platforms by remember(source.id) { mutableStateOf(source.platforms) }
    var replaceUrl by remember(source.id) { mutableStateOf("") }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .musicClick(pressed = 1f, onClick = onDismiss)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        MusicCard(Modifier.fillMaxWidth().musicClick(pressed = 1f, onClick = {})) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("编辑音源", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("完成", color = palette.accent, fontSize = 14.sp, modifier = Modifier.musicClick(pressed = 0.94f, onClick = onDismiss).padding(4.dp))
                }
                Spacer(Modifier.height(10.dp))
                MusicLabeledField("名称", name, { name = it }, source.name)
                Spacer(Modifier.height(10.dp))
                Text("对接平台（可多选）", color = palette.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Platform.entries.forEach { platform ->
                        PlatformCheckChip(
                            label = platformShort(platform),
                            checked = platform in platforms,
                            onClick = {
                                platforms = if (platform in platforms) platforms - platform else platforms + platform
                            },
                        )
                    }
                }
                if (source.custom) {
                    Spacer(Modifier.height(12.dp))
                    MusicDivider()
                    Spacer(Modifier.height(10.dp))
                    Text("替换脚本（可选）", color = palette.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    SourceField(replaceUrl, { replaceUrl = it }, "新 JS 在线地址 https://…/xxx.js")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SourceActionButton(
                            "按地址更新",
                            primary = true,
                            enabled = replaceUrl.isNotBlank() && !state.lxImportBusy,
                            onClick = {
                                state.importLxFromUrl(replaceUrl, name = name, platforms = platforms, replaceId = source.id)
                                onSaved()
                            },
                        )
                        SourceActionButton(
                            "从本地文件更新",
                            enabled = !state.lxImportBusy,
                            onClick = {
                                onPickLocal(name.trim(), platforms, source.id)
                                onSaved()
                            },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SourceActionButton(
                        "保存",
                        primary = true,
                        onClick = {
                            state.updateSourceMeta(source.id, name, platforms)
                            onSaved()
                        },
                    )
                    SourceActionButton("取消", onClick = onDismiss)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 其它设置组件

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
