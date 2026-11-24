package com.duban.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The few colors the hand-drawn pieces need beyond the Material scheme. */
data class Palette(
    val paper: Color,
    val card: Color,
    val ink: Color,
    val inkSoft: Color,
    val rule: Color,
    val seal: Color,
    val warn: Color,
)

/**
 * A visual style: Material scheme plus the palette for custom pieces.
 * Only the paper style exists for now; further styles plug in here.
 */
data class DubanStyle(
    val name: String,
    val font: FontFamily,
    val light: Palette,
    val dark: Palette,
    val corner: Dp,
    val dashedRules: Boolean,
)

val PaperStyle = DubanStyle(
    name = "纸感手账",
    font = FontFamily.Serif,
    light = Palette(
        paper = Color(0xFFF3ECDD),
        card = Color(0xFFFBF7EE),
        ink = Color(0xFF2B2620),
        inkSoft = Color(0xFF7A6F5F),
        rule = Color(0xFFB9AD96),
        seal = Color(0xFFC23B2A),
        warn = Color(0xFFA8321F),
    ),
    dark = Palette(
        paper = Color(0xFF1F1B16),
        card = Color(0xFF2A251E),
        ink = Color(0xFFEDE4D3),
        inkSoft = Color(0xFFA89C88),
        rule = Color(0xFF5A5142),
        seal = Color(0xFFE0624F),
        warn = Color(0xFFFF8A75),
    ),
    corner = 8.dp,
    dashedRules = true,
)

val LocalStyle = staticCompositionLocalOf { PaperStyle }
val LocalPalette = staticCompositionLocalOf { PaperStyle.light }

private fun Palette.toScheme(dark: Boolean): ColorScheme {
    val tint = if (dark) Color(0xFF4A2A24) else Color(0xFFF0D9D2)
    val variant = if (dark) Color(0xFF362F26) else Color(0xFFE8DDC6)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = seal,
        onPrimary = card,
        primaryContainer = tint,
        onPrimaryContainer = ink,
        secondary = inkSoft,
        onSecondary = card,
        secondaryContainer = tint,
        onSecondaryContainer = ink,
        background = paper,
        onBackground = ink,
        surface = paper,
        onSurface = ink,
        surfaceVariant = variant,
        onSurfaceVariant = inkSoft,
        surfaceContainerLowest = card,
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = variant,
        surfaceContainerHighest = variant,
        outline = rule,
        outlineVariant = rule.copy(alpha = 0.6f),
        error = warn,
        errorContainer = tint,
        onErrorContainer = warn,
    )
}

private fun typography(font: FontFamily): Typography {
    val t = Typography()
    return Typography(
        displayLarge = t.displayLarge.copy(fontFamily = font),
        displayMedium = t.displayMedium.copy(fontFamily = font),
        displaySmall = t.displaySmall.copy(fontFamily = font),
        headlineLarge = t.headlineLarge.copy(fontFamily = font),
        headlineMedium = t.headlineMedium.copy(fontFamily = font),
        headlineSmall = t.headlineSmall.copy(fontFamily = font),
        titleLarge = t.titleLarge.copy(fontFamily = font, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontFamily = font, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontFamily = font, fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(fontFamily = font, lineHeight = 22.sp),
        bodyMedium = t.bodyMedium.copy(fontFamily = font, lineHeight = 20.sp),
        bodySmall = t.bodySmall.copy(fontFamily = font, lineHeight = 17.sp),
        labelLarge = t.labelLarge.copy(fontFamily = font, fontWeight = FontWeight.Medium),
        labelMedium = t.labelMedium.copy(fontFamily = font),
        labelSmall = t.labelSmall.copy(fontFamily = font),
    )
}

@Composable
fun DubanTheme(style: DubanStyle = PaperStyle, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val palette = if (dark) style.dark else style.light
    val corner = RoundedCornerShape(style.corner)
    CompositionLocalProvider(LocalStyle provides style, LocalPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toScheme(dark),
            typography = typography(style.font),
            shapes = Shapes(extraSmall = corner, small = corner, medium = corner, large = corner, extraLarge = corner),
            content = content,
        )
    }
}

/** A dashed outline, like a line ruled in a notebook. Solid when the style does not use dashes. */
fun Modifier.ruledBorder(color: Color, corner: Dp, dashed: Boolean, width: Dp = 1.dp): Modifier = drawBehind {
    val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
    drawRoundRect(
        color = color,
        style = Stroke(width.toPx(), pathEffect = effect),
        cornerRadius = CornerRadius(corner.toPx()),
    )
}

