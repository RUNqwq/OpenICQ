package org.runlove.oicq

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.TransformOrigin
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.IntOffset
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

class MainActivity : ComponentActivity() {
    companion object {
        internal const val OPEN_SETTINGS = "org.runlove.oicq.OPEN_SETTINGS"
    }

    private lateinit var storage: ConfigStorage
    private val services get() = (application as OpenIcqApp).service
    private var importedLogs by mutableStateOf("")
    private var settingsOpens by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        storage = ConfigStorage(this)
        acceptLogs(intent)
        setContent { Screen() }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptLogs(intent)
    }

    private fun acceptLogs(incoming: android.content.Intent) {
        if (incoming.action != OPEN_SETTINGS) return
        settingsOpens++
        val snapshot = runCatching { incoming.getStringExtra(DiagnosticLog.EXTRA) }.getOrNull() ?: return
        if (snapshot.length <= DiagnosticLog.MAX_SNAPSHOT_CHARS && snapshot.isNotBlank()) importedLogs = snapshot
    }

    private fun qqBuild(): Pair<String?, Long>? = runCatching {
        val info = packageManager.getPackageInfo(OpenIcqSpec.QQ, 0)
        @Suppress("DEPRECATION") val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        info.versionName to code
    }.getOrNull()

    @Composable
    private fun Screen() {
        val service by services.collectAsState()
        var active by remember { mutableStateOf(storage.snapshot()) }
        var draft by remember { mutableStateOf(active) }
        var hasFolder by remember { mutableStateOf(storage.tree != null) }
        var busy by remember { mutableStateOf(false) }
        var notice by remember { mutableStateOf("") }
        var restarting by remember { mutableStateOf(false) }
        var exporting by remember { mutableStateOf(false) }
        var exportNotice by remember { mutableStateOf("") }
        fun exportLogs() {
            if (exporting || busy) return
            val tree = storage.tree ?: return
            val snapshot = importedLogs
            exporting = true
            lifecycleScope.launch {
                try {
                    val path = withContext(Dispatchers.IO) { DiagnosticLog.export(this@MainActivity, tree, snapshot) }
                    exportNotice = InternalCopy.导出成功提示(path)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    exportNotice = InternalCopy.导出失败提示(e.message ?: e.javaClass.simpleName)
                } finally { exporting = false }
            }
        }
        fun restartQq() {
            if (restarting) return
            restarting = true
            lifecycleScope.launch {
                try {
                    val message = when (QqRestart.request(this@MainActivity, service)) {
                        QqRestart.Result.Started -> null
                        QqRestart.Result.NeedsAccess -> SettingsCopy.重启权限提示
                        QqRestart.Result.Failed -> SettingsCopy.重启失败提示
                        QqRestart.Result.MissingQq -> SettingsCopy.未检测到QQ提示
                    }
                    if (message != null) Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                } finally { restarting = false }
            }
        }
        var status by remember { mutableStateOf(Status()) }
        val fromQq = intent.action == OPEN_SETTINGS
        var page by rememberSaveable { mutableStateOf(if (fromQq) Page.Settings else Page.Home) }
        LaunchedEffect(settingsOpens) { if (settingsOpens > 0) page = Page.Settings }
        BackHandler(enabled = !fromQq && page != Page.Home) { page = Page.Home }
        var host by remember { mutableStateOf<Pair<String?, Long>?>(null) }
        var saveJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        // Never publish the cached snapshot before the folder has been read.
        var configReady by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        var syncNotice by remember { mutableStateOf("") }
        fun autoSave(next: OpenIcqConfig) {
            if (!configReady || busy) return
            draft = next
            if (saving || draft == active) return
            saving = true
            saveJob = lifecycleScope.launch {
                try {
                    while (draft != active) {
                        delay(350)
                        val target = draft
                        val errors = mutableListOf<String>()
                        if (target.dark != active.dark) {
                            val result = withContext(Dispatchers.IO) { runCatching { storage.saveUi(target.dark) } }
                            if (result.isSuccess) active = active.copy(dark = target.dark)
                            else errors += result.exceptionOrNull()?.message ?: SettingsCopy.外观保存失败
                        }
                        if (target.encodeQq() != active.encodeQq()) {
                            val result = withContext(Dispatchers.IO) { runCatching { storage.saveQq(target) } }
                            if (result.isSuccess) active = active.copy(model = target.model, qzone = target.qzone,
                                black = target.black, stars = target.stars)
                            else errors += result.exceptionOrNull()?.message ?: SettingsCopy.配置保存失败
                        }
                        notice = if (errors.isEmpty()) (if (hasFolder) SettingsCopy.配置自动保存提示 else SettingsCopy.本地自动保存提示)
                            else errors.joinToString(InternalCopy.错误分隔符)
                        if (errors.isNotEmpty() && target == draft) break
                    }
                } finally {
                    saving = false
                }
            }
        }
        fun execute(work: () -> OpenIcqConfig) {
            if (busy) return
            busy = true
            lifecycleScope.launch {
                try {
                    saveJob?.join()
                    val saved = withContext(Dispatchers.IO) { work() }
                    active = saved
                    draft = saved
                    configReady = true
                    hasFolder = storage.tree != null
                    notice = if (hasFolder) storage.lastReadInfo else SettingsCopy.本地保存提示
                } catch (e: Exception) {
                    if (!hasFolder) configReady = true
                    val message = e.message ?: SettingsCopy.配置读写失败
                    notice = message
                    Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                } finally { busy = false }
            }
        }
        val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) execute { storage.select(uri) }
            else if (!hasFolder) configReady = true
        }
        LaunchedEffect(Unit) {
            if (!storage.wasPrompted && !hasFolder) {
                storage.markPrompted()
                Toast.makeText(this@MainActivity, SettingsCopy.选择目录提示, Toast.LENGTH_SHORT).show()
                folderPicker.launch(null)
            } else if (hasFolder) {
                execute { storage.reload() }
            } else {
                configReady = true
            }
        }
        // QQ only reads the framework's remote preferences; a saved file alone never reaches QQ.
        var synced by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(service, active.encodeQq(), configReady) {
            val current = service
            if (!configReady || current == null) { synced = null; syncNotice = SettingsCopy.等待框架提示; return@LaunchedEffect }
            val result = withContext(Dispatchers.IO) { runCatching { storage.publish(current, active) } }
            synced = result.getOrNull() == true
            syncNotice = when {
                result.isFailure -> SettingsCopy.同步失败提示(result.exceptionOrNull()?.message ?: SettingsCopy.未知错误)
                result.getOrNull() == true -> SettingsCopy.已同步提示
                else -> SettingsCopy.框架不支持提示(OpenIcqSpec.API)
            }
        }
        LaunchedEffect(service) {
            while (true) {
                val current = service
                withContext(Dispatchers.IO) { qqBuild() to checkStatus(current) }.let { (build, state) ->
                    host = build
                    status = state
                }
                delay(2_500)
            }
        }
        val dark = draft.dark
        val appVersion = remember {
            packageManager.getPackageInfo(packageName, 0).let { info ->
                @Suppress("DEPRECATION")
                val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                (info.versionName ?: HomeCopy.未知版本) to code
            }
        }
        SideEffect {
            val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            enableEdgeToEdge(bars, bars)
        }
        // Miuix defaults to a gray background and black surfaces in dark mode.
        val colors = remember(dark) {
            // Pure black page, near-black cards (same idea as the QQ night palette above).
            if (dark) darkColorScheme().copy(background = Color.Black, surface = Color(0xff151515))
            else lightColorScheme()
        }
        MiuixTheme(colors = colors) {
            Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background)) {
                AppBackdrop(dark, Modifier.matchParentSize())

                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    AnimatedContent(targetState = page, modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                        transitionSpec = {
                            val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            slideInHorizontally(tween(300)) { direction * it } togetherWith
                                slideOutHorizontally(tween(300)) { -direction * it }
                        }, label = "Page transition") { shown ->
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (shown != Page.About) {
                                Spacer(Modifier.height(20.dp))
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (shown == Page.Home) HomeCopy.主页标题 else SettingsCopy.设置标题, modifier = Modifier.weight(1f),
                                        fontSize = 36.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onBackground)
                                    if (shown == Page.Home) RestartMenu(restarting, ::restartQq)
                                }
                            }
                            when (shown) {
                                Page.Home -> {
                                    StatusCard(status, dark)
                                    HomeDetails(appVersion, status, host)
                                }
                                Page.About -> AboutLinks(dark, SettingsCopy.版本信息(appVersion.first, appVersion.second))
                                Page.Settings -> {
                                    Text(SettingsCopy.外观分组, fontSize = 13.sp, color = MiuixTheme.colorScheme.onBackground.copy(alpha = .72f))
                                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface)) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(SettingsCopy.深色模式标题)
                                            Switch(checked = draft.dark, enabled = !busy && configReady, onCheckedChange = { value ->
                                                autoSave(draft.copy(dark = value))
                                            })
                                        }
                                    }
                                    Text(SettingsCopy.功能分组, fontSize = 13.sp, color = MiuixTheme.colorScheme.onBackground.copy(alpha = .72f))
                                    val editable = !busy && configReady
                                    ToggleCard(SettingsCopy.机型伪装标题, SettingsCopy.机型伪装说明,
                                        draft.model.enabled, editable, { autoSave(draft.copy(model = draft.model.copy(enabled = it, brand = ""))) }) {
                                        LimitedField(draft.model.label, SettingsCopy.机型输入提示, 64, editable) {
                                            autoSave(draft.copy(model = draft.model.copy(label = it, brand = "")))
                                        }
                                        if (draft.model.label.isNotBlank()) {
                                            ModelPreview(draft.model.label.trim())
                                            if (!isRequestLabel(draft.model.label)) Hint(SettingsCopy.机型字符警告, error = true)
                                        }
                                    }
                                    ToggleCard(SettingsCopy.空间尾巴标题, SettingsCopy.空间尾巴说明,
                                        draft.qzone.enabled, editable, { autoSave(draft.copy(qzone = draft.qzone.copy(enabled = it))) }) {
                                        LimitedField(draft.qzone.label, SettingsCopy.尾巴输入提示, 64, editable) {
                                            autoSave(draft.copy(qzone = draft.qzone.copy(label = it)))
                                        }
                                        val bad = draft.qzone.label.isNotBlank() &&
                                            (!isRequestLabel(draft.qzone.label) || !DeviceSetting.isLiteralQzoneLabel(draft.qzone.label))
                                        if (bad) Hint(SettingsCopy.尾巴字符警告, error = true)
                                        Hint(SettingsCopy.尾巴使用说明)
                                    }
                                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface)) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(SettingsCopy.夜间外观标题, fontWeight = FontWeight.SemiBold)
                                            SwitchRow(SettingsCopy.纯黑配色标题, SettingsCopy.纯黑配色说明, draft.black, editable) {
                                                autoSave(draft.copy(black = it))
                                            }
                                            SwitchRow(SettingsCopy.星空顶栏标题, SettingsCopy.星空顶栏说明, draft.stars, editable) {
                                                autoSave(draft.copy(stars = it))
                                            }
                                        }
                                    }
                                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface)) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(SettingsCopy.配置文件标题, color = MiuixTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                            Text(if (hasFolder) SettingsCopy.已选文件夹提示(OpenIcqSpec.UI_FILE) else SettingsCopy.未选文件夹提示,
                                                color = MiuixTheme.colorScheme.onSurface, fontSize = 13.sp)
                                            TextButton(text = if (hasFolder) SettingsCopy.更换文件夹按钮 else SettingsCopy.选择文件夹按钮, enabled = !busy,
                                                onClick = { folderPicker.launch(null) })
                                            if (hasFolder) TextButton(text = SettingsCopy.重读配置按钮, enabled = !busy,
                                                onClick = { execute { storage.reload() } })
                                            if (notice.isNotBlank()) Text(notice, fontSize = 13.sp)
                                            if (configReady && !busy && draft != active && !saving) {
                                                TextButton(text = SettingsCopy.重试保存按钮, onClick = { autoSave(draft) })
                                            }
                                            Text(syncNotice.ifBlank { SettingsCopy.未同步提示 }, fontSize = 13.sp,
                                                color = if (synced == false) Color(0xffe0525c) else MiuixTheme.colorScheme.onSurface.copy(alpha = .72f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    PageBar(page) { page = it }
                }
            }
        }
    }
}

