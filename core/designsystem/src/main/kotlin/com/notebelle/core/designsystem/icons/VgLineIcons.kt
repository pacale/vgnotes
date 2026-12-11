package com.notebelle.core.designsystem.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Set di icone vettoriali lineari (stroke 1.75dp, punte arrotondate) in stile Lucide / Figma Make.
 * Garantisce uniformità visiva con `VgPenTipIcon` su Home, Editor, Ricerca e Side Sheets.
 */
object VgLineIcons {

    private fun lineIcon(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).apply(block).build()

    private fun ImageVector.Builder.stroke(
        width: Float = 1.75f,
        block: PathBuilder.() -> Unit,
    ) {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    val Text: ImageVector by lazy {
        lineIcon("VgText") {
            stroke {
                moveTo(4f, 7f)
                verticalLineTo(4f)
                horizontalLineTo(20f)
                verticalLineTo(7f)
                moveTo(9f, 20f)
                horizontalLineTo(15f)
                moveTo(12f, 4f)
                verticalLineTo(20f)
            }
        }
    }

    val Image: ImageVector by lazy {
        lineIcon("VgImage") {
            stroke {
                moveTo(5f, 3f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 5f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                verticalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 5f, 3f)
                close()
                moveTo(9f, 9f)
                moveToRelative(-1.5f, 0f)
                arcToRelative(1.5f, 1.5f, 0f, true, true, 3f, 0f)
                arcToRelative(1.5f, 1.5f, 0f, true, true, -3f, 0f)
                moveTo(21f, 15f)
                lineTo(16f, 10f)
                lineTo(5f, 21f)
            }
        }
    }

    val FilePdf: ImageVector by lazy {
        lineIcon("VgFilePdf") {
            stroke {
                moveTo(14f, 2f)
                horizontalLineTo(6f)
                arcTo(2f, 2f, 0f, false, false, 4f, 4f)
                verticalLineTo(20f)
                arcTo(2f, 2f, 0f, false, false, 6f, 22f)
                horizontalLineTo(18f)
                arcTo(2f, 2f, 0f, false, false, 20f, 20f)
                verticalLineTo(8f)
                close()
                moveTo(14f, 2f)
                verticalLineTo(8f)
                horizontalLineTo(20f)
                moveTo(8f, 13f)
                horizontalLineTo(16f)
                moveTo(8f, 17f)
                horizontalLineTo(13f)
            }
        }
    }

    val Shapes: ImageVector by lazy {
        lineIcon("VgShapes") {
            stroke {
                moveTo(8.3f, 10f)
                arcTo(0.7f, 0.7f, 0f, false, true, 7.7f, 8.95f)
                lineTo(11.4f, 3.1f)
                arcTo(0.7f, 0.7f, 0f, false, true, 12.6f, 3.1f)
                lineTo(16.3f, 8.95f)
                arcTo(0.7f, 0.7f, 0f, false, true, 15.7f, 10f)
                close()
                moveTo(4f, 14f)
                horizontalLineTo(10f)
                verticalLineTo(20f)
                horizontalLineTo(4f)
                close()
                moveTo(17f, 17f)
                moveToRelative(-3.2f, 0f)
                arcToRelative(3.2f, 3.2f, 0f, true, true, 6.4f, 0f)
                arcToRelative(3.2f, 3.2f, 0f, true, true, -6.4f, 0f)
            }
        }
    }

    val Ruler: ImageVector by lazy {
        lineIcon("VgRuler") {
            stroke {
                moveTo(21.3f, 8.7f)
                lineTo(15.3f, 2.7f)
                arcTo(1f, 1f, 0f, false, false, 13.9f, 2.7f)
                lineTo(2.7f, 13.9f)
                arcTo(1f, 1f, 0f, false, false, 2.7f, 15.3f)
                lineTo(8.7f, 21.3f)
                arcTo(1f, 1f, 0f, false, false, 10.1f, 21.3f)
                lineTo(21.3f, 10.1f)
                arcTo(1f, 1f, 0f, false, false, 21.3f, 8.7f)
                close()
                moveTo(7.5f, 10.5f)
                lineTo(9.5f, 12.5f)
                moveTo(10.5f, 7.5f)
                lineTo(12.5f, 9.5f)
                moveTo(13.5f, 4.5f)
                lineTo(15.5f, 6.5f)
            }
        }
    }

    val PenCase: ImageVector by lazy {
        lineIcon("VgPenCase") {
            stroke {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                arcTo(2f, 2f, 0f, false, true, 22f, 9f)
                verticalLineTo(17f)
                arcTo(2f, 2f, 0f, false, true, 20f, 19f)
                horizontalLineTo(4f)
                arcTo(2f, 2f, 0f, false, true, 2f, 17f)
                verticalLineTo(9f)
                arcTo(2f, 2f, 0f, false, true, 4f, 7f)
                close()
                moveTo(2f, 12f)
                horizontalLineTo(22f)
                moveTo(9f, 12f)
                verticalLineTo(14.5f)
                moveTo(15f, 12f)
                verticalLineTo(14.5f)
            }
        }
    }

    val Undo: ImageVector by lazy {
        lineIcon("VgUndo", autoMirror = true) {
            stroke {
                moveTo(3f, 7f)
                verticalLineTo(13f)
                horizontalLineTo(9f)
                moveTo(21f, 17f)
                arcTo(9f, 9f, 0f, false, false, 5.6f, 10.6f)
                lineTo(3f, 13f)
            }
        }
    }

    val Redo: ImageVector by lazy {
        lineIcon("VgRedo", autoMirror = true) {
            stroke {
                moveTo(21f, 7f)
                verticalLineTo(13f)
                horizontalLineTo(15f)
                moveTo(3f, 17f)
                arcTo(9f, 9f, 0f, false, true, 18.4f, 10.6f)
                lineTo(21f, 13f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        lineIcon("VgSliders") {
            stroke {
                moveTo(4f, 6f)
                horizontalLineTo(10f)
                moveTo(14f, 6f)
                horizontalLineTo(20f)
                moveTo(12f, 6f)
                moveToRelative(-2f, 0f)
                arcToRelative(2f, 2f, 0f, true, true, 4f, 0f)
                arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)

                moveTo(4f, 12f)
                horizontalLineTo(14f)
                moveTo(18f, 12f)
                horizontalLineTo(20f)
                moveTo(16f, 12f)
                moveToRelative(-2f, 0f)
                arcToRelative(2f, 2f, 0f, true, true, 4f, 0f)
                arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)

                moveTo(4f, 18f)
                horizontalLineTo(6f)
                moveTo(10f, 18f)
                horizontalLineTo(20f)
                moveTo(8f, 18f)
                moveToRelative(-2f, 0f)
                arcToRelative(2f, 2f, 0f, true, true, 4f, 0f)
                arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)
            }
        }
    }

    val Palette: ImageVector by lazy {
        lineIcon("VgPalette") {
            stroke {
                moveTo(12f, 2f)
                arcTo(10f, 10f, 0f, true, false, 12f, 22f)
                arcTo(2.2f, 2.2f, 0f, false, false, 14.2f, 19.8f)
                curveTo(14.2f, 19.2f, 14f, 18.7f, 13.7f, 18.3f)
                curveTo(13.4f, 17.8f, 13.8f, 17f, 14.5f, 17f)
                horizontalLineTo(16.5f)
                arcTo(5.5f, 5.5f, 0f, false, false, 22f, 11.5f)
                curveTo(22f, 6.2f, 17.5f, 2f, 12f, 2f)
                close()
                moveTo(8f, 10.5f)
                horizontalLineToRelative(0.01f)
                moveTo(11.5f, 7.5f)
                horizontalLineToRelative(0.01f)
                moveTo(16f, 8.5f)
                horizontalLineToRelative(0.01f)
                moveTo(17.5f, 12.5f)
                horizontalLineToRelative(0.01f)
            }
        }
    }

    val Layers: ImageVector by lazy {
        lineIcon("VgLayers") {
            stroke {
                moveTo(12f, 2f)
                lineTo(2f, 7f)
                lineTo(12f, 12f)
                lineTo(22f, 7f)
                close()
                moveTo(2f, 12f)
                lineTo(12f, 17f)
                lineTo(22f, 12f)
                moveTo(2f, 17f)
                lineTo(12f, 22f)
                lineTo(22f, 17f)
            }
        }
    }

    val Link: ImageVector by lazy {
        lineIcon("VgLink") {
            stroke {
                moveTo(10f, 13f)
                arcTo(5f, 5f, 0f, false, false, 17.54f, 13.54f)
                lineTo(20.54f, 10.54f)
                arcTo(5f, 5f, 0f, false, false, 13.46f, 3.46f)
                lineTo(11.75f, 5.18f)
                moveTo(14f, 11f)
                arcTo(5f, 5f, 0f, false, false, 6.46f, 10.46f)
                lineTo(3.46f, 13.46f)
                arcTo(5f, 5f, 0f, false, false, 10.54f, 20.54f)
                lineTo(12.24f, 18.83f)
            }
        }
    }

    val History: ImageVector by lazy {
        lineIcon("VgHistory") {
            stroke {
                moveTo(3f, 12f)
                arcTo(9f, 9f, 0f, true, false, 6f, 5.3f)
                lineTo(3f, 8f)
                moveTo(3f, 3f)
                verticalLineTo(8f)
                horizontalLineTo(8f)
                moveTo(12f, 7f)
                verticalLineTo(12f)
                lineTo(15.5f, 14f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        lineIcon("VgSettings") {
            stroke {
                moveTo(12f, 12f)
                moveToRelative(-3f, 0f)
                arcToRelative(3f, 3f, 0f, true, true, 6f, 0f)
                arcToRelative(3f, 3f, 0f, true, true, -6f, 0f)
                moveTo(19.4f, 15f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
                lineTo(19.79f, 16.88f)
                arcTo(2f, 2f, 0f, true, true, 16.96f, 19.71f)
                lineTo(16.9f, 19.65f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
                arcTo(1.65f, 1.65f, 0f, false, false, 14.08f, 20.83f)
                verticalLineTo(21f)
                arcTo(2f, 2f, 0f, true, true, 10.08f, 21f)
                verticalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 9f, 19.4f)
                arcTo(1.65f, 1.65f, 0f, false, false, 7.18f, 19.73f)
                lineTo(7.12f, 19.79f)
                arcTo(2f, 2f, 0f, true, true, 4.29f, 16.96f)
                lineTo(4.35f, 16.9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.68f, 15.08f)
                arcTo(1.65f, 1.65f, 0f, false, false, 3.17f, 14.08f)
                horizontalLineTo(3f)
                arcTo(2f, 2f, 0f, true, true, 3f, 10.08f)
                horizontalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.18f)
                lineTo(4.21f, 7.12f)
                arcTo(2f, 2f, 0f, true, true, 7.04f, 4.29f)
                lineTo(7.1f, 4.35f)
                arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.68f)
                horizontalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.17f)
                verticalLineTo(3f)
                arcTo(2f, 2f, 0f, true, true, 14f, 3f)
                verticalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
                arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
                lineTo(16.88f, 4.21f)
                arcTo(2f, 2f, 0f, true, true, 19.71f, 7.04f)
                lineTo(19.65f, 7.1f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
                verticalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
                horizontalLineTo(21f)
                arcTo(2f, 2f, 0f, true, true, 21f, 14f)
                horizontalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
                close()
            }
        }
    }

    val Folder: ImageVector by lazy {
        lineIcon("VgFolder") {
            stroke {
                moveTo(3f, 7f)
                arcTo(2f, 2f, 0f, false, true, 5f, 5f)
                horizontalLineTo(9.5f)
                lineTo(11.5f, 7.5f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 9.5f)
                verticalLineTo(17.5f)
                arcTo(2f, 2f, 0f, false, true, 19f, 19.5f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 17.5f)
                close()
            }
        }
    }

    val FileText: ImageVector by lazy {
        lineIcon("VgFileText") {
            stroke {
                moveTo(14f, 2f)
                horizontalLineTo(6f)
                arcTo(2f, 2f, 0f, false, false, 4f, 4f)
                verticalLineTo(20f)
                arcTo(2f, 2f, 0f, false, false, 6f, 22f)
                horizontalLineTo(18f)
                arcTo(2f, 2f, 0f, false, false, 20f, 20f)
                verticalLineTo(8f)
                close()
                moveTo(14f, 2f)
                verticalLineTo(8f)
                horizontalLineTo(20f)
                moveTo(8f, 13f)
                horizontalLineTo(16f)
                moveTo(8f, 17f)
                horizontalLineTo(16f)
                moveTo(8f, 9f)
                horizontalLineTo(10f)
            }
        }
    }

    val Clock: ImageVector by lazy {
        lineIcon("VgClock") {
            stroke {
                moveTo(12f, 12f)
                moveToRelative(-9.5f, 0f)
                arcToRelative(9.5f, 9.5f, 0f, true, true, 19f, 0f)
                arcToRelative(9.5f, 9.5f, 0f, true, true, -19f, 0f)
                moveTo(12f, 7f)
                verticalLineTo(12f)
                lineTo(15.5f, 13.8f)
            }
        }
    }

    val StarOutline: ImageVector by lazy {
        lineIcon("VgStarOutline") {
            stroke {
                moveTo(12f, 2.6f)
                lineTo(14.9f, 8.5f)
                lineTo(21.4f, 9.4f)
                lineTo(16.7f, 14f)
                lineTo(17.8f, 20.5f)
                lineTo(12f, 17.4f)
                lineTo(6.2f, 20.5f)
                lineTo(7.3f, 14f)
                lineTo(2.6f, 9.4f)
                lineTo(9.1f, 8.5f)
                close()
            }
        }
    }

    val Trash: ImageVector by lazy {
        lineIcon("VgTrash") {
            stroke {
                moveTo(3f, 6f)
                horizontalLineTo(21f)
                moveTo(8f, 6f)
                verticalLineTo(4f)
                arcTo(1.5f, 1.5f, 0f, false, true, 9.5f, 2.5f)
                horizontalLineTo(14.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 16f, 4f)
                verticalLineTo(6f)
                moveTo(19f, 6f)
                lineTo(18f, 20f)
                arcTo(2f, 2f, 0f, false, true, 16f, 21.8f)
                horizontalLineTo(8f)
                arcTo(2f, 2f, 0f, false, true, 6f, 20f)
                lineTo(5f, 6f)
                moveTo(10f, 11f)
                verticalLineTo(17f)
                moveTo(14f, 11f)
                verticalLineTo(17f)
            }
        }
    }

    val Tag: ImageVector by lazy {
        lineIcon("VgTag") {
            stroke {
                moveTo(12.6f, 2.6f)
                lineTo(20.6f, 10.6f)
                arcTo(2f, 2f, 0f, false, true, 20.6f, 13.4f)
                lineTo(13.4f, 20.6f)
                arcTo(2f, 2f, 0f, false, true, 10.6f, 20.6f)
                lineTo(2.6f, 12.6f)
                verticalLineTo(4.6f)
                arcTo(2f, 2f, 0f, false, true, 4.6f, 2.6f)
                close()
                moveTo(7.5f, 7.5f)
                horizontalLineToRelative(0.01f)
            }
        }
    }

    val Search: ImageVector by lazy {
        lineIcon("VgSearch") {
            stroke {
                moveTo(11f, 11f)
                moveToRelative(-7.5f, 0f)
                arcToRelative(7.5f, 7.5f, 0f, true, true, 15f, 0f)
                arcToRelative(7.5f, 7.5f, 0f, true, true, -15f, 0f)
                moveTo(20.5f, 20.5f)
                lineTo(16.4f, 16.4f)
            }
        }
    }

    val PanelLeftClose: ImageVector by lazy {
        lineIcon("VgPanelLeftClose", autoMirror = true) {
            stroke {
                moveTo(5f, 3f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 5f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                verticalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 5f, 3f)
                close()
                moveTo(9f, 3f)
                verticalLineTo(21f)
                moveTo(16f, 9f)
                lineTo(13f, 12f)
                lineTo(16f, 15f)
            }
        }
    }

    val Grid: ImageVector by lazy {
        lineIcon("VgGrid") {
            stroke {
                moveTo(4f, 4f)
                horizontalLineTo(10f)
                verticalLineTo(10f)
                horizontalLineTo(4f)
                close()
                moveTo(14f, 4f)
                horizontalLineTo(20f)
                verticalLineTo(10f)
                horizontalLineTo(14f)
                close()
                moveTo(4f, 14f)
                horizontalLineTo(10f)
                verticalLineTo(20f)
                horizontalLineTo(4f)
                close()
                moveTo(14f, 14f)
                horizontalLineTo(20f)
                verticalLineTo(20f)
                horizontalLineTo(14f)
                close()
            }
        }
    }

    val Eye: ImageVector by lazy {
        lineIcon("VgEye") {
            stroke {
                moveTo(2f, 12f)
                reflectiveCurveTo(5.5f, 5f, 12f, 5f)
                reflectiveCurveTo(22f, 12f, 22f, 12f)
                reflectiveCurveTo(18.5f, 19f, 12f, 19f)
                reflectiveCurveTo(2f, 12f, 2f, 12f)
                close()
                moveTo(12f, 12f)
                moveToRelative(-3f, 0f)
                arcToRelative(3f, 3f, 0f, true, true, 6f, 0f)
                arcToRelative(3f, 3f, 0f, true, true, -6f, 0f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        lineIcon("VgEyeOff") {
            stroke {
                moveTo(9.9f, 4.2f)
                arcTo(9.1f, 9.1f, 0f, false, true, 12f, 4f)
                curveTo(19f, 4f, 22f, 12f, 22f, 12f)
                arcTo(13.2f, 13.2f, 0f, false, true, 19.8f, 15.2f)
                moveTo(6.6f, 6.6f)
                arcTo(13.5f, 13.5f, 0f, false, false, 2f, 12f)
                reflectiveCurveTo(5.5f, 19f, 12f, 19f)
                arcTo(9.7f, 9.7f, 0f, false, false, 17.4f, 17.4f)
                moveTo(2f, 2f)
                lineTo(22f, 22f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        lineIcon("VgLock") {
            stroke {
                moveTo(5f, 11f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 13f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                verticalLineTo(13f)
                arcTo(2f, 2f, 0f, false, true, 5f, 11f)
                close()
                moveTo(7f, 11f)
                verticalLineTo(7f)
                arcTo(5f, 5f, 0f, false, true, 17f, 7f)
                verticalLineTo(11f)
            }
        }
    }

    val Unlock: ImageVector by lazy {
        lineIcon("VgUnlock") {
            stroke {
                moveTo(5f, 11f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 13f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                verticalLineTo(13f)
                arcTo(2f, 2f, 0f, false, true, 5f, 11f)
                close()
                moveTo(7f, 11f)
                verticalLineTo(7f)
                arcTo(5f, 5f, 0f, false, true, 16.9f, 6f)
            }
        }
    }

    val Sparkles: ImageVector by lazy {
        lineIcon("VgSparkles") {
            stroke {
                moveTo(12f, 3f)
                lineTo(14.2f, 9.8f)
                lineTo(21f, 12f)
                lineTo(14.2f, 14.2f)
                lineTo(12f, 21f)
                lineTo(9.8f, 14.2f)
                lineTo(3f, 12f)
                lineTo(9.8f, 9.8f)
                close()
            }
        }
    }

    val Swap: ImageVector by lazy {
        lineIcon("VgSwap") {
            stroke {
                moveTo(7f, 16f)
                lineTo(3f, 12f)
                lineTo(7f, 8f)
                moveTo(3f, 12f)
                horizontalLineTo(21f)
                moveTo(17f, 8f)
                lineTo(21f, 12f)
                lineTo(17f, 16f)
            }
        }
    }

    val LayoutDock: ImageVector by lazy {
        lineIcon("VgLayoutDock") {
            stroke {
                moveTo(5f, 3f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 5f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                verticalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 5f, 3f)
                close()
                moveTo(3f, 9f)
                horizontalLineTo(21f)
            }
        }
    }

    val ListToc: ImageVector by lazy {
        lineIcon("VgListToc") {
            stroke {
                moveTo(8f, 6f)
                horizontalLineTo(20f)
                moveTo(8f, 12f)
                horizontalLineTo(20f)
                moveTo(8f, 18f)
                horizontalLineTo(16f)
                moveTo(4f, 6f)
                horizontalLineToRelative(0.01f)
                moveTo(4f, 12f)
                horizontalLineToRelative(0.01f)
                moveTo(4f, 18f)
                horizontalLineToRelative(0.01f)
            }
        }
    }

    val EditPen: ImageVector by lazy {
        lineIcon("VgEditPen") {
            stroke {
                moveTo(17f, 3f)
                arcTo(2.83f, 2.83f, 0f, true, true, 21f, 7f)
                lineTo(7.5f, 20.5f)
                lineTo(2f, 22f)
                lineTo(3.5f, 16.5f)
                close()
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        lineIcon("VgBookmark") {
            stroke {
                moveTo(19f, 21f)
                lineTo(12f, 16f)
                lineTo(5f, 21f)
                verticalLineTo(5f)
                arcTo(2f, 2f, 0f, false, true, 7f, 3f)
                horizontalLineTo(17f)
                arcTo(2f, 2f, 0f, false, true, 19f, 5f)
                close()
            }
        }
    }

    val ShareExport: ImageVector by lazy {
        lineIcon("VgShareExport") {
            stroke {
                moveTo(12f, 3f)
                verticalLineTo(15f)
                moveTo(7f, 8f)
                lineTo(12f, 3f)
                lineTo(17f, 8f)
                moveTo(4f, 15f)
                verticalLineTo(19f)
                arcTo(2f, 2f, 0f, false, false, 6f, 21f)
                horizontalLineTo(18f)
                arcTo(2f, 2f, 0f, false, false, 20f, 19f)
                verticalLineTo(15f)
            }
        }
    }

    val CameraScan: ImageVector by lazy {
        lineIcon("VgCameraScan") {
            stroke {
                moveTo(4f, 8f)
                verticalLineTo(5f)
                arcTo(1f, 1f, 0f, false, true, 5f, 4f)
                horizontalLineTo(8f)
                moveTo(16f, 4f)
                horizontalLineTo(19f)
                arcTo(1f, 1f, 0f, false, true, 20f, 5f)
                verticalLineTo(8f)
                moveTo(20f, 16f)
                verticalLineTo(19f)
                arcTo(1f, 1f, 0f, false, true, 19f, 20f)
                horizontalLineTo(16f)
                moveTo(8f, 20f)
                horizontalLineTo(5f)
                arcTo(1f, 1f, 0f, false, true, 4f, 19f)
                verticalLineTo(16f)
                moveTo(7f, 12f)
                horizontalLineTo(17f)
            }
        }
    }

    val Printer: ImageVector by lazy {
        lineIcon("VgPrinter") {
            stroke {
                moveTo(6f, 9f)
                verticalLineTo(3f)
                horizontalLineTo(18f)
                verticalLineTo(9f)
                moveTo(6f, 18f)
                horizontalLineTo(4f)
                arcTo(2f, 2f, 0f, false, true, 2f, 16f)
                verticalLineTo(11f)
                arcTo(2f, 2f, 0f, false, true, 4f, 9f)
                horizontalLineTo(20f)
                arcTo(2f, 2f, 0f, false, true, 22f, 11f)
                verticalLineTo(16f)
                arcTo(2f, 2f, 0f, false, true, 20f, 18f)
                horizontalLineTo(18f)
                moveTo(6f, 14f)
                horizontalLineTo(18f)
                verticalLineTo(21f)
                horizontalLineTo(6f)
                close()
            }
        }
    }

    val OcrText: ImageVector by lazy {
        lineIcon("VgOcrText") {
            stroke {
                moveTo(4f, 7f)
                verticalLineTo(4f)
                horizontalLineTo(7f)
                moveTo(17f, 4f)
                horizontalLineTo(20f)
                verticalLineTo(7f)
                moveTo(20f, 17f)
                verticalLineTo(20f)
                horizontalLineTo(17f)
                moveTo(7f, 20f)
                horizontalLineTo(4f)
                verticalLineTo(17f)
                moveTo(8f, 9f)
                horizontalLineTo(16f)
                moveTo(8f, 12.5f)
                horizontalLineTo(16f)
                moveTo(8f, 16f)
                horizontalLineTo(13f)
            }
        }
    }
}
