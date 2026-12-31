package org.runlove.oicq

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.Log
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.AbsListView
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** QQ message tab only. Preserve QQ's night-theme text, surfaces and touch feedback. */
internal object QqBlackStars {
    fun install(module: OpenIcqModule, loader: ClassLoader, legacy: Boolean, black: () -> Boolean, stars: () -> Boolean) {
        fun load(name: String) = Class.forName(name, false, loader)
        val conversation = load("com.tencent.mobileqq.activity.home.Conversation")
        val create = conversation.getDeclaredMethod(if (legacy) "onCreateView" else "notifyCreateView", LayoutInflater::class.java)
        val resume = conversation.getDeclaredMethod(if (legacy) "onResume" else "notifyResume", Boolean::class.javaPrimitiveType!!)
        val themeChange = conversation.getDeclaredMethod("onPostThemeChanged")
        val title = conversation.getMethod("getTitleView")
        val night = load("com.tencent.mobileqq.utils.QQTheme").getMethod("isNowThemeIsNight")
        val background = if (legacy) null else runCatching { conversation.getMethod("getListBackgroundView") }.getOrNull()
        val roots = WeakHashMap<Any, WeakReference<View>>()
        val applied = WeakHashMap<View, Skin>()
        val hit = AtomicBoolean()
        val failed = AtomicBoolean()

        val watched = WeakHashMap<View, Boolean>()
        val chatTints = WeakHashMap<EditText, ColorStateList?>()
        val chrome = setOf("AioTitleLayout", "AIOTitleRelativeLayout", "AioTitleLayoutSimple")
        val hiddenBlur = WeakHashMap<View, Int>()
        val chatHit = AtomicBoolean()
        val chatProbe = AtomicBoolean()
        val nav = setOf("QQTabWidget", "CustomedTabWidget")
        fun View.isMessageList(): Boolean = generateSequence(javaClass as Class<*>) { it.superclass }
            .any { it.name == "androidx.recyclerview.widget.RecyclerView" || it == AbsListView::class.java }
        fun visit(view: View, action: (View) -> Boolean) {
            if (!action(view) || view !is ViewGroup || view.isMessageList()) return
            for (i in 0 until view.childCount) visit(view.getChildAt(i), action)
        }
        fun restore(view: View) {
            val old = applied.remove(view) ?: return
            if (view.background === old.replacement) view.background = old.original
        }
        fun skin(view: View, stars: Boolean = false) {
            val current = view.background
            if (current != null && current === applied[view]?.replacement && (current is StarHeader) == stars) return
            val prior = applied[view]
            val original = if (prior != null && current === prior.replacement) prior.original else current
            val replacement = if (stars) StarHeader(view.resources.displayMetrics.density) else ColorDrawable(Color.BLACK)
            applied[view] = Skin(original, replacement)
            view.background = replacement
        }
        /** Page slots follow "black"; header slots show stars, or plain black when stars are off but black is on. */
        fun paint(view: View, night: Boolean, header: Boolean) {
            when {
                !night -> restore(view)
                header && stars() -> skin(view, true)
                black() -> skin(view, false)
                else -> restore(view)
            }
        }
        fun feedRow(view: View, dark: Boolean) {
            if (!dark) { restore(view); return }
            val drawable = view.background ?: return
            if (drawable is RecentBlackLayer || drawable is StarHeader) return
            val wrapped = RecentBlackLayer(drawable)
            applied[view] = Skin(drawable, wrapped)
            view.background = wrapped
            drawable.callback = wrapped
        }
        fun guarded(action: () -> Unit) {
            runCatching(action).onFailure {
                if (failed.compareAndSet(false, true)) module.log(Log.WARN, "OpenICQ", "QQ 纯黑星空界面更新失败", it)
            }
        }
        fun watch(root: View, refresh: () -> Unit) {
            if (watched.put(root, true) != null) return
            val listener = ViewTreeObserver.OnGlobalLayoutListener { guarded(refresh) }
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { v.viewTreeObserver.addOnGlobalLayoutListener(listener) }
                override fun onViewDetachedFromWindow(v: View) { v.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
            })
            if (root.isAttachedToWindow) root.viewTreeObserver.addOnGlobalLayoutListener(listener)
            root.post { guarded(refresh) }
        }
        fun update(root: View, header: View?, list: View?) {
            val isNight = night.invoke(null) == true
            val dark = isNight && black()
            fun apply(view: View, stars: Boolean = false) = paint(view, isNight, stars)
            apply(root)
            list?.let { apply(it) }
            header?.let { apply(it, true) }
            visit(root) { view ->
                if (view.isMessageList() && view.width >= root.width / 2) {
                    apply(view)
                    if (view is ViewGroup) for (i in 0 until view.childCount) {
                        val row = view.getChildAt(i)
                        if (row.width >= view.width * .9f) feedRow(row, dark)
                    }
                    var parent = view.parent as? View
                    while (parent != null && parent !== root && parent !== header) {
                        if (parent.width >= root.width / 2) apply(parent)
                        parent = parent.parent as? View
                    }
                }
                view !== header
            }
            visit(root.rootView) { view ->
                if (view.javaClass.simpleName in nav && view.javaClass.name.startsWith("com.tencent.")) apply(view)
                view !== root && view.javaClass.simpleName !in nav
            }
            if (isNight && header != null && hit.compareAndSet(false, true)) module.log(Log.INFO, "OpenICQ", "QQ 纯黑星空已应用到消息页")
        }
        fun refresh(instance: Any) {
            runCatching {
                val root = roots[instance]?.get() ?: return
                val header = title.invoke(instance) as? View
                val list = (background?.invoke(instance) as? View) ?: findListBackdrop(root)
                update(root, header, list)
            }.onFailure {
                if (failed.compareAndSet(false, true)) module.log(Log.WARN, "OpenICQ", "QQ 纯黑星空界面更新失败", it)
            }
        }
        fun isChrome(view: View, root: View): Boolean {
            val kind = view.javaClass.simpleName
            if (!view.javaClass.name.startsWith("com.tencent.")) return false
            if (kind in chrome) return true
            // NT AIO: a full-width "...Title..." container pinned to the top of the chat.
            if (!kind.contains("Title", ignoreCase = true) || root.width <= 0) return false
            val at = IntArray(2)
            val rootAt = IntArray(2)
            view.getLocationInWindow(at)
            root.getLocationInWindow(rootAt)
            return view.width >= root.width * .9f && view.height in 1..(root.height / 4) && at[1] - rootAt[1] < view.height
        }
        /** QQ 9 blurs the message list behind the title; hide that layer while the stars are shown. */
        fun blur(title: View, hide: Boolean) {
            visit(title) { v ->
                if (v !== title && v.javaClass.simpleName.contains("Blur", ignoreCase = true)) {
                    if (hide) {
                        if (!hiddenBlur.containsKey(v)) hiddenBlur[v] = v.visibility
                        if (v.visibility != View.INVISIBLE) v.visibility = View.INVISIBLE
                    } else hiddenBlur.remove(v)?.let { if (v.visibility != it) v.visibility = it }
                }
                true
            }
        }
        /**
         * The title bar starts below the status bar, so its stars stop there. Paint the same star field over the
         * status-bar strip as a foreground of the view that reaches the top of the window, aligned with the title
         * so the pattern continues seamlessly. Only that strip is drawn; nothing below the title is covered.
         */
        val bands = WeakHashMap<View, Pair<View, Drawable?>>()
        fun statusBand(root: View, title: View?, on: Boolean) {
            val prior = bands[root]
            fun clear() {
                prior?.let { (host, original) -> if (host.foreground is StarHeader) host.foreground = original }
                bands.remove(root)
            }
            if (!on || title == null || title.height <= 0) return clear()
            val at = IntArray(2)
            var host: View = root
            while (true) {
                host.getLocationInWindow(at)
                if (at[1] <= 0) break
                host = host.parent as? View ?: break
            }
            host.getLocationInWindow(at)
            val hostTop = at[1]
            title.getLocationInWindow(at)
            val band = at[1] - hostTop
            if (band <= 0 || band > title.height * 2) return clear()
            if (prior != null && prior.first !== host) clear()
            val total = band + title.height
            (title.background as? StarHeader)?.place(offset = band, total = total, limit = 0)
            val overlay = host.foreground as? StarHeader ?: StarHeader(root.resources.displayMetrics.density).also {
                if (bands[root] == null) {
                    bands[root] = host to host.foreground
                    root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) = Unit
                        override fun onViewDetachedFromWindow(v: View) { guarded { statusBand(root, null, false) } }
                    })
                }
                host.foreground = it
            }
            overlay.place(offset = 0, total = total, limit = band)
        }
        fun updateChat(root: View) {
            val isNight = night.invoke(null) == true
            val dark = isNight && black()
            fun apply(view: View, stars: Boolean = false) = paint(view, isNight, stars)
            apply(root)
            var titled = false
            var titleView: View? = null
            visit(root) { view ->
                val kind = view.javaClass.simpleName
                if (isChrome(view, root)) {
                    apply(view, true)
                    blur(view, isNight && (stars() || black()))
                    titled = true
                    titleView = view
                    return@visit false
                }
                if (view.javaClass.name.startsWith("com.tencent.") && kind == "InputLinearLayout") apply(view)
                if (view is EditText) {
                    val location = IntArray(2)
                    val rootLocation = IntArray(2)
                    view.getLocationInWindow(location)
                    root.getLocationInWindow(rootLocation)
                    if (root.height > 0 && location[1] - rootLocation[1] > root.height / 2) {
                        if (dark) {
                            if (!chatTints.containsKey(view)) chatTints[view] = view.backgroundTintList
                            val charcoal = 0xff1a1a1a.toInt()
                            if (view.background != null && view.backgroundTintList?.defaultColor != charcoal) {
                                view.backgroundTintList = ColorStateList.valueOf(charcoal)
                            }
                            // Recolor only nearby full-width containers, never the send button or keyboard.
                            val minimumWidth = root.width * .85f
                            var parent = view.parent as? View
                            repeat(4) {
                                val layer = parent ?: return@repeat
                                if (layer === root || layer.height > root.height / 3) return@repeat
                                if (layer.width >= minimumWidth) apply(layer)
                                parent = layer.parent as? View
                            }
                        } else if (chatTints.containsKey(view)) {
                            view.backgroundTintList = chatTints.remove(view)
                        }
                    }
                }
                true
            }
            statusBand(root, titleView, isNight && stars())
            if (titled && isNight && chatHit.compareAndSet(false, true)) module.log(Log.INFO, "OpenICQ",
                "聊天顶栏星空已应用（状态栏延伸=${bands[root] != null}）")
            if (!titled && isNight && root.width > 0 && chatProbe.compareAndSet(false, true)) {
                // Diagnostics only: tell which full-width views sit at the top when no title bar was recognized.
                val names = mutableListOf<String>()
                visit(root) { v ->
                    val at = IntArray(2)
                    v.getLocationInWindow(at)
                    if (v.width >= root.width * .9f && v.height in 1..(root.height / 4) && names.size < 30)
                        names += "${v.javaClass.name}@${at[1]}/${v.height}"
                    true
                }
                module.log(Log.WARN, "OpenICQ", "聊天页未找到顶栏，顶部候选: " + names.joinToString(", "))
            }
            if (!dark) visit(root) { view ->
                if (isChrome(view, root)) return@visit false // the header keeps stars when only "black" is off
                restore(view)
                if (view is EditText && chatTints.containsKey(view)) view.backgroundTintList = chatTints.remove(view)
                true
            }
        }
        val handles = mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
        try {
            handles += module.hook(create).intercept { chain ->
                val result = chain.proceed()
                val instance = chain.thisObject
                if (instance != null && result is View) {
                    roots[instance] = WeakReference(result)
                    val ref = WeakReference(instance)
                    watch(result) { ref.get()?.let(::refresh) }
                }
                result
            }
            for (method in listOf(resume, themeChange)) {
                handles += module.hook(method).intercept { chain ->
                    val result = chain.proceed()
                    chain.thisObject?.let(::refresh)
                    result
                }
            }
        } catch (e: Throwable) {
            handles.forEach { runCatching { it.unhook() } }
            throw e
        }
        module.log(Log.INFO, "OpenICQ", "已注册 QQ 消息页纯黑星空")
        runCatching {
            // QQ 9 (NT) moved the chat page to com.tencent.aio.main.fragment.ChatFragment.
            val chat = runCatching { load("com.tencent.aio.main.fragment.ChatFragment") }.getOrNull()
                ?: load("com.tencent.mobileqq.activity.ChatFragment")
            val createChat = chat.getDeclaredMethod("onCreateView", LayoutInflater::class.java, ViewGroup::class.java, Bundle::class.java)
            module.hook(createChat).intercept { chain ->
                val result = chain.proceed()
                if (result is View) guarded { watch(result) { updateChat(result) } }
                result
            }
        }.onFailure { module.log(Log.WARN, "OpenICQ", "未注册聊天黑底", it) }
    }

    private fun findListBackdrop(root: View): View? {
        if (root.javaClass.name == "com.tencent.mobileqq.activity.home.view.ListViewBackgroundView") return root
        if (root is ViewGroup) for (i in 0 until root.childCount) findListBackdrop(root.getChildAt(i))?.let { return it }
        return null
    }

    private class Skin(val original: Drawable?, val replacement: Drawable)
}

