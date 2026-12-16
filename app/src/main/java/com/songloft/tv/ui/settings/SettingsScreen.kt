package com.songloft.tv.ui.settings

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.songloft.tv.util.AppText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.songloft.tv.domain.KeyMapping
import com.songloft.tv.util.LocalFontScale
import com.songloft.tv.util.FontScalePreset
import com.songloft.tv.util.AppText
import com.songloft.tv.util.applyFontScale
import com.songloft.tv.domain.KeyMappingManager
import com.songloft.tv.domain.MappingTarget
import com.songloft.tv.ui.components.HelpDialog
import com.songloft.tv.ui.components.generateQrBitmap
import com.songloft.tv.ui.navigation.LocalPageScrollBridge
import com.songloft.tv.ui.navigation.LocalTabBarBridge
import com.songloft.tv.ui.theme.SelectedFocusBorder
import com.songloft.tv.ui.theme.seedColorFor
import com.songloft.tv.ui.update.UpdateViewModel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    onConfigureServer: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val topFocus = remember { FocusRequester() }
    val logoutFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    var backButtonHasFocus by remember { mutableStateOf(false) }
    val bridge = LocalTabBarBridge.current
    val scope = rememberCoroutineScope()

    // 注册全局「返回顶部/返回底部」回调（由 MainActivity 拦截自定义按键后调用）：
    // 顶部 = 聚焦顶部返回按钮并滚回页面顶部；底部 = 聚焦最下方的退出登录按钮
    val pageScrollBridge = LocalPageScrollBridge.current
    DisposableEffect(Unit) {
        pageScrollBridge.scrollToTop = {
            scope.launch {
                runCatching { topFocus.requestFocus() }
                scrollState.animateScrollTo(0)
            }
        }
        pageScrollBridge.scrollToBottom = {
            scope.launch {
                runCatching { logoutFocus.requestFocus() }
                scrollState.animateScrollTo(scrollState.maxValue)
            }
        }
        onDispose {
            pageScrollBridge.scrollToTop = null
            pageScrollBridge.scrollToBottom = null
        }
    }

    // 缓存占用心跳：仅设置页处于前台可见期间轮询，离开页面即停止
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.cacheUsageTicker.collect {
                viewModel.refreshPlayCacheUsage()
                viewModel.refreshOfflineCacheUsage()
            }
        }
    }

    // 焦点已在返回按钮且页面在顶部时禁用，「返回键」穿透到外层 BackHandler 直接返回上一级
    BackHandler(
        enabled = bridge?.hasFocus != true && !(backButtonHasFocus && scrollState.value == 0)
    ) {
        if (scrollState.value > 0) {
            scope.launch {
                runCatching { topFocus.requestFocus() }
                scrollState.animateScrollTo(0)
            }
        } else {
            scope.launch {
                runCatching { topFocus.requestFocus() }
            }
        }
    }

    LaunchedEffect(Unit) { runCatching { topFocus.requestFocus() } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 48.dp, vertical = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack, focusRequester = topFocus, onFocusChanged = { backButtonHasFocus = it })
            Spacer(Modifier.width(16.dp))
            Text(
                text = "设置",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("主题模式") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ThemeOption("跟随系统", 0, uiState.themeMode) { viewModel.setThemeMode(0) }
                ThemeOption("浅色", 1, uiState.themeMode) { viewModel.setThemeMode(1) }
                ThemeOption("深色", 2, uiState.themeMode) { viewModel.setThemeMode(2) }
                ThemeOption("暗夜", 3, uiState.themeMode) { viewModel.setThemeMode(3) }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("主题色调") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ThemeColorOption("黛青蓝", "indigo", uiState.themeColor) { viewModel.setThemeColor("indigo") }
                ThemeColorOption("薄荷绿", "emerald", uiState.themeColor) { viewModel.setThemeColor("emerald") }
                ThemeColorOption("珊瑚粉", "sakura", uiState.themeColor) { viewModel.setThemeColor("sakura") }
                ThemeColorOption("蜜橘橙", "honey", uiState.themeColor) { viewModel.setThemeColor("honey") }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("服务器") {
            SettingsItem(
                label = "当前服务器",
                value = uiState.serverUrl.ifEmpty { "未配置" }
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("音频格式（服务端转码，视频/多音轨文件不受影响）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QualityOption("原始", "", uiState.audioQuality) { viewModel.setAudioQuality("") }
                QualityOption("MP3", "mp3", uiState.audioQuality) { viewModel.setAudioQuality("mp3") }
                QualityOption("FLAC", "flac", uiState.audioQuality) { viewModel.setAudioQuality("flac") }
            }
        }

        Spacer(Modifier.height(24.dp))

        // 预转码设置（仅当启用 MP3 转码时才允许开启）
        val canEnablePreTranscode = uiState.audioQuality == "mp3"
        if (canEnablePreTranscode) {
            SettingsSection("播放优化 - 预转码") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var preTranscodeEnabled by remember(uiState.preTranscodeEnabled) { 
                        mutableStateOf(uiState.preTranscodeEnabled) 
                    }
                    
                    OptionChip(
                        label = if (preTranscodeEnabled) "已启用" else "未启用",
                        isSelected = preTranscodeEnabled,
                        onClick = {
                            viewModel.setPreTranscodeEnabled(!preTranscodeEnabled)
                            preTranscodeEnabled = !preTranscodeEnabled
                        }
                    )
                    
                    Text(
                        text = "提前预转码下一首歌曲",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("播放缓存（已播歌曲自动缓存）") {
            CacheSizeRow(
                cacheMb = uiState.playCacheMb,
                onStep = { delta ->
                    viewModel.setPlayCacheMb((uiState.playCacheMb + delta).coerceIn(CACHE_SIZE_MIN, CACHE_SIZE_MAX))
                },
                onReset = { viewModel.setPlayCacheMb(CACHE_SIZE_DEFAULT) }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "未播放时修改立即生效，播放中将于下次播放生效；设为 0 即关闭并清空缓存；更换服务器后自动清空",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "当前占用：${formatBytes(uiState.playCacheUsageBytes)}",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )
                OptionChip(
                    label = "清除缓存",
                    isSelected = false,
                    onClick = { viewModel.clearPlayCache() }
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("本机下载缓存（离线可播）") {
            // 上限行沿用播放缓存 CacheSizeRow 的卡片样式：左标题 + 提示，右当前值 + 恢复默认
            OfflineLimitRow(
                label = "歌曲数上限",
                hint = "左右键调节，0 为不限",
                valueText = if (uiState.offlineCacheMaxSongs <= 0) "不限" else "${uiState.offlineCacheMaxSongs} 首",
                onStep = { delta ->
                    viewModel.setOfflineCacheMaxSongs(
                        stepCycle(OFFLINE_MAX_SONGS_OPTIONS, uiState.offlineCacheMaxSongs, delta)
                    )
                },
                onReset = { viewModel.setOfflineCacheMaxSongs(0) }
            )
            Spacer(Modifier.height(8.dp))
            OfflineLimitRow(
                label = "容量上限",
                hint = "左右键调节，0 为不限",
                valueText = formatOfflineLimitMb(uiState.offlineCacheMaxMb),
                onStep = { delta ->
                    viewModel.setOfflineCacheMaxMb(
                        stepCycle(OFFLINE_MAX_MB_OPTIONS, uiState.offlineCacheMaxMb, delta)
                    )
                },
                onReset = { viewModel.setOfflineCacheMaxMb(0) }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "两个上限先到哪个就停；已缓存歌曲在播放时优先读本地文件。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "当前占用：${uiState.offlineCacheCount} 首 / ${formatBytes(uiState.offlineCacheBytes)}",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )
                OptionChip(
                    label = "清空本机缓存",
                    isSelected = false,
                    onClick = { viewModel.clearOfflineCache() }
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("背景播放（退出应用后继续播放）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("是", uiState.backgroundPlayback) { viewModel.setBackgroundPlayback(true) }
                OptionChip("否", !uiState.backgroundPlayback) { viewModel.setBackgroundPlayback(false) }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("开机自动续播（启动后接着上次进度播放）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("是", uiState.autoResumeOnLaunch) { viewModel.setAutoResumeOnLaunch(true) }
                OptionChip("否", !uiState.autoResumeOnLaunch) { viewModel.setAutoResumeOnLaunch(false) }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("自动进入播放器（启动时存在播放中歌曲直接进入全屏播放器）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("是", uiState.autoOpenPlayerOnLaunch) { viewModel.setAutoOpenPlayerOnLaunch(true) }
                OptionChip("否", !uiState.autoOpenPlayerOnLaunch) { viewModel.setAutoOpenPlayerOnLaunch(false) }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("播放器控制栏常驻（开启后底部功能菜单不自动隐藏）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("是", uiState.playerControlsPersistent) { viewModel.setPlayerControlsPersistent(true) }
                OptionChip("否", !uiState.playerControlsPersistent) { viewModel.setPlayerControlsPersistent(false) }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("熄屏屏保（播放中长时间无操作时，以歌词画面保持显示）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("关闭", uiState.screensaverTimeoutMinutes == 0) { viewModel.setScreensaverTimeoutMinutes(0) }
                OptionChip("3 分钟", uiState.screensaverTimeoutMinutes == 3) { viewModel.setScreensaverTimeoutMinutes(3) }
                OptionChip("5 分钟", uiState.screensaverTimeoutMinutes == 5) { viewModel.setScreensaverTimeoutMinutes(5) }
                OptionChip("10 分钟", uiState.screensaverTimeoutMinutes == 10) { viewModel.setScreensaverTimeoutMinutes(10) }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("使用自定义键盘（关闭后使用系统键盘输入）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("是", uiState.useCustomKeyboard) { viewModel.setUseCustomKeyboard(true) }
                OptionChip("否", !uiState.useCustomKeyboard) { viewModel.setUseCustomKeyboard(false) }
            }
        }

        Spacer(Modifier.height(24.dp))

        var showKeyMappingDialog by remember { mutableStateOf(false) }
        SettingsSection("按键设置（自定义遥控器按键映射）") {
            SettingsItem(
                label = "自定义按键",
                value = "配置上 / 下 / 左 / 右 / 返回 / 确认",
                onClick = { showKeyMappingDialog = true }
            )
        }
        if (showKeyMappingDialog) {
            KeyMappingDialog(
                keyMapping = uiState.keyMapping,
                onSetMapping = viewModel::setKeyMapping,
                onReset = viewModel::resetKeyMapping,
                onDismiss = { showKeyMappingDialog = false }
            )
        }

        Spacer(Modifier.height(24.dp))

        val sleepSuffix = when {
            uiState.sleepTimerRemaining > 0 -> "（剩余 ${uiState.sleepTimerRemaining} 分钟）"
            uiState.sleepAfterSongsRemaining > 0 -> "（剩余 ${uiState.sleepAfterSongsRemaining} 首）"
            else -> ""
        }
        SettingsSection("睡眠定时$sleepSuffix") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OptionChip("关闭", uiState.sleepTimerMinutes == 0 && uiState.sleepAfterSongs == 0) { viewModel.setSleepTimer(0) }
                    OptionChip("30 分钟", uiState.sleepTimerMinutes == 30) { viewModel.setSleepTimer(30) }
                    OptionChip("60 分钟", uiState.sleepTimerMinutes == 60) { viewModel.setSleepTimer(60) }
                    OptionChip("90 分钟", uiState.sleepTimerMinutes == 90) { viewModel.setSleepTimer(90) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OptionChip("播完本首", uiState.sleepAfterSongs == 1) { viewModel.setSleepAfterSongs(1) }
                    OptionChip("播完 3 首", uiState.sleepAfterSongs == 3) { viewModel.setSleepAfterSongs(3) }
                    OptionChip("播完 5 首", uiState.sleepAfterSongs == 5) { viewModel.setSleepAfterSongs(5) }
                    OptionChip("播完 10 首", uiState.sleepAfterSongs == 10) { viewModel.setSleepAfterSongs(10) }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("音效开关（音效 + 均衡器，开启后可在播放器界面调节）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("开启", uiState.eqEnabled || uiState.sfxEnabled) { viewModel.setSoundEnabled(true) }
                OptionChip("关闭", !uiState.eqEnabled && !uiState.sfxEnabled) { viewModel.setSoundEnabled(false) }
            }
        }
        if (uiState.soundUnsupportedNotice) {
            UnsupportedDialog(
                title = "当前设备不支持音效",
                message = "音效功能未开启，播放器不会显示音效按钮。",
                onDismiss = { viewModel.dismissSoundUnsupportedNotice() }
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("歌词样式") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("跟随主题色", uiState.lyricHighlightColor == 2) { viewModel.setLyricHighlightColor(2) }
                OptionChip("白色", uiState.lyricHighlightColor == 1) { viewModel.setLyricHighlightColor(1) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionChip("左对齐", uiState.lyricAlignment == 0) { viewModel.setLyricAlignment(0) }
                OptionChip("居中", uiState.lyricAlignment == 1) { viewModel.setLyricAlignment(1) }
            }
            Spacer(Modifier.height(12.dp))
            LyricSizeRow(
                fontSize = uiState.lyricFontSize,
                onStep = { delta ->
                    viewModel.setLyricFontSize((uiState.lyricFontSize + delta).coerceIn(LYRIC_SIZE_MIN, LYRIC_SIZE_MAX))
                },
                onReset = { viewModel.setLyricFontSize(LYRIC_SIZE_DEFAULT) }
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "歌词预览",
                fontSize = uiState.lyricFontSize.sp,
                lineHeight = (uiState.lyricFontSize * 42 / 30).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = if (uiState.lyricAlignment == 1) TextAlign.Center else TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("字体大小（全局文字、标题等缩放）") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val scale = uiState.fontSizeScale
                FontScalePreset.Values.forEachIndexed { index, label ->
                    OptionChip(label, scale == index) { viewModel.setFontSizeScale(index) }
                }
            }
            Spacer(Modifier.height(12.dp))
            FontSizePreview(uiState.fontSizeScale)
        }

        Spacer(Modifier.height(24.dp))

        var showCrashLogDialog by remember { mutableStateOf(false) }
        SettingsSection("日志") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsItem(
                    label = "导出日志",
                    value = uiState.logExportStatus.ifEmpty { "导出运行日志用于排查问题" },
                    onClick = { viewModel.exportLogs() }
                )
                SettingsItem(
                    label = "崩溃日志",
                    value = if (uiState.crashLogFileNames.isNotEmpty()) "${uiState.crashLogFileNames.size} 条记录"
                        else if (uiState.crashLogStatus.isNotEmpty()) uiState.crashLogStatus
                        else "暂无闪退记录",
                    onClick = {
                        if (uiState.crashLogFileNames.isEmpty()) {
                            viewModel.openCrashLogDialog()
                        }
                        showCrashLogDialog = true
                    }
                )
            }
        }
        val logDownloadUrl by viewModel.logDownloadUrl.collectAsStateWithLifecycle()
        logDownloadUrl?.let { url ->
            LogQrDialog(url = url, onDismiss = { viewModel.stopLogDownload() })
        }

        if (showCrashLogDialog && uiState.crashLogFileNames.isNotEmpty()) {
            CrashLogDialog(
                viewModel = viewModel,
                state = uiState,
                onDismiss = {
                    showCrashLogDialog = false
                    viewModel.dismissCrashStatus()
                }
            )
        }

        Spacer(Modifier.height(24.dp))

        var showHelpDialog by remember { mutableStateOf(false) }
        SettingsSection("帮助") {
            SettingsItem(
                label = "操作说明",
                value = "操作及按键说明",
                onClick = { showHelpDialog = true }
            )
        }
        if (showHelpDialog) {
            HelpDialog(onDismiss = { showHelpDialog = false })
        }

        Spacer(Modifier.height(24.dp))

        SettingsSection("关于") {
            val context = LocalContext.current
            val updateViewModel: UpdateViewModel = hiltViewModel()
            val versionName = remember {
                runCatching {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                }.getOrNull() ?: "未知"
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var autoUpdateEnabled by remember(uiState.autoUpdateCheck) {
                    mutableStateOf(uiState.autoUpdateCheck)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OptionChip("是", autoUpdateEnabled) {
                        viewModel.setAutoUpdateCheck(!autoUpdateEnabled)
                        autoUpdateEnabled = !autoUpdateEnabled
                    }
                    OptionChip("否", !autoUpdateEnabled) {
                        viewModel.setAutoUpdateCheck(!autoUpdateEnabled)
                        autoUpdateEnabled = !autoUpdateEnabled
                    }
                    Text(
                        text = "自动检测更新（启动时静默检查，发现新版本提示下载）",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                var checkUpdateFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (checkUpdateFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        )
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("版本", fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
                        Spacer(Modifier.width(12.dp))
                        Text(versionName, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                    Text(
                        text = "检查更新",
                        fontSize = 14.sp,
                        fontWeight = if (checkUpdateFocused) FontWeight.Bold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (checkUpdateFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                else Color.Transparent
                            )
                            .then(
                                if (checkUpdateFocused) Modifier.border(
                                    2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                                ) else Modifier
                            )
                            .onFocusChanged { checkUpdateFocused = it.isFocused }
                            .clickable { updateViewModel.manualCheck() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                SettingsItem(label = "项目地址", value = "github.com/boluofan/songloft-tv")
                SettingsItem(
                    label = "开源组件",
                    value = "Jetpack Compose · Media3 · Retrofit · Coil · Hilt"
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingsItem(
            label = "重启应用",
            value = "重启应用可使部分设置（如播放缓存大小）立即生效",
            onClick = { viewModel.restartApp() }
        )

        Spacer(Modifier.height(24.dp))

        var pendingDanger by remember { mutableStateOf<DangerAction?>(null) }

        // 危险操作沉底，降低误触概率
        Column {
            Text(
                text = "危险操作",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DangerTextButton(
                    label = "清除配置",
                    onClick = { pendingDanger = DangerAction.CLEAR_CONFIG }
                )
                DangerTextButton(
                    label = "退出登录",
                    onClick = { pendingDanger = DangerAction.LOGOUT },
                    focusRequester = logoutFocus
                )
            }
        }

        when (pendingDanger) {
            DangerAction.CLEAR_CONFIG -> DangerConfirmDialog(
                title = "清除配置",
                message = "将清除服务器地址、Token 等全部配置，并回到配置服务器页面。此操作不可撤销，确定继续吗？",
                onConfirm = {
                    pendingDanger = null
                    viewModel.clearServerConfig()
                    onConfigureServer()
                },
                onDismiss = { pendingDanger = null }
            )
            DangerAction.LOGOUT -> DangerConfirmDialog(
                title = "退出登录",
                message = "将清除当前账号的登录状态，下次使用需重新登录。此操作不可撤销，确定继续吗？",
                onConfirm = {
                    pendingDanger = null
                    onLogout()
                },
                onDismiss = { pendingDanger = null }
            )
            null -> Unit
        }
    }
}

private enum class DangerAction { CLEAR_CONFIG, LOGOUT }

@Composable
private fun DangerTextButton(
    label: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    Text(
        text = label,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isFocused) MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                else Color.Transparent
            )
            .then(
                Modifier.border(
                    if (isFocused) 3.dp else 1.dp,
                    MaterialTheme.colorScheme.error.copy(alpha = if (isFocused) 1f else 0.7f),
                    RoundedCornerShape(8.dp)
                )
            )
            .onFocusChanged { isFocused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable { onClick() }
            .padding(12.dp)
    )
}

@Composable
private fun DangerConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    // 默认焦点落在「取消」，避免误按确认键直接执行危险操作
    val cancelFocus = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.5f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 36.dp, vertical = 28.dp)
        ) {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(24.dp))
            Row(
                modifier = Modifier.align(Alignment.CenterHorizontally),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                var cancelFocused by remember { mutableStateOf(false) }
                Text(
                    text = "取消",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (cancelFocused) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (cancelFocused) MaterialTheme.colorScheme.surfaceVariant
                            else Color.Transparent
                        )
                        .then(
                            if (cancelFocused) Modifier.border(
                                2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp)
                            ) else Modifier
                        )
                        .focusRequester(cancelFocus)
                        .onFocusChanged { cancelFocused = it.isFocused }
                        .clickable { onDismiss() }
                        .padding(horizontal = 28.dp, vertical = 10.dp)
                )
                var confirmFocused by remember { mutableStateOf(false) }
                Text(
                    text = "确认",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onError,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (confirmFocused) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                        )
                        .then(
                            if (confirmFocused) Modifier.border(
                                2.dp, MaterialTheme.colorScheme.onError, RoundedCornerShape(8.dp)
                            ) else Modifier
                        )
                        .onFocusChanged { confirmFocused = it.isFocused }
                        .clickable { onConfirm() }
                        .padding(horizontal = 28.dp, vertical = 10.dp)
                )
            }
        }
    }

    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
}

@Composable
private fun UnsupportedDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    val closeFocus = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.5f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 36.dp, vertical = 28.dp)
        ) {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(24.dp))
            var closeFocused by remember { mutableStateOf(false) }
            Text(
                text = "我知道了",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (closeFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (closeFocused) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    )
                    .focusRequester(closeFocus)
                    .onFocusChanged { closeFocused = it.isFocused }
                    .clickable { onDismiss() }
                    .padding(horizontal = 28.dp, vertical = 10.dp)
            )
        }
    }

    LaunchedEffect(Unit) { runCatching { closeFocus.requestFocus() } }
}

/** 按键设置二级弹窗：列表视图（6 个功能键 + 恢复默认）与录制视图在同一个 Dialog 内切换。
 *  对话框是独立窗口，不经过 Activity 层翻译，录制时收到的即原始 keycode；
 *  录制视图捕获任意 KeyDown 完成映射，KeyUp 一并消费防止平台关闭对话框 */
@Composable
private fun KeyMappingDialog(
    keyMapping: KeyMapping,
    onSetMapping: (MappingTarget, Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var capturing by remember { mutableStateOf<MappingTarget?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    val firstRowFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    var closeFocused by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 36.dp, vertical = 28.dp)
                .onPreviewKeyEvent { event ->
                    val target = capturing ?: return@onPreviewKeyEvent false
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            val raw = event.nativeKeyEvent.keyCode
                            val occupied = KeyMappingManager.occupiedTarget(keyMapping, target, raw)
                            when {
                                raw == KeyEvent.KEYCODE_UNKNOWN -> {
                                    hint = "无法识别该按键，请重试"
                                    true
                                }
                                raw == KeyEvent.KEYCODE_BACK && target != MappingTarget.BACK -> {
                                    capturing = null
                                    true
                                }
                                occupied != null -> {
                                    hint = "该按键已被【${occupied.displayName}键】使用"
                                    true
                                }
                                else -> {
                                    onSetMapping(target, raw)
                                    capturing = null
                                    true
                                }
                            }
                        }
                        else -> true
                    }
                }
        ) {
            val target = capturing
            if (target == null) {
                Text(
                    text = "按键设置",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "点击要修改的按键，然后在遥控器上按下您希望使用的实际按键",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Spacer(Modifier.height(16.dp))
                LazyColumn(
                    modifier = Modifier.heightIn(max = KEY_MAPPING_DIALOG_LIST_HEIGHT.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(MappingTarget.entries) { item ->
                        SettingsItem(
                            label = "${item.displayName}键",
                            value = KeyMappingManager.keyDisplayName(keyMapping.valueFor(item)),
                            onClick = {
                                capturing = item
                                hint = null
                            },
                            focusRequester = if (item == MappingTarget.UP) firstRowFocus else null
                        )
                    }
                    item {
                        SettingsItem(
                            label = "恢复默认",
                            value = "重置全部按键映射",
                            onClick = onReset,
                            danger = true
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "关闭",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (closeFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (closeFocused) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                        )
                        .focusRequester(closeFocus)
                        .onFocusChanged { closeFocused = it.isFocused }
                        .clickable { onDismiss() }
                        .padding(horizontal = 28.dp, vertical = 10.dp)
                )
            } else {
                Text(
                    text = "自定义按键",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (target == MappingTarget.BACK) {
                        "请按下您希望作为【「返回键」】使用的按键"
                    } else {
                        "请按下您希望作为【${target.displayName}键】使用的按键\n（按「返回键」可取消录制）"
                    },
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                )
                hint?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(24.dp))
                var cancelFocused by remember { mutableStateOf(false) }
                Text(
                    text = "取消",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (cancelFocused) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (cancelFocused) MaterialTheme.colorScheme.surfaceVariant
                            else Color.Transparent
                        )
                        .then(
                            if (cancelFocused) Modifier.border(
                                2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp)
                            ) else Modifier
                        )
                        .focusRequester(closeFocus)
                        .onFocusChanged { cancelFocused = it.isFocused }
                        .clickable { capturing = null }
                        .padding(horizontal = 28.dp, vertical = 10.dp)
                )
            }
        }
    }

    // 打开弹窗及录制取消/完成后，焦点回到第一个配置项「上键」，确认键即可直接进入录制
    LaunchedEffect(capturing) {
        if (capturing == null) runCatching { firstRowFocus.requestFocus() }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SettingsItem(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    danger: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    val accent = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(if (onClick != null) Modifier
                .onFocusChanged { isFocused = it.isFocused }
                .clickable { onClick() }
            else Modifier)
            .background(
                when {
                    isFocused && danger -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                    isFocused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    danger -> MaterialTheme.colorScheme.error.copy(alpha = 0.05f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                }
            )
            .then(
                if (isFocused) Modifier.border(
                    2.dp, accent, RoundedCornerShape(12.dp)
                ) else Modifier
            )
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 16.sp,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground
        )
        Text(value, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
}

@Composable
private fun LyricSizeRow(
    fontSize: Int,
    onStep: (Int) -> Unit,
    onReset: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    // 触屏水平滑动累计距离，每满一个步进阈值触发一步调节
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val slideStepPx = with(LocalDensity.current) { LYRIC_SIZE_SLIDE_THRESHOLD.toDp().toPx() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onStep(-LYRIC_SIZE_STEP); true }
                    Key.DirectionRight -> { onStep(LYRIC_SIZE_STEP); true }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(slideStepPx) {
                // 触屏水平滑动调节字号；只消费水平拖动，垂直滑动让位给列表滚动
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragAccum += dragAmount
                        while (dragAccum >= slideStepPx) {
                            onStep(LYRIC_SIZE_STEP)
                            dragAccum -= slideStepPx
                        }
                        while (dragAccum <= -slideStepPx) {
                            onStep(-LYRIC_SIZE_STEP)
                            dragAccum += slideStepPx
                        }
                    }
                )
            }
            .background(
                if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            )
            .then(
                if (isFocused) Modifier.border(
                    2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)
                ) else Modifier
            )
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "字号",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "左右键调节（${LYRIC_SIZE_MIN}-${LYRIC_SIZE_MAX}）",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${fontSize} sp",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            OptionChip(
                label = "恢复默认",
                isSelected = false,
                onClick = onReset
            )
        }
    }
}

