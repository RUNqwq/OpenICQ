package org.runlove.oicq

internal object OpenIcqSpec {
    const val QQ = "com.tencent.mobileqq"
    const val VERSION_NAME = "9.3.50"
    const val VERSION_CODE = 15730L
    const val LEGACY_QQ_VERSION = "8.9.63"
    const val LEGACY_QQ_CODE = 4194L
    const val API = 102
    const val GROUP = "openicq_config"
    const val KEY = "toml"
    const val UI_FILE = "OicqConfig.toml"
    const val QQ_FILE = "QQConfig.toml"
    const val LEGACY_FILE = "openicq.json"
    const val MAX_BYTES = 16_384
}

/** [label] is the model (Build.MODEL); [brand] is optional and only used by the device spoof. */
internal data class DeviceSetting(val enabled: Boolean = false, val label: String = "", val brand: String = "") {
    fun displayLabel(): String? = label.trim().takeIf { enabled && it.isNotEmpty() }
    fun qzoneDisplayLabel(): String? = displayLabel()?.takeIf { isLiteralQzoneLabel(it) }
    fun toToml(section: String) = buildString {
        fun quote(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        append("[$section]\n")
        append("enabled = ").append(enabled).append('\n')
        if (brand.isNotEmpty()) append("brand = ").append(quote(brand)).append('\n')
        append("label = ").append(quote(label)).append('\n')
    }

    companion object {
        fun isLiteralQzoneLabel(value: String): Boolean = value.none { it in "<>[]{}&;=\u001b" }

        fun read(enabled: Boolean, label: String, brand: String = ""): DeviceSetting {
            require(label.length <= 64 && label.none { it.isISOControl() } && brand.length <= 32 && brand.none { it.isISOControl() }) {
                ValidationCopy.设备名称无效
            }
            return DeviceSetting(enabled, label, brand)
        }
    }
}

internal data class OpenIcqConfig(
    val dark: Boolean = false,
    val model: DeviceSetting = DeviceSetting(),
    val qzone: DeviceSetting = DeviceSetting(),
    val online: DeviceSetting = DeviceSetting(),
    /** QQ night palette -> pure black (8.9.19 style). */
    val black: Boolean = true,
    /** Starry title bar on the message tab and inside chats. */
    val stars: Boolean = true,
) {
    fun encodeUi() = "schemaVersion = 1\ndark = $dark\n"

    private fun themeToml() = "[theme]\nblack = $black\nstars = $stars\n"
    fun encodeQq() = "schemaVersion = 1\n\n" + model.toToml("model") + "\n" + qzone.toToml("qzone") + "\n" + themeToml()
    fun encodeSnapshot() = encodeUi() + "\n" + model.toToml("model") + "\n" + qzone.toToml("qzone") + "\n" + themeToml()

    companion object {
        fun decodeUi(text: String): OpenIcqConfig = decodeUiPart(text) ?: OpenIcqConfig()
        fun decodeQq(text: String): OpenIcqConfig = parse(text).let {
            OpenIcqConfig(model = merged(it) ?: DeviceSetting(), qzone = section(it, "qzone") ?: DeviceSetting(),
                black = bool(it, "theme.black", true), stars = bool(it, "theme.stars", true))
        }
        /** (black, stars) when the file has a [theme] section. */
        fun decodeThemePart(text: String): Pair<Boolean, Boolean>? = parse(text).let {
            if ("theme.black" !in it && "theme.stars" !in it) null
            else bool(it, "theme.black", true) to bool(it, "theme.stars", true)
        }
        fun decodeQzonePart(text: String): DeviceSetting? = section(parse(text), "qzone")
        fun decodeUiPart(text: String): OpenIcqConfig? = parse(text).let {
            if ("dark" in it) OpenIcqConfig(dark = bool(it, "dark", false)) else null
        }
        fun decodeModelPart(text: String): DeviceSetting? = merged(parse(text))

        /** Older snapshots repeat the same root schemaVersion when joining the two sections. */
        fun decodeSnapshot(text: String): OpenIcqConfig = parse(text, snapshot = true).let {
            OpenIcqConfig(dark = bool(it, "dark", false), model = merged(it) ?: DeviceSetting(),
                qzone = section(it, "qzone") ?: DeviceSetting(),
                black = bool(it, "theme.black", true), stars = bool(it, "theme.stars", true))
        }

        fun decodeLegacy(text: String): OpenIcqConfig {
            val json = org.json.JSONObject(text.removePrefix("\uFEFF"))
            require(json.opt("schemaVersion") == 1) { ValidationCopy.不支持的旧配置版本 }
            val models = listOf("modelSpoof", "qzoneDevice", "onlineDevice").mapNotNull { key ->
                json.optJSONObject(key)?.let { DeviceSetting.read(it.optBoolean("enabled", false), it.optString("label", "")) }
            }
            return OpenIcqConfig(json.optBoolean("dark", false),
                models.firstOrNull { it.displayLabel() != null } ?: models.firstOrNull() ?: DeviceSetting())
        }

        private fun section(fields: Map<String, String>, section: String): DeviceSetting? {
            if ("$section.enabled" !in fields && "$section.label" !in fields) return null
            return DeviceSetting.read(bool(fields, "$section.enabled", false), text(fields, "$section.label"),
                text(fields, "$section.brand"))
        }

        // The canonical section takes precedence; [online] is an old alias. [qzone] is now its own feature.
        private fun merged(fields: Map<String, String>): DeviceSetting? =
            section(fields, "model") ?: section(fields, "online")

        private fun parse(rawText: String, snapshot: Boolean = false): Map<String, String> {
            require(rawText.toByteArray(Charsets.UTF_8).size <= OpenIcqSpec.MAX_BYTES) { ValidationCopy.配置文件过大 }
            val text = rawText.removePrefix("\uFEFF").trimEnd('\u0000')
            require('\u0000' !in text) { ValidationCopy.配置文件包含空字符 }
            val fields = HashMap<String, String>()
            var section = ""
            for ((index, rawLine) in text.lineSequence().withIndex()) {
                val line = stripComment(rawLine).trim()
                if (line.isEmpty()) continue
                if (line.startsWith("[") && line.endsWith("]")) {
                    section = line.substring(1, line.length - 1).trim()
                    require(section.isNotEmpty()) { ValidationCopy.配置节名称为空(index + 1) }
                    continue
                }
                val eq = line.indexOf('=')
                require(eq > 0) { ValidationCopy.配置行无法解析(index + 1) }
                val key = line.take(eq).trim()
                require(key.isNotEmpty()) { ValidationCopy.配置键名为空(index + 1) }
                val value = line.substring(eq + 1).trim()
                val field = if (section.isEmpty()) key else "$section.$key"
                val previous = fields.put(field, value)
                require(previous == null || (snapshot && field == "schemaVersion" && previous == value)) {
                    ValidationCopy.重复定义字段(index + 1, field)
                }
            }
            val version = fields["schemaVersion"]
            require(version == null || version == "1") { ValidationCopy.不支持的配置格式(version) }
            return fields
        }

        private fun stripComment(line: String): String {
            var quote: Char? = null
            var escaped = false
            line.forEachIndexed { index, c ->
                when {
                    escaped -> escaped = false
                    quote == '"' && c == '\\' -> escaped = true
                    quote == c -> quote = null
                    quote == null && (c == '"' || c == '\'') -> quote = c
                    quote == null && c == '#' -> return line.take(index)
                }
            }
            return line
        }

        private fun bool(fields: Map<String, String>, key: String, fallback: Boolean): Boolean =
            when (fields[key]) {
                null -> fallback
                "true" -> true
                "false" -> false
                else -> error(ValidationCopy.应为布尔值(key))
            }

        private fun text(fields: Map<String, String>, key: String): String {
            val v = fields[key] ?: return ""
            val quote = v.firstOrNull()
            require(v.length >= 2 && (quote == '"' || quote == '\'') && v.last() == quote) { ValidationCopy.应为字符串(key) }
            return buildString {
                var i = 1
                while (i < v.lastIndex) {
                    val c = v[i++]
                    require(c != quote) { ValidationCopy.包含未转义引号(key) }
                    if (c == '\\' && quote == '"') {
                        require(i < v.lastIndex && v[i] in "\\\"") { ValidationCopy.包含不支持的转义(key) }
                        append(v[i++])
                    } else append(c)
                }
            }
        }
    }
}
