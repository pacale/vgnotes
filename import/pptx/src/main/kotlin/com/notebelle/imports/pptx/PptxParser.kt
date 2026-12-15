package com.notebelle.imports.pptx

import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Parser OOXML (.pptx) 100% offline e zero-dipendenze basato su `ZipFile` + DOM XML.
 * - Rispetta l'ordine reale delle slide (`presentation.xml` → `sldIdLst`).
 * - Risolve colori tema (`theme1.xml` + `lumMod`/`lumOff`/`tint`/`shade`).
 * - Eredita posizioni e sfondi da `slideLayout` / `slideMaster` per i placeholder PowerPoint.
 * - Gestisce forme, testo formattato (grassetto, corsivo, dimensioni, colori, elenchi),
 *   immagini (`ppt/media/`), tabelle (`<a:tbl>`) e gruppi ricorsivi (`<p:grpSp>`).
 * - Ignora le note del relatore (solo contenuto visivo della slide).
 */
object PptxParser {

    private const val EMU_PER_PT = 12_700f
    private const val DEFAULT_W_PT = 960f // 16:9 widescreen
    private const val DEFAULT_H_PT = 540f
    private const val MAX_XML_BYTES = 16L * 1024L * 1024L

    private data class RectBox(val x: Float, val y: Float, val w: Float, val h: Float, val rotDeg: Float = 0f)

    private data class PlaceholderKey(val type: String?, val idx: String?)

    private data class LayoutDefaults(
        val backgroundColorArgb: Int?,
        val backgroundImageZipPath: String?,
        val placeholdersByTypeIdx: Map<PlaceholderKey, RectBox>,
        val placeholdersByType: Map<String, RectBox>,
        val placeholdersByIdx: Map<String, RectBox>,
    )

    private data class GroupTransform(
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
    ) {
        fun map(box: RectBox): RectBox = RectBox(
            x = offsetX + box.x * scaleX,
            y = offsetY + box.y * scaleY,
            w = box.w * scaleX,
            h = box.h * scaleY,
            rotDeg = box.rotDeg,
        )

        fun child(outer: RectBox, chX: Float, chY: Float, chW: Float, chH: Float): GroupTransform {
            val sx = if (chW > 1e-3f) outer.w / chW else 1f
            val sy = if (chH > 1e-3f) outer.h / chH else 1f
            val childLocal = GroupTransform(
                scaleX = sx,
                scaleY = sy,
                offsetX = outer.x - chX * sx,
                offsetY = outer.y - chY * sy,
            )
            return GroupTransform(
                scaleX = scaleX * childLocal.scaleX,
                scaleY = scaleY * childLocal.scaleY,
                offsetX = offsetX + childLocal.offsetX * scaleX,
                offsetY = offsetY + childLocal.offsetY * scaleY,
            )
        }
    }