@Composable
private fun CacheSizeRow(
    cacheMb: Int,
    onStep: (Int) -> Unit,
    onReset: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    // 触屏水平滑动累计距离，每满一个步进阈值触发一步调节
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val slideStepPx = with(LocalDensity.current) { CACHE_SIZE_SLIDE_THRESHOLD.toDp().toPx() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onStep(-CACHE_SIZE_STEP); true }
                    Key.DirectionRight -> { onStep(CACHE_SIZE_STEP); true }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(slideStepPx) {
                // 触屏水平滑动调节大小；只消费水平拖动，垂直滑动让位给列表滚动
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragAccum += dragAmount
                        while (dragAccum >= slideStepPx) {
                            onStep(CACHE_SIZE_STEP)
                            dragAccum -= slideStepPx
                        }
                        while (dragAccum <= -slideStepPx) {
                            onStep(-CACHE_SIZE_STEP)
                            dragAccum += slideStepPx
                        }
                    }
                )
            }
            .background(
                if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            )
            .then(
                if (isFocused) Modifier.border(
                    2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)
                ) else Modifier
            )
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "缓存大小",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "左右键调节（${CACHE_SIZE_MIN}-${CACHE_SIZE_MAX} MB）",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatCacheSize(cacheMb),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            OptionChip(
                label = "恢复默认",
                isSelected = false,
                onClick = onReset
            )
        }
    }
}

