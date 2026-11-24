package org.runlove.oicq

import android.util.Log

/** QQ 9.1.65: replace only the model sent in the native Qzone mood-publish request. */
internal object QqQzonePublishModel {
    private const val REQUEST = "com.qzone.common.protocol.request.QZoneRequest"
    private const val PUBLISH_MOOD = "com.qzone.publish.business.protocol.QZonePublishMoodRequest"

    fun install(module: OpenIcqModule, loader: ClassLoader, process: String, label: () -> String?) {
        val request = Class.forName(REQUEST, false, loader)
        val publishMood = Class.forName(PUBLISH_MOOD, false, loader)
        val getDeviceInfo = request.getDeclaredMethod("getDeviceInfo")
        check(getDeviceInfo.returnType == String::class.java && request.isAssignableFrom(publishMood)) {
            "空间发布请求签名不匹配"
        }

        module.hook(getDeviceInfo).intercept { chain ->
            val original = chain.proceed()
            if (!publishMood.isInstance(chain.thisObject) || original !is String) return@intercept original
            val name = label()
            val patched = name?.takeIf(::isRequestLabel)?.let { withRequestModel(original, it) }
            val state = when {
                name == null -> "未启用或未读取配置"
                !isRequestLabel(name) -> "配置含不支持字符，保留原值"
                patched == null -> "未找到唯一字段，保留原值"
                else -> "精确匹配；${if (patched == original) "原值已匹配" else "已改写"}"
            }
            module.diagnostic(Log.INFO, "空间诊断/发布型号: m=$state ($process)")
            patched ?: original
        }
        module.diagnostic(Log.INFO, "空间说说发布型号 hook 已注册 ($process)")
    }
}

internal fun isRequestLabel(value: String): Boolean =
    value.isNotBlank() && value.length <= 64 && value.none { it.isISOControl() || it in "&=%+" }

/** Replace the one exact key, preserving every other byte of the unescaped request fields. */
internal fun withRequestModel(info: String, label: String): String? {
    var fieldStart = 0
    var valueStart = -1
    var valueEnd = -1
    while (fieldStart < info.length) {
        val end = info.indexOf('&', fieldStart).let { if (it < 0) info.length else it }
        if (info.startsWith("m=", fieldStart)) {
            if (valueStart >= 0) return null
            valueStart = fieldStart + 2
            valueEnd = end
        }
        if (end == info.length) break
        fieldStart = end + 1
    }
    return if (valueStart < 0) null else info.replaceRange(valueStart, valueEnd, label)
}