    fun parse(pptxFile: File): PptxPresentation {
        ZipFile(pptxFile).use { zip ->
            val themeColors = parseThemeColors(zip)
            val presDoc = readXml(zip, "ppt/presentation.xml")
                ?: throw IllegalArgumentException(
                    if (java.util.Locale.getDefault().language.equals("it", ignoreCase = true)) {
                        "File PPTX non valido: ppt/presentation.xml mancante"
                    } else {
                        "Invalid PPTX file: missing ppt/presentation.xml"
                    },
                )
            val presRels = readRels(zip, "ppt/_rels/presentation.xml.rels", "ppt/")

            // Dimensioni reali della presentazione (default 16:9 960x540 pt)
            val sldSz = firstDescendant(presDoc.documentElement, "sldSz")
            val widthPt = sldSz?.attrFloat("cx")?.div(EMU_PER_PT)?.takeIf { it > 50f } ?: DEFAULT_W_PT
            val heightPt = sldSz?.attrFloat("cy")?.div(EMU_PER_PT)?.takeIf { it > 50f } ?: DEFAULT_H_PT

            // Ordine reale delle slide da sldIdLst
            val slidePaths = mutableListOf<String>()
            val sldIdLst = firstDescendant(presDoc.documentElement, "sldIdLst")
            if (sldIdLst != null) {
                for (node in childElements(sldIdLst, "sldId")) {
                    val rId = node.attrAnyNs("id") ?: continue
                    val target = presRels[rId] ?: continue
                    slidePaths += target
                }
            }
            if (slidePaths.isEmpty()) {
                // Fallback: slide ordinati numericamente
                val entries = zip.entries().asSequence()
                    .map { it.name }
                    .filter { it.matches(Regex("^ppt/slides/slide\\d+\\.xml$")) }
                    .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: Int.MAX_VALUE }
                    .toList()
                slidePaths += entries
            }

            val layoutCache = HashMap<String, LayoutDefaults>()
            val masterBgCache = HashMap<String, Pair<Int?, String?>>()

            val slides = slidePaths.mapIndexedNotNull { idx, slidePath ->
                val slideDoc = readXml(zip, slidePath) ?: return@mapIndexedNotNull null
                val slideDir = slidePath.substringBeforeLast('/', "") + "/"
                val slideFile = slidePath.substringAfterLast('/')
                val slideRels = readRels(zip, "${slideDir}_rels/$slideFile.rels", slideDir)

                val layoutPath = slideRels.values.firstOrNull { it.contains("slideLayouts/") }
                val layoutDefaults = layoutPath?.let { lp ->
                    layoutCache.getOrPut(lp) { parseLayoutDefaults(zip, lp, themeColors, masterBgCache) }
                }

                val ownBg = parseBackground(slideDoc.documentElement, slideRels, themeColors)
                val bgColor = ownBg.first ?: layoutDefaults?.backgroundColorArgb
                val bgImg = ownBg.second ?: layoutDefaults?.backgroundImageZipPath

                val elements = mutableListOf<PptxElement>()
                val spTree = firstDescendant(slideDoc.documentElement, "spTree")
                if (spTree != null) {
                    parseShapeTree(
                        container = spTree,
                        rels = slideRels,
                        theme = themeColors,
                        layoutDefaults = layoutDefaults,
                        slideW = widthPt,
                        slideH = heightPt,
                        parentTransform = GroupTransform(),
                        isDarkBackground = isDarkColor(bgColor),
                        out = elements,
                    )
                }

                val plainText = buildString {
                    for (el in elements) {
                        when (el) {
                            is PptxElement.Shape -> el.paragraphs.forEach { p ->
                                val line = p.runs.joinToString("") { it.text }.trim()
                                if (line.isNotEmpty()) append(line).append('\n')
                            }
                            is PptxElement.Table -> el.rows.forEach { row ->
                                val rowTxt = row.cells.joinToString(" | ") { cell ->
                                    cell.paragraphs.joinToString(" ") { p -> p.runs.joinToString("") { it.text } }.trim()
                                }.trim()
                                if (rowTxt.isNotEmpty()) append(rowTxt).append('\n')
                            }
                            is PptxElement.Image -> Unit
                        }
                    }
                }.trim()

                PptxSlide(
                    index = idx,
                    backgroundColorArgb = bgColor,
                    backgroundImageZipPath = bgImg,
                    elements = elements,
                    plainText = plainText,
                )
            }

            return PptxPresentation(widthPt = widthPt, heightPt = heightPt, slides = slides)
        }
    }

    private fun parseLayoutDefaults(
        zip: ZipFile,
        layoutPath: String,
        theme: Map<String, Int>,
        masterBgCache: MutableMap<String, Pair<Int?, String?>>,
    ): LayoutDefaults {
        val doc = readXml(zip, layoutPath) ?: return LayoutDefaults(null, null, emptyMap(), emptyMap(), emptyMap())
        val dir = layoutPath.substringBeforeLast('/', "") + "/"
        val file = layoutPath.substringAfterLast('/')
        val rels = readRels(zip, "${dir}_rels/$file.rels", dir)
        val ownBg = parseBackground(doc.documentElement, rels, theme)

        val masterPath = rels.values.firstOrNull { it.contains("slideMasters/") }
        val masterBg = masterPath?.let { mp ->
            masterBgCache.getOrPut(mp) {
                val mDoc = readXml(zip, mp)
                if (mDoc != null) {
                    val mDir = mp.substringBeforeLast('/', "") + "/"
                    val mFile = mp.substringAfterLast('/')
                    val mRels = readRels(zip, "${mDir}_rels/$mFile.rels", mDir)
                    parseBackground(mDoc.documentElement, mRels, theme)
                } else Pair(null, null)
            }
        } ?: Pair(null, null)

        val byTypeIdx = HashMap<PlaceholderKey, RectBox>()
        val byType = HashMap<String, RectBox>()
        val byIdx = HashMap<String, RectBox>()

        val spTree = firstDescendant(doc.documentElement, "spTree")
        if (spTree != null) {
            for (sp in childElements(spTree, "sp")) {
                val ph = firstDescendant(sp, "ph") ?: continue
                val type = ph.getAttribute("type").ifBlank { null }
                val idx = ph.getAttribute("idx").ifBlank { null }
                val spPr = firstChild(sp, "spPr") ?: continue
                val box = parseXfrm(firstChild(spPr, "xfrm")) ?: continue
                byTypeIdx[PlaceholderKey(type, idx)] = box
                if (type != null && type !in byType) byType[type] = box
                if (idx != null && idx !in byIdx) byIdx[idx] = box
            }
        }
        return LayoutDefaults(
            backgroundColorArgb = ownBg.first ?: masterBg.first,
            backgroundImageZipPath = ownBg.second ?: masterBg.second,
            placeholdersByTypeIdx = byTypeIdx,
            placeholdersByType = byType,
            placeholdersByIdx = byIdx,
        )
    }

    private fun parseShapeTree(
        container: Element,
        rels: Map<String, String>,
        theme: Map<String, Int>,
        layoutDefaults: LayoutDefaults?,
        slideW: Float,
        slideH: Float,
        parentTransform: GroupTransform,
        isDarkBackground: Boolean,
        out: MutableList<PptxElement>,
    ) {
        val children = container.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            when (el.localName ?: el.nodeName.substringAfter(':')) {
                "sp" -> parseShape(el, theme, layoutDefaults, slideW, slideH, parentTransform, isDarkBackground)?.let { out += it }
                "cxnSp" -> parseShape(el, theme, layoutDefaults, slideW, slideH, parentTransform, isDarkBackground, forceLine = true)?.let { out += it }
                "pic" -> parsePicture(el, rels, parentTransform)?.let { out += it }
                "graphicFrame" -> parseGraphicFrame(el, theme, parentTransform)?.let { out += it }
                "grpSp" -> {
                    val grpSpPr = firstChild(el, "grpSpPr")
                    val xfrm = grpSpPr?.let { firstChild(it, "xfrm") }
                    val outer = parseXfrm(xfrm)
                    val chOff = xfrm?.let { firstChild(it, "chOff") }
                    val chExt = xfrm?.let { firstChild(it, "chExt") }
                    val nextTransform = if (outer != null && chOff != null && chExt != null) {
                        parentTransform.child(
                            outer = outer,
                            chX = (chOff.attrFloat("x") ?: 0f) / EMU_PER_PT,
                            chY = (chOff.attrFloat("y") ?: 0f) / EMU_PER_PT,
                            chW = (chExt.attrFloat("cx") ?: 0f) / EMU_PER_PT,
                            chH = (chExt.attrFloat("cy") ?: 0f) / EMU_PER_PT,
                        )
                    } else {
                        parentTransform
                    }
                    parseShapeTree(el, rels, theme, layoutDefaults, slideW, slideH, nextTransform, isDarkBackground, out)
                }
            }
        }
    }

    private fun parseShape(
        sp: Element,
        theme: Map<String, Int>,
        layoutDefaults: LayoutDefaults?,
        slideW: Float,
        slideH: Float,
        parentTransform: GroupTransform,
        isDarkBackground: Boolean,
        forceLine: Boolean = false,
    ): PptxElement.Shape? {
        val ph = firstDescendant(sp, "ph")
        val phType = ph?.getAttribute("type")?.ifBlank { null }
        val phIdx = ph?.getAttribute("idx")?.ifBlank { null }
        // Ignora placeholder di numero slide/piè di pagina vuoti se privi di contenuto
        val spPr = firstChild(sp, "spPr")
        val rawBox = spPr?.let { parseXfrm(firstChild(it, "xfrm")) }
            ?: layoutDefaults?.let { ld ->
                ld.placeholdersByTypeIdx[PlaceholderKey(phType, phIdx)]
                    ?: phType?.let { ld.placeholdersByType[it] }
                    ?: phIdx?.let { ld.placeholdersByIdx[it] }
            }
            ?: fallbackPlaceholderBox(phType, slideW, slideH)
            ?: return null

        val box = parentTransform.map(rawBox)
        if (box.w <= 0.5f && box.h <= 0.5f && !forceLine) return null

        val prst = spPr?.let { firstChild(it, "prstGeom") }?.getAttribute("prst").orEmpty()
        val kind = when {
            forceLine || prst == "line" || prst.contains("Connector") -> PptxShapeKind.LINE
            prst == "roundRect" || prst == "snipRoundRect" -> PptxShapeKind.ROUND_RECT
            prst == "ellipse" || prst == "oval" -> PptxShapeKind.ELLIPSE
            prst == "triangle" || prst == "rtTriangle" -> PptxShapeKind.TRIANGLE
            else -> PptxShapeKind.RECT
        }

        val fillColor = spPr?.let { parseFillColor(it, theme) }
        val lnEl = spPr?.let { firstChild(it, "ln") }
        val strokeColor = if (lnEl != null && firstChild(lnEl, "noFill") == null) {
            parseFillColor(lnEl, theme)
        } else null
        val strokeWidthPt = lnEl?.attrFloat("w")?.div(EMU_PER_PT)?.coerceIn(0.5f, 12f) ?: 1f

        val isTitle = phType == "title" || phType == "ctrTitle"
        val isSubtitle = phType == "subTitle"
        val defaultFontSize = when {
            isTitle -> 32f
            isSubtitle -> 20f
            phType == "sldNum" || phType == "ftr" || phType == "dt" -> 11f
            else -> 18f
        }
        val effectiveDarkBg = if (fillColor != null) isDarkColor(fillColor) else isDarkBackground
        val defaultTextColor = if (effectiveDarkBg) 0xFFFFFFFF.toInt() else 0xFF1F2328.toInt()
        val defaultAlign = if (phType == "ctrTitle" || phType == "subTitle") PptxTextAlign.CENTER else PptxTextAlign.LEFT

        val txBody = firstChild(sp, "txBody")
        val paragraphs = if (txBody != null) {
            parseTextBody(
                txBody = txBody,
                theme = theme,
                defaultFontSize = defaultFontSize,
                defaultBold = isTitle,
                defaultColor = defaultTextColor,
                defaultAlign = defaultAlign,
                isBodyPlaceholder = phType == "body" || phType == "obj",
            )
        } else {
            emptyList()
        }

        val hasText = paragraphs.any { p -> p.runs.any { it.text.isNotBlank() } }
        if (!hasText && fillColor == null && strokeColor == null) return null

        return PptxElement.Shape(
            x = box.x,
            y = box.y,
            w = box.w,
            h = box.h,
            rotationDeg = box.rotDeg,
            kind = kind,
            fillColorArgb = fillColor,
            strokeColorArgb = strokeColor,
            strokeWidthPt = strokeWidthPt,
            paragraphs = paragraphs,
        )
    }

    private fun parsePicture(
        pic: Element,
        rels: Map<String, String>,
        parentTransform: GroupTransform,
    ): PptxElement.Image? {
        val spPr = firstChild(pic, "spPr") ?: return null
        val rawBox = parseXfrm(firstChild(spPr, "xfrm")) ?: return null
        val box = parentTransform.map(rawBox)
        if (box.w <= 1f || box.h <= 1f) return null

        val blipFill = firstChild(pic, "blipFill") ?: return null
        val blip = firstChild(blipFill, "blip") ?: return null
        val rId = blip.attrAnyNs("embed") ?: return null
        val mediaPath = rels[rId] ?: return null

        val srcRect = firstChild(blipFill, "srcRect")
        val cropL = (srcRect?.attrFloat("l") ?: 0f) / 100_000f
        val cropT = (srcRect?.attrFloat("t") ?: 0f) / 100_000f
        val cropR = (srcRect?.attrFloat("r") ?: 0f) / 100_000f
        val cropB = (srcRect?.attrFloat("b") ?: 0f) / 100_000f

        return PptxElement.Image(
            x = box.x,
            y = box.y,
            w = box.w,
            h = box.h,
            rotationDeg = box.rotDeg,
            mediaZipPath = mediaPath,
            cropLeft = cropL.coerceIn(0f, 0.45f),
            cropTop = cropT.coerceIn(0f, 0.45f),
            cropRight = cropR.coerceIn(0f, 0.45f),
            cropBottom = cropB.coerceIn(0f, 0.45f),
        )
    }

    private fun parseGraphicFrame(
        frame: Element,
        theme: Map<String, Int>,
        parentTransform: GroupTransform,
    ): PptxElement.Table? {
        val tbl = firstDescendant(frame, "tbl") ?: return null
        val rawBox = parseXfrm(firstChild(frame, "xfrm")) ?: return null
        val box = parentTransform.map(rawBox)
        if (box.w <= 2f || box.h <= 2f) return null

        val tblGrid = firstChild(tbl, "tblGrid")
        val rawColWidths = tblGrid?.let { childElements(it, "gridCol") }
            ?.map { (it.attrFloat("w") ?: 0f) / EMU_PER_PT }
            ?.filter { it > 1f }
            .orEmpty()

        val trList = childElements(tbl, "tr")
        if (trList.isEmpty()) return null

        val rows = trList.map { tr ->
            val hPt = ((tr.attrFloat("h") ?: 0f) / EMU_PER_PT).coerceAtLeast(18f)
            val cells = childElements(tr, "tc").mapNotNull { tc ->
                if (tc.getAttribute("hMerge") == "1" || tc.getAttribute("vMerge") == "1") return@mapNotNull null
                val span = tc.getAttribute("gridSpan").toIntOrNull()?.coerceAtLeast(1) ?: 1
                val tcPr = firstChild(tc, "tcPr")
                val fill = tcPr?.let { parseFillColor(it, theme) }
                val textColor = if (isDarkColor(fill)) 0xFFFFFFFF.toInt() else 0xFF1F2328.toInt()
                val txBody = firstChild(tc, "txBody")
                val paras = if (txBody != null) {
                    parseTextBody(txBody, theme, 13f, false, textColor, PptxTextAlign.LEFT, false)
                } else emptyList()
                PptxTableCell(paragraphs = paras, fillColorArgb = fill, gridSpan = span)
            }
            PptxTableRow(heightPt = hPt, cells = cells)
        }

        val colCount = maxOf(rawColWidths.size, rows.maxOfOrNull { it.cells.sumOf { c -> c.gridSpan } } ?: 1)
        val colWidths = if (rawColWidths.size == colCount) {
            val sum = rawColWidths.sum().coerceAtLeast(1f)
            rawColWidths.map { it / sum * box.w }
        } else {
            List(colCount) { box.w / colCount }
        }
        return PptxElement.Table(
            x = box.x,
            y = box.y,
            w = box.w,
            h = box.h,
            colWidthsPt = colWidths,
            rows = rows,
        )
    }

    private fun parseTextBody(
        txBody: Element,
        theme: Map<String, Int>,
        defaultFontSize: Float,
        defaultBold: Boolean,
        defaultColor: Int,
        defaultAlign: PptxTextAlign,
        isBodyPlaceholder: Boolean,
    ): List<PptxParagraph> {
        val out = mutableListOf<PptxParagraph>()
        var autoNumCounter = 1
        for (p in childElements(txBody, "p")) {
            val pPr = firstChild(p, "pPr")
            val lvl = pPr?.getAttribute("lvl")?.toIntOrNull()?.coerceIn(0, 5) ?: 0
            val align = when (pPr?.getAttribute("algn")) {
                "ctr" -> PptxTextAlign.CENTER
                "r" -> PptxTextAlign.RIGHT
                "just" -> PptxTextAlign.JUSTIFY
                "l" -> PptxTextAlign.LEFT
                else -> defaultAlign
            }
            val hasNoBullet = pPr?.let { firstChild(it, "buNone") } != null
            val buChar = pPr?.let { firstChild(it, "buChar") }?.getAttribute("char")?.ifBlank { null }
            val hasAutoNum = pPr?.let { firstChild(it, "buAutoNum") } != null
            val bullet = when {
                hasNoBullet -> null
                buChar != null -> "$buChar "
                hasAutoNum -> "${autoNumCounter++}. "
                isBodyPlaceholder && lvl > 0 -> "• "
                else -> null
            }

            val lvlScale = (1f - lvl * 0.08f).coerceAtLeast(0.7f)
            val runs = mutableListOf<PptxTextRun>()
            val children = p.childNodes
            for (i in 0 until children.length) {
                val n = children.item(i)
                if (n.nodeType != Node.ELEMENT_NODE) continue
                val child = n as Element
                val name = child.localName ?: child.nodeName.substringAfter(':')
                when (name) {
                    "r", "fld" -> {
                        val tEl = firstChild(child, "t") ?: continue
                        val txt = tEl.textContent.orEmpty()
                        if (txt.isEmpty()) continue
                        val rPr = firstChild(child, "rPr")
                        val sz = rPr?.attrFloat("sz")?.div(100f)?.coerceIn(7f, 96f) ?: (defaultFontSize * lvlScale)
                        val boldAttr = rPr?.getAttribute("b")
                        val bold = when (boldAttr) {
                            "1", "true" -> true
                            "0", "false" -> false
                            else -> defaultBold
                        }
                        val italic = rPr?.getAttribute("i") in listOf("1", "true")
                        val underline = rPr?.getAttribute("u").orEmpty().let { it.isNotEmpty() && it != "none" }
                        val color = rPr?.let { parseFillColor(it, theme) } ?: defaultColor
                        runs += PptxTextRun(txt, sz, bold, italic, underline, color)
                    }
                    "br" -> {
                        runs += PptxTextRun("\n", defaultFontSize * lvlScale, defaultBold, false, false, defaultColor)
                    }
                }
            }
            if (runs.isNotEmpty()) {
                out += PptxParagraph(
                    alignment = align,
                    bulletPrefix = bullet,
                    indentLevel = lvl,
                    spaceAfterPt = if (defaultFontSize >= 26f) 6f else 4f,
                    runs = runs,
                )
            }
        }
        return out
    }

    private fun parseBackground(
        root: Element,
        rels: Map<String, String>,
        theme: Map<String, Int>,
    ): Pair<Int?, String?> {
        val bg = firstDescendant(root, "bg") ?: return Pair(null, null)
        val bgPr = firstChild(bg, "bgPr")
        if (bgPr != null) {
            val solid = parseFillColor(bgPr, theme)
            val blipFill = firstChild(bgPr, "blipFill")
            val rId = blipFill?.let { firstChild(it, "blip") }?.attrAnyNs("embed")
            val media = rId?.let { rels[it] }
            if (solid != null || media != null) return Pair(solid, media)
        }
        val bgRef = firstChild(bg, "bgRef")
        if (bgRef != null) {
            val col = parseColorFromParent(bgRef, theme)
            if (col != null) return Pair(col, null)
        }
        return Pair(null, null)
    }

    private fun parseThemeColors(zip: ZipFile): Map<String, Int> {
        val defaults = linkedMapOf(
            "dk1" to 0xFF1F2328.toInt(),
            "lt1" to 0xFFFFFFFF.toInt(),
            "dk2" to 0xFF44546A.toInt(),
            "lt2" to 0xFFE7E6E6.toInt(),
            "accent1" to 0xFF4472C4.toInt(),
            "accent2" to 0xFFED7D31.toInt(),
            "accent3" to 0xFFA5A5A5.toInt(),
            "accent4" to 0xFFFFC000.toInt(),
            "accent5" to 0xFF5B9BD5.toInt(),
            "accent6" to 0xFF70AD47.toInt(),
            "hlink" to 0xFF0563C1.toInt(),
            "folHlink" to 0xFF954F72.toInt(),
        )
        val themeDoc = readXml(zip, "ppt/theme/theme1.xml")
        val clrScheme = themeDoc?.let { firstDescendant(it.documentElement, "clrScheme") }
        if (clrScheme != null) {
            val nodes = clrScheme.childNodes
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                if (n.nodeType != Node.ELEMENT_NODE) continue
                val el = n as Element
                val name = el.localName ?: el.nodeName.substringAfter(':')
                val srgb = firstChild(el, "srgbClr")?.getAttribute("val")
                val sysClr = firstChild(el, "sysClr")?.getAttribute("lastClr")
                val hex = srgb?.takeIf { it.length == 6 } ?: sysClr?.takeIf { it.length == 6 }
                if (hex != null) {
                    hex.toLongOrNull(16)?.let { rgb ->
                        defaults[name] = (0xFF000000L or rgb).toInt()
                    }
                }
            }
        }
        defaults["tx1"] = defaults["dk1"]!!
        defaults["bg1"] = defaults["lt1"]!!
        defaults["tx2"] = defaults["dk2"]!!
        defaults["bg2"] = defaults["lt2"]!!
        return defaults
    }

    private fun parseFillColor(parent: Element, theme: Map<String, Int>): Int? {
        if (firstChild(parent, "noFill") != null) return null
        val solidFill = firstChild(parent, "solidFill")
        if (solidFill != null) return parseColorFromParent(solidFill, theme)
        // Per gradientFill prendiamo il primo stop come approssimazione pulita
        val gradFill = firstChild(parent, "gradFill")
        val firstGs = gradFill?.let { firstDescendant(it, "gs") }
        if (firstGs != null) return parseColorFromParent(firstGs, theme)
        return null
    }

    private fun parseColorFromParent(parent: Element, theme: Map<String, Int>): Int? {
        val srgbEl = firstChild(parent, "srgbClr")
        if (srgbEl != null) {
            val rgb = srgbEl.getAttribute("val").toLongOrNull(16) ?: return null
            return applyColorModifiers((0xFF000000L or rgb).toInt(), srgbEl)
        }
        val schemeEl = firstChild(parent, "schemeClr")
        if (schemeEl != null) {
            val key = schemeEl.getAttribute("val")
            val base = theme[key] ?: return null
            return applyColorModifiers(base, schemeEl)
        }
        return null
    }

    private fun applyColorModifiers(baseArgb: Int, colorEl: Element): Int {
        var a = (baseArgb ushr 24) and 0xFF
        var r = ((baseArgb ushr 16) and 0xFF) / 255f
        var g = ((baseArgb ushr 8) and 0xFF) / 255f
        var b = (baseArgb and 0xFF) / 255f

        val alphaEl = firstChild(colorEl, "alpha")
        alphaEl?.attrFloat("val")?.let { v ->
            a = ((v / 100_000f).coerceIn(0f, 1f) * 255f).roundToInt()
        }
        val lumMod = firstChild(colorEl, "lumMod")?.attrFloat("val")?.div(100_000f)
        val lumOff = firstChild(colorEl, "lumOff")?.attrFloat("val")?.div(100_000f)
        if (lumMod != null || lumOff != null) {
            val m = lumMod ?: 1f
            val o = lumOff ?: 0f
            r = (r * m + o).coerceIn(0f, 1f)
            g = (g * m + o).coerceIn(0f, 1f)
            b = (b * m + o).coerceIn(0f, 1f)
        }
        val tint = firstChild(colorEl, "tint")?.attrFloat("val")?.div(100_000f)
        if (tint != null) {
            r = (r * tint + (1f - tint)).coerceIn(0f, 1f)
            g = (g * tint + (1f - tint)).coerceIn(0f, 1f)
            b = (b * tint + (1f - tint)).coerceIn(0f, 1f)
        }
        val shade = firstChild(colorEl, "shade")?.attrFloat("val")?.div(100_000f)
        if (shade != null) {
            r = (r * shade).coerceIn(0f, 1f)
            g = (g * shade).coerceIn(0f, 1f)
            b = (b * shade).coerceIn(0f, 1f)
        }
        return (a shl 24) or ((r * 255f).roundToInt() shl 16) or ((g * 255f).roundToInt() shl 8) or (b * 255f).roundToInt()
    }

    private fun parseXfrm(xfrm: Element?): RectBox? {
        if (xfrm == null) return null
        val off = firstChild(xfrm, "off") ?: return null
        val ext = firstChild(xfrm, "ext") ?: return null
        val x = (off.attrFloat("x") ?: return null) / EMU_PER_PT
        val y = (off.attrFloat("y") ?: return null) / EMU_PER_PT
        val w = (ext.attrFloat("cx") ?: return null) / EMU_PER_PT
        val h = (ext.attrFloat("cy") ?: return null) / EMU_PER_PT
        val rotDeg = (xfrm.attrFloat("rot") ?: 0f) / 60_000f
        return RectBox(x, y, w, h, rotDeg)
    }

    private fun fallbackPlaceholderBox(phType: String?, slideW: Float, slideH: Float): RectBox? = when (phType) {
        "title" -> RectBox(slideW * 0.06f, slideH * 0.06f, slideW * 0.88f, slideH * 0.16f)
        "ctrTitle" -> RectBox(slideW * 0.08f, slideH * 0.28f, slideW * 0.84f, slideH * 0.22f)
        "subTitle" -> RectBox(slideW * 0.12f, slideH * 0.54f, slideW * 0.76f, slideH * 0.18f)
        "body", "obj" -> RectBox(slideW * 0.06f, slideH * 0.25f, slideW * 0.88f, slideH * 0.66f)
        else -> null
    }

    private fun isDarkColor(argb: Int?): Boolean {
        if (argb == null) return false
        val a = (argb ushr 24) and 0xFF
        if (a < 80) return false
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b) < 128.0
    }

    private fun readRels(zip: ZipFile, relsPath: String, baseDir: String): Map<String, String> {
        val doc = readXml(zip, relsPath) ?: return emptyMap()
        val out = HashMap<String, String>()
        for (rel in childElements(doc.documentElement, "Relationship")) {
            val id = rel.getAttribute("Id")
            val target = rel.getAttribute("Target")
            val targetMode = rel.getAttribute("TargetMode")
            if (id.isNotBlank() && target.isNotBlank() && targetMode != "External") {
                out[id] = normalizeZipPath(baseDir, target)
            }
        }
        return out
    }

    internal fun normalizeZipPath(baseDir: String, target: String): String {
        val raw = if (target.startsWith("/")) target.removePrefix("/") else "$baseDir$target"
        val parts = ArrayDeque<String>()
        for (seg in raw.split('/')) {
            when {
                seg.isEmpty() || seg == "." -> Unit
                seg == ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(seg)
            }
        }
        return parts.joinToString("/")
    }

    private fun readXml(zip: ZipFile, entryPath: String): Document? {
        val entry = zip.getEntry(entryPath) ?: return null
        if (entry.size > MAX_XML_BYTES) return null
        return runCatching {
            zip.getInputStream(entry).use { parseDom(it) }
        }.getOrNull()
    }

    private fun parseDom(stream: InputStream): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        return factory.newDocumentBuilder().parse(stream)
    }

    private fun firstChild(parent: Element, localName: String): Element? {
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) {
                val e = n as Element
                val name = e.localName ?: e.nodeName.substringAfter(':')
                if (name == localName) return e
            }
        }
        return null
    }

    private fun childElements(parent: Element, localName: String): List<Element> {
        val out = mutableListOf<Element>()
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) {
                val e = n as Element
                val name = e.localName ?: e.nodeName.substringAfter(':')
                if (name == localName) out += e
            }
        }
        return out
    }

    private fun firstDescendant(root: Element, localName: String): Element? {
        val nodes = root.getElementsByTagNameNS("*", localName)
        if (nodes.length > 0) return nodes.item(0) as? Element
        val fallback = root.getElementsByTagName(localName)
        return if (fallback.length > 0) fallback.item(0) as? Element else null
    }

    private fun Element.attrFloat(name: String): Float? = getAttribute(name).takeIf { it.isNotBlank() }?.toFloatOrNull()

    private fun Element.attrAnyNs(localName: String): String? {
        val attrs = attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            val n = a.localName ?: a.nodeName.substringAfter(':')
            if (n == localName) return a.nodeValue
        }
        return null
    }
}
