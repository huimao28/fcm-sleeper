package com.huimaotech.fcmsleeper.data

import android.content.Context
import com.huimaotech.fcmsleeper.policy.PackageRules
import com.huimaotech.fcmsleeper.policy.PolicyGroup
import com.huimaotech.fcmsleeper.policy.PolicyGroupCodec
import com.huimaotech.fcmsleeper.policy.PolicyGroupRules

/** Atomic, synchronized SharedPreferences repository for policy groups. */
class PolicyGroupRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val legacy = context.getSharedPreferences("managed_apps", Context.MODE_PRIVATE)

    @Synchronized fun groups(): List<PolicyGroup> {
        migrateLegacyOnce()
        return PolicyGroupCodec.decode(prefs.getString(KEY_GROUPS, null))
    }

    @Synchronized fun find(id: String): PolicyGroup? = groups().firstOrNull { it.id == id }

    @Synchronized fun save(group: PolicyGroup): Boolean {
        if (group.name.isBlank() || group.delayMinutes !in PolicyGroup.ALLOWED_DELAYS || group.packages.any { !PackageRules.isValid(it) }) return false
        val current = groups().filterNot { it.id == group.id }
        val occupied = current.flatMap { it.packages }.toSet()
        if (group.packages.any { it in occupied }) return false
        return write(PolicyGroupRules.normalize(current + group.copy(name = group.name.trim())))
    }

    @Synchronized fun delete(id: String): Boolean = write(groups().filterNot { it.id == id })

    @Synchronized fun setEnabled(id: String, enabled: Boolean): Boolean {
        val changed = groups().map { if (it.id == id) it.copy(enabled = enabled) else it }
        return write(changed)
    }

    fun ownerMap(excludingId: String? = null): Map<String, PolicyGroup> = buildMap {
        groups().filterNot { it.id == excludingId }.forEach { group -> group.packages.forEach { put(it, group) } }
    }

    fun enabledDelayMap(): Map<String, Int> = PolicyGroupRules.enabledDelayMap(groups())

    fun groupForPackage(pkg: String): PolicyGroup? = groups().firstOrNull { pkg in it.packages }
    fun isManaged(pkg: String): Boolean = groupForPackage(pkg) != null
    fun delayFor(pkg: String): Int = groupForPackage(pkg)?.delayMinutes ?: 5

    /** Compatibility bridge for the existing per-app detail screen. */
    @Synchronized fun setAppEnabled(pkg: String, enabled: Boolean): Boolean {
        if (!PackageRules.isValid(pkg)) return false
        val current = groups()
        val owner = current.firstOrNull { pkg in it.packages }
        if (enabled && owner != null) return true
        val changed = if (enabled) current + PolicyGroup(name = "单应用策略", delayMinutes = 5, enabled = true, packages = setOf(pkg))
        else current.map { if (pkg in it.packages) it.copy(packages = it.packages - pkg) else it }
        return write(changed)
    }

    @Synchronized fun setAppDelay(pkg: String, delay: Int): Boolean {
        if (!PackageRules.isValid(pkg) || delay !in PolicyGroup.ALLOWED_DELAYS) return false
        val current = groups(); val owner = current.firstOrNull { pkg in it.packages } ?: return false
        val changed = if (owner.packages.size == 1) current.map { if (it.id == owner.id) it.copy(delayMinutes = delay) else it }
        else current.map { if (it.id == owner.id) it.copy(packages = it.packages - pkg) else it } + PolicyGroup(name = "单应用策略", delayMinutes = delay, enabled = owner.enabled, packages = setOf(pkg))
        return write(changed)
    }

    @Synchronized private fun migrateLegacyOnce() {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        val selected = legacy.getStringSet("selected", emptySet())?.toSet().orEmpty()
        val migrated = PolicyGroupRules.migrateLegacy(selected) { pkg -> legacy.getInt("delay:$pkg", 5) }
        // commit makes groups + migration marker a single durable preference transaction.
        prefs.edit().putString(KEY_GROUPS, PolicyGroupCodec.encode(migrated)).putBoolean(KEY_MIGRATED, true).commit()
    }

    @Synchronized private fun write(groups: List<PolicyGroup>): Boolean =
        prefs.edit().putString(KEY_GROUPS, PolicyGroupCodec.encode(PolicyGroupRules.normalize(groups))).commit()

    companion object { const val PREFS = "policy_groups"; const val KEY_GROUPS = "groups_json"; const val KEY_MIGRATED = "legacy_migrated_v1" }
}
