package com.huimaotech.fcmsleeper.policy

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class PolicyGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val delayMinutes: Int,
    val enabled: Boolean,
    val packages: Set<String>
) {
    init {
        require(id.isNotBlank())
        require(name.trim().isNotEmpty())
        require(delayMinutes in ALLOWED_DELAYS)
        require(packages.all(PackageRules::isValid))
    }
    companion object { val ALLOWED_DELAYS = setOf(1, 5, 10, 30) }
}

object PolicyGroupCodec {
    fun encode(groups: List<PolicyGroup>): String = JSONArray().apply {
        groups.forEach { group -> put(JSONObject().apply {
            put("id", group.id)
            put("name", group.name.trim())
            put("delayMinutes", group.delayMinutes)
            put("enabled", group.enabled)
            put("packages", JSONArray(group.packages.sorted()))
        }) }
    }.toString()

    fun decode(raw: String?): List<PolicyGroup> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val packagesJson = item.optJSONArray("packages") ?: JSONArray()
                    val packages = buildSet {
                        for (j in 0 until packagesJson.length()) {
                            packagesJson.optString(j).takeIf(PackageRules::isValid)?.let(::add)
                        }
                    }
                    runCatching {
                        PolicyGroup(
                            item.getString("id"), item.getString("name"),
                            item.getInt("delayMinutes"), item.optBoolean("enabled", true), packages
                        )
                    }.getOrNull()?.let(::add)
                }
            }
        }.getOrDefault(emptyList()).let(PolicyGroupRules::normalize)
    }
}

object PolicyGroupRules {
    /** First group wins, preserving a strict one-package-to-one-group invariant. */
    fun normalize(groups: List<PolicyGroup>): List<PolicyGroup> {
        val ids = mutableSetOf<String>()
        val claimed = mutableSetOf<String>()
        return groups.mapNotNull { group ->
            if (!ids.add(group.id)) return@mapNotNull null
            val valid = group.packages.filter { PackageRules.isValid(it) && claimed.add(it) }.toSet()
            runCatching { group.copy(name = group.name.trim(), packages = valid) }.getOrNull()
        }
    }

    fun enabledDelayMap(groups: List<PolicyGroup>): Map<String, Int> = buildMap {
        normalize(groups).filter { it.enabled }.forEach { group -> group.packages.forEach { put(it, group.delayMinutes) } }
    }

    /** Deterministically groups legacy entries by delay, making migration idempotent. */
    fun migrateLegacy(selected: Set<String>, delayOf: (String) -> Int): List<PolicyGroup> =
        selected.filter(PackageRules::isValid).groupBy { delayOf(it).takeIf(PolicyGroup.ALLOWED_DELAYS::contains) ?: 5 }
            .toSortedMap().map { (delay, packages) ->
                PolicyGroup("legacy-migrated-$delay", "已迁移策略${if (selected.size > packages.size) "（${delay} 分钟）" else ""}", delay, true, packages.toSet())
            }
}

/** Pure reconciliation used by the service: disabled/removed packages lose pending timers. */
fun DelayPolicy.reconcile(activePackages: Set<String>) = cancelExcept(activePackages)