/** A sheet of paper: card fill with a ruled outline. Highlighted when lifted during drag. */
@Composable
fun Modifier.paperCard(highlighted: Boolean = false): Modifier {
    val style = LocalStyle.current
    val palette = LocalPalette.current
    val borderColor = if (highlighted) palette.seal else palette.rule
    val borderWidth = if (highlighted) 1.6.dp else 1.dp
    return this
        .clip(RoundedCornerShape(style.corner))
        .background(palette.card)
        .ruledBorder(borderColor, style.corner, dashed = style.dashedRules && !highlighted, width = borderWidth)
}

/** A button that looks stamped on: solid seal fill, seal outline, or quiet ink outline. */
@Composable
fun StampButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    strong: Boolean = true,
    filled: Boolean = false,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(5.dp)
    val bg = if (filled) palette.seal else Color.Transparent
    val fg = when {
        filled -> palette.card
        strong -> palette.seal
        else -> palette.ink
    }
    val border = if (strong || filled) palette.seal else palette.rule
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.42f)
            .clip(shape)
            .background(bg)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .then(
                if (filled) Modifier
                else Modifier.ruledBorder(border, 5.dp, dashed = false, width = if (strong) 1.4.dp else 1.dp)
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 14.sp,
            fontFamily = LocalStyle.current.font,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Direct one-tap completion check box in the paper-seal style:
 * open ruled square for pending ("待完成"), solid vermilion seal with checkmark for completed ("已完成").
 */
@Composable
fun SealCheckbox(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    overdue: Boolean = false,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Checkbox, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(21.dp)) {
            val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            if (checked) {
                drawRoundRect(color = palette.seal, cornerRadius = radius)
                val path = Path().apply {
                    moveTo(size.width * 0.24f, size.height * 0.52f)
                    lineTo(size.width * 0.43f, size.height * 0.72f)
                    lineTo(size.width * 0.78f, size.height * 0.30f)
                }
                drawPath(
                    path = path,
                    color = palette.card,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            } else {
                val stroke = 1.6.dp.toPx()
                val inset = stroke / 2f
                val borderColor = if (overdue) palette.warn else palette.rule
                if (overdue) {
                    drawRoundRect(
                        color = palette.warn.copy(alpha = 0.08f),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = radius,
                    )
                }
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = radius,
                    style = Stroke(width = stroke),
                )
            }
        }
    }
}

/** Six-dot tactile grip for drag-and-drop custom ordering. */
@Composable
fun DragGrip(active: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val dotColor = if (active) palette.seal else palette.rule
    Canvas(modifier.size(width = 18.dp, height = 22.dp)) {
        val r = 1.7.dp.toPx()
        val cols = floatArrayOf(size.width * 0.32f, size.width * 0.68f)
        val rows = floatArrayOf(size.height * 0.24f, size.height * 0.50f, size.height * 0.76f)
        for (x in cols) {
            for (y in rows) {
                drawCircle(color = dotColor, radius = r, center = Offset(x, y))
            }
        }
    }
}

enum class PillTone { NEUTRAL, ACCENT, WARN }

/** Compact metadata tag for deadlines, estimates, task sources, and #1 priority indicator. */
@Composable
fun MetaPill(text: String, tone: PillTone = PillTone.NEUTRAL, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val (bg, fg) = when (tone) {
        PillTone.WARN -> palette.warn.copy(alpha = 0.13f) to palette.warn
        PillTone.ACCENT -> palette.seal.copy(alpha = 0.12f) to palette.seal
        PillTone.NEUTRAL -> palette.rule.copy(alpha = 0.18f) to palette.inkSoft
    }
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontFamily = LocalStyle.current.font,
            fontWeight = if (tone == PillTone.NEUTRAL) FontWeight.Normal else FontWeight.SemiBold,
        )
    }
}

/** The app mark: a small red seal with one character, as on a signed page. */
@Composable
fun SealMark(char: String = "督", size: Dp = 26.dp) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(size).clip(RoundedCornerShape(5.dp)).background(palette.seal),
        contentAlignment = Alignment.Center,
    ) {
        Text(char, color = palette.card, fontSize = (size.value * 0.58f).sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
    }
}

/** Section heading: red, letter-spaced, followed by a ruled line and optional trailing action. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    val palette = LocalPalette.current
    val dashed = LocalStyle.current.dashedRules
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            color = palette.seal,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = LocalStyle.current.font,
        )
        Box(
            Modifier
                .padding(horizontal = 10.dp)
                .weight(1f)
                .drawBehind {
                    val effect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
                    drawLine(
                        palette.rule,
                        Offset(0f, 0f),
                        Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = effect,
                    )
                },
        )
        trailing?.invoke()
    }
}
