package org.runlove.oicq

import android.os.Handler
import android.util.Log

/** Observe the official flow; test the configured label only for an existing publish tail. */
internal object QqQzoneTailDiagnostics {
    fun install(module: OpenIcqModule, loader: ClassLoader, process: String, label: () -> String?) {
        fun load(name: String) = Class.forName(name, false, loader)
        fun trace(stage: String, state: String) = module.diagnostic(Log.INFO, "空间诊断/$stage: $state ($process)")
        fun register(stage: String, install: () -> Unit) {
            runCatching(install).onSuccess { trace(stage, "已注册") }.onFailure {
                module.diagnostic(Log.WARN, "空间诊断/$stage: 注册失败 (${it.javaClass.simpleName}) ($process)")
            }
        }
        fun response(stage: String, service: String, describe: (Any?) -> String) = register(stage) {
            val task = load("com.qzone.common.business.task.QZoneTask")
            val request = task.getField("mRequest")
            val rsp = request.type.getField("rsp")
            val method = load("com.qzone.personalize.phonetail.service.$service").getDeclaredMethod("onTaskResponse", task)
            module.hook(method).intercept { chain ->
                runCatching {
                    val req = chain.getArg(0)?.let { request.get(it) }
                    trace(stage, describe(req?.let { rsp.get(it) }))
                }.onFailure { trace(stage, "读取诊断状态失败") }
                chain.proceed()
            }
        }
        response("加载回调", "a") { rsp ->
            val count = (rsp?.javaClass?.getField("vecDeviceInfo")?.get(rsp) as? Collection<*>)?.size
            if (count == null) "未读到候选" else "候选数=$count"
        }
        register("确认请求") {
            val method = load("com.qzone.personalize.phonetail.service.b").getDeclaredMethod(
                "a", String::class.java, String::class.java, Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!, Handler::class.java,
            )
            module.hook(method).intercept { chain ->
                val result = chain.proceed()
                trace("确认请求", "QQ 设置尾巴请求入口已返回")
                result
            }
        }
        response("确认回调", "b") { rsp ->
            if (rsp == null) "未见响应体" else runCatching {
                val name = rsp.javaClass.getField("strTailName").get(rsp)
                val plain = rsp.javaClass.getField("strTailNoIcon").get(rsp)
                "服务器保存的尾巴=「$plain」（带图标：$name）"
            }.getOrDefault("有响应体（未能读取尾巴名）")
        }
        register("详情回包") {
            val task = load("com.qzone.common.business.task.QZoneTask")
            val service = load("com.qzone.detail.business.service.QZoneDetailService")
            val detail = load("NS_MOBILE_FEEDS.mobile_detail_rsp").getField("detail_data")
            val feed = load("com.qzone.proxy.feedcomponent.model.BusinessFeedData")
            val create = feed.getDeclaredMethod("createFrom", detail.type)
            val refer = feed.getMethod("getReferInfo")
            val icon = refer.returnType.getField("iconToken")
            val name = refer.returnType.getField("appNameReadableStr")
            val inDetail = ThreadLocal<Any?>()
            val request = task.getField("mRequest")
            val rsp = request.type.getField("rsp")
            val detailMethod = service.getDeclaredMethod("onTaskResponse", task)
            val handle = module.hook(create).intercept { chain ->
                val result = chain.proceed()
                val target = inDetail.get()
                if (target != null && target === chain.getArg(0)) runCatching {
                    val info = result?.let { refer.invoke(it) }
                    val state = if (info != null && icon.get(info) == "phone") tailMatch(name.get(info) as? String, label())
                        else "未识别为手机标识"
                    trace("详情回包", "转换后的手机标识=$state")
                }.onFailure { trace("详情回包", "解析诊断失败 (${it.javaClass.simpleName})") }
                result
            }
            try {
                module.hook(detailMethod).intercept { chain ->
                    val previous = inDetail.get()
                    val target = runCatching {
                        val reply = chain.getArg(0)?.let { request.get(it) }?.let { rsp.get(it) }
                        reply?.takeIf { detail.declaringClass.isInstance(it) }?.let { detail.get(it) }
                    }.getOrNull()
                    if (target == null && previous == null) return@intercept chain.proceed()
                    if (target == null) inDetail.remove() else inDetail.set(target)
                    try { chain.proceed() } finally {
                        if (previous == null) inDetail.remove() else inDetail.set(previous)
                    }
                }
            } catch (e: Throwable) {
                handle.unhook()
                throw e
            }
        }
        register("发布尾巴") {
            val request = load("com.qzone.common.protocol.request.QZoneRequest")
            val mood = load("com.qzone.publish.business.protocol.QZonePublishMoodRequest")
            val transport = load("cooperation.qzone.QzoneExternalRequest")
            val tail = request.getDeclaredMethod("getDeviceTail")
            val encode = transport.getDeclaredMethod("getEncodedUniParameter")
            val scope = ThreadLocal<Publish>()
            val handle = module.hook(tail).intercept { chain ->
                val result = chain.proceed()
                val current = scope.get()?.takeIf { it.request === chain.thisObject } ?: return@intercept result
                val original = result as? String
                val expected = current.label
                current.before = tailMatch(original, expected)
                val outgoing = when {
                    expected == null -> result.also { current.action = "配置未启用或未读取" }
                    original.isNullOrEmpty() -> result.also { current.action = "QQ 未提供尾巴，不添加" }
                    !isRequestLabel(expected) || !DeviceSetting.isLiteralQzoneLabel(expected) ->
                        result.also { current.action = "标签含不支持字符，保留原值" }
                    original == expected -> result.also { current.action = "原值已匹配" }
                    else -> result.also { current.action = "与配置不同（只在保存手机标识时改写，发布时不动）" }
                }
                current.after = tailMatch(outgoing as? String, expected)
                outgoing
            }
            try {
                module.hook(encode).intercept { chain ->
                    val receiver = chain.thisObject
                    if (receiver == null || !mood.isInstance(receiver)) return@intercept chain.proceed()
                    val prior = scope.get()
                    val current = Publish(receiver, label())
                    scope.set(current)
                    try {
                        val result = chain.proceed()
                        trace("发布尾巴", "tail_name: 原值=${current.before}；编码输入=${current.after}；${current.action}；编码=${if (result is ByteArray && result.isNotEmpty()) "有数据" else "无数据"}")
                        result
                    } finally {
                        if (prior == null) scope.remove() else scope.set(prior)
                    }
                }
            } catch (e: Throwable) {
                handle.unhook()
                throw e
            }
        }
    }

    private class Publish(val request: Any, val label: String?) {
        var before = "未观察到读取"
        var after = "未观察到读取"
        var action = "未命中尾巴读取"
    }
}

internal fun tailMatch(value: String?, label: String?): String = when {
    value.isNullOrEmpty() -> "空"
    label == null -> "有值（未启用配置）"
    value == label -> "精确匹配"
    value.equals(label, ignoreCase = true) -> "仅大小写不同"
    else -> "与配置不同"
}
