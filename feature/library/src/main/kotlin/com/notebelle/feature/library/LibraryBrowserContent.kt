package com.notebelle.feature.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.LocalIsItalian
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Contenuto del Side Sheet Librerie VGnotes (`.vglib` + `.excalidrawlib` v2 + STEM):
 * ricerca, filtro categorie, griglia di card con anteprima vettoriale live e inserimento 1-tap.
 */
@Composable
fun LibraryBrowserContent(
    items: List<LibraryItem>,
    onInsertItem: (LibraryItem) -> Unit,
    onDeleteItem: (LibraryItem) -> Unit,
    onDeleteCategory: (String) -> Unit = {},
    onImportClick: () -> Unit,
    onExportClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var confirmDeleteCategory by remember { mutableStateOf<String?>(null) }
    val isItalian = LocalIsItalian.current

    val categories = remember(items) {
        items.map { it.category }.distinct().sorted()
    }
    val recentItems = remember(items) {
        items.filter { it.lastUsedAtMs > 0L }.sortedByDescending { it.lastUsedAtMs }.take(4)
    }
    val canDeleteSelectedCategory = remember(items, selectedCategory) {
        val cat = selectedCategory ?: return@remember false
        items.any { it.category == cat && !it.builtIn }
    }
    val filtered = remember(items, query, selectedCategory, isItalian) {
        val q = query.trim().lowercase()
        items.filter { item ->
            val displayName = displayLibraryItemName(item, isItalian).lowercase()
            val displayCat = displayLibraryCategory(item.category, isItalian).lowercase()
            (selectedCategory == null || item.category == selectedCategory) &&
                (q.isEmpty() || item.name.lowercase().contains(q) || item.category.lowercase().contains(q) || displayName.contains(q) || displayCat.contains(q))
        }
    }

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(l10n(it = "Cerca elemento o pacchetto…", en = "Search item or pack…")) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp)) } }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("library-search"),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { selectedCategory = null },
                label = { Text(l10n(it = "Tutti (${items.size})", en = "All (${items.size})")) },
            )
            categories.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                    label = { Text(displayLibraryCategory(cat, isItalian)) },
                )
            }
        }

        if (canDeleteSelectedCategory && selectedCategory != null) {
            val catToDelete = selectedCategory!!
            val catToDeleteLabel = displayLibraryCategory(catToDelete, isItalian)
            OutlinedButton(
                onClick = { confirmDeleteCategory = catToDelete },
                modifier = Modifier.fillMaxWidth().testTag("library-delete-category"),
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = l10n(it = "Elimina pacchetto \"$catToDeleteLabel\"", en = "Delete pack \"$catToDeleteLabel\""),
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (query.isBlank() && selectedCategory == null && recentItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = l10n(it = "Usati di recente", en = "Recently used"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recentItems.forEach { recent ->
                        Surface(
                            onClick = { onInsertItem(recent) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("library-recent-${recent.name}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                LibraryItemPreviewCanvas(
                                    objects = recent.objects,
                                    modifier = Modifier.size(26.dp),
                                )
                                Text(
                                    text = displayLibraryItemName(recent, isItalian),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = l10n(
                        it = "Nessun elemento nella libreria.\nSeleziona oggetti sul foglio → Salva in libreria\noppure importa .vglib / .excalidrawlib.",
                        en = "No items in the library.\nSelect objects on the sheet → Save to library\nor import .vglib / .excalidrawlib.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.id }) { item ->
                    LibraryItemCard(
                        item = item,
                        onInsert = { onInsertItem(item) },
                        onDelete = { onDeleteItem(item) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onImportClick,
                modifier = Modifier.weight(1f).testTag("library-import"),
            ) {
                Text(l10n(it = "Importa", en = "Import"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(
                onClick = onExportClick,
                enabled = items.isNotEmpty(),
                modifier = Modifier.weight(1f).testTag("library-export"),
            ) {
                Text(l10n(it = "Esporta .vglib", en = "Export .vglib"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    confirmDeleteCategory?.let { cat ->
        val catLabel = displayLibraryCategory(cat, isItalian)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDeleteCategory = null },
            title = { Text(l10n(it = "Elimina pacchetto", en = "Delete pack")) },
            text = {
                Text(
                    l10n(
                        it = "Vuoi eliminare tutti gli elementi del pacchetto \"$catLabel\" dalla libreria?",
                        en = "Delete all items from pack \"$catLabel\" in the library?",
                    ),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        confirmDeleteCategory = null
                        selectedCategory = null
                        onDeleteCategory(cat)
                    },
                ) { Text(l10n(it = "Elimina", en = "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmDeleteCategory = null }) {
                    Text(l10n(it = "Annulla", en = "Cancel"))
                }
            },
        )
    }
}

private fun displayLibraryCategory(category: String, isItalian: Boolean): String {
    if (isItalian) return category
    return when (category) {
        "Modelli & Planner" -> "Templates & Planners"
        "Personali" -> "Personal"
        "Importati" -> "Imported"
        else -> category
    }
}

private fun displayLibraryItemName(item: LibraryItem, isItalian: Boolean): String {
    if (isItalian || !item.builtIn) return item.name
    return when (item.name) {
        "Planner giornaliero" -> "Daily planner"
        "Planner settimanale" -> "Weekly planner"
        "Planner mensile" -> "Monthly planner"
        "Appunti Cornell" -> "Cornell notes"
        "Mappa mentale" -> "Mind map"
        "Tabella 5×4" -> "5×4 Table"
        "Assi cartesiani" -> "Cartesian axes"
        "Vettori risultante" -> "Resultant vectors"
        "Porta logica AND" -> "AND logic gate"
        "Porta logica OR" -> "OR logic gate"
        "Diagramma decisione" -> "Decision diagram"
        "Schema 3 nodi" -> "3-node diagram"
        else -> item.name
    }
}

@Composable
private fun LibraryItemCard(
    item: LibraryItem,
    onInsert: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onInsert,
        shape = RoundedCornerShape(14.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth().testTag("library-card-${item.name}"),
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(78.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                LibraryItemPreviewCanvas(
                    objects = item.objects,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = l10n(it = "Inserisci", en = "Insert"),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (!item.builtIn) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                            .clickable(onClick = onDelete),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = l10n(it = "Elimina", en = "Delete"),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
            val isItalian = LocalIsItalian.current
            Text(
                text = displayLibraryItemName(item, isItalian),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = displayLibraryCategory(item.category, isItalian),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Anteprima vettoriale live degli oggetti di un elemento libreria (stile Excalidraw). */
@Composable
fun LibraryItemPreviewCanvas(
    objects: List<SceneObject>,
    modifier: Modifier = Modifier,
) {
    val fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier) {
        if (objects.isEmpty() || size.width <= 1f || size.height <= 1f) return@Canvas
        val bounds = LibraryStore.computeCombinedBounds(objects)
        val bw = (bounds.maxX - bounds.minX).coerceAtLeast(1f)
        val bh = (bounds.maxY - bounds.minY).coerceAtLeast(1f)
        val s = min(size.width / bw, size.height / bh)
        val ox = (size.width - bw * s) / 2f - bounds.minX * s
        val oy = (size.height - bh * s) / 2f - bounds.minY * s

        fun mapPt(wx: Float, wy: Float) = Offset(wx * s + ox, wy * s + oy)

        for (obj in objects) {
            val t = obj.transform
            fun pt(lx: Float, ly: Float): Offset = mapPt(t.applyX(lx, ly), t.applyY(lx, ly))
            when (val p = obj.payload) {
                is ObjectPayload.ShapePayload -> {
                    val col = Color(p.strokeColorArgb)
                    val sw = (p.strokeWidth * s).coerceIn(1.2f, 4f)
                    val eff = if (p.dashed) PathEffect.dashPathEffect(floatArrayOf(sw * 3f, sw * 2f), 0f) else null
                    val stroke = Stroke(width = sw, cap = StrokeCap.Round, pathEffect = eff)
                    val fill = p.fillColorArgb?.let { Color(it) }
                    when (p.kind) {
                        ShapeKind.RECT -> {
                            val p0 = pt(0f, 0f)
                            val p1 = pt(p.width, p.height)
                            val tl = Offset(min(p0.x, p1.x), min(p0.y, p1.y))
                            val sz = Size(kotlin.math.abs(p1.x - p0.x), kotlin.math.abs(p1.y - p0.y))
                            fill?.let { drawRect(it, tl, sz) }
                            drawRect(col, tl, sz, style = stroke)
                        }
                        ShapeKind.ELLIPSE -> {
                            val p0 = pt(0f, 0f)
                            val p1 = pt(p.width, p.height)
                            val tl = Offset(min(p0.x, p1.x), min(p0.y, p1.y))
                            val sz = Size(kotlin.math.abs(p1.x - p0.x), kotlin.math.abs(p1.y - p0.y))
                            fill?.let { drawOval(it, tl, sz) }
                            drawOval(col, tl, sz, style = stroke)
                        }
                        ShapeKind.LINE -> {
                            drawLine(col, pt(0f, 0f), pt(p.width, p.height), strokeWidth = sw, pathEffect = eff)
                        }
                        ShapeKind.ARROW -> {
                            val a = pt(0f, 0f)
                            val b = pt(p.width, p.height)
                            drawLine(col, a, b, strokeWidth = sw, pathEffect = eff)
                            val ang = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
                            val head = 6f
                            drawLine(col, b, Offset(b.x - (head * cos(ang - PI / 6)).toFloat(), b.y - (head * sin(ang - PI / 6)).toFloat()), strokeWidth = sw)
                            drawLine(col, b, Offset(b.x - (head * cos(ang + PI / 6)).toFloat(), b.y - (head * sin(ang + PI / 6)).toFloat()), strokeWidth = sw)
                        }
                        ShapeKind.TRIANGLE -> {
                            val path = Path().apply {
                                val a = pt(p.width / 2f, 0f)
                                val b = pt(p.width, p.height)
                                val c = pt(0f, p.height)
                                moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close()
                            }
                            fill?.let { drawPath(path, it) }
                            drawPath(path, col, style = stroke)
                        }
                        ShapeKind.DIAMOND -> {
                            val path = Path().apply {
                                val a = pt(p.width / 2f, 0f)
                                val b = pt(p.width, p.height / 2f)
                                val c = pt(p.width / 2f, p.height)
                                val d = pt(0f, p.height / 2f)
                                moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
                            }
                            fill?.let { drawPath(path, it) }
                            drawPath(path, col, style = stroke)
                        }
                        ShapeKind.POLYLINE -> {
                            val verts = if (p.points.size >= 2) p.points else listOf(
                                Pair(p.width * 0.25f, 0f), Pair(p.width * 0.75f, 0f), Pair(p.width, p.height * 0.5f),
                                Pair(p.width * 0.75f, p.height), Pair(p.width * 0.25f, p.height), Pair(0f, p.height * 0.5f),
                            )
                            val path = Path().apply {
                                val p0 = pt(verts[0].first, verts[0].second)
                                moveTo(p0.x, p0.y)
                                for (i in 1 until verts.size) {
                                    val pi = pt(verts[i].first, verts[i].second)
                                    lineTo(pi.x, pi.y)
                                }
                                if (p.points.size < 2 || fill != null) close()
                            }
                            fill?.let { drawPath(path, it) }
                            drawPath(path, col, style = stroke)
                        }
                    }
                }
                is ObjectPayload.StrokePayload -> {
                    val pts = p.stroke.points
                    if (pts.size >= 2) {
                        val path = Path().apply {
                            val p0 = pt(pts[0].x, pts[0].y)
                            moveTo(p0.x, p0.y)
                            for (i in 1 until pts.size) {
                                val pi = pt(pts[i].x, pts[i].y)
                                lineTo(pi.x, pi.y)
                            }
                        }
                        drawPath(
                            path,
                            Color(p.stroke.brush.colorArgb),
                            style = Stroke(width = (p.stroke.brush.size * s).coerceIn(1.2f, 3.5f), cap = StrokeCap.Round),
                        )
                    }
                }
                is ObjectPayload.TextPayload -> {
                    val p0 = pt(0f, p.height * 0.5f)
                    val p1 = pt(p.width.coerceAtLeast(16f), p.height * 0.5f)
                    drawLine(fallbackColor.copy(alpha = 0.5f), p0, p1, strokeWidth = 2f, cap = StrokeCap.Round)
                }
                is ObjectPayload.ImagePayload -> {
                    val p0 = pt(0f, 0f)
                    val p1 = pt(p.width, p.height)
                    drawRect(
                        fallbackColor.copy(alpha = 0.25f),
                        topLeft = Offset(min(p0.x, p1.x), min(p0.y, p1.y)),
                        size = Size(kotlin.math.abs(p1.x - p0.x), kotlin.math.abs(p1.y - p0.y)),
                    )
                }
                is ObjectPayload.TablePayload -> {
                    val col = fallbackColor.copy(alpha = 0.7f)
                    val totalW = p.cols * p.cellWidth
                    val totalH = p.rows * p.cellHeight
                    val sw = 1.2f
                    for (r in 0..p.rows) {
                        val y = r * p.cellHeight
                        drawLine(col, pt(0f, y), pt(totalW, y), strokeWidth = sw)
                    }
                    for (c in 0..p.cols) {
                        val x = c * p.cellWidth
                        drawLine(col, pt(x, 0f), pt(x, totalH), strokeWidth = sw)
                    }
                }
                else -> Unit
            }
        }
    }
}
