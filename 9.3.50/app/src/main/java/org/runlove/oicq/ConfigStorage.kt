package org.runlove.oicq

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Docs
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.OutputStream
import java.nio.ByteBuffer

class OpenIcqApp : Application() {
    internal val service = MutableStateFlow<XposedService?>(null)
    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) { this@OpenIcqApp.service.value = service }
            override fun onServiceDied(service: XposedService) {
                this@OpenIcqApp.service.compareAndSet(service, null)
            }
        })
    }
}

internal class ConfigStorage(private val ctx: Context) {
    private val resolver get() = ctx.contentResolver
    private val local = ctx.getSharedPreferences("openicq_local", Context.MODE_PRIVATE)
    val tree: Uri? get() = local.getString("tree", null)?.let(Uri::parse)
    val wasPrompted get() = local.getBoolean("folder_prompted", false)
    fun markPrompted() { local.edit().putBoolean("folder_prompted", true).apply() }
    fun snapshot() = runCatching { local.getString("snapshot", null)?.let(OpenIcqConfig::decodeSnapshot) }
        .getOrNull() ?: OpenIcqConfig()

    private fun remember(config: OpenIcqConfig) {
        local.edit().putString("snapshot", config.encodeSnapshot()).apply()
    }

    var lastReadInfo: String = ""
        private set

    fun select(uri: Uri): OpenIcqConfig {
        val old = tree
        val readFlag = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val writeFlag = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val previousFlags = persistedFlags(uri)
        try {
            runCatching { resolver.takePersistableUriPermission(uri, readFlag or writeFlag) }
                .recoverCatching { resolver.takePersistableUriPermission(uri, readFlag) }
                .getOrThrow()
            val config = readFolder(uri, snapshot())
            local.edit().putString("tree", uri.toString()).putString("snapshot", config.encodeSnapshot()).apply()
            if (old != null && old != uri) release(old, persistedFlags(old))
            return config
        } catch (e: Exception) {
            if (old != uri) release(uri, persistedFlags(uri) and previousFlags.inv())
            throw IllegalStateException(StorageCopy.读取文件夹失败(e.message ?: e.javaClass.simpleName), e)
        }
    }