private class RecentBlackLayer(private val original: Drawable) : LayerDrawable(arrayOf(original)) {
    private var lastState = Int.MIN_VALUE
    private var lastDrawable: Drawable? = null
    private var black = false
    private val sample by lazy { android.graphics.Bitmap.createBitmap(7, 7, android.graphics.Bitmap.Config.ARGB_8888) }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        lastDrawable = null
    }

    override fun draw(canvas: Canvas) {
        val active = state.any { it == android.R.attr.state_pressed || it == android.R.attr.state_selected || it == android.R.attr.state_focused }
        val current = original.current
        val key = state.contentHashCode()
        if (!active && (lastDrawable !== current || lastState != key)) {
            lastDrawable = current
            lastState = key
            black = runCatching { sampleOrdinaryBackground(current) }.getOrDefault(false)
        }
        if (!active && black) {
            canvas.save()
            canvas.clipRect(bounds)
            canvas.drawColor(Color.BLACK)
            canvas.restore()
        } else super.draw(canvas)
    }

    private fun sampleOrdinaryBackground(current: Drawable): Boolean {
        fun ordinary(color: Int): Boolean = Color.alpha(color) == 255 && Color.red(color) == 27 &&
            Color.green(color) in 27..29 && Color.blue(color) in 28..32
        if (current is ColorDrawable) return ordinary(current.color)
        if (current is GradientDrawable) current.color?.let { return ordinary(it.getColorForState(state, it.defaultColor)) }
        val b = current.bounds
        if (b.isEmpty) return false
        sample.eraseColor(Color.TRANSPARENT)
        val probe = Canvas(sample)
        probe.scale(7f / b.width(), 7f / b.height())
        probe.translate(-b.left.toFloat(), -b.top.toFloat())
        current.draw(probe)
        return (0..6).all { y -> (0..6).all { x -> ordinary(sample.getPixel(x, y)) } }
    }
}

