package org.runlove.oicq

import android.content.Context
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * QQ 9.1.65 night theme ("1103 普通黑") paints pages with blue-gray QUI tokens (#0F1113 / #1A1C1E / #212325).
 * QQ 8.9.19's night tokens were neutral pure black (bg_list/fullpage #000000, card #262626, stick #1A1A1A).
 * The skin engine resolves every token through ThemeConfigParser.parseBusinessConfig(); we rewrite its result
 * so all pages using QUI tokens follow the 8.9.19 palette. Text, icons and brand colors are untouched.
 */
internal object QqNightBlack {
    private const val NIGHT_THEME = "1103"
    private const val PROBE = "qui_common_bg_bottom_standard.xml"

    private val overrides = mapOf(
        // page backgrounds
        "qui_common_bg_bottom_standard.xml" to "#000000",
        "qui_common_bg_bottom_light.xml" to "#000000",
        "qui_common_bg_bottom_brand.xml" to "#0D0D0D",
        "qui_common_bg_aio_01.xml" to "#000000",
        "qui_common_bg_aio_02.xml" to "#000000",
        "qui_common_bg_aio_03.xml" to "#000000",
        "qui_common_bg_aio_04.xml" to "#000000",
        // title bars / tab bar (keep QQ's translucency, drop the blue-gray)
        "qui_common_bg_nav_primary.xml" to "#000000",
        "qui_common_bg_nav_secondary.xml" to "#000000",
        "qui_common_bg_nav_aio.xml" to "#E6000000",
        "qui_common_bg_nav_bottom_aio.xml" to "#E6000000",
        "qui_common_bg_nav_bottom.xml" to "#E6000000",
        // list rows: 8.9.19 bg_list / bg_list_pressed / bg_list_stick
        "qui_common_fill_light_primary.xml" to "#000000",
        "qui_common_fill_light_primary_pressed.xml" to "#FF262626",
        "qui_common_fill_light_primary_stick.xml" to "#FF1A1A1A",
        "qui_common_fill_light_secondary.xml" to "#1A1A1A",
        "qui_common_fill_light_secondary_pressed.xml" to "#FF262626",
        // cards, dialogs, popups: 8.9.19 neutral grays
        "qui_common_bg_middle_standard.xml" to "#0D0D0D",
        "qui_common_bg_middle_light.xml" to "#1A1A1A",
        "qui_common_bg_top_light.xml" to "#262626",
        "qui_common_bg_top_light_pressed.xml" to "#FF333333",
        "qui_common_bubble_guest.xml" to "#262626",
        "qui_common_bubble_guest_secondary.xml" to "#CC262626",
    )

    fun install(module: OpenIcqModule, loader: ClassLoader, process: String, enabled: () -> Boolean) {
        val parser = Class.forName("com.tencent.mobileqq.vas.theme.ThemeConfigParser", false, loader)
        val item = Class.forName("com.tencent.mobileqq.vas.theme.ThemeConfigItem", false, loader)
        val parse = parser.getDeclaredMethod("parseBusinessConfig", Context::class.java, String::class.java)
        val colors = item.getMethod("getTintColorMap")
        check(parse.returnType == item && Map::class.java.isAssignableFrom(colors.returnType)) { "夜间主题解析签名不匹配" }
        val hit = AtomicBoolean()
        module.hook(parse).intercept { chain ->
            val result = chain.proceed()
            if (!enabled()) return@intercept result
            runCatching {
                val theme = chain.getArg(1) as? String
                @Suppress("UNCHECKED_CAST")
                val map = result?.let { colors.invoke(it) } as? MutableMap<String, String> ?: return@runCatching
                if (theme != NIGHT_THEME && map[PROBE] != "#0F1113") return@runCatching
                var changed = 0
                for ((key, value) in overrides) if (key in map && map[key] != value) { map[key] = value; changed++ }
                if (changed > 0 && hit.compareAndSet(false, true)) {
                    module.diagnostic(Log.INFO, "夜间纯黑已应用：主题 $theme 改写 $changed 个颜色 ($process)")
                }
            }.onFailure { module.diagnostic(Log.WARN, "夜间纯黑改写失败 ($process)", it) }
            result
        }
        module.diagnostic(Log.INFO, "已注册夜间纯黑主题 ($process)")
    }
}
