package com.anon.glassdemo

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/* ---------------------------------------------------------------------------------------------
 * 边缘折射（AGSL，取自本体 LiquidGlass.kt，与 NPatch 底栏同一套）：
 * 在圆角轮廓内侧 refractionHeight 带宽内把采样坐标沿法线弯折，形成「玻璃透镜」效果。
 * ------------------------------------------------------------------------------------------- */
private const val LENS_REFRACTION = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;


float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(coord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}
"""

/** 按透镜实际像素尺寸构建折射 RenderEffect；API < 33 返回 null（自动退回纯模糊）。 */
private fun buildLensRefraction(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
): RenderEffect? {
    if (Build.VERSION.SDK_INT < 33) return null
    val shader = RuntimeShader(LENS_REFRACTION)
    shader.setFloatUniform("size", widthPx, heightPx)
    shader.setFloatUniform("offset", 0f, 0f)
    shader.setFloatUniform("cornerRadii", cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx)
    shader.setFloatUniform("refractionHeight", refractionHeightPx)
    shader.setFloatUniform("refractionAmount", -refractionAmountPx)
    shader.setFloatUniform("depthEffect", 1.2f)
    return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
}

/**
 * 透镜的「内部光学」层（画在 Haze 模糊层之上、折射层之内）：
 * 顶部月牙反光 → 底部内阴影 → 内圈暗边（厚度）→ 内圈折光线。
 * 注意：外轮廓亮边不在这里画——它会被 AGSL 折射采样拉花，必须放到折射层外面。
 */
private fun Modifier.glassLensInner(
    shape: Shape,
    cornerRadiusPx: Float,
    rimWidthPx: Float,
    glareAlpha: Float,
): Modifier = drawWithContent {
    drawContent()

    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }

    clipPath(path) {
        val w = size.width
        val h = size.height
        // 1) 顶部月牙反光：光只压在顶部边缘一条窄带上，不把整面照灰
        drawRect(
            Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = glareAlpha), Color.Transparent),
                center = Offset(w * 0.5f, -h * 0.95f),
                radius = h * 1.15f
            )
        )
        // 2) 雾面受光：磨砂玻璃表面的整体明暗，让"面"立起来而不是一片透明
        drawRect(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.09f),
                0.35f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.14f)
            )
        )
        // 3) 底部内阴影：玻璃侧面厚度把光吃掉
        drawRect(
            Brush.verticalGradient(
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.30f)
            )
        )
        val inset = (rimWidthPx * 1.8f).coerceAtMost(h / 2f - 1f)
        val innerCorner = (cornerRadiusPx - inset).coerceAtLeast(0f)
        // 3) 内圈暗边：紧贴轮廓内侧的一圈暗线，制造「管壁」错觉
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.22f),
            topLeft = Offset(inset, inset),
            size = Size(w - 2 * inset, h - 2 * inset),
            cornerRadius = CornerRadius(innerCorner),
            style = Stroke(rimWidthPx * 1.6f)
        )
        // 4) 内圈折光线：暗边再往里的一道细亮线，上亮下隐
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = glareAlpha * 0.8f),
                0.4f to Color.White.copy(alpha = glareAlpha * 0.15f),
                1f to Color.Transparent
            ),
            topLeft = Offset(inset * 2f, inset * 2f),
            size = Size(w - 4 * inset, h - 4 * inset),
            cornerRadius = CornerRadius((cornerRadiusPx - inset * 2f).coerceAtLeast(0f)),
            style = Stroke(rimWidthPx * 0.7f)
        )
    }
}

/**
 * 透镜的「立体棱边」层（画在折射层之外，保持锐利）：
 * 上亮下暗的轮廓亮边 + 左右虹彩色散。内缩半个线宽，保证整条线可见。
 */
private fun Modifier.glassLensRim(
    cornerRadiusPx: Float,
    rimWidthPx: Float,
    rimAlpha: Float,
    dispersion: Float,
): Modifier = drawWithContent {
    drawContent()
    val halfStroke = rimWidthPx / 2f
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = rimAlpha),
            0.22f to Color.White.copy(alpha = rimAlpha * 0.20f),
            0.50f to Color.White.copy(alpha = rimAlpha * 0.06f),
            0.78f to Color.White.copy(alpha = rimAlpha * 0.22f),
            1f to Color.White.copy(alpha = rimAlpha * 0.40f)
        ),
        topLeft = Offset(halfStroke, halfStroke),
        size = Size(size.width - rimWidthPx, size.height - rimWidthPx),
        cornerRadius = CornerRadius((cornerRadiusPx - halfStroke).coerceAtLeast(0f)),
        style = Stroke(width = rimWidthPx)
    )
    if (dispersion > 0.01f) {
        drawRoundRect(
            brush = Brush.horizontalGradient(
                0f to Color(0xFFFF7A9C).copy(alpha = 0.55f * dispersion),
                0.20f to Color.Transparent,
                0.80f to Color.Transparent,
                1f to Color(0xFF57C8FF).copy(alpha = 0.55f * dispersion)
            ),
            topLeft = Offset(halfStroke, halfStroke),
            size = Size(size.width - rimWidthPx, size.height - rimWidthPx),
            cornerRadius = CornerRadius((cornerRadiusPx - halfStroke).coerceAtLeast(0f)),
            style = Stroke(width = rimWidthPx * 1.6f)
        )
    }
}

/** 底栏本体的收尾：上缘细亮线 + 轻微色散。 */
private fun Modifier.glassBarFinish(shape: Shape, rimAlpha: Float, dispersion: Float): Modifier =
    drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        val stroke = 1.dp.toPx()
        val half = stroke / 2f
        // 内缩半线宽，圆角药丸的亮边整条可见
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = rimAlpha),
                0.45f to Color.White.copy(alpha = rimAlpha * 0.22f),
                1f to Color.White.copy(alpha = 0.04f)
            ),
            topLeft = Offset(half, half),
            size = Size(w - stroke, h - stroke),
            cornerRadius = CornerRadius(h / 2f - half),
            style = Stroke(width = stroke)
        )
        if (dispersion > 0.01f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0f to Color(0xFFFF7A9C).copy(alpha = 0.18f * dispersion),
                    0.25f to Color.Transparent,
                    0.75f to Color.Transparent,
                    1f to Color(0xFF57C8FF).copy(alpha = 0.18f * dispersion)
                ),
                topLeft = Offset(half, half),
                size = Size(w - stroke, h - stroke),
                cornerRadius = CornerRadius(h / 2f - half),
                style = Stroke(width = stroke)
            )
        }
    }

private val ITEMS = listOf(
    Triple(Icons.Default.Today, "今日课表", 0),
    Triple(Icons.Default.DateRange, "课表", 1),
    Triple(Icons.Default.Person, "我的", 2),
)

private val BAR_TINT = Color(0xFF232830)
private val LENS_TINT = Color(0xFF252B34)
private val ACCENT = Color(0xFFB9B4FF)

/**
 * 悬浮玻璃底栏（NPatch 墨色风格）：
 * 底栏本体 = Haze 磨砂药丸；选中项 = 上下凸出底栏的玻璃透镜，带立体棱边与跟手弹簧。
 */
@Composable
fun GlassBottomBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    hazeState: HazeState,
    tuning: GlassTuning,
    modifier: Modifier = Modifier,
    minimized: Boolean = false,
) {
    val density = LocalDensity.current
    val barHeight = tuning.barHeight.dp
    val overhang = tuning.lensOverhang.dp
    val barShape = remember(barHeight) { RoundedCornerShape(percent = 50) }
    val lensShape = remember(tuning.lensCorner) { RoundedCornerShape(tuning.lensCorner.dp) }

    val padPx = with(density) { 6.dp.toPx() }
    val gapPx = with(density) { 4.dp.toPx() }
    val expandPx = with(density) { tuning.lensExpand.dp.toPx() }

    var barWidth by remember { mutableIntStateOf(0) }
    val itemW = if (barWidth > 0) (barWidth - 2 * padPx - 2 * gapPx) / 3f else 0f
    val stepPx = itemW + gapPx
    val lensWPx = itemW + 2 * expandPx
    val lensHPx = with(density) { (barHeight + overhang * 2).toPx() }

    // 拖选手感：dragPos 是手指真值，slidePos 负责动画
    val springSpec = remember(tuning.springStiffness, tuning.springDamping) {
        spring<Float>(dampingRatio = tuning.springDamping, stiffness = tuning.springStiffness)
    }
    val slidePos = remember { Animatable(selected.toFloat()) }
    val dragPos = remember { mutableFloatStateOf(selected.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    val uiScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(selected) {
        if (!dragging) slidePos.animateTo(selected.toFloat(), springSpec)
    }

    val previewIndex by remember {
        derivedStateOf {
            (if (dragging) dragPos.floatValue else slidePos.value).roundToInt().coerceIn(0, 2)
        }
    }

    // 交互进度：0 = 静止（磨砂），1 = 拖动中（变透，像液态玻璃被"擦亮"）
    val interaction by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "glassInteraction"
    )

    // ---- Haze 配方 ----
    val barStyle = remember(tuning.barBlur, tuning.barTintAlpha, tuning.barNoise, interaction) {
        HazeStyle(
            backgroundColor = BAR_TINT,
            tints = listOf(HazeTint(BAR_TINT.copy(alpha = tuning.barTintAlpha * (1f - 0.22f * interaction)))),
            blurRadius = (tuning.barBlur * (1f - 0.30f * interaction)).dp,
            noiseFactor = tuning.barNoise,
            fallbackTint = HazeTint(BAR_TINT.copy(alpha = 0.97f)),
        )
    }
    val lensStyle = remember(tuning.lensBlur, tuning.lensTintAlpha, tuning.barNoise, interaction) {
        HazeStyle(
            backgroundColor = LENS_TINT,
            tints = listOf(HazeTint(LENS_TINT.copy(alpha = tuning.lensTintAlpha * (1f - 0.30f * interaction)))),
            blurRadius = (tuning.lensBlur * (1f - 0.45f * interaction)).dp,
            noiseFactor = tuning.barNoise,
            fallbackTint = HazeTint(LENS_TINT.copy(alpha = 0.95f)),
        )
    }

    // 折射：按透镜真实像素尺寸构建，尺寸变化时重建
    val lensRefraction = remember(lensWPx, lensHPx, tuning.lensCorner, tuning.lensRefractHeight, tuning.lensRefractAmount) {
        if (lensWPx <= 0f) null
        else buildLensRefraction(
            widthPx = lensWPx,
            heightPx = lensHPx,
            cornerRadiusPx = with(density) { tuning.lensCorner.dp.toPx() },
            refractionHeightPx = with(density) { tuning.lensRefractHeight.dp.toPx() },
            refractionAmountPx = with(density) { tuning.lensRefractAmount.dp.toPx() },
        )
    }

    // 整条底栏的边缘折射（web 版同款）：把整条药丸当成一块透镜，
    // 尺寸 / 参数变化时重建；API < 33 自动退回纯磨砂。
    val barHeightPx = with(density) { barHeight.toPx() }
    val barRefraction = remember(barWidth, barHeightPx, tuning.barRefractHeight, tuning.barRefractAmount) {
        if (barWidth <= 0) null
        else buildLensRefraction(
            widthPx = barWidth.toFloat(),
            heightPx = barHeightPx,
            cornerRadiusPx = barHeightPx / 2f,
            refractionHeightPx = with(density) { tuning.barRefractHeight.dp.toPx() },
            refractionAmountPx = with(density) { tuning.barRefractAmount.dp.toPx() },
        )
    }

    // 滚动让位：向下滚时整条底栏弹性收缩（iOS 26 行为）
    val barScale by animateFloatAsState(
        targetValue = if (minimized) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "barMinimize",
    )

    fun indexOf(x: Float) =
        if (stepPx > 0f) ((x - padPx - itemW / 2f) / stepPx).roundToInt().coerceIn(0, 2) else 0
    fun fracOf(x: Float) =
        if (stepPx > 0f) ((x - padPx - itemW / 2f) / stepPx).coerceIn(0f, 2f) else 0f

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(barHeight + overhang * 2 + 8.dp)
            .graphicsLayer {
                scaleX = barScale
                scaleY = barScale
                translationY = (1f - barScale) * 24f
            }
            .onGloballyPositioned { barWidth = it.size.width }
            .pointerInput(stepPx) {
                val slop = viewConfiguration.touchSlop
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        dragPos.floatValue = slidePos.value
                        dragging = false
                        var preview = indexOf(down.position.x)
                        while (true) {
                            val event = awaitPointerEvent()
                            val ch = event.changes.firstOrNull { it.pressed } ?: break
                            val p = ch.position
                            val dxTotal = p.x - down.position.x
                            if (!dragging && abs(dxTotal) > slop &&
                                abs(dxTotal) > abs(p.y - down.position.y)
                            ) {
                                dragging = true
                            }
                            if (dragging) {
                                dragPos.floatValue = fracOf(p.x)
                                val pi = dragPos.floatValue.roundToInt().coerceIn(0, 2)
                                if (pi != preview) {
                                    preview = pi
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                ch.consume()
                            }
                        }
                        val wasDragging = dragging
                        val target =
                            if (wasDragging) dragPos.floatValue.roundToInt().coerceIn(0, 2)
                            else indexOf(down.position.x)
                        onSelect(target)
                        uiScope.launch {
                            if (wasDragging) slidePos.snapTo(dragPos.floatValue)
                            dragging = false
                            slidePos.animateTo(target.toFloat(), springSpec)
                        }
                    }
                }
            }
    ) {
        // ---- 底栏本体 ----
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(barHeight)
                .shadow(6.dp, barShape, clip = false)
        ) {
            // 折射层：整条药丸当作透镜，模糊 + 边缘弯折
            Box(
                Modifier
                    .matchParentSize()
                    .clip(barShape)
                    .then(
                        if (barRefraction != null) Modifier.graphicsLayer {
                            renderEffect = barRefraction
                        } else Modifier
                    )
                    .hazeEffect(state = hazeState, style = barStyle)
            )
            // 棱边层：锐利亮边 + 色散，画在折射层外不被拉花
            Box(
                Modifier
                    .matchParentSize()
                    .glassBarFinish(barShape, rimAlpha = 0.26f, dispersion = tuning.lensDispersion)
            )
        }

        // ---- 选中透镜（凸出底栏的玻璃珠）----
        if (itemW > 0f) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset {
                        val pos = if (dragging) dragPos.floatValue else slidePos.value
                        // align(Center) 先把透镜水平居中了，这里要减掉居中偏移，
                        // 否则等于左对齐位置再右移半格，选中最右会滑出屏幕
                        val centeredOffset = (barWidth - lensWPx) / 2f
                        IntOffset((padPx + pos * stepPx - expandPx - centeredOffset).roundToInt(), 0)
                    }
                    .width(with(density) { lensWPx.toDp() })
                    .height(with(density) { lensHPx.toDp() })
                    .shadow(tuning.lensShadow.dp, lensShape, clip = false)
            ) {
                // 折射层：模糊 + 边缘弯折 + 内部光照（会被 AGSL 采样揉进弯曲）
                Box(
                    Modifier
                        .matchParentSize()
                        .clip(lensShape)
                        .then(
                            if (lensRefraction != null) Modifier.graphicsLayer {
                                renderEffect = lensRefraction
                            } else Modifier
                        )
                        .hazeEffect(state = hazeState, style = lensStyle)
                        .glassLensInner(
                            shape = lensShape,
                            cornerRadiusPx = with(density) { tuning.lensCorner.dp.toPx() },
                            rimWidthPx = with(density) { tuning.lensRimWidth.dp.toPx() },
                            glareAlpha = tuning.lensGlare,
                        )
                )
                // 棱边层：锐利的轮廓亮边 + 色散，画在折射层外，不被拉花
                Box(
                    Modifier
                        .matchParentSize()
                        .glassLensRim(
                            cornerRadiusPx = with(density) { tuning.lensCorner.dp.toPx() },
                            rimWidthPx = with(density) { tuning.lensRimWidth.dp.toPx() },
                            rimAlpha = tuning.lensRimAlpha,
                            dispersion = tuning.lensDispersion,
                        )
                )
            }
        }

        // ---- 图标行（始终压在最上层，不随透镜一起晃）----
        Row(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(barHeight)
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ITEMS.forEach { (icon, label, index) ->
                BarItem(
                    icon = icon,
                    label = label,
                    selected = previewIndex == index,
                    onTap = { onSelect(index) },
                    modifier = Modifier
                        .weight(1f)
                        .height(barHeight - 12.dp)
                        .align(Alignment.CenterVertically)
                )
            }
        }
    }
}

@Composable
private fun BarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.8f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 700f),
        label = "pressJelly",
    )
    Row(
        modifier = modifier
            .semantics { onClick(label = null) { onTap(); true } }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitFirstDown(requireUnconsumed = false)
                        pressed = true
                        waitForUpOrCancellation()
                        pressed = false
                    }
                }
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) ACCENT else Color.White.copy(alpha = 0.72f),
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
        )
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                color = ACCENT,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