@Composable
private fun RestartMenu(busy: Boolean, onConfirm: () -> Unit) {
    val menu = remember { MutableTransitionState(false) }
    val colors = MiuixTheme.colorScheme
    Box {
        TextButton(text = if (busy) SettingsCopy.重启中按钮 else SettingsCopy.重启按钮, enabled = !busy, onClick = { menu.targetState = !menu.targetState })
        if (menu.targetState || menu.currentState || !menu.isIdle) {
            val offset = androidx.compose.ui.platform.LocalDensity.current.run { 48.dp.roundToPx() }
            Popup(alignment = Alignment.TopEnd, offset = IntOffset(0, offset),
                onDismissRequest = { menu.targetState = false }, properties = PopupProperties(focusable = true)) {
                AnimatedVisibility(visibleState = menu,
                    enter = scaleIn(spring(dampingRatio = .82f, stiffness = 560f), initialScale = .76f,
                        transformOrigin = TransformOrigin(1f, 0f)) + fadeIn(tween(130)),
                    exit = scaleOut(tween(150), targetScale = .85f, transformOrigin = TransformOrigin(1f, 0f)) + fadeOut(tween(140))) {
                Card(Modifier.width(204.dp), colors = CardDefaults.defaultColors(color = colors.surface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(SettingsCopy.重启菜单标题, color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(SettingsCopy.重启说明, color = colors.onSurface.copy(alpha = .75f), fontSize = 13.sp)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(text = SettingsCopy.取消重启按钮, onClick = { menu.targetState = false })
                            TextButton(text = SettingsCopy.确认重启按钮, enabled = menu.targetState && !busy, onClick = {
                                menu.targetState = false
                                onConfirm()
                            })
                        }
                    }
                }
                }
            }
        }
    }
}