@Composable
private fun OfflineLimitRow(
    label: String,
    hint: String,
    valueText: String,
    onStep: (Int) -> Unit,
    onReset: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    // 触屏水平滑动累计距离，每满一个步进阈值切换一档
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val slideStepPx = with(LocalDensity.current) { OFFLINE_LIMIT_SLIDE_THRESHOLD.toDp().toPx() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> { onStep(-1); true }
                    Key.DirectionRight -> { onStep(1); true }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(slideStepPx) {
                // 触屏水平滑动切换档位；只消费水平拖动，垂直滑动让位给列表滚动
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragAccum += dragAmount
                        while (dragAccum >= slideStepPx) {
                            onStep(1)
                            dragAccum -= slideStepPx
                        }
                        while (dragAccum <= -slideStepPx) {
                            onStep(-1)
                            dragAccum += slideStepPx
                        }
                    }
                )
            }
            .background(
                if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            )
            .then(
                if (isFocused) Modifier.border(
                    2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)
                ) else Modifier
            )
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = hint,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = valueText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            OptionChip(
                label = "恢复默认",
                isSelected = false,
                onClick = onReset
            )
        }
    }
}

/** 在预设档位列表中按 delta 循环切换（当前值不在列表中时从首档开始） */
private fun stepCycle(options: List<Int>, current: Int, delta: Int): Int {
    val index = options.indexOf(current).takeIf { it >= 0 } ?: 0
    return options[(index + delta + options.size) % options.size]
}