    private fun persistedFlags(uri: Uri): Int {
        val grant = resolver.persistedUriPermissions.firstOrNull { it.uri == uri } ?: return 0
        return (if (grant.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
            (if (grant.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
    }

    private fun release(uri: Uri, flags: Int) {
        if (flags != 0) runCatching { resolver.releasePersistableUriPermission(uri, flags) }
    }

    fun reload(): OpenIcqConfig {
        val cached = snapshot()
        val uri = tree ?: return cached
        return readFolder(uri, cached).also(::remember)
    }

    // Persist each half independently so a failure in one file cannot undo the other half.
    fun saveQq(next: OpenIcqConfig) {
        val config = snapshot().copy(model = next.model, qzone = next.qzone, black = next.black, stars = next.stars)
        tree?.let { writeFile(it, OpenIcqSpec.QQ_FILE, config.encodeQq()) }
        remember(config)
    }

    fun saveUi(dark: Boolean) {
        val config = snapshot().copy(dark = dark)
        tree?.let { writeFile(it, OpenIcqSpec.UI_FILE, config.encodeUi()) }
        remember(config)
    }

    fun publish(service: XposedService, config: OpenIcqConfig): Boolean {
        if (service.apiVersion < OpenIcqSpec.API ||
            (service.frameworkProperties and XposedService.PROP_CAP_REMOTE) == 0L) return false
        val remote = service.getRemotePreferences(OpenIcqSpec.GROUP)
        val encoded = config.encodeQq()
        return remote.getString(OpenIcqSpec.KEY, null) == encoded ||
            remote.edit().putString(OpenIcqSpec.KEY, encoded).commit()
    }

    private fun readFolder(uri: Uri, cached: OpenIcqConfig): OpenIcqConfig {
        val docs = listDocuments(uri)
        val loaded = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val uiDoc = findConfig(docs, OpenIcqSpec.UI_FILE)
        val qqDoc = findConfig(docs, OpenIcqSpec.QQ_FILE)
        var uiText: String? = null
        fun <T : Any> read(doc: Pair<Uri, String>?, decode: (String) -> T?): T? {
            if (doc == null) return null
            val (file, name) = doc
            return runCatching {
                val value = decode(readText(file))
                if (value != null) {
                    if (name !in loaded) loaded += name
                } else warnings += StorageCopy.缺少配置项(name)
                value
            }.onFailure { warnings += StorageCopy.读取失败(name, it.message ?: it.javaClass.simpleName) }.getOrNull()
        }
        val ui = read(uiDoc) { text -> uiText = text; OpenIcqConfig.decodeUiPart(text) }
        val qq = read(qqDoc, decode = OpenIcqConfig::decodeModelPart)
        val qqText = qqDoc?.let { doc -> runCatching { readText(doc.first) }.getOrNull() }
        val qzone = qqText?.let { runCatching { OpenIcqConfig.decodeQzonePart(it) }.getOrNull() }
        val theme = qqText?.let { runCatching { OpenIcqConfig.decodeThemePart(it) }.getOrNull() }
        // Do not replace a present but malformed QQ file's values with an older file.
        val combinedModel = if (qqDoc == null) uiText?.let { text ->
            runCatching { OpenIcqConfig.decodeModelPart(text) }
                .onFailure { warnings += StorageCopy.旧配置失败(it.message) }.getOrNull()
                ?.also { uiDoc?.second?.let { name -> if (name !in loaded) loaded += name } }
        } else null
        val legacy = if (qqDoc == null && combinedModel == null)
            read(findConfig(docs, OpenIcqSpec.LEGACY_FILE), decode = OpenIcqConfig::decodeLegacy) else null
        val readOnly = persistedFlags(uri) and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0
        lastReadInfo = buildList {
            if (loaded.isNotEmpty()) add(StorageCopy.已读取(loaded))
            if (qqDoc == null && combinedModel == null && legacy == null) add(StorageCopy.未找到(OpenIcqSpec.QQ_FILE))
            if (uiDoc == null && legacy == null) add(StorageCopy.未找到(OpenIcqSpec.UI_FILE))
            if (warnings.isNotEmpty()) add(StorageCopy.保留本地值(warnings))
            if (readOnly) add(StorageCopy.文件夹只读)
        }.joinToString(InternalCopy.错误分隔符)
        // No writes or migration on read, even if one or both files are missing.
        return cached.copy(
            dark = ui?.dark ?: legacy?.dark?.takeIf { uiDoc == null } ?: cached.dark,
            model = qq ?: combinedModel ?: legacy?.model ?: cached.model,
            qzone = qzone ?: cached.qzone,
            black = theme?.first ?: cached.black,
            stars = theme?.second ?: cached.stars,
        )
    }

    private fun readText(file: Uri): String = decodeConfigBytes(readBytes(file))

    private fun readBytes(file: Uri): ByteArray {
        val stream = checkNotNull(resolver.openInputStream(file)) { StorageCopy.无法打开文件 }
        return stream.use {
            val result = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                require(result.size() + n <= OpenIcqSpec.MAX_BYTES) { ValidationCopy.配置文件过大 }
                result.write(buffer, 0, n)
            }
            result.toByteArray()
        }
    }

    private fun writeFile(tree: Uri, name: String, text: String) {
        check(persistedFlags(tree) and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) {
            StorageCopy.没有写入权限
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        try {
            val file = findConfig(listDocuments(tree), name)?.first ?: create(tree, name)
            if (readBytes(file).contentEquals(bytes)) return
            openForWrite(file).use { it.write(bytes) }
            check(readBytes(file).contentEquals(bytes)) { StorageCopy.校验失败 }
        } catch (e: Exception) {
            throw IllegalStateException(StorageCopy.保存失败(name, e.message ?: e.javaClass.simpleName), e)
        }
    }

    // Fall back only when opening fails, not after a stream has already accepted writes.
    private fun openForWrite(file: Uri): OutputStream {
        val firstFailure = try {
            resolver.openOutputStream(file, "rwt")?.let { return it }
            null
        } catch (e: java.io.FileNotFoundException) { e }
          catch (e: IllegalArgumentException) { e }
          catch (e: UnsupportedOperationException) { e }
        return try {
            checkNotNull(resolver.openOutputStream(file, "wt")) { StorageCopy.无法打开写入流 }
        } catch (e: Exception) {
            firstFailure?.let(e::addSuppressed)
            throw e
        }
    }

    private fun create(tree: Uri, name: String): Uri {
        val parent = Docs.buildDocumentUriUsingTree(tree, Docs.getTreeDocumentId(tree))
        var last: Exception? = null
        for (mime in listOf("application/octet-stream", "text/plain")) {
            try {
                Docs.createDocument(resolver, parent, mime, name)?.let { return it }
            } catch (e: Exception) {
                last = e
            }
            // A provider may create the document and still fail to return its URI.
            findConfig(listDocuments(tree), name)?.let { return it.first }
        }
        throw IllegalStateException(StorageCopy.无法创建文件, last)
    }

    private fun findConfig(docs: List<Pair<Uri, String>>, name: String): Pair<Uri, String>? =
        docs.mapNotNull { doc -> configNameRank(doc.second, name)?.let { rank -> doc to rank } }
            .maxWithOrNull(compareBy<Pair<Pair<Uri, String>, Long>> { it.second }.thenByDescending { it.first.second })
            ?.first

    private fun listDocuments(uri: Uri): List<Pair<Uri, String>> {
        val children = Docs.buildChildDocumentsUriUsingTree(uri, Docs.getTreeDocumentId(uri))
        val cols = arrayOf(Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_DISPLAY_NAME, Docs.Document.COLUMN_MIME_TYPE)
        val cursor = checkNotNull(resolver.query(children, cols, null, null, null)) { StorageCopy.无法列出所选文件夹 }
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    val id = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    if (it.getString(2) == Docs.Document.MIME_TYPE_DIR) continue
                    add(Docs.buildDocumentUriUsingTree(uri, id) to name)
                }
            }
        }
    }
}

internal fun decodeConfigBytes(bytes: ByteArray): String {
    val buffer = ByteBuffer.wrap(bytes)
    val encoding = if (bytes.size >= 2 && (buffer.getShort(0).toInt() and 0xffff) in listOf(0xfffe, 0xfeff))
        Charsets.UTF_16 else Charsets.UTF_8
    return try {
        encoding.newDecoder().decode(buffer).toString().removePrefix("\uFEFF")
    } catch (e: java.nio.charset.CharacterCodingException) {
        throw IllegalArgumentException(StorageCopy.编码无效, e)
    }
}

/** Match the exact name first, then known SAF suffixes, but never backups like .toml.bak. */
internal fun configNameRank(display: String, name: String): Long? {
    if (display == name) return Long.MAX_VALUE
    if (display.equals(name, ignoreCase = true)) return Long.MAX_VALUE - 1
    val stem = name.substringBeforeLast('.')
    val ext = name.substringAfterLast('.')
    val match = Regex("${Regex.escape(name)}(?: \\((\\d+)\\))?(?:\\.txt)?|${Regex.escape(stem)} \\((\\d+)\\)\\.${Regex.escape(ext)}(?:\\.txt)?", RegexOption.IGNORE_CASE)
        .matchEntire(display) ?: return null
    return (match.groups[1]?.value ?: match.groups[2]?.value)?.toIntOrNull()?.toLong() ?: 0
}