private enum class Page(val label: String) { Home(SettingsCopy.主页页签), Settings(SettingsCopy.设置页签), About(SettingsCopy.关于页签) }

@Composable
private fun PageBar(page: Page, onSelect: (Page) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MiuixTheme.colorScheme.surface.copy(alpha = .92f))
        .selectableGroup().padding(horizontal = 12.dp, vertical = 5.dp)) {
        Page.entries.forEach { item ->
            val selected = item == page
            val tint = MiuixTheme.colorScheme.onSurface.copy(alpha = if (selected) 1f else .68f)
            Column(Modifier.weight(1f).clip(RoundedCornerShape(19.dp))
                .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(item) })
                .heightIn(min = 58.dp).padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                Box(Modifier.size(55.dp, 30.dp).clip(RoundedCornerShape(15.dp))
                    .background(if (selected) tint.copy(alpha = .14f) else Color.Transparent), contentAlignment = Alignment.Center) {
                    NavigationGlyph(item.ordinal, tint, Modifier.size(22.dp))
                }
                Text(item.label, color = tint, fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

private data class Status(
    val enabled: Boolean = false,
    val framework: String = HomeCopy.框架未连接,
)

private fun checkStatus(service: XposedService?): Status {
    if (service == null) return Status()
    val enabled = runCatching { OpenIcqSpec.QQ in service.scope }.getOrDefault(false)
    val framework = runCatching {
        val api = service.apiVersion
        val note = if (api == OpenIcqSpec.API) "" else InternalCopy.未适配后缀(HomeCopy.框架未适配)
        SettingsCopy.框架信息(service.frameworkName, service.frameworkVersion, service.frameworkVersionCode, api, note)
    }.getOrDefault(HomeCopy.框架读取失败)
    return Status(enabled, framework)
}

private fun phoneName(): String {
    val keys = listOf("ro.product.marketname", "ro.product.odm.marketname", "ro.product.vendor.marketname",
        "ro.vendor.oplus.market.name", "ro.config.marketing_name", "ro.product.vivo.market.name")
    val props = runCatching {
        val process = ProcessBuilder("/system/bin/getprop").start()
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.filter { it.startsWith("[") && "]: [" in it }.associate {
                    it.substringAfter('[').substringBefore("]: [") to it.substringAfter("]: [").removeSuffix("]").trim()
                }
            }
        } finally { process.destroy() }
    }.getOrDefault(emptyMap())
    fun readable(name: String): Boolean {
        val brand = Build.BRAND.trim()
        val bare = if (name.startsWith("$brand ", ignoreCase = true)) name.drop(brand.length + 1) else name
        return bare.isNotBlank() && !bare.equals("unknown", true) && !bare.matches(Regex("(?i)(?:[a-z]{0,6}-?)?[0-9]{3,}[a-z0-9/-]*"))
    }
    return keys.mapNotNull(props::get).firstOrNull(::readable)
        ?: Build.MODEL.trim().takeIf { ' ' in it && readable(it) }
        ?: HomeCopy.机型未识别
}

