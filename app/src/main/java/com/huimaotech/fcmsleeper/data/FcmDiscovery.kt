package com.huimaotech.fcmsleeper.data

data class FcmDiscovery(val supported: Set<String>, val registered: Set<String>) {
    val packages: Set<String> get() = supported + registered
}

object FcmReceiverBaseline {
    private val upstreamReceivers = setOf(
        "com.google.firebase.iid.FirebaseInstanceIdReceiver",
        "com.google.android.gms.measurement.AppMeasurementReceiver"
    )

    /** Exact FCMPushViewer ff311bd2 receiver predicate; do not broaden with class-name heuristics. */
    fun supports(receiverNames: Sequence<String>): Boolean = receiverNames.any(upstreamReceivers::contains)
}

/** Compact, bounded Binder format produced by the privileged scanner. */
object FcmDiscoveryParser {
    fun parse(text: String): FcmDiscovery {
        val supported = linkedSetOf<String>()
        val registered = linkedSetOf<String>()
        text.lineSequence().map(String::trim).forEach { line ->
            val target = when {
                line.startsWith("S\t") -> supported
                line.startsWith("R\t") -> registered
                else -> null
            }
            val pkg = line.substringAfter('\t', "")
            if (target != null && pkg.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")) && pkg.length <= 255) target += pkg
        }
        return FcmDiscovery(supported, registered)
    }
}