private fun formatOfflineLimitMb(mb: Int): String = when {
    mb <= 0 -> "不限"
    mb >= 1024 -> "${mb / 1024} GB"
    else -> "$mb MB"
}

private fun formatCacheSize(mb: Int): String = when {
    mb <= 0 -> "关闭"
    mb >= 1024 -> "1 GB"
    else -> "$mb MB"
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024f)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024f * 1024f))
    else -> "%.1f GB".format(bytes / (1024f * 1024f * 1024f))
}

private const val LYRIC_SIZE_MIN = 20
private const val LYRIC_SIZE_MAX = 48
private const val LYRIC_SIZE_STEP = 2
private const val LYRIC_SIZE_DEFAULT = 30
private const val LYRIC_SIZE_SLIDE_THRESHOLD = 16f

private const val CACHE_SIZE_MIN = 0
private const val CACHE_SIZE_MAX = 1024
private const val CACHE_SIZE_STEP = 128
private const val CACHE_SIZE_DEFAULT = 0
private const val CACHE_SIZE_SLIDE_THRESHOLD = 24f

// 本机下载缓存上限档位：0 表示不限
private val OFFLINE_MAX_SONGS_OPTIONS = listOf(0, 20, 50, 100, 200, 500)
private val OFFLINE_MAX_MB_OPTIONS = listOf(0, 500, 1024, 2048, 5120, 10240)
private const val OFFLINE_LIMIT_SLIDE_THRESHOLD = 24f