@Composable
private fun HomeDetails(app: Pair<String, Long>, status: Status, host: Pair<String?, Long>?) {
    val device by produceState(HomeCopy.正在读取) { value = withContext(Dispatchers.IO) { phoneName() } }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface)) {
        BasicComponent(title = HomeCopy.软件版本标题, summary = SettingsCopy.版本信息(app.first, app.second))
        BasicComponent(title = HomeCopy.支持QQ版本标题, summary = OpenIcqSpec.VERSION_NAME)
        BasicComponent(title = HomeCopy.QQ版本标题, summary = host?.let { SettingsCopy.版本信息(it.first ?: HomeCopy.未知版本, it.second) }
            ?: HomeCopy.QQ读取失败)
        BasicComponent(title = HomeCopy.框架版本标题, summary = status.framework)
        BasicComponent(title = HomeCopy.安卓版本标题, summary = Build.VERSION.RELEASE)
        BasicComponent(title = HomeCopy.手机型号标题, summary = device)
    }
}

@Composable
private fun StatusCard(status: Status, dark: Boolean) {
    val palette = MiuixTheme.colorScheme
    val bg by animateColorAsState(
        if (status.enabled) if (dark) Color(0xff1a3825) else Color(0xffdffae4) else palette.surface,
        tween(280), label = "Status card color",
    )
    val accent by animateColorAsState(
        if (status.enabled) if (dark) Color(0xffb8e8c5) else Color(0xff164a29) else palette.onSurface,
        tween(280), label = "Status text color",
    )
    val active by animateFloatAsState(if (status.enabled) 1f else 0f, tween(300), label = "Status badge")
    Card(modifier = Modifier.fillMaxWidth().height(118.dp), colors = CardDefaults.defaultColors(color = bg)) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().offset(27.dp, 31.dp), contentAlignment = Alignment.BottomEnd) {
                if (active < 1f) {
                    StatusMark(false, palette.onSurface.copy(alpha = .1225f * (1f - active)), Modifier.size(110.dp), stroke = 8.dp)
                }
                if (active > 0f) {
                    StatusMark(true, Color(0xff36d167).copy(alpha = active), Modifier.size(110.dp), stroke = 8.dp, progress = active)
                }
            }
            AnimatedContent(targetState = status.enabled, modifier = Modifier.padding(18.dp),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "Status title") { enabled ->
                Text(if (enabled) HomeCopy.已激活状态 else HomeCopy.未激活状态,
                    color = accent, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ToggleCard(title: String, summary: String, checked: Boolean, enabled: Boolean,
    onChecked: (Boolean) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MiuixTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = colors.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                    Text(summary, fontSize = 13.sp, color = colors.onSurface.copy(alpha = .65f))
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = checked, enabled = enabled, onCheckedChange = onChecked)
            }
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, summary: String, checked: Boolean, enabled: Boolean, onChecked: (Boolean) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Text(summary, fontSize = 12.sp, color = colors.onSurface.copy(alpha = .6f))
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChecked)
    }
}

