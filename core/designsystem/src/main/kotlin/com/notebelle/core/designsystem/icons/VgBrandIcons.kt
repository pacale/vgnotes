package com.notebelle.core.designsystem.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.theme.AccentAmber
import com.notebelle.core.designsystem.theme.InkBlue

enum class VgPenTipStyle { PEN, PENCIL, HIGHLIGHTER, ERASER }

enum class VgPaperPattern { BLANK, RULED, GRID, DOTS, CORNELL, WIDE_SHEET }

/**
 * Marchio VGnotes ufficiale (icona taccuino + monogramma VG + stilo).
 */
@Composable
fun VgLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val corner = size * 0.24f
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(id = com.notebelle.core.designsystem.R.drawable.ic_vgnotes_logo),
        contentDescription = "VGnotes",
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner)),
    )
}

/**
 * Icone punta penna/matita/evidenziatore/gomma portate fedelmente da Figma `BrandIcons.tsx` (`PenTipIcon`).
 */
@Composable
fun VgPenTipIcon(
    style: VgPenTipStyle,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    contrastHalo: Color? = null,
) {
    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 20f
        val sy = this.size.height / 20f
        val strokeW = 1.6f * sx
        val haloW = strokeW + 2.2f * sx
        when (style) {
            VgPenTipStyle.PEN -> {
                val nib = Path().apply {
                    moveTo(10f * sx, 2.8f * sy)
                    lineTo(15.2f * sx, 10.6f * sy)
                    lineTo(12.9f * sx, 16.8f * sy)
                    lineTo(7.1f * sx, 16.8f * sy)
                    lineTo(4.8f * sx, 10.6f * sy)
                    close()
                }
                if (contrastHalo != null) {
                    drawPath(
                        nib,
                        color = contrastHalo,
                        style = Stroke(width = haloW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                drawPath(nib, color = color.copy(alpha = 0.22f))
                drawPath(
                    nib,
                    color = color,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawLine(
                    color = if (contrastHalo != null) contrastHalo.copy(alpha = 0.85f) else color,
                    start = Offset(10f * sx, 3.0f * sy),
                    end = Offset(10f * sx, 9.2f * sy),
                    strokeWidth = 1.25f * sx,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = if (contrastHalo != null) contrastHalo.copy(alpha = 0.9f) else color,
                    radius = 1.55f * sx,
                    center = Offset(10f * sx, 10.8f * sy),
                )
            }

            VgPenTipStyle.PENCIL -> {
                val body = Path().apply {
                    moveTo(6.4f * sx, 16.4f * sy)
                    lineTo(10f * sx, 3.8f * sy)
                    lineTo(13.6f * sx, 16.4f * sy)
                    close()
                }
                if (contrastHalo != null) {
                    drawPath(
                        body,
                        color = contrastHalo,
                        style = Stroke(width = haloW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                drawPath(body, color = color.copy(alpha = 0.16f))
                drawPath(
                    body,
                    color = color,
                    style = Stroke(width = 1.5f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                val tip = Path().apply {
                    moveTo(8.6f * sx, 8.6f * sy)
                    lineTo(10f * sx, 3.8f * sy)
                    lineTo(11.4f * sx, 8.6f * sy)
                    close()
                }
                drawPath(tip, color = color)
                drawLine(
                    color = if (contrastHalo != null) contrastHalo.copy(alpha = 0.8f) else color.copy(alpha = 0.65f),
                    start = Offset(7.2f * sx, 13.6f * sy),
                    end = Offset(12.8f * sx, 13.6f * sy),
                    strokeWidth = 1.1f * sx,
                    cap = StrokeCap.Round,
                )
            }

            VgPenTipStyle.HIGHLIGHTER -> {
                val chisel = Path().apply {
                    moveTo(5.0f * sx, 14.2f * sy)
                    lineTo(7.4f * sx, 6.2f * sy)
                    lineTo(13.6f * sx, 4.2f * sy)
                    lineTo(15.0f * sx, 14.2f * sy)
                    close()
                }
                if (contrastHalo != null) {
                    drawPath(
                        chisel,
                        color = contrastHalo,
                        style = Stroke(width = haloW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                drawPath(chisel, color = color.copy(alpha = 0.34f))
                drawPath(
                    chisel,
                    color = color,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(4.0f * sx, 14.3f * sy),
                    size = Size(12.0f * sx, 2.7f * sy),
                    cornerRadius = CornerRadius(1.2f * sx, 1.2f * sy),
                )
            }

            VgPenTipStyle.ERASER -> {
                val block = Path().apply {
                    moveTo(4.2f * sx, 12.6f * sy)
                    lineTo(11.4f * sx, 5.4f * sy)
                    lineTo(16.2f * sx, 10.2f * sy)
                    lineTo(10.6f * sx, 15.8f * sy)
                    lineTo(7.4f * sx, 15.8f * sy)
                    close()
                }
                if (contrastHalo != null) {
                    drawPath(
                        block,
                        color = contrastHalo,
                        style = Stroke(width = haloW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                drawPath(block, color = color.copy(alpha = 0.18f))
                drawPath(
                    block,
                    color = color,
                    style = Stroke(width = 1.5f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawLine(
                    color = color,
                    start = Offset(8.4f * sx, 8.4f * sy),
                    end = Offset(13.2f * sx, 13.2f * sy),
                    strokeWidth = 1.3f * sx,
                )
                drawLine(
                    color = color,
                    start = Offset(10.6f * sx, 15.8f * sy),
                    end = Offset(16.6f * sx, 15.8f * sy),
                    strokeWidth = 1.5f * sx,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Illustrazione vettoriale per la scelta tipo tela (Infinito vs Pagine A4), da Figma `CanvasTypeIllustration`.
 */
@Composable
fun VgCanvasTypeIllustration(
    isInfinite: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val subtle = MaterialTheme.colorScheme.outlineVariant
    val paperBg = MaterialTheme.colorScheme.surface
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (isInfinite) {
            drawRoundRect(
                color = accent.copy(alpha = if (active) 0.08f else 0.03f),
                cornerRadius = CornerRadius(8.dp.toPx()),
            )
            drawRoundRect(
                color = accent.copy(alpha = if (active) 0.55f else 0.35f),
                cornerRadius = CornerRadius(8.dp.toPx()),
                style = Stroke(
                    width = 1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f),
                ),
            )
            // Griglia puntinata discreta
            val stepX = w / 6f
            val stepY = h / 4f
            for (ix in 1..5) {
                for (iy in 1..3) {
                    drawCircle(
                        color = subtle,
                        radius = 1.2.dp.toPx(),
                        center = Offset(ix * stepX, iy * stepY),
                    )
                }
            }
            // Curva a mano libera + nodi
            val curve = Path().apply {
                moveTo(w * 0.18f, h * 0.68f)
                cubicTo(w * 0.36f, h * 0.22f, w * 0.56f, h * 0.76f, w * 0.82f, h * 0.32f)
            }
            drawPath(
                curve,
                color = accent,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawCircle(accent, radius = 3.dp.toPx(), center = Offset(w * 0.18f, h * 0.68f))
            drawCircle(AccentAmber, radius = 3.dp.toPx(), center = Offset(w * 0.82f, h * 0.32f))
        } else {
            // Foglio posteriore sfalsato
            val pw = w * 0.44f
            val ph = h * 0.84f
            val left = (w - pw) / 2f
            val top = (h - ph) / 2f
            drawRoundRect(
                color = subtle.copy(alpha = 0.45f),
                topLeft = Offset(left + 5.dp.toPx(), top + 4.dp.toPx()),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            // Foglio A4 principale
            drawRoundRect(
                color = paperBg,
                topLeft = Offset(left, top),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            drawRoundRect(
                color = accent.copy(alpha = if (active) 0.9f else 0.45f),
                topLeft = Offset(left, top),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(4.dp.toPx()),
                style = Stroke(width = 1.4.dp.toPx()),
            )
            // Righe del foglio
            val lineStart = left + pw * 0.16f
            val lineEnd = left + pw * 0.84f
            for (i in 1..4) {
                val y = top + ph * (0.20f + i * 0.15f)
                drawLine(
                    color = if (i == 1) accent.copy(alpha = 0.55f) else subtle,
                    start = Offset(lineStart, y),
                    end = Offset(if (i == 4) left + pw * 0.58f else lineEnd, y),
                    strokeWidth = if (i == 1) 1.6.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Mini-icona vettoriale per pattern carta (Bianca, Righe, Griglia, Punti, Cornell, Righe larghe).
 */
@Composable
fun VgPaperTemplateIcon(
    pattern: VgPaperPattern,
    active: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    val accent = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val lineColor = accent.copy(alpha = if (active) 0.72f else 0.5f)
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = accent.copy(alpha = if (active) 0.10f else 0.04f),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawRoundRect(
            color = accent.copy(alpha = if (active) 0.8f else 0.35f),
            cornerRadius = CornerRadius(3.dp.toPx()),
            style = Stroke(width = 1.1.dp.toPx()),
        )
        val pad = w * 0.18f
        when (pattern) {
            VgPaperPattern.BLANK -> Unit
            VgPaperPattern.RULED -> {
                for (i in 1..3) {
                    val y = h * (i / 4f)
                    drawLine(lineColor, Offset(pad, y), Offset(w - pad, y), 1.dp.toPx(), StrokeCap.Round)
                }
            }
            VgPaperPattern.WIDE_SHEET -> {
                for (i in 1..2) {
                    val y = h * (i / 3f)
                    drawLine(lineColor, Offset(pad, y), Offset(w - pad, y), 1.1.dp.toPx(), StrokeCap.Round)
                }
            }
            VgPaperPattern.GRID -> {
                for (i in 1..2) {
                    val p = i / 3f
                    drawLine(lineColor, Offset(pad, h * p), Offset(w - pad, h * p), 0.9.dp.toPx())
                    drawLine(lineColor, Offset(w * p, pad), Offset(w * p, h - pad), 0.9.dp.toPx())
                }
            }
            VgPaperPattern.DOTS -> {
                for (ix in 1..3) {
                    for (iy in 1..3) {
                        drawCircle(lineColor, radius = 0.95.dp.toPx(), center = Offset(w * ix / 4f, h * iy / 4f))
                    }
                }
            }
            VgPaperPattern.CORNELL -> {
                drawLine(lineColor, Offset(w * 0.35f, pad), Offset(w * 0.35f, h * 0.75f), 1.dp.toPx())
                drawLine(lineColor, Offset(pad, h * 0.75f), Offset(w - pad, h * 0.75f), 1.dp.toPx())
                drawLine(lineColor, Offset(w * 0.45f, h * 0.35f), Offset(w - pad, h * 0.35f), 0.9.dp.toPx())
                drawLine(lineColor, Offset(w * 0.45f, h * 0.55f), Offset(w - pad, h * 0.55f), 0.9.dp.toPx())
            }
        }
    }
}
