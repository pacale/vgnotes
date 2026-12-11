package com.notebelle.imports.pptx

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PptxParserTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun parsesSlidesOrderThemeColorsPlaceholdersImagesAndTables() {
        val pptx = File(tmp.root, "lezione_sistemi.pptx")
        ZipOutputStream(FileOutputStream(pptx)).use { zos ->
            fun put(path: String, text: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            put(
                "ppt/theme/theme1.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <a:themeElements>
                    <a:clrScheme name="VG">
                      <a:dk1><a:srgbClr val="112233"/></a:dk1>
                      <a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
                      <a:accent1><a:srgbClr val="1B5FAA"/></a:accent1>
                    </a:clrScheme>
                  </a:themeElements>
                </a:theme>""",
            )
            put(
                "ppt/presentation.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <p:sldIdLst>
                    <p:sldId id="256" r:id="rId2"/>
                    <p:sldId id="257" r:id="rId1"/>
                  </p:sldIdLst>
                  <p:sldSz cx="12192000" cy="6858000"/>
                </p:presentation>""",
            )
            put(
                "ppt/_rels/presentation.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide2.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
                </Relationships>""",
            )
            put(
                "ppt/slides/_rels/slide1.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rImg1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/image1.png"/>
                </Relationships>""",
            )
            put(
                "ppt/slides/slide1.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                       xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                       xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <p:cSld>
                    <p:bg><p:bgPr><a:solidFill><a:schemeClr val="lt1"/></a:solidFill></p:bgPr></p:bg>
                    <p:spTree>
                      <p:sp>
                        <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                        <p:spPr>
                          <a:xfrm><a:off x="635000" y="381000"/><a:ext cx="10922000" cy="1143000"/></a:xfrm>
                          <a:solidFill><a:schemeClr val="accent1"/></a:solidFill>
                        </p:spPr>
                        <p:txBody>
                          <a:p><a:r><a:rPr sz="3600" b="1"/><a:t>Thread e Processi</a:t></a:r></a:p>
                        </p:txBody>
                      </p:sp>
                      <p:pic>
                        <p:blipFill><a:blip r:embed="rImg1"/></p:blipFill>
                        <p:spPr><a:xfrm><a:off x="635000" y="1905000"/><a:ext cx="3810000" cy="2540000"/></a:xfrm></p:spPr>
                      </p:pic>
                    </p:spTree>
                  </p:cSld>
                </p:sld>""",
            )
            put(
                "ppt/slides/slide2.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                       xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <p:cSld>
                    <p:spTree>
                      <p:graphicFrame>
                        <p:xfrm><a:off x="635000" y="635000"/><a:ext cx="7620000" cy="2540000"/></p:xfrm>
                        <a:graphic><a:graphicData>
                          <a:tbl>
                            <a:tblGrid><a:gridCol w="3810000"/><a:gridCol w="3810000"/></a:tblGrid>
                            <a:tr h="635000">
                              <a:tc><a:txBody><a:p><a:r><a:t>Stato</a:t></a:r></a:p></a:txBody></a:tc>
                              <a:tc><a:txBody><a:p><a:r><a:t>Descrizione</a:t></a:r></a:p></a:txBody></a:tc>
                            </a:tr>
                          </a:tbl>
                        </a:graphicData></a:graphic>
                      </p:graphicFrame>
                    </p:spTree>
                  </p:cSld>
                </p:sld>""",
            )
        }

        val pres = PptxParser.parse(pptx)
        assertEquals(960f, pres.widthPt, 0.5f)
        assertEquals(540f, pres.heightPt, 0.5f)
        assertEquals(2, pres.slides.size)

        // Slide 1 è rId2 (slide1.xml) grazie all'ordine di sldIdLst
        val s1 = pres.slides[0]
        assertTrue(s1.plainText.contains("Thread e Processi"))
        val titleShape = s1.elements.filterIsInstance<PptxElement.Shape>().single()
        assertEquals(0xFF1B5FAA.toInt(), titleShape.fillColorArgb)
        assertEquals(50f, titleShape.x, 0.5f)
        assertEquals(36f, titleShape.paragraphs.single().runs.single().fontSizePt, 0.1f)
        val img = s1.elements.filterIsInstance<PptxElement.Image>().single()
        assertEquals("ppt/media/image1.png", img.mediaZipPath)

        // Slide 2 contiene la tabella
        val s2 = pres.slides[1]
        val table = s2.elements.filterIsInstance<PptxElement.Table>().single()
        assertEquals(1, table.rows.size)
        assertEquals(2, table.colWidthsPt.size)
        assertTrue(s2.plainText.contains("Stato"))
        assertTrue(s2.plainText.contains("Descrizione"))
    }
}
