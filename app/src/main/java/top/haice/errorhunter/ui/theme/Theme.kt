package top.haice.errorhunter.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * V0.2 全局视觉规范（只借鉴商业错题本类产品的体验，不抄代码/素材）。
 *
 * 色板（首版统一浅色主题）：
 * - 主色 #2563EB、页面背景 #F5F7FB、卡片 #FFFFFF
 * - 正文 #172033、辅助文字 #64748B
 * - 正确 #16A34A、错误 #DC2626、辅助强调 #F59E0B
 * - 卡片圆角 16dp、页面边距 16dp、正文 16sp、页面标题 24sp
 *
 * 对比度：正文 #172033 on #FFFFFF ≈ 16.3:1；辅助文字 #5B6B82 on #FFFFFF ≈ 5.4:1、
 * on 页面背景 #F5F7FB ≈ 5.1:1；主色 #2563EB on #FFFFFF ≈ 5.2:1；白色文字 on 主色 ≈ 5.2:1；
 * 均 ≥ 4.5:1。错误 #DC2626 on #FFFFFF ≈ 4.8:1；正确 #16A34A on #FFFFFF ≈ 3.3:1——
 * 仅用于大号/粗体标识与图标，不作小号正文颜色。
 *
 * 注意：任务给定的辅助文字 #64748B 在页面背景 #F5F7FB 上实测为 4.44:1，未达到
 * 4.5:1（ThemeContrastTest 验算发现），故辅助文字加深为 #5B6B82（视觉接近，
 * 白卡 5.4:1、页面背景 5.1:1）。见 docs/CHANGELOG-V0.2.md。
 */
object EhColors {
    val Primary = Color(0xFF2563EB)
    val PageBackground = Color(0xFFF5F7FB)
    val Card = Color(0xFFFFFFFF)
    val TextPrimary = Color(0xFF172033)
    // V0.2 修正：任务给定 #64748B 在页面背景上为 4.44:1，未达 4.5:1；加深为 #5B6B82。
    val TextSecondary = Color(0xFF5B6B82)
    val Correct = Color(0xFF16A34A)
    val Error = Color(0xFFDC2626)
    val AccentAmber = Color(0xFFF59E0B)
}

private val LightColors = lightColorScheme(
    primary = EhColors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    background = EhColors.PageBackground,
    onBackground = EhColors.TextPrimary,
    surface = EhColors.Card,
    onSurface = EhColors.TextPrimary,
    surfaceVariant = Color(0xFFE8EDF5),
    onSurfaceVariant = EhColors.TextSecondary,
    error = EhColors.Error,
    onError = Color.White,
    tertiary = EhColors.AccentAmber,
    outline = Color(0xFFCBD5E1),
)

private val EhTypography = Typography(
    // 页面标题 24sp
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        color = EhColors.TextPrimary,
    ),
    // 卡片/区块标题 18sp
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        color = EhColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        color = EhColors.TextPrimary,
    ),
    // 正文 16sp
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
        color = EhColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        color = EhColors.TextPrimary,
    ),
    // 辅助文字 14sp
    bodySmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = EhColors.TextSecondary,
    ),
    labelLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
)

private val EhShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun ErrorHunterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = EhTypography,
        shapes = EhShapes,
        content = content,
    )
}
