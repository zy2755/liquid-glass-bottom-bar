package com.anon.glassdemo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ACCENT = Color(0xFFB9B4FF)

/**
 * 实时调参面板：从上往下覆盖大半屏，底栏始终露在最下面，拖滑块能立刻看到玻璃变化。
 */
@Composable
fun TuningPanel(tuning: GlassTuning, modifier: Modifier = Modifier) {
    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.66f)
            .clip(panelShape)
            .background(Color(0xF014161B))
            .border(1.dp, Color.White.copy(alpha = 0.08f), panelShape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("玻璃参数", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "重置",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { tuning.reset() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                color = ACCENT,
                fontSize = 13.sp
            )
        }
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            GroupTitle("底栏本体")
            ParamRow("高度", "${tuning.barHeight.toInt()} dp", tuning.barHeight, 44f..76f) { tuning.barHeight = it }
            ParamRow("模糊半径", "${tuning.barBlur.toInt()} dp", tuning.barBlur, 0f..40f) { tuning.barBlur = it }
            ParamRow("tint 浓度", "%.2f".format(tuning.barTintAlpha), tuning.barTintAlpha, 0f..1f) { tuning.barTintAlpha = it }
            ParamRow("颗粒噪点", "%.2f".format(tuning.barNoise), tuning.barNoise, 0f..0.2f) { tuning.barNoise = it }
            ParamRow("整栏折射带宽", "%.1f dp".format(tuning.barRefractHeight), tuning.barRefractHeight, 0f..20f) { tuning.barRefractHeight = it }
            ParamRow("整栏折射强度", "%.1f dp".format(tuning.barRefractAmount), tuning.barRefractAmount, 0f..18f) { tuning.barRefractAmount = it }

            GroupTitle("选中透镜")
            ParamRow("上下凸出", "%.1f dp".format(tuning.lensOverhang), tuning.lensOverhang, 0f..12f) { tuning.lensOverhang = it }
            ParamRow("左右外扩", "%.1f dp".format(tuning.lensExpand), tuning.lensExpand, 0f..16f) { tuning.lensExpand = it }
            ParamRow("圆角", "${tuning.lensCorner.toInt()} dp", tuning.lensCorner, 8f..28f) { tuning.lensCorner = it }
            ParamRow("模糊半径", "${tuning.lensBlur.toInt()} dp", tuning.lensBlur, 0f..40f) { tuning.lensBlur = it }
            ParamRow("tint 浓度", "%.2f".format(tuning.lensTintAlpha), tuning.lensTintAlpha, 0f..1f) { tuning.lensTintAlpha = it }
            ParamRow("折射带宽", "%.1f dp".format(tuning.lensRefractHeight), tuning.lensRefractHeight, 0f..16f) { tuning.lensRefractHeight = it }
            ParamRow("折射强度", "%.1f dp".format(tuning.lensRefractAmount), tuning.lensRefractAmount, 0f..14f) { tuning.lensRefractAmount = it }
            ParamRow("亮边宽度", "%.1f dp".format(tuning.lensRimWidth), tuning.lensRimWidth, 0.5f..3.5f) { tuning.lensRimWidth = it }
            ParamRow("亮边亮度", "%.2f".format(tuning.lensRimAlpha), tuning.lensRimAlpha, 0f..1f) { tuning.lensRimAlpha = it }
            ParamRow("月牙高光", "%.2f".format(tuning.lensGlare), tuning.lensGlare, 0f..0.8f) { tuning.lensGlare = it }
            ParamRow("虹彩色散", "%.2f".format(tuning.lensDispersion), tuning.lensDispersion, 0f..1f) { tuning.lensDispersion = it }
            ParamRow("投影高度", "%.1f dp".format(tuning.lensShadow), tuning.lensShadow, 0f..16f) { tuning.lensShadow = it }

            GroupTitle("动效")
            ParamRow("弹簧刚度", "${tuning.springStiffness.toInt()}", tuning.springStiffness, 150f..1000f) { tuning.springStiffness = it }
            ParamRow("阻尼比", "%.2f".format(tuning.springDamping), tuning.springDamping, 0.3f..1.2f) { tuning.springDamping = it }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
        color = ACCENT.copy(alpha = 0.9f),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun ParamRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.padding(top = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(valueText, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            colors = SliderDefaults.colors(
                thumbColor = ACCENT,
                activeTrackColor = ACCENT.copy(alpha = 0.75f),
                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
            )
        )
    }
}
