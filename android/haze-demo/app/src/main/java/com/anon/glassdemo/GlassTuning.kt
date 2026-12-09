package com.anon.glassdemo

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

/**
 * 实时可调的玻璃参数。
 * 所有以 dp 为单位的量都按 Float 存储，绘制时按当前密度换算成 px。
 */
@Stable
class GlassTuning {
    // ---- 底栏主体 ----
    var barHeight by mutableFloatStateOf(56f)      // 底栏高度 dp
    var barBlur by mutableFloatStateOf(12f)        // 模糊半径 dp
    var barTintAlpha by mutableFloatStateOf(0.5f)  // 墨色 tint 浓度（调淡以呈现 web 通透感）
    var barNoise by mutableFloatStateOf(0.12f)     // 颗粒噪点
    var barRefractHeight by mutableFloatStateOf(10f) // 整栏折射带宽 dp
    var barRefractAmount by mutableFloatStateOf(9f)  // 整栏折射位移 dp

    // ---- 选中透镜 ----
    var lensOverhang by mutableFloatStateOf(4f)    // 上下各凸出 dp
    var lensExpand by mutableFloatStateOf(6f)      // 左右各外扩 dp
    var lensCorner by mutableFloatStateOf(18f)     // 透镜圆角 dp
    var lensBlur by mutableFloatStateOf(14f)       // 透镜模糊半径 dp
    var lensTintAlpha by mutableFloatStateOf(0.6f)
    var lensRefractHeight by mutableFloatStateOf(8f)   // 折射带宽 dp
    var lensRefractAmount by mutableFloatStateOf(7f)   // 折射位移 dp
    var lensRimWidth by mutableFloatStateOf(0.8f)      // 立体亮边线宽 dp
    var lensRimAlpha by mutableFloatStateOf(0.32f)     // 立体亮边亮度
    var lensGlare by mutableFloatStateOf(0.10f)        // 顶部月牙高光强度
    var lensDispersion by mutableFloatStateOf(0.05f)   // 左右虹彩色散强度
    var lensShadow by mutableFloatStateOf(8f)          // 透镜投影高度 dp

    // ---- 动效 ----
    var springStiffness by mutableFloatStateOf(500f)
    var springDamping by mutableFloatStateOf(0.75f)

    fun reset() {
        barHeight = 56f
        barBlur = 12f
        barTintAlpha = 0.5f
        barNoise = 0.12f
        barRefractHeight = 10f
        barRefractAmount = 9f
        lensOverhang = 4f
        lensExpand = 6f
        lensCorner = 18f
        lensBlur = 14f
        lensTintAlpha = 0.6f
        lensRefractHeight = 8f
        lensRefractAmount = 7f
        lensRimWidth = 0.8f
        lensRimAlpha = 0.32f
        lensGlare = 0.10f
        lensDispersion = 0.05f
        lensShadow = 8f
        springStiffness = 500f
        springDamping = 0.75f
    }
}
