package com.anon.glassdemo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFB9B4FF),
                    background = Color.Black
                )
            ) {
                DemoApp()
            }
        }
    }
}

@Composable
private fun DemoApp() {
    val tuning = remember { GlassTuning() }
    val hazeState = rememberHazeState()
    var selectedTab by remember { mutableIntStateOf(1) }
    var background by remember { mutableIntStateOf(0) }
    var panelOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var minimized by remember { mutableStateOf(false) }

    // 滚动让位：向下滚超过阈值收缩底栏，向上滚或回到顶部恢复
    LaunchedEffect(listState, background) {
        if (background != 0) {
            minimized = false
            return@LaunchedEffect
        }
        var last = -1L
        snapshotFlow { listState.firstVisibleItemIndex * 100000L + listState.firstVisibleItemScrollOffset }
            .collect { pos ->
                if (last >= 0) {
                    val d = pos - last
                    if (d > 4 && pos > 60) minimized = true
                    else if (d < -4 || pos <= 60) minimized = false
                }
                last = pos
            }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // 背景层 = 玻璃的采样源（换成课表截图 / 渐变，用来观察不同底色下的通透度）
        Box(Modifier.fillMaxSize().hazeSource(hazeState)) {
            when (background) {
                // web 版同款：可滚动鲜艳彩卡，玻璃底栏浮在其上
                0 -> ColorFeed(listState)

                1 -> Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF10141B),
                                    Color(0xFF2A3548),
                                    Color(0xFF090B0F)
                                )
                            )
                        )
                )

                else -> Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFFF4F6FA),
                                    Color(0xFFE2E8F4),
                                    Color(0xFFCDD7EA)
                                )
                            )
                        )
                )

            }
        }

        // 顶部工具条
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DemoChip("背景 ${background + 1} / 3") { background = (background + 1) % 3 }
            Spacer(Modifier.weight(1f))
            DemoChip(if (panelOpen) "收起面板" else "调参") { panelOpen = !panelOpen }
        }

        // 玻璃底栏
        GlassBottomBar(
            selected = selectedTab,
            onSelect = { selectedTab = it },
            hazeState = hazeState,
            tuning = tuning,
            minimized = minimized && background == 0,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // 调参面板：从顶部滑入，底栏始终露在下面方便实时对比
        AnimatedVisibility(
            visible = panelOpen,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp, start = 12.dp, end = 12.dp)
        ) {
            TuningPanel(tuning = tuning)
        }
    }
}

@Composable
private fun DemoChip(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text,
        modifier = Modifier
            .clip(shape)
            .background(Color(0x8A000000))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        color = Color.White,
        fontSize = 12.sp
    )
}

/* ---------------------------------------------------------------------------------------------
 * 可滚动鲜艳内容（与 web 版 demo 同一套配色）：
 * 高频条纹 / 光斑 / 大渐变滚过底栏时，整栏折射的边缘弯折最明显。
 * ------------------------------------------------------------------------------------------- */

private data class FeedSpec(
    val title: String,
    val sub: String,
    val kind: Int,   // 0..7 渐变，8 条纹，9 光斑
    val tall: Boolean,
)

private val FEED = listOf(
    FeedSpec("液态玻璃 · Liquid Glass", "向下滚动，让鲜艳内容从底栏下面流过", 0, true),
    FeedSpec("彩虹条纹", "高频图案最能看出透镜畸变", 8, false),
    FeedSpec("深海蓝", "玻璃会自动提亮底下的颜色", 1, true),
    FeedSpec("琥珀黄", "亮色背景下高光依然清晰", 2, false),
    FeedSpec("彩色光斑", "模拟照片内容", 9, false),
    FeedSpec("晚霞", "打开调参面板拖「整栏折射强度」", 4, true),
    FeedSpec("翡翠绿", "滚动时底栏会自动收缩让位", 3, false),
    FeedSpec("紫罗兰", "点按标签有果冻弹性动画", 5, true),
    FeedSpec("墨蓝", "暗色内容下玻璃更通透", 6, false),
    FeedSpec("熔岩", "再滚回顶部看底栏恢复", 7, true),
)

private val FEED_GRADIENTS = listOf(
    listOf(Color(0xFFFF6A3D), Color(0xFFFF2D78), Color(0xFFA020F0)),
    listOf(Color(0xFF00C6FF), Color(0xFF0072FF), Color(0xFF4A00E0)),
    listOf(Color(0xFFF7971E), Color(0xFFFFD200)),
    listOf(Color(0xFF11998E), Color(0xFF38EF7D)),
    listOf(Color(0xFFFC466B), Color(0xFF3F5EFB)),
    listOf(Color(0xFFC471F5), Color(0xFFFA71CD)),
    listOf(Color(0xFF0F2027), Color(0xFF2C5364)),
    listOf(Color(0xFFFF512F), Color(0xFFDD2476)),
)

private val STRIPE_COLORS = listOf(
    Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFFFFCC00),
    Color(0xFF34C759), Color(0xFF007AFF), Color(0xFFAF52DE),
)

@Composable
private fun ColorFeed(state: LazyListState) {
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(FEED.size) { i ->
            FeedCard(FEED[i])
        }
    }
}

@Composable
private fun FeedCard(spec: FeedSpec) {
    val shape = RoundedCornerShape(24.dp)
    val darkText = spec.kind == 2
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (spec.tall) 230.dp else 150.dp)
            .clip(shape)
            .then(
                when (spec.kind) {
                    8 -> Modifier.drawBehind {
                        val band = 26.dp.toPx()
                        val diag = size.width + size.height
                        rotate(45f) {
                            var x = -diag
                            var i = 0
                            while (x < diag) {
                                drawRect(
                                    color = STRIPE_COLORS[i % STRIPE_COLORS.size],
                                    topLeft = Offset(x, -diag),
                                    size = Size(band, diag * 2f),
                                )
                                x += band
                                i++
                            }
                        }
                    }
                    9 -> Modifier.drawBehind {
                        drawRect(Brush.linearGradient(listOf(Color(0xFF1C1C2E), Color(0xFF3A1C71))))
                        drawCircle(Color(0xFFFF2D55), radius = size.width * 0.18f, center = Offset(size.width * 0.25f, size.height * 0.30f))
                        drawCircle(Color(0xFF5AC8FA), radius = size.width * 0.22f, center = Offset(size.width * 0.70f, size.height * 0.60f))
                        drawCircle(Color(0xFFFFD60A), radius = size.width * 0.15f, center = Offset(size.width * 0.45f, size.height * 0.85f))
                    }
                    else -> Modifier.background(Brush.linearGradient(FEED_GRADIENTS[spec.kind]))
                }
            )
    ) {
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(22.dp)
        ) {
            Text(
                spec.title,
                color = if (darkText) Color(0xFF4A3000) else Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                spec.sub,
                color = (if (darkText) Color(0xFF4A3000) else Color.White).copy(alpha = 0.85f),
                fontSize = 13.sp,
            )
        }
    }
}
