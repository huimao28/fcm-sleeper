package com.huimaotech.fcmsleeper.data

import com.huimaotech.fcmsleeper.policy.PackageRules

/** Parses PackageManager's resolved component list (PACKAGE/CLASS), not arbitrary class/domain text. */
object FcmSupportParser {
    private val component = Regex("(?m)^\\s*([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+)/[^\\s]+\\s*$")

    fun parseQueryServices(text: String): Set<String> = component.findAll(text)
        .map { it.groupValues[1] }
        .filter(PackageRules::isValid)
        .toSet()
}
