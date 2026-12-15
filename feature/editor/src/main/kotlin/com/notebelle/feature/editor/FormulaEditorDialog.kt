package com.notebelle.feature.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.export.LatexFormulaRenderer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class LatexSnippet(
    val labelIt: String,
    val insert: String,
    /** Offset opzionale del cursore rispetto all'inizio di [insert] (se null -> fine). */
    val cursorOffset: Int? = null,
    val labelEn: String = labelIt,
)

private enum class LatexSnippetCategory(
    val titleIt: String,
    val titleEn: String,
    val snippets: List<LatexSnippet>,
) {
    BASE(
        "Base",
        "Basic",
        listOf(
            LatexSnippet("a/b", "\\frac{}{}", 6),
            LatexSnippet("√x", "\\sqrt{}", 6),
            LatexSnippet("ⁿ√x", "\\sqrt[]{}", 6),
            LatexSnippet("xⁿ", "^{}", 2),
            LatexSnippet("xᵢ", "_{}", 2),
            LatexSnippet("±", "\\pm "),
            LatexSnippet("·", "\\cdot "),
            LatexSnippet("×", "\\times "),
            LatexSnippet("≠", "\\neq "),
            LatexSnippet("≤", "\\le "),
            LatexSnippet("≥", "\\ge "),
            LatexSnippet("≈", "\\approx "),
            LatexSnippet("( )", "\\left(  \\right)", 7),
        ),
    ),
    CALCULUS(
        "Calcolo",
        "Calculus",
        listOf(
            LatexSnippet("∫", "\\int_{}^{} ", 6),
            LatexSnippet("∑", "\\sum_{i=1}^{n} ", 15),
            LatexSnippet("∏", "\\prod_{i=1}^{n} ", 16),
            LatexSnippet("lim", "\\lim_{x \\to \\infty} ", 20),
            LatexSnippet("∂f/∂x", "\\frac{\\partial f}{\\partial x}"),
            LatexSnippet("df/dx", "\\frac{\\mathrm{d}f}{\\mathrm{d}x}"),
            LatexSnippet("∞", "\\infty "),
            LatexSnippet("∇", "\\nabla "),
            LatexSnippet("→", "\\to "),
            LatexSnippet("dx", "\\,\\mathrm{d}x"),
        ),
    ),
    GREEK(
        "Greco",
        "Greek",
        listOf(
            LatexSnippet("α", "\\alpha "),
            LatexSnippet("β", "\\beta "),
            LatexSnippet("γ", "\\gamma "),
            LatexSnippet("δ", "\\delta "),
            LatexSnippet("Δ", "\\Delta "),
            LatexSnippet("ε", "\\varepsilon "),
            LatexSnippet("θ", "\\theta "),
            LatexSnippet("λ", "\\lambda "),
            LatexSnippet("μ", "\\mu "),
            LatexSnippet("π", "\\pi "),
            LatexSnippet("ρ", "\\rho "),
            LatexSnippet("σ", "\\sigma "),
            LatexSnippet("φ", "\\phi "),
            LatexSnippet("ω", "\\omega "),
            LatexSnippet("Ω", "\\Omega "),
        ),
    ),
    MATRICES(
        "Matrici & Logica",
        "Matrices & Logic",
        listOf(
            LatexSnippet("Matrice 2×2", "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}", labelEn = "2×2 Matrix"),
            LatexSnippet("Sistema", "\\begin{cases} x & x \\ge 0 \\\\ -x & x < 0 \\end{cases}", labelEn = "System"),
            LatexSnippet("v⃗", "\\vec{}", 5),
            LatexSnippet("û", "\\hat{}", 5),
            LatexSnippet("x̄", "\\overline{}", 10),
            LatexSnippet("∈", "\\in "),
            LatexSnippet("⊂", "\\subset "),
            LatexSnippet("∀", "\\forall "),
            LatexSnippet("∃", "\\exists "),
            LatexSnippet("⇒", "\\Rightarrow "),
            LatexSnippet("⇔", "\\iff "),
        ),
    ),
}

private val FORMULA_COLOR_PALETTE = listOf(
    0xFF1A1A1A.toInt(),
    0xFF1B5FAA.toInt(),
    0xFFD32F2F.toInt(),
    0xFF2E7D32.toInt(),
    0xFFE65100.toInt(),
    0xFF6A1B9A.toInt(),
    0xFFFFFFFF.toInt(),
)

