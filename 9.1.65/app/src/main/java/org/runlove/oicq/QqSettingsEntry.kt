package org.runlove.oicq

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.Toast
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean

internal object QqSettingsEntry {
    fun install(module: OpenIcqModule, loader: ClassLoader) {
        // Exact settings provider and processor signatures from QQ 9.1.65 (9558), classes7.dex.
        fun load(name: String) = Class.forName(name, false, loader)
        val provider = load("com.tencent.mobileqq.setting.main.NewSettingConfigProvider")
        val processor = load("com.tencent.mobileqq.setting.processor.i")
        val group = load("com.tencent.mobileqq.setting.processor.b")
        val function = load("kotlin.jvm.functions.Function0")
        val unit = load("kotlin.Unit").getField("INSTANCE").get(null)
        val buildList = provider.getDeclaredMethod("f", Context::class.java)
        check(buildList.returnType == List::class.java)
        val createProcessor = processor.getDeclaredConstructor(Context::class.java, Int::class.javaPrimitiveType,
            CharSequence::class.java, Int::class.javaPrimitiveType).apply { isAccessible = true }
        val setClick = processor.getDeclaredMethod("y", function).apply { isAccessible = true }
        val createGroup = group.getDeclaredConstructor(List::class.java, CharSequence::class.java,
            CharSequence::class.java).apply { isAccessible = true }
        val rowId = View.generateViewId()
        val reported = AtomicBoolean()
        val failed = AtomicBoolean()
        module.hook(buildList).intercept { chain ->
            val original = chain.proceed()
            val context = chain.getArg(0) as? Context ?: return@intercept original
            val rows = original as? List<*> ?: return@intercept original
            if (rows.isEmpty() || !group.isInstance(rows.first())) return@intercept original
            runCatching {
                val icon = context.resources.getIdentifier("qui_tuning", "drawable", OpenIcqSpec.QQ)
                val item = createProcessor.newInstance(context, rowId, "OpenICQ", icon)
                val click = Proxy.newProxyInstance(function.classLoader, arrayOf(function)) { proxy, method, args ->
                    when (method.name) {
                        "invoke" -> { open(context); unit }
                        "equals" -> proxy === args?.getOrNull(0)
                        "hashCode" -> System.identityHashCode(proxy)
                        "toString" -> "OpenICQ settings callback"
                        else -> error("Unexpected callback method: ${method.name}")
                    }
                }
                setClick.invoke(item, click)
                val section = createGroup.newInstance(listOf(item), "", "")
                val updated = ArrayList<Any?>(rows.size + 1).apply {
                    addAll(rows)
                    add(2.coerceAtMost(size), section)
                }
                if (reported.compareAndSet(false, true)) module.diagnostic(Log.INFO, "已添加 QQ 设置页入口")
                updated
            }.getOrElse {
                if (failed.compareAndSet(false, true)) module.diagnostic(Log.WARN, "QQ 设置页入口未添加", it)
                original
            }
        }
    }

    private fun open(context: Context) {
        val intent = Intent(MainActivity.OPEN_SETTINGS).setClassName("org.runlove.oicq", "org.runlove.oicq.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "无法打开 OpenICQ，请从桌面打开。", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, "无法打开 OpenICQ，请从桌面打开。", Toast.LENGTH_SHORT).show()
        }
    }
}
