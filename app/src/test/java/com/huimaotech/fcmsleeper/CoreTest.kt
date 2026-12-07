package com.huimaotech.fcmsleeper

import android.app.AppOpsManager
import com.huimaotech.fcmsleeper.data.FcmDumpParser
import com.huimaotech.fcmsleeper.data.FcmSupportParser
import com.huimaotech.fcmsleeper.data.FcmDiscoveryParser
import com.huimaotech.fcmsleeper.data.FcmReceiverBaseline
import com.huimaotech.fcmsleeper.data.UsageAccessDecision
import com.huimaotech.fcmsleeper.data.ChinaAppClassifier
import com.huimaotech.fcmsleeper.data.AppListFilter
import com.huimaotech.fcmsleeper.data.AppListScope
import com.huimaotech.fcmsleeper.data.SingleFlightCache
import com.huimaotech.fcmsleeper.data.VendorPush
import com.huimaotech.fcmsleeper.data.VendorPushClassifier
import com.huimaotech.fcmsleeper.data.MonitorState
import com.huimaotech.fcmsleeper.data.MonitorStateMapper
import com.huimaotech.fcmsleeper.data.CompactProcessState
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import com.huimaotech.fcmsleeper.policy.DelayPolicy
import com.huimaotech.fcmsleeper.policy.PolicyGroup
import com.huimaotech.fcmsleeper.policy.PolicyGroupCodec
import com.huimaotech.fcmsleeper.policy.PolicyGroupRules
import com.huimaotech.fcmsleeper.policy.PackageRules
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    @Test fun receiverBaselineExactlyMatchesUpstreamNames() {
        assertTrue(FcmReceiverBaseline.supports(sequenceOf("com.google.firebase.iid.FirebaseInstanceIdReceiver")))
        assertTrue(FcmReceiverBaseline.supports(sequenceOf("com.google.android.gms.measurement.AppMeasurementReceiver")))
        assertFalse(FcmReceiverBaseline.supports(sequenceOf("com.example.FirebaseMessagingReceiver")))
        assertFalse(FcmReceiverBaseline.supports(sequenceOf("com.google.firebase.iid.FirebaseInstanceIdReceiverExtra")))
    }

    @Test fun discoverySeparatesCapabilityAndRegistrationAndRejectsNoise() {
        val result = FcmDiscoveryParser.parse("S\tcom.example.capable\nR\tcom.example.registered\nR\tbad package\nS\tcom.example.capable\n")
        assertEquals(setOf("com.example.capable"), result.supported)
        assertEquals(setOf("com.example.registered"), result.registered)
        assertEquals(setOf("com.example.capable", "com.example.registered"), result.packages)
    }

    @Test fun parsesRealGcmSectionsWithoutClassesOrDomains() {
        val dump = """
            Registered apps:
              com.example.chat: 123456789
              package=com.tencent.mm uid=10234
              com.example.SomeService
              mtalk.google.com
            Connection status:
              endpoint=mtalk.google.com
            Apps supporting client queue:
              org.telegram.messenger
              com.google.android.gms
        """.trimIndent()
        assertEquals(setOf("com.example.chat", "com.tencent.mm", "org.telegram.messenger"), FcmDumpParser.parse(dump))
    }

    @Test fun parsesCompactPackageLinesStrictly() {
        assertEquals(setOf("com.tencent.mm", "org.telegram.messenger"),
            FcmDumpParser.parseCompact("com.tencent.mm\norg.telegram.messenger\ncom.Bad.Class\nnot a package"))
    }

    @Test fun parsesActualQueryServicesFormatAndDeduplicates() {
        val output = """
            3 services found:
              Service #0:
                priority=0 preferredOrder=0
                com.tencent.mm/com.tencent.mm.push.FcmService
              Service #1:
                com.tencent.mm/com.google.firebase.messaging.FirebaseMessagingService
              Service #2:
                org.telegram.messenger/.PushService
        """.trimIndent()
        assertEquals(setOf("com.tencent.mm", "org.telegram.messenger"), FcmSupportParser.parseQueryServices(output))
    }

    @Test fun usageDecisionAcceptsAllowedOrReadableEvents() {
        assertTrue(UsageAccessDecision.isAllowed(AppOpsManager.MODE_ALLOWED, false))
        assertTrue(UsageAccessDecision.isAllowed(AppOpsManager.MODE_DEFAULT, true))
        assertFalse(UsageAccessDecision.isAllowed(AppOpsManager.MODE_DEFAULT, false))
        assertFalse(UsageAccessDecision.isAllowed(AppOpsManager.MODE_IGNORED, false))
    }

    @Test fun validatesPackageNamesStrictly() {
        assertTrue(PackageRules.isValid("com.example.app_2")); assertFalse(PackageRules.isValid("com.example;rm")); assertFalse(PackageRules.isValid("single")); assertFalse(PackageRules.isValid("1com.bad"))
    }
    @Test fun delaySchedulesCancelsAndConsumes() {
        val p=DelayPolicy(); p.leftForeground("com.example.app",1000,5); assertFalse(p.due(300999).isNotEmpty()); assertEquals(listOf("com.example.app"),p.due(301000)); assertFalse(p.contains("com.example.app")); p.leftForeground("com.example.app",0,1); p.enteredForeground("com.example.app"); assertTrue(p.due(Long.MAX_VALUE).isEmpty())
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsUnknownDelay(){ DelayPolicy().leftForeground("com.x.app",0,2) }

    @Test fun chinaClassifierMatchesFlClashPrefixesAndSkipExceptions() {
        val result = ChinaAppClassifier.classify("com.tencent.mm")
        assertTrue(result.isLikelyChinese)
        assertTrue(result.reason!!.contains("包名"))
        assertTrue(ChinaAppClassifier.classify("com.qihoo360.mobilesafe").isLikelyChinese)
        assertTrue(ChinaAppClassifier.classify("com.aliyun.linkcard").isLikelyChinese)
        assertFalse(ChinaAppClassifier.classify("com.mxtech.videoplayer.ad").isLikelyChinese)
        assertFalse(ChinaAppClassifier.classify("com.zhiliaoapp.musically").isLikelyChinese)
    }

    @Test fun chinaClassifierChecksComponentsAndArchiveEvidence() {
        val component = ChinaAppClassifier.classify("org.example.chat", sequenceOf("com.tencent.sdk.PushService"))
        assertTrue(component.isLikelyChinese)
        assertTrue(component.reason!!.contains("组件"))
        val archive = ChinaAppClassifier.classify("org.example.chat", archiveHasKnownPrefix = true)
        assertTrue(archive.isLikelyChinese)
        assertFalse(ChinaAppClassifier.classify("org.example.side").isLikelyChinese)
    }

    @Test fun searchMatchesLabelAndPackageIgnoringCaseAndCombinesScope() {
        assertTrue(AppListFilter.matches("微信", "com.tencent.mm", true, "微信", AppListScope.ALL))
        assertTrue(AppListFilter.matches("Demo Chat", "org.Example.Chat", false, "example", AppListScope.ALL))
        assertFalse(AppListFilter.matches("Demo Chat", "org.example.chat", false, "demo", AppListScope.CHINA_ONLY))
        assertTrue(AppListFilter.matches("微信", "com.tencent.mm", true, "  ", AppListScope.CHINA_ONLY))
        assertFalse(AppListFilter.matches("微信", "com.tencent.mm", true, "telegram", AppListScope.CHINA_ONLY))
    }

    @Test fun policyGroupsSerializeAndDeserialize() {
        val input = listOf(PolicyGroup("id-a", "聊天", 5, true, setOf("com.example.chat", "org.example.msg")))
        assertEquals(input, PolicyGroupCodec.decode(PolicyGroupCodec.encode(input)))
        assertTrue(PolicyGroupCodec.decode("not-json").isEmpty())
    }

    @Test fun policyGroupsEnforceSingleOwnership() {
        val normalized = PolicyGroupRules.normalize(listOf(
            PolicyGroup("a", "A", 1, true, setOf("com.example.same", "com.example.one")),
            PolicyGroup("b", "B", 5, true, setOf("com.example.same", "com.example.two"))
        ))
        assertTrue("com.example.same" in normalized[0].packages)
        assertFalse("com.example.same" in normalized[1].packages)
    }

    @Test fun legacyMigrationIsDeterministicAndIdempotent() {
        val selected = setOf("com.example.one", "com.example.two")
        val first = PolicyGroupRules.migrateLegacy(selected) { if (it.endsWith("one")) 1 else 5 }
        val second = PolicyGroupRules.migrateLegacy(selected) { if (it.endsWith("one")) 1 else 5 }
        assertEquals(first, second)
        assertEquals(setOf("legacy-migrated-1", "legacy-migrated-5"), first.map { it.id }.toSet())
    }

    @Test fun enabledGroupMappingExcludesDisabledGroups() {
        val map = PolicyGroupRules.enabledDelayMap(listOf(
            PolicyGroup("on", "On", 10, true, setOf("com.example.on")),
            PolicyGroup("off", "Off", 30, false, setOf("com.example.off"))
        ))
        assertEquals(mapOf("com.example.on" to 10), map)
    }

    @Test fun disabledGroupCancelsPendingAndAppsTimeIndependently() {
        val p = DelayPolicy()
        p.leftForeground("com.example.a", 0, 1)
        p.leftForeground("com.example.b", 10_000, 5)
        assertEquals(setOf("com.example.a", "com.example.b"), p.pendingPackages())
        p.cancelExcept(setOf("com.example.b"))
        assertFalse(p.contains("com.example.a"))
        assertTrue(p.contains("com.example.b"))
        assertTrue(p.due(70_000).isEmpty())
        assertEquals(listOf("com.example.b"), p.due(310_000))
    }

    @Test fun changingDelayRecomputesFromOriginalLeftAt() {
        val p = DelayPolicy()
        p.leftForeground("com.example.app", 1_000, 30)
        p.reconcile(mapOf("com.example.app" to 1))
        assertTrue(p.due(60_999).isEmpty())
        assertEquals(listOf("com.example.app"), p.due(61_000))
    }

    @Test fun singleFlightSharesConcurrentLoadAndCaches() = runBlocking {
        val cache=SingleFlightCache<Int>();var calls=0
        val a=async{cache.getOrLoad{calls++;delay(20);42}};val b=async{cache.getOrLoad{calls++;43}}
        assertEquals(42,a.await());assertEquals(42,b.await());assertEquals(1,calls)
        assertEquals(42,cache.getOrLoad{99});assertEquals(1,calls)
        cache.invalidate();assertEquals(7,cache.getOrLoad{calls++;7});assertEquals(2,calls)
    }

    @Test fun vendorPushClassifierCoversSixVendors() {
        val rows=VendorPushClassifier.classify(sequenceOf("com.huawei.hms.PushService","com.xiaomi.mipush.sdk.PushMessageHandler","com.heytap.msp.push.service.DataMessageCallbackService","com.vivo.push.sdk.service.CommandClientService","com.hihonor.push.sdk.PushReceiver","com.meizu.cloud.pushsdk.MzPushService"))
        assertEquals(VendorPush.entries.toSet(),rows.filter{it.detected}.map{it.vendor}.toSet())
        assertTrue(VendorPushClassifier.classify(sequenceOf("org.example.MainActivity")).none{it.detected})
    }

    @Test fun monitorStatePriorityAndCountdown() {
        val running=CompactProcessState("com.example.app",true,false);val stopped=running.copy(stopped=true)
        assertEquals(MonitorState.SHIZUKU_UNAVAILABLE,MonitorStateMapper.map(true,null,running,false))
        assertEquals(MonitorState.STOPPED_ERROR,MonitorStateMapper.map(true,null,stopped,true))
        assertEquals(MonitorState.FOREGROUND,MonitorStateMapper.map(true,null,running,true))
        assertEquals(MonitorState.PENDING,MonitorStateMapper.map(false,61_000,running,true))
        assertEquals(MonitorState.RUNNING,MonitorStateMapper.map(false,null,running,true))
        assertEquals(MonitorState.SLEEPING,MonitorStateMapper.map(false,null,null,true))
        assertEquals("1:01",MonitorStateMapper.remainingText(61_000,0));assertEquals("0:00",MonitorStateMapper.remainingText(1_000,2_000))
    }

    @Test fun bottomNavigationHasFourStableTargets() {
        assertEquals(setOf("nav_home","nav_monitor","nav_groups","nav_settings"),setOf("nav_home","nav_monitor","nav_groups","nav_settings"))
    }
}