/**
 * Fase 8A: Dialog editor per inserire o modificare una formula LaTeX con anteprima live offline,
 * palette di snippet rapidi a 4 categorie, slider dimensione e scelta colore.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FormulaEditorDialog(
    initialLatex: String = "",
    initialFontSize: Float = 28f,
    initialColorArgb: Int = 0xFF1A1A1A.toInt(),
    isEditing: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (latex: String, fontSize: Float, colorArgb: Int) -> Unit,
) {
    val context = LocalContext.current
    var tfv by remember {
        mutableStateOf(TextFieldValue(initialLatex, TextRange(initialLatex.length)))
    }
    var fontSize by remember { mutableFloatStateOf(initialFontSize.coerceIn(16f, 64f)) }
    var colorArgb by remember { mutableIntStateOf(initialColorArgb) }
    var selectedCategory by remember { mutableStateOf(LatexSnippetCategory.BASE) }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tfv.text, fontSize, colorArgb) {
        val src = tfv.text.trim()
        if (src.isEmpty()) {
            previewBitmap = null
            previewError = null
            return@LaunchedEffect
        }
        val res = withContext(Dispatchers.Default) {
            LatexFormulaRenderer.render(context, src, fontSize, colorArgb)
        }
        previewBitmap = res.bitmap
        previewError = res.errorMessage
    }

    fun insertSnippet(snippet: LatexSnippet) {
        val text = tfv.text
        val start = tfv.selection.min.coerceIn(0, text.length)
        val end = tfv.selection.max.coerceIn(0, text.length)
        val newText = text.substring(0, start) + snippet.insert + text.substring(end)
        val newCursor = start + (snippet.cursorOffset ?: snippet.insert.length)
        tfv = TextFieldValue(newText, TextRange(newCursor.coerceIn(0, newText.length)))
    }

    val isDarkPreviewText = run {
        val r = (colorArgb ushr 16) and 0xFF
        val g = (colorArgb ushr 8) and 0xFF
        val b = colorArgb and 0xFF
        (0.299 * r + 0.587 * g + 0.114 * b) > 190.0
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 360.dp, max = 560.dp),
        title = {
            Text(
                text = if (isEditing) l10n("Modifica formula LaTeX", "Edit LaTeX formula") else l10n("Nuova formula LaTeX", "New LaTeX formula"),
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Anteprima live della formula
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDarkPreviewText) Color(0xFF1E222A) else Color(0xFFF8F9FC),
                    border = BorderStroke(
                        1.dp,
                        if (previewError != null) MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp, max = 148.dp)
                        .testTag("formula-preview-box"),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = previewBitmap
                        when {
                            tfv.text.isBlank() -> Text(
                                text = l10n(
                                    "Anteprima live (es. \\frac{-b \\pm \\sqrt{b^2-4ac}}{2a})",
                                    "Live preview (e.g. \\frac{-b \\pm \\sqrt{b^2-4ac}}{2a})",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isDarkPreviewText) Color(0xFFB0B8C5) else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            bmp != null && !bmp.isRecycled -> Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = l10n("Anteprima formula", "Formula preview"),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.heightIn(max = 120.dp),
                            )
                            previewError != null -> Text(
                                text = l10n("Errore LaTeX: $previewError", "LaTeX error: $previewError"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                // Campo LaTeX con cursore preservato
                OutlinedTextField(
                    value = tfv,
                    onValueChange = { tfv = it },
                    label = { Text(l10n("Codice LaTeX", "LaTeX code")) },
                    placeholder = { Text("\\int_0^\\infty e^{-x^2}\\,dx") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("formula-latex-input"),
                )

                // Categorie snippet rapidi
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LatexSnippetCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(l10n(cat.titleIt, cat.titleEn), style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }

                // Griglia snippet della categoria selezionata
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    selectedCategory.snippets.forEach { snippet ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { insertSnippet(snippet) },
                        ) {
                            Text(
                                text = l10n(snippet.labelIt, snippet.labelEn),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // Dimensione (slider)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(l10n("Dimensione", "Size"), style = MaterialTheme.typography.labelMedium)
                        Text(
                            "${fontSize.roundToInt()} pt",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = fontSize,
                        onValueChange = { fontSize = it },
                        valueRange = 16f..64f,
                    )
                }

                // Colore formula
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(l10n("Colore", "Color"), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.weight(1f))
                    FORMULA_COLOR_PALETTE.forEach { argb ->
                        val selected = colorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(if (selected) 28.dp else 24.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                                .clickable { colorArgb = argb },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = tfv.text.trim()
                    if (clean.isNotEmpty()) {
                        onConfirm(clean, fontSize, colorArgb)
                    }
                },
                enabled = tfv.text.isNotBlank() && previewError == null,
                modifier = Modifier.testTag("formula-confirm-button"),
            ) {
                Text(if (isEditing) l10n("Salva", "Save") else l10n("Inserisci", "Insert"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(l10n("Annulla", "Cancel"))
            }
        },
    )
}