@Composable
private fun LimitedField(value: String, label: String, max: Int, enabled: Boolean, onChange: (String) -> Unit) {
    TextField(value = value, onValueChange = { input ->
        if (input.length <= max && input.none { it.isISOControl() }) onChange(input)
    }, modifier = Modifier.fillMaxWidth(), enabled = enabled, label = label, singleLine = true)
}

@Composable
private fun ModelPreview(model: String) {
    val preview = buildAnnotatedString {
        withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(Build.MANUFACTURER) }
        append(' ')
        append(model)
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(preview, fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface.copy(alpha = .65f))
        Hint(SettingsCopy.机型预览说明)
    }
}

@Composable
private fun Hint(text: String, error: Boolean = false) {
    Text(text, fontSize = 13.sp, color = if (error) Color(0xffe0525c) else MiuixTheme.colorScheme.onSurface.copy(alpha = .65f))
}

@Composable
private fun StatusMark(ok: Boolean, color: Color, modifier: Modifier, stroke: androidx.compose.ui.unit.Dp = 2.dp, progress: Float = 1f) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val line = stroke.toPx()
        drawCircle(color, radius = w * 0.44f, style = Stroke(line))
        if (ok) {
            val start = Offset(w * .26f, h * .52f)
            val joint = Offset(w * .43f, h * .67f)
            val end = Offset(w * .74f, h * .35f)
            drawLine(color, start, start + (joint - start) * (progress / .35f).coerceIn(0f, 1f), line, StrokeCap.Round)
            if (progress > .35f) {
                drawLine(color, joint, joint + (end - joint) * ((progress - .35f) / .65f), line, StrokeCap.Round)
            }
        } else {
            drawLine(color, Offset(w * .5f, h * .27f), Offset(w * .5f, h * .53f), line, StrokeCap.Round)
            drawCircle(color, line * .65f, Offset(w * .5f, h * .70f))
        }
    }
}

