package org.runlove.oicq

import android.net.Uri
import android.os.Looper
import android.util.Log
import android.view.View
import io.github.libxposed.api.XposedInterface.Chain
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

internal object QqDisplayAdapter {
    // A matching target exists in 9558; feature coverage still needs a device test.
    const val QZONE_AVAILABLE = true
    const val ONLINE_AVAILABLE = false

    fun install(module: OpenIcqModule, loader: ClassLoader, settings: () -> OpenIcqConfig) {
        runCatching { installQzoneLabel(module, loader, settings) }.onFailure {
            module.log(Log.WARN, "OpenICQ", "QQ 空间显示适配未注册", it)
        }
    }

    private fun installQzoneLabel(module: OpenIcqModule, loader: ClassLoader, settings: () -> OpenIcqConfig) {
        fun load(name: String) = Class.forName(name, false, loader)
        val feed = load("com.qzone.proxy.feedcomponent.model.BusinessFeedData")
        val refer = load("com.qzone.proxy.feedcomponent.model.CellReferInfo")
        val presenter = load("com.qzone.reborn.feedx.presenter.bd")
        val render = presenter.getDeclaredMethod("n0", feed, refer)
        check(render.returnType == Void.TYPE && !Modifier.isStatic(render.modifiers))
        val viewField = presenter.getDeclaredField("N").apply { isAccessible = true }
        val appName = refer.getField("appName")
        val actionUrl = refer.getField("actionUrl")
        val iconToken = refer.getField("iconToken")
        val getUser = feed.getMethod("getUser")
        val userId = getUser.returnType.getField("uin")
        val app = load("com.tencent.common.app.BaseApplicationImpl")
        val getApp = app.getMethod("getApplication")
        val getRuntime = app.getMethod("getRuntime")
        val getAccount = load("mqq.app.AppRuntime").getMethod("getCurrentAccountUin")
        val cellText = load("com.qzone.proxy.feedcomponent.text.CellTextView")
        check(cellText.isAssignableFrom(viewField.type) && View::class.java.isAssignableFrom(cellText))
        val setRichText = cellText.getDeclaredMethod("setRichText", CharSequence::class.java)
        check(setRichText.returnType == ArrayList::class.java && !Modifier.isStatic(setRichText.modifiers))
        val logged = AtomicBoolean()
        val pending = ThreadLocal<TailRender?>()

        fun candidate(chain: Chain): TailRender? {
            val name = settings().qzone.qzoneDisplayLabel() ?: return null
            if (Looper.myLooper() != Looper.getMainLooper()) return null
            val model = chain.getArg(0) ?: return null
            val tail = chain.getArg(1) ?: return null
            val original = appName.get(tail) as? String ?: return null
            if (original.isBlank() || original == name || iconToken.get(tail) != "phone") return null
            // Only restore the casing of the tail the server already stored for us; never rename other devices.
            if (!original.trim().equals(name.trim(), ignoreCase = true)) return null
            val address = (actionUrl.get(tail) as? String)?.let(Uri::parse) ?: return null
            if (address.scheme != "mqzone" || address.authority != "arouse" || address.path != "/setphonetag") return null
            val user = getUser.invoke(model) ?: return null
            val author = (userId.get(user) as? Number)?.toLong() ?: return null
            val application = getApp.invoke(null) ?: return null
            val runtime = getRuntime.invoke(application) ?: return null
            val account = (getAccount.invoke(runtime) as? String)?.toLongOrNull() ?: return null
            if (author <= 0L || author != account) return null
            // Resolve the field after QQ has entered n0, since the view may be initialized lazily.
            return TailRender(chain.thisObject ?: return null, original, name)
        }

        val textHook = module.hook(setRichText).intercept { chain ->
            val scope = pending.get()
            if (scope == null || scope.replacedView != null || chain.getArg(0) !is String ||
                chain.getArg(0) != scope.original) return@intercept chain.proceed()
            val view = runCatching { viewField.get(scope.presenter) as? View }.getOrNull()
            if (view == null || chain.thisObject !== view) return@intercept chain.proceed()
            val result = chain.proceed(arrayOf<Any?>(scope.replacement))
            scope.replacedView = view
            result
        }
        try {
            module.hook(render).intercept { chain ->
                val previous = pending.get()
                val scope = runCatching { candidate(chain) }.getOrNull()
                if (scope == null && previous == null) return@intercept chain.proceed()
                if (scope == null) pending.remove() else pending.set(scope)
                try {
                    val result = chain.proceed()
                    scope?.replacedView?.let { view ->
                        runCatching {
                            if (view.contentDescription?.toString() == scope.original) {
                                view.contentDescription = scope.replacement
                            }
                            if (logged.compareAndSet(false, true)) {
                                module.log(Log.INFO, "OpenICQ", "首次命中本人空间机型显示")
                            }
                        }
                    }
                    result
                } finally {
                    if (previous == null) pending.remove() else pending.set(previous)
                }
            }
        } catch (e: Exception) {
            textHook.unhook()
            throw e
        }
        module.log(Log.INFO, "OpenICQ", "已注册 QQ 空间机型显示适配，等待命中")
    }

    private class TailRender(val presenter: Any, val original: String, val replacement: String) {
        var replacedView: View? = null
    }
}
