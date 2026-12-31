package org.runlove.oicq

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as Docs
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object DiagnosticLog {
    const val EXTRA = "org.runlove.oicq.DIAGNOSTIC_SNAPSHOT"
    private const val LIMIT = 24 * 1024
    const val MAX_SNAPSHOT_CHARS = 2 * LIMIT + 128

    private fun file(context: Context, process: String): File = File(context.filesDir,
        if (process == OpenIcqSpec.QQ) "openicq-main.log" else "openicq-qzone.log")

    @Synchronized fun append(context: Context, process: String, level: Int, message: String) {
        if (process != OpenIcqSpec.QQ && process != "${OpenIcqSpec.QQ}:qzone") return
        val safe = message.take(400).replace('\n', ' ').replace('\r', ' ')
        val bytes = "${date("yyyy-MM-dd HH:mm:ss.SSS")} [$process/$level] $safe\n".toByteArray(Charsets.UTF_8)
        val target = file(context, process)
        if (target.length() + bytes.size > LIMIT) target.writeBytes(readTail(target, LIMIT / 2))
        target.appendBytes(bytes)
    }

    fun snapshot(context: Context): String = listOf(OpenIcqSpec.QQ, "${OpenIcqSpec.QQ}:qzone")
        .mapNotNull { process ->
            runCatching { readTail(file(context, process), LIMIT).toString(Charsets.UTF_8) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        }.flatMap { it.lineSequence().filter(String::isNotBlank).toList() }
        .sorted().joinToString("\n")

    private fun readTail(file: File, limit: Int): ByteArray {
        if (!file.isFile) return byteArrayOf()
        return RandomAccessFile(file, "r").use { input ->
            val length = input.length()
            val size = minOf(length, limit.toLong()).toInt()
            input.seek(length - size)
            val bytes = ByteArray(size)
            var count = 0
            while (count < size) {
                val n = input.read(bytes, count, size - count)
                if (n <= 0) break
                count += n
            }
            val start = if (length > limit) bytes.indexOf('\n'.code.toByte()) + 1 else 0
            bytes.copyOfRange(start.coerceAtMost(count), count)
        }
    }

    fun export(context: Context, tree: Uri, snapshot: String): String {
        check(snapshot.isNotBlank()) { ValidationCopy.没有模块日志 }
        val resolver = context.contentResolver
        val id = Docs.getTreeDocumentId(tree)
        val parent = Docs.buildDocumentUriUsingTree(tree, id)
        val children = Docs.buildChildDocumentsUriUsingTree(tree, id)
        val columns = arrayOf(Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_DISPLAY_NAME, Docs.Document.COLUMN_MIME_TYPE)
        val existing = checkNotNull(resolver.query(children, columns, null, null, null)) { ValidationCopy.无法读取配置目录 }.use {
            var found: Uri? = null
            while (it.moveToNext()) {
                if (it.getString(1) != "Log") continue
                check(it.getString(2) == Docs.Document.MIME_TYPE_DIR) { ValidationCopy.日志目录名称冲突 }
                found = Docs.buildDocumentUriUsingTree(tree, it.getString(0))
                break
            }
            found
        }
        val dir = existing ?: checkNotNull(Docs.createDocument(resolver, parent, Docs.Document.MIME_TYPE_DIR, "Log")) { ValidationCopy.无法创建日志目录 }
        val name = "OpenICQ_${date("yyyyMMdd_HHmmss_SSS")}.txt"
        val output = checkNotNull(Docs.createDocument(resolver, dir, "text/plain", name)) { ValidationCopy.无法创建日志文件 }
        checkNotNull(resolver.openOutputStream(output, "wt")) { ValidationCopy.无法打开日志文件 }.use { it.write(snapshot.toByteArray(Charsets.UTF_8)) }
        val actual = resolver.query(output, arrayOf(Docs.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        return "Log/${actual ?: name}"
    }

    private fun date(pattern: String, time: Long = System.currentTimeMillis()): String =
        SimpleDateFormat(pattern, Locale.ROOT).format(Date(time))
}