@Composable
private fun FeatureCard(title: String, value: DeviceSetting, supported: Boolean, dark: Boolean, editable: Boolean,
    availableInfo: String? = null, unavailableInfo: String = InternalCopy.功能未适配说明,
    labelWarning: String? = null,
    onChange: (DeviceSetting) -> Unit) {
    val red = if (dark) Color(0xffff777e) else Color(0xffad2632)
    val warning = if (value.enabled) red else if (dark) Color(0xffc1888b) else Color(0xff945d63)
    val bg = if (supported || !value.enabled) MiuixTheme.colorScheme.surface
        else if (dark) Color(0xff352125) else Color(0xffffe8e9)
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.defaultColors(color = bg)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!supported) StatusMark(false, warning, Modifier.size(19.dp))
                Text(title, modifier = Modifier.weight(1f), color = if (supported) MiuixTheme.colorScheme.onSurface else warning)
                val colors = if (supported) SwitchDefaults.switchColors() else SwitchDefaults.switchColors(
                    checkedTrackColor = red,
                    uncheckedTrackColor = if (dark) Color(0xff57464a) else Color(0xffd9c6c8),
                )
                Switch(checked = value.enabled, enabled = editable, colors = colors,
                    onCheckedChange = { onChange(value.copy(enabled = it)) })
            }
            if (!supported) Text(unavailableInfo, color = warning, fontSize = 13.sp)
            else if (availableInfo != null) Text(availableInfo, fontSize = 13.sp)
            TextField(value = value.label, onValueChange = { input ->
                if (input.length <= 64 && input.none { it.isISOControl() }) onChange(value.copy(label = input))
            }, modifier = Modifier.fillMaxWidth(), enabled = editable, label = InternalCopy.显示名称提示, singleLine = true)
            if (labelWarning != null) Text(labelWarning, color = red, fontSize = 13.sp)
            if (value.label.isNotBlank()) {
                Text(InternalCopy.名称预览标题, color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontSize = 12.sp)
                Text(value.label, fontSize = 15.sp)
            }
        }
    }
}
