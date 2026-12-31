package org.runlove.oicq

import android.util.Log

/**
 * Java-side model spoof. Only the model is changed (Build.MODEL / ro.product.model / marketname / Pandora);
 * the brand stays the real device's. The configured text is used verbatim. QQ must be restarted.
 */
internal object QqModelSpoof {
    fun install(module: OpenIcqModule, loader: ClassLoader, setting: DeviceSetting) {
        val model = setting.displayLabel() ?: return
        if (model.length > 64 || model.any { it.isISOControl() }) return
        if (DeviceIdentity.realModel.isEmpty()) DeviceIdentity.realModel = android.os.Build.MODEL
        var systemPropertiesHook = false
        var pandoraHook = false
        var buildModel = false

        runCatching {
            val sp = Class.forName("android.os.SystemProperties", false, loader)
            val one = sp.getDeclaredMethod("get", String::class.java)
            val two = sp.getDeclaredMethod("get", String::class.java, String::class.java)
            fun valueFor(key: String?): String? =
                if (key == "ro.product.model" || key == "ro.product.marketname") model else null
            module.hook(one).intercept { chain ->
                val original = chain.proceed()
                valueFor(chain.getArg(0) as? String) ?: original
            }
            module.hook(two).intercept { chain ->
                val original = chain.proceed()
                valueFor(chain.getArg(0) as? String) ?: original
            }
            systemPropertiesHook = true
        }.onFailure { module.log(Log.WARN, "OpenICQ", "SystemProperties 伪装未注册", it) }

        runCatching {
            val monitor = Class.forName("com.tencent.qmethod.pandoraex.monitor.DeviceInfoMonitor", false, loader)
            module.hook(monitor.getDeclaredMethod("getModel")).intercept { model }
            pandoraHook = true
        }.onFailure { module.log(Log.WARN, "OpenICQ", "Pandora 型号伪装未注册", it) }

        runCatching {
            val field = android.os.Build::class.java.getDeclaredField("MODEL")
            field.isAccessible = true
            field.set(null, model)
            buildModel = field.get(null) == model
        }.onFailure { module.log(Log.WARN, "OpenICQ", "Build.MODEL 改写失败", it) }

        module.log(Log.INFO, "OpenICQ",
            "型号伪装=$model 生效(品牌保持 ${android.os.Build.MANUFACTURER}; SystemProperties=$systemPropertiesHook, " +
                "Pandora=$pandoraHook, Build.MODEL=$buildModel)")
    }
}
