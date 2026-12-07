package com.huimaotech.fcmsleeper.data

import com.huimaotech.fcmsleeper.policy.PackageRules

/** Parses only package-bearing parts of a GcmService dump; arbitrary Java/domain tokens are ignored. */
object FcmDumpParser {
    private val packageToken = Regex("(?<![A-Za-z0-9_])([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*){1,})(?![A-Za-z0-9_])")
    private val explicitPackage = Regex("(?i)\\b(?:package(?:Name)?|pkg|app)\\s*[:=]\\s*([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*){1,})")
    private val sectionHeader = Regex("(?i)^(?:registered (?:apps|applications|packages)|registrations?|apps supporting client queue)\\s*:")
    private val heading = Regex("^[A-Za-z][A-Za-z0-9 _()/-]{2,}:\\s*$")

    fun parse(text: String): Set<String> {
        val result = linkedSetOf<String>()
        var packageSection = false
        text.lineSequence().forEach { raw ->
            val trimmed = raw.trim()
            if (sectionHeader.containsMatchIn(trimmed)) {
                packageSection = true
                // Some versions place the first package on the heading line.
                addTokens(trimmed.substringAfter(':'), result)
                return@forEach
            }
            if (packageSection && raw.isNotBlank() && raw.firstOrNull()?.isWhitespace() == false && heading.matches(trimmed)) {
                packageSection = false
            }
            explicitPackage.findAll(trimmed).forEach { addCandidate(it.groupValues[1], result) }
            if (packageSection) addTokens(trimmed, result)
        }
        return result
    }

    /** Parses the compact one-package-per-line response returned across Binder. */
    fun parseCompact(text: String): Set<String> = text.lineSequence().map(String::trim)
        .filter(PackageRules::isValid).filter(::isPlausiblePackage).toSet()

    private fun addTokens(value: String, output: MutableSet<String>) =
        packageToken.findAll(value).forEach { addCandidate(it.groupValues[1], output) }

    private fun addCandidate(value: String, output: MutableSet<String>) {
        if (PackageRules.isValid(value) && isPlausiblePackage(value)) output += value
    }

    private fun isPlausiblePackage(value: String): Boolean =
        value.split('.').none { it.firstOrNull()?.isUpperCase() == true } &&
            value.substringAfterLast('.') !in setOf("com", "net", "org", "edu", "gov") &&
            !value.startsWith("com.google.android.gms") && value != "android.app"
}
