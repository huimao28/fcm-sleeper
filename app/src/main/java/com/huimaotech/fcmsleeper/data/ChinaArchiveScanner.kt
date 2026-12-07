package com.huimaotech.fcmsleeper.data

import java.io.File
import java.util.zip.ZipFile

/**
 * FlClash PackageResolver.scanArchive 的轻量重写：firebase-* 条目短路排除；扫描
 * classes*.dex；超 15 MB 的 DEX 按上游启发式命中。小 DEX 不引入 dexlib2，而在
 * DEX 字符串池原始字节中查找同一前缀（类描述符会以 com/... 形式出现）。
 */
object ChinaArchiveScanner {
    private const val MAX_DEX_SIZE_BYTES = 15_000_000L
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun hasKnownPrefix(sourcePath: String): Boolean {
        val file = File(sourcePath)
        val key = "$sourcePath:${file.lastModified()}:${file.length()}"
        return cache[key] ?: scan(file).also { cache[key] = it }
    }

    private fun scan(file: File): Boolean = ZipFile(file).use { archive ->
        val entries = archive.entries().asSequence().toList()
        if (entries.any { it.name.startsWith("firebase-") }) return false
        entries.asSequence()
            .filter { it.name.startsWith("classes") && it.name.endsWith(".dex") }
            .any { entry ->
                if (entry.size > MAX_DEX_SIZE_BYTES) true
                else archive.getInputStream(entry).buffered().use { input ->
                    val bytes = input.readBytes()
                    ChinaAppClassifier.knownPrefixes.any { prefix ->
                        contains(bytes, prefix.replace('.', '/').encodeToByteArray()) ||
                            contains(bytes, prefix.encodeToByteArray())
                    }
                }
            }
    }

    private fun contains(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || needle.size > haystack.size) return false
        outer@ for (start in 0..haystack.size - needle.size) {
            for (offset in needle.indices) if (haystack[start + offset] != needle[offset]) continue@outer
            return true
        }
        return false
    }
}