// 按键设置弹窗列表最大高度：超出后滚动，避免小屏设备上按钮被截断
private const val KEY_MAPPING_DIALOG_LIST_HEIGHT = 320

@Composable
private fun BackButton(onClick: () -> Unit, focusRequester: FocusRequester? = null, onFocusChanged: ((Boolean) -> Unit)? = null) {
    var isFocused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(50))
            .background(
                if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
            .then(
                if (isFocused) Modifier.border(
                    3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(50)
                ) else Modifier
            )
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
            )
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusChanged?.invoke(it.isFocused)
            }
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            tint = if (isFocused) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun ThemeOption(label: String, mode: Int, currentMode: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OptionChip(label, mode == currentMode, modifier, onClick)
}

@Composable
private fun ThemeColorOption(label: String, name: String, currentName: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val isSelected = name == currentName
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.1f else 1.0f,
        animationSpec = tween(120),
        label = "themeColorScale"
    )

    Row(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    isFocused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            )
            .then(
                if (isFocused) Modifier.border(
                    3.dp,
                    if (isSelected) SelectedFocusBorder else MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(16.dp)
                ) else Modifier
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(RoundedCornerShape(50))
                .background(seedColorFor(name))
                .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(50))
        )
        Text(
            text = if (isSelected) "✓ $label" else label,
            fontSize = 14.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Normal,
            color = when {
                isSelected -> MaterialTheme.colorScheme.onPrimary
                isFocused -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

@Composable
private fun QualityOption(label: String, value: String, currentValue: String, onClick: () -> Unit) {
    OptionChip(label, value == currentValue, Modifier, onClick)
}

@Composable
private fun OptionChip(label: String, isSelected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.1f else 1.0f,
        animationSpec = tween(120),
        label = "optionChipScale"
    )

    Text(
        text = if (isSelected) "✓ $label" else label,
        fontSize = 14.sp,
        fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Normal,
        color = when {
            isSelected -> MaterialTheme.colorScheme.onPrimary
            isFocused -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .then(
                if (isFocused) Modifier.border(
                    // 选中项聚焦：白色粗描边与 ✓ 同色但更粗更亮，配合缩放一眼可辨
                    3.dp,
                    if (isSelected) SelectedFocusBorder else MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(16.dp)
                ) else Modifier
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 10.dp)
    )
}

@Composable
private fun FontSizePreview(fontSizeScale: Int) {
    val fontScale = remember(fontSizeScale) { FontScalePreset.scaleForIndex(fontSizeScale) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
            .padding(vertical = 16.dp, horizontal = 24.dp)
    ) {
        Column {
            AppText(
                text = "字体大小预览",
                fontSize = (18f * fontScale).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            AppText(
                text = "春风得意马蹄疾，一日看尽长安花。",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                style = androidx.compose.ui.text.TextStyle(lineHeight = 20.sp)
            )
            Spacer(Modifier.height(4.dp))
            AppText(
                text = "床前明月光，疑是地上霜。举头望明月，低头思故乡。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                maxLines = 2
            )
        }
    }
}

@Composable
private fun LogQrDialog(url: String, onDismiss: () -> Unit) {
    val closeFocus = remember { FocusRequester() }
    var closeFocused by remember { mutableStateOf(false) }
    val qrBitmap = remember(url) { generateQrBitmap(url) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.5f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 36.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "导出日志",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "手机扫码下载日志文件",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(12.dp)
            ) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "扫码下载日志",
                    modifier = Modifier.size(220.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = url,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(24.dp))
            Text(
                text = "关闭",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (closeFocused) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (closeFocused) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                    )
                    .focusRequester(closeFocus)
                    .onFocusChanged { closeFocused = it.isFocused }
                    .clickable { onDismiss() }
                    .padding(horizontal = 28.dp, vertical = 10.dp)
            )
        }
    }

    LaunchedEffect(Unit) { runCatching { closeFocus.requestFocus() } }
}

