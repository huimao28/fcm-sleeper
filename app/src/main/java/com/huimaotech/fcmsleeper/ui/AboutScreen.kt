package com.huimaotech.fcmsleeper.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huimaotech.fcmsleeper.R

private const val WEBSITE = "https://huimaotech.com"
private const val AUTHOR_URL = "https://github.com/huimao28"
private const val PROJECT_URL = "https://github.com/huimao28/fcm-sleeper"
private const val UPSTREAM_FCMPUSHVIEWER = "https://github.com/HappyMax0/FCMPushViewer"
private const val UPSTREAM_FLCLASH = "https://github.com/chen08209/FlClash"
private const val UPSTREAM_HMA = "https://github.com/Dr-TSNG/Hide-My-Applist"

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { DetailTopBar("关于", onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painterResource(R.drawable.about_logo),
                    contentDescription = "应用图标",
                    modifier = Modifier.size(96.dp).clip(RoundedCornerShape(24.dp)),
                )
                Spacer(Modifier.height(14.dp))
                Text("FCM 休眠管理器", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "版本 0.9.1 (19)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "HuimaoTech 出品",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        "让支持 FCM 的应用在后台安静休眠，又能在推送到达时被唤醒。",
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            SectionHeader("功能")
            SegmentedList(listOf(
                SegmentSpec("后台休眠", "应用离开前台超过设定时长后执行 am kill，不破坏 FCM 注册", Icons.Default.Bedtime),
                SegmentSpec("策略组", "按组统一设置延时，组内应用各自独立计时", Icons.Default.Rule),
                SegmentSpec("实时监控", "查看前台、后台、等待休眠与异常状态", Icons.Default.Timeline),
                SegmentSpec("推送能力检测", "静态扫描 FCM 与华为、小米、OPPO、vivo、荣耀、魅族组件", Icons.Default.CloudDone),
            ))

            SectionHeader("安全说明")
            SegmentedList(listOf(
                SegmentSpec(
                    "只执行 am kill",
                    "固定命令 am kill PACKAGE，从不 force-stop，因此不会把应用置为 stopped 状态、破坏推送唤醒。",
                    Icons.Default.VerifiedUser,
                ),
                SegmentSpec(
                    "本地处理",
                    "应用列表、策略与日志仅保存在本机，不上传任何服务器，不包含统计或广告 SDK。",
                    Icons.Default.Lock,
                ),
                SegmentSpec(
                    "权限用途",
                    "Shizuku 用于查询状态与执行 am kill；使用情况访问用于判断前后台切换；通知权限用于前台服务提示。",
                    Icons.Default.Info,
                ),
            ))

            SectionHeader("链接")
            SegmentedList(listOf(
                SegmentSpec("官网", "huimaotech.com", Icons.Default.Language, onClick = { openUrl(WEBSITE) }),
                SegmentSpec("GitHub", "@huimao28", Icons.Default.Code, onClick = { openUrl(AUTHOR_URL) }),
                SegmentSpec("项目主页", "huimao28/fcm-sleeper", Icons.Default.Description, onClick = { openUrl(PROJECT_URL) }),
            ))

            SectionHeader("开源许可")
            SegmentedList(listOf(
                SegmentSpec(
                    "GNU GPL-3.0",
                    "本应用以 GPL-3.0 分发，完整条款见仓库 LICENSE。",
                    Icons.Default.Description,
                    onClick = { openUrl("$PROJECT_URL/blob/main/LICENSE") },
                ),
                SegmentSpec(
                    "FCMPushViewer",
                    "Apache-2.0 · 应用扫描与列表结构参考，归属见 NOTICE。",
                    Icons.Default.Description,
                    onClick = { openUrl(UPSTREAM_FCMPUSHVIEWER) },
                ),
                SegmentSpec(
                    "FlClash",
                    "GPL-3.0 · 中国应用识别规则参考。",
                    Icons.Default.Description,
                    onClick = { openUrl(UPSTREAM_FLCLASH) },
                ),
                SegmentSpec(
                    "Hide My Applist",
                    "产品结构参考，未复制源码。",
                    Icons.Default.Description,
                    onClick = { openUrl(UPSTREAM_HMA) },
                ),
                SegmentSpec(
                    "Jetpack Compose · Material 3",
                    "界面基于 Android 官方 Compose 与 Material 3。",
                    Icons.Default.Description,
                ),
            ))

            Spacer(Modifier.height(20.dp))
            Text(
                "在 Android 上，只有用户手动授权 Shizuku 后本应用才能查询其他应用状态并执行休眠；卸载或撤销授权后所有能力立即失效。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}
