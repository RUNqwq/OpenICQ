package org.runlove.oicq

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

class OpenIcqModule : XposedModule() {
    private var processName = ""
    private var initialized = false
    private var restartPrefs: SharedPreferences? = null
    private var restartListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var configPrefs: SharedPreferences? = null
    private var configListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    @Volatile private var config = OpenIcqConfig()

    private val mainProcess get() = processName == OpenIcqSpec.QQ
    private val processTag get() = processName.substringAfter(':', "main")

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        processName = param.processName
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage || param.packageName != OpenIcqSpec.QQ) return
        if (processName != OpenIcqSpec.QQ && !processName.startsWith(OpenIcqSpec.QQ + ":")) return
        loadConfig()
        // Device identity is read very early (and cached) by MSF/Qzone, so spoof before Application.attach.
        config.model.displayLabel()?.let {
            runCatching { QqModelSpoof.install(this, param.classLoader, config.model) }
                .onFailure { diagnostic(Log.WARN, "设备伪装注册失败 ($processTag)", it) }
        } ?: diagnostic(Log.INFO, "设备伪装未启用 ($processTag)")
        // The skin engine may parse the night theme during Application startup, so hook it before attach.
        runCatching { QqNightBlack.install(this, param.classLoader, processTag) { config.black } }
            .onFailure { diagnostic(Log.WARN, "夜间纯黑主题未注册 ($processTag)", it) }
        runCatching {
            val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
            hook(attach).intercept { chain ->
                val result = chain.proceed()
                val context = chain.getArg(0) as? Context
                if (context?.packageName == OpenIcqSpec.QQ) startForQq(context, param.classLoader)
                result
            }
        }.onFailure { diagnostic(Log.WARN, "无法注册 QQ 入口 ($processTag)", it) }
    }

    private fun loadConfig() {
        runCatching {
            val prefs = getRemotePreferences(OpenIcqSpec.GROUP)
            fun read() {
                val text = prefs.getString(OpenIcqSpec.KEY, null)
                config = if (text.isNullOrBlank()) OpenIcqConfig() else OpenIcqConfig.decodeQq(text)
            }
            read()
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == OpenIcqSpec.KEY) runCatching { read() }
                    .onFailure { diagnostic(Log.WARN, "配置更新解析失败 ($processTag)", it) }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            configPrefs = prefs
            configListener = listener
            diagnostic(Log.INFO, "已读取配置 ($processTag)：型号=" + (config.model.displayLabel() ?: "未启用") +
                "，空间尾巴=" + (config.qzone.displayLabel() ?: "未启用") + "，纯黑=${config.black}，星空=${config.stars}")
        }.onFailure { diagnostic(Log.WARN, "读取模块配置失败 ($processTag)", it) }
    }

    private fun settings(): OpenIcqConfig = config

    @Synchronized private fun startForQq(context: Context, loader: ClassLoader) {
        if (initialized) return
        initialized = true
        runCatching {
            val info = context.packageManager.getPackageInfo(OpenIcqSpec.QQ, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            val modern = info.versionName == OpenIcqSpec.VERSION_NAME && code == OpenIcqSpec.VERSION_CODE
            val legacy = info.versionName == OpenIcqSpec.LEGACY_QQ_VERSION && code == OpenIcqSpec.LEGACY_QQ_CODE
            if (!modern && !legacy) {
                diagnostic(Log.INFO, "QQ ${info.versionName}($code) 未适配，仅保留设备伪装 ($processTag)")
                return
            }
            if (modern) installQzone(loader)
            if (!mainProcess) return
            runCatching { QqBlackStars.install(this, loader, legacy, { config.black }, { config.stars }) }
                .onFailure { diagnostic(Log.WARN, "QQ 消息页纯黑星空未注册", it) }
            if (modern) runCatching { QqSettingsEntry.install(this, loader) }
                .onFailure { diagnostic(Log.WARN, "QQ 设置页入口未注册", it) }
            runCatching {
                val channel = getRemotePreferences(QqRestartSignal.GROUP)
                val observer = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == QqRestartSignal.KEY) runCatching { QqRestartSignal.handleRequest(channel) }
                }
                channel.registerOnSharedPreferenceChangeListener(observer)
                restartPrefs = channel
                restartListener = observer
            }.onFailure { diagnostic(Log.WARN, "重启监听未注册", it) }
        }.onFailure { diagnostic(Log.WARN, "QQ 初始化失败 ($processTag)", it) }
    }

    /** Qzone UI lives in the main process for feeds and in :qzone / :tool for H5 pages; classes may be absent. */
    private fun installQzone(loader: ClassLoader) {
        // The phone-tail H5 page may run in any WebView process; the hook only logs when its classes exist.
        runCatching { QqQzoneTail.install(this, loader, processTag, ::settings) }
            .onFailure { diagnostic(Log.WARN, "空间保存尾巴适配未注册 ($processTag)", it) }
        if (!mainProcess && processTag !in setOf("qzone", "tool")) return
        // The server lower-cases the stored tail; on this phone show it with the configured casing.
        runCatching { QqDisplayAdapter.install(this, loader, processTag, ::settings) }
            .onFailure { diagnostic(Log.WARN, "空间尾巴显示适配未注册 ($processTag)", it) }
        runCatching { QqQzoneTailDiagnostics.install(this, loader, processTag) { config.qzone.qzoneDisplayLabel() } }
            .onFailure { diagnostic(Log.WARN, "空间诊断未注册 ($processTag)", it) }
    }

    internal fun diagnostic(level: Int, message: String, error: Throwable? = null) =
        log(level, "OpenICQ", message, error)
}