@Composable
private fun CrashLogDialog(
    viewModel: SettingsViewModel,
    state: SettingsUiState,
    onDismiss: () -> Unit
) {
    val fileNames = state.crashLogFileNames
    var selectedFileIndex by remember { mutableIntStateOf(0) }
    val focusRequesters = remember(fileNames.size) { List(fileNames.size) { FocusRequester() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .fillMaxHeight(0.85f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 36.dp, vertical = 24.dp)
        ) {
            // 标题 + 文件列表
            Text(
                text = "崩溃日志",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))

            if (fileNames.isEmpty()) {
                Text(
                    text = "暂无闪退记录",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                // 可滚动的文件列表
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(fileNames.size) { index ->
                            CrashLogItem(
                                fileName = fileNames[index],
                                isSelected = index == selectedFileIndex,
                                onClick = {
                                    selectedFileIndex = index
                                    viewModel.selectCrashLog(index)
                                },
                                focusRequester = focusRequesters[index]
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 崩溃内容展示区
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = state.crashDialogContent.ifEmpty { "← 点击上方日志查看详情" },
                    fontSize = 11.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }

            Spacer(Modifier.height(12.dp))

            // 底部操作按钮行
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionButton("导出", MaterialTheme.colorScheme.primary) {
                    viewModel.exportLatestCrash()
                }
                ActionButton("复制", MaterialTheme.colorScheme.primary) {
                    viewModel.copyLatestCrash()
                }
                DangerTextButton(
                    label = "清空",
                    onClick = {
                        viewModel.clearAllCrashLogs()
                        onDismiss()
                    }
                )
                Spacer(Modifier.weight(1f))
                CloseButton(onDismiss)
            }
        }
    }

    LaunchedEffect(Unit) {
        if (focusRequesters.isNotEmpty()) runCatching { focusRequesters[0].requestFocus() }
    }
}

@Composable
private fun CrashLogItem(
    fileName: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester
) {
    var isFocused by remember { mutableStateOf(false) }
    Text(
        text = fileName,
        fontSize = 14.sp,
        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent)
            .then(if (isFocused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
            .focusRequester(focusRequester)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun ActionButton(label: String, color: Color, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    Text(
        text = label,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) color.copy(alpha = 0.1f) else Color.Transparent)
            .then(if (isFocused) Modifier.border(2.dp, color, RoundedCornerShape(8.dp)) else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun CloseButton(onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    Text(
        text = "关闭",
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else Color.Transparent)
            .then(if (isFocused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
