package org.runlove.oicq

import android.util.Log

/**
 * QQ 9.1.65 "我的手机标识": the only thing that reaches the server is SetUserTailReq(strIdentifySqua, strDiyMemo, iDiyTag),
 * where strIdentifySqua is "strShow=<name>;strColor=<color>". The server stores strShow as sent and the tail is then
 * fixed for every later post. So we touch nothing locally (candidate list, own feeds stay as QQ shows them) and only
 * rewrite strShow in this one outgoing request.
 */
internal object QqQzoneTail {
    fun install(module: OpenIcqModule, loader: ClassLoader, settings: () -> OpenIcqConfig) {
        val req = Class.forName("NS_MOBILE_EXTRA.SetUserTailReq", false, loader)
        val ctor = req.getDeclaredConstructor(String::class.java, String::class.java, Int::class.javaPrimitiveType!!)
        module.hook(ctor).intercept { chain ->
            val squa = chain.getArg(0) as? String
            val label = settings().qzone.qzoneDisplayLabel()?.takeIf(::isRequestLabel)
            val fixed = if (squa != null && label != null) applySqua(squa, label) else squa
            module.log(Log.INFO, "OpenICQ", "空间保存尾巴: squa=$squa diy=${chain.getArg(1)} tag=${chain.getArg(2)}" +
                if (fixed != squa) " → 发送 $fixed" else "（未改写）")
            if (fixed != squa) chain.proceed(arrayOf(fixed, chain.getArg(1), chain.getArg(2))) else chain.proceed()
        }
        module.log(Log.INFO, "OpenICQ", "已注册空间保存尾巴适配")
    }

    /** Replace strShow of a real phone candidate; "Android" and "不显示" (empty) are left alone. */
    private fun applySqua(squa: String, label: String): String {
        val show = showOf(squa) ?: return squa
        if (show.isBlank() || show.equals("Android", ignoreCase = true) || show == label) return squa
        return withShow(squa, label)
    }
}

internal fun showOf(squa: String): String? {
    val key = "strShow="
    val start = squa.indexOf(key).takeIf { it >= 0 }?.plus(key.length) ?: return null
    val end = squa.indexOf(';', start).let { if (it < 0) squa.length else it }
    return squa.substring(start, end)
}

internal fun withShow(squa: String, value: String): String {
    val key = "strShow="
    val start = squa.indexOf(key).takeIf { it >= 0 }?.plus(key.length) ?: return squa
    val end = squa.indexOf(';', start).let { if (it < 0) squa.length else it }
    return squa.replaceRange(start, end, value)
}

internal object DeviceIdentity {
    @Volatile var realModel: String = ""
}