/** Static, original artwork; no animation loop and no touch overlay. */
internal class StarHeader(private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var opacity = 255
    private val stars = floatArrayOf(.041f,.33f, .165f,.61f, .185f,.37f, .253f,.62f, .359f,.82f,
        .434f,.39f, .461f,.68f, .574f,.30f, .615f,.70f, .728f,.79f, .759f,.48f, .902f,.50f)

    /** Virtual star field of height [total] px; bounds.top sits at [offset]; only the first [limit] px are drawn. */
    private var offset = 0
    private var total = 0
    private var limit = 0

    fun place(offset: Int, total: Int, limit: Int) {
        if (offset == this.offset && total == this.total && limit == this.limit) return
        this.offset = offset
        this.total = total
        this.limit = limit
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = (if (total > 0) total else b.height()).toFloat()
        val visible = if (limit > 0) minOf(limit, b.height()) else b.height()
        canvas.save()
        canvas.clipRect(b.left, b.top, b.right, b.top + visible)
        canvas.translate(b.left.toFloat(), (b.top - offset).toFloat())
        paint.color = Color.BLACK
        paint.alpha = opacity
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.color = 0xff72849a.toInt()
        paint.alpha = opacity * 27 / 255
        paint.strokeWidth = density
        canvas.drawLine(0f, h * .57f, w * .15f, h * .27f, paint)
        canvas.drawLine(w * .61f, h * .55f, w * .75f, h * .27f, paint)
        for (i in stars.indices step 2) {
            val x = stars[i] * w
            val y = stars[i + 1] * h
            val r = density * if (i % 6 == 0) 1.25f else .72f
            paint.color = 0xffaebbc9.toInt()
            paint.alpha = opacity * 12 / 255
            canvas.drawCircle(x, y, r * 1.9f, paint)
            paint.alpha = opacity * (if (i % 6 == 0) 44 else 26) / 255
            canvas.drawCircle(x, y, r, paint)
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = if (opacity == 255) PixelFormat.OPAQUE else PixelFormat.TRANSLUCENT
}
