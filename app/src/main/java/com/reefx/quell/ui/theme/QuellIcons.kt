package com.reefx.quell.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight Material-style 24dp vector icon set tailored for Quell.
 * Replaces the ~43 MB raw DEX material-icons-extended library to keep both APK size
 * and runtime ART/DEX memory footprint ultra-lean.
 */
object QuellIcons {

    private fun icon(
        name: String,
        autoMirror: Boolean = false,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
            pathBuilder = block
        )
    }.build()

    val MonitorHeart: ImageVector by lazy {
        icon("MonitorHeart") {
            moveTo(17f, 11f)
            horizontalLineTo(15f)
            lineTo(13.2f, 14.6f)
            lineTo(10.3f, 7.6f)
            curveTo(9.9f, 6.7f, 8.7f, 6.7f, 8.4f, 7.6f)
            lineTo(6.6f, 12f)
            horizontalLineTo(2f)
            verticalLineTo(14f)
            horizontalLineTo(7.3f)
            curveTo(7.7f, 14f, 8.1f, 13.7f, 8.2f, 13.3f)
            lineTo(9.4f, 10.4f)
            lineTo(12.2f, 17.2f)
            curveTo(12.6f, 18.1f, 13.8f, 18.1f, 14.2f, 17.2f)
            lineTo(16.2f, 13f)
            horizontalLineTo(22f)
            verticalLineTo(11f)
            horizontalLineTo(17f)
            close()
        }
    }

    val Apps: ImageVector by lazy {
        icon("Apps") {
            moveTo(4f, 8f); horizontalLineToRelative(4f); verticalLineTo(4f); horizontalLineTo(4f); verticalLineToRelative(4f); close()
            moveTo(10f, 20f); horizontalLineToRelative(4f); verticalLineToRelative(-4f); horizontalLineToRelative(-4f); verticalLineToRelative(4f); close()
            moveTo(4f, 20f); horizontalLineToRelative(4f); verticalLineToRelative(-4f); horizontalLineTo(4f); verticalLineToRelative(4f); close()
            moveTo(4f, 14f); horizontalLineToRelative(4f); verticalLineToRelative(-4f); horizontalLineTo(4f); verticalLineToRelative(4f); close()
            moveTo(10f, 14f); horizontalLineToRelative(4f); verticalLineToRelative(-4f); horizontalLineToRelative(-4f); verticalLineToRelative(4f); close()
            moveTo(16f, 4f); verticalLineToRelative(4f); horizontalLineToRelative(4f); verticalLineTo(4f); horizontalLineToRelative(-4f); close()
            moveTo(10f, 8f); horizontalLineToRelative(4f); verticalLineTo(4f); horizontalLineToRelative(-4f); verticalLineToRelative(4f); close()
            moveTo(16f, 14f); horizontalLineToRelative(4f); verticalLineToRelative(-4f); horizontalLineToRelative(-4f); verticalLineToRelative(4f); close()
            moveTo(16f, 20f); horizontalLineToRelative(4f); verticalLineToRelative(-4f); horizontalLineToRelative(-4f); verticalLineToRelative(4f); close()
        }
    }

    val Shield: ImageVector by lazy {
        icon("Shield") {
            moveTo(12f, 2f)
            lineTo(4f, 5f)
            verticalLineTo(11.09f)
            curveTo(4f, 16.14f, 7.41f, 20.85f, 12f, 22f)
            curveTo(16.59f, 20.85f, 20f, 16.14f, 20f, 11.09f)
            verticalLineTo(5f)
            lineTo(12f, 2f)
            close()
        }
    }

    val ShieldOutlined: ImageVector by lazy {
        icon("ShieldOutlined") {
            moveTo(12f, 2f)
            lineTo(4f, 5f)
            verticalLineTo(11.09f)
            curveTo(4f, 16.14f, 7.41f, 20.85f, 12f, 22f)
            curveTo(16.59f, 20.85f, 20f, 16.14f, 20f, 11.09f)
            verticalLineTo(5f)
            lineTo(12f, 2f)
            close()
            moveTo(18f, 11.09f)
            curveTo(18f, 15.05f, 15.41f, 18.69f, 12f, 19.93f)
            curveTo(8.59f, 18.69f, 6f, 15.05f, 6f, 11.09f)
            verticalLineTo(6.39f)
            lineTo(12f, 4.14f)
            lineTo(18f, 6.39f)
            verticalLineTo(11.09f)
            close()
        }
    }

    val Security: ImageVector by lazy {
        icon("Security") {
            moveTo(12f, 2f)
            lineTo(4f, 5f)
            verticalLineTo(11f)
            curveTo(4f, 16.55f, 7.84f, 21.74f, 12f, 23f)
            curveTo(16.16f, 21.74f, 20f, 16.55f, 20f, 11f)
            verticalLineTo(5f)
            lineTo(12f, 2f)
            close()
            moveTo(12f, 12f)
            horizontalLineTo(18f)
            curveTo(17.47f, 16.11f, 14.72f, 19.78f, 12f, 20.93f)
            verticalLineTo(12f)
            horizontalLineTo(6f)
            verticalLineTo(6.3f)
            lineTo(12f, 4.19f)
            verticalLineTo(12f)
            close()
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            moveTo(3f, 17f); verticalLineToRelative(2f); horizontalLineToRelative(6f); verticalLineToRelative(-2f); horizontalLineTo(3f); close()
            moveTo(3f, 5f); verticalLineToRelative(2f); horizontalLineToRelative(10f); verticalLineTo(5f); horizontalLineTo(3f); close()
            moveTo(13f, 21f); verticalLineToRelative(-2f); horizontalLineToRelative(8f); verticalLineToRelative(-2f); horizontalLineToRelative(-8f); verticalLineToRelative(-2f); horizontalLineToRelative(-2f); verticalLineToRelative(6f); horizontalLineToRelative(2f); close()
            moveTo(7f, 9f); verticalLineToRelative(2f); horizontalLineTo(3f); verticalLineToRelative(2f); horizontalLineToRelative(4f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineTo(9f); horizontalLineTo(7f); close()
            moveTo(21f, 13f); verticalLineToRelative(-2f); horizontalLineTo(11f); verticalLineToRelative(2f); horizontalLineToRelative(10f); close()
            moveTo(15f, 9f); horizontalLineToRelative(2f); verticalLineTo(7f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineToRelative(-4f); verticalLineTo(3f); horizontalLineToRelative(-2f); verticalLineToRelative(6f); close()
        }
    }

    val Bolt: ImageVector by lazy {
        icon("Bolt") {
            moveTo(11f, 21f)
            horizontalLineTo(10f)
            lineTo(11f, 14f)
            horizontalLineTo(7.5f)
            curveTo(6.9f, 14f, 6.6f, 13.3f, 6.9f, 12.8f)
            lineTo(13f, 3f)
            horizontalLineTo(14f)
            lineTo(13f, 10f)
            horizontalLineTo(16.5f)
            curveTo(17.1f, 10f, 17.4f, 10.7f, 17.1f, 11.2f)
            lineTo(11f, 21f)
            close()
        }
    }

    val Memory: ImageVector by lazy {
        icon("Memory") {
            moveTo(15f, 9f); horizontalLineTo(9f); verticalLineToRelative(6f); horizontalLineToRelative(6f); verticalLineTo(9f); close()
            moveTo(13f, 13f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
            moveTo(21f, 11f); verticalLineTo(9f); horizontalLineToRelative(-2f); verticalLineTo(7f)
            curveTo(19f, 5.9f, 18.1f, 5f, 17f, 5f); horizontalLineToRelative(-2f); verticalLineTo(3f); horizontalLineToRelative(-2f); verticalLineToRelative(2f)
            horizontalLineToRelative(-2f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineToRelative(2f); horizontalLineTo(7f)
            curveTo(5.9f, 5f, 5f, 5.9f, 5f, 7f); verticalLineToRelative(2f); horizontalLineTo(3f); verticalLineToRelative(2f); horizontalLineToRelative(2f)
            verticalLineToRelative(2f); horizontalLineTo(3f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(2f)
            curveTo(5f, 18.1f, 5.9f, 19f, 7f, 19f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f)
            horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f)
            curveTo(18.1f, 19f, 19f, 18.1f, 19f, 17f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); horizontalLineToRelative(-2f)
            verticalLineToRelative(-2f); horizontalLineToRelative(2f); close()
            moveTo(17f, 17f); horizontalLineTo(7f); verticalLineTo(7f); horizontalLineToRelative(10f); verticalLineToRelative(10f); close()
        }
    }

    val Speed: ImageVector by lazy {
        icon("Speed") {
            moveTo(20.38f, 8.57f)
            lineTo(19.15f, 10.43f)
            curveTo(19.7f, 11.49f, 20f, 12.71f, 20f, 14f)
            curveTo(20f, 15.1f, 19.78f, 16.15f, 19.38f, 17.11f)
            lineTo(21.14f, 18.08f)
            curveTo(21.69f, 16.83f, 22f, 15.45f, 22f, 14f)
            curveTo(22f, 12f, 21.41f, 10.14f, 20.38f, 8.57f)
            close()
            moveTo(12f, 4f)
            curveTo(6.48f, 4f, 2f, 8.48f, 2f, 14f)
            curveTo(2f, 15.45f, 2.31f, 16.83f, 2.86f, 18.08f)
            lineTo(4.62f, 17.11f)
            curveTo(4.22f, 16.15f, 4f, 15.1f, 4f, 14f)
            curveTo(4f, 9.59f, 7.59f, 6f, 12f, 6f)
            curveTo(14.37f, 6f, 16.5f, 7.03f, 17.96f, 8.67f)
            lineTo(19.41f, 7.22f)
            curveTo(17.58f, 5.24f, 14.94f, 4f, 12f, 4f)
            close()
            moveTo(10.59f, 15.41f)
            curveTo(11.37f, 16.19f, 12.64f, 16.19f, 13.42f, 15.41f)
            lineTo(17.66f, 8.34f)
            lineTo(10.59f, 12.58f)
            curveTo(9.81f, 13.36f, 9.81f, 14.63f, 10.59f, 15.41f)
            close()
        }
    }

    val NetworkCheck: ImageVector by lazy {
        icon("NetworkCheck") {
            moveTo(1f, 9f)
            lineTo(3f, 11f)
            curveTo(7.97f, 6.03f, 16.03f, 6.03f, 21f, 11f)
            lineTo(23f, 9f)
            curveTo(16.93f, 2.93f, 7.08f, 2.93f, 1f, 9f)
            close()
            moveTo(9f, 17f)
            lineTo(12f, 20f)
            lineTo(15f, 17f)
            curveTo(13.35f, 15.34f, 10.66f, 15.34f, 9f, 17f)
            close()
            moveTo(5f, 13f)
            lineTo(7f, 15f)
            curveTo(9.76f, 12.24f, 14.24f, 12.24f, 17f, 15f)
            lineTo(19f, 13f)
            curveTo(15.14f, 9.14f, 8.87f, 9.14f, 5f, 13f)
            close()
        }
    }

    val Thermostat: ImageVector by lazy {
        icon("Thermostat") {
            moveTo(15f, 13f)
            verticalLineTo(5f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
            reflectiveCurveTo(9f, 3.34f, 9f, 5f)
            verticalLineTo(13f)
            curveTo(7.79f, 13.91f, 7f, 15.37f, 7f, 17f)
            curveTo(7f, 19.76f, 9.24f, 22f, 12f, 22f)
            reflectiveCurveTo(17f, 19.76f, 17f, 17f)
            curveTo(17f, 15.37f, 16.21f, 13.91f, 15f, 13f)
            close()
            moveTo(11f, 5f)
            curveTo(11f, 4.45f, 11.45f, 4f, 12f, 4f)
            reflectiveCurveTo(13f, 4.45f, 13f, 5f)
            verticalLineTo(11f)
            horizontalLineTo(11f)
            verticalLineTo(5f)
            close()
        }
    }

    val BatteryStd: ImageVector by lazy {
        icon("BatteryStd") {
            moveTo(15.67f, 4f); horizontalLineTo(14f); verticalLineTo(2f); horizontalLineToRelative(-4f); verticalLineToRelative(2f)
            horizontalLineTo(8.33f); curveTo(7.6f, 4f, 7f, 4.6f, 7f, 5.33f); verticalLineToRelative(15.33f)
            curveTo(7f, 21.4f, 7.6f, 22f, 8.33f, 22f); horizontalLineToRelative(7.33f)
            curveTo(16.4f, 22f, 17f, 21.4f, 17f, 20.67f); verticalLineTo(5.33f)
            curveTo(17f, 4.6f, 16.4f, 4f, 15.67f, 4f); close()
        }
    }

    val BatteryChargingFull: ImageVector by lazy {
        icon("BatteryChargingFull") {
            moveTo(15.67f, 4f); horizontalLineTo(14f); verticalLineTo(2f); horizontalLineToRelative(-4f); verticalLineToRelative(2f)
            horizontalLineTo(8.33f); curveTo(7.6f, 4f, 7f, 4.6f, 7f, 5.33f); verticalLineToRelative(15.33f)
            curveTo(7f, 21.4f, 7.6f, 22f, 8.33f, 22f); horizontalLineToRelative(7.33f)
            curveTo(16.4f, 22f, 17f, 21.4f, 17f, 20.67f); verticalLineTo(5.33f)
            curveTo(17f, 4.6f, 16.4f, 4f, 15.67f, 4f); close()
            moveTo(11f, 20f); verticalLineToRelative(-5.5f); horizontalLineTo(9f); lineTo(13f, 7f)
            verticalLineToRelative(5.5f); horizontalLineToRelative(2f); lineTo(11f, 20f); close()
        }
    }

    val SdStorage: ImageVector by lazy {
        icon("SdStorage") {
            moveTo(18f, 2f); horizontalLineToRelative(-8f); lineTo(4.02f, 8f); lineTo(4f, 20f)
            curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineToRelative(12f)
            curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(4f)
            curveTo(20f, 2.9f, 19.1f, 2f, 18f, 2f); close()
            moveTo(12f, 8f); horizontalLineToRelative(-2f); verticalLineTo(4f); horizontalLineToRelative(2f); verticalLineToRelative(4f); close()
            moveTo(15f, 8f); horizontalLineToRelative(-2f); verticalLineTo(4f); horizontalLineToRelative(2f); verticalLineToRelative(4f); close()
            moveTo(18f, 8f); horizontalLineToRelative(-2f); verticalLineTo(4f); horizontalLineToRelative(2f); verticalLineToRelative(4f); close()
        }
    }

    val StopCircle: ImageVector by lazy {
        icon("StopCircle") {
            moveTo(12f, 2f)
            curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveTo(6.48f, 22f, 12f, 22f)
            reflectiveCurveTo(22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 12f, 2f)
            close()
            moveTo(16f, 16f)
            horizontalLineTo(8f)
            verticalLineTo(8f)
            horizontalLineTo(16f)
            verticalLineTo(16f)
            close()
        }
    }

    val ExpandMore: ImageVector by lazy {
        icon("ExpandMore") {
            moveTo(16.59f, 8.59f); lineTo(12f, 13.17f); lineTo(7.41f, 8.59f); lineTo(6f, 10f)
            lineTo(12f, 16f); lineTo(18f, 10f); close()
        }
    }

    val ExpandLess: ImageVector by lazy {
        icon("ExpandLess") {
            moveTo(12f, 8f); lineTo(6f, 14f); lineTo(7.41f, 15.41f); lineTo(12f, 10.83f)
            lineTo(16.59f, 15.41f); lineTo(18f, 14f); close()
        }
    }

    val Sort: ImageVector by lazy {
        icon("Sort", autoMirror = true) {
            moveTo(3f, 18f); horizontalLineToRelative(6f); verticalLineToRelative(-2f); horizontalLineTo(3f); verticalLineToRelative(2f); close()
            moveTo(3f, 6f); verticalLineToRelative(2f); horizontalLineToRelative(18f); verticalLineTo(6f); horizontalLineTo(3f); close()
            moveTo(3f, 13f); horizontalLineToRelative(12f); verticalLineToRelative(-2f); horizontalLineTo(3f); verticalLineToRelative(2f); close()
        }
    }

    val Block: ImageVector by lazy {
        icon("Block") {
            moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveTo(6.48f, 22f, 12f, 22f); reflectiveCurveTo(22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
            moveTo(4f, 12f); curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f)
            curveTo(13.85f, 4f, 15.55f, 4.63f, 16.9f, 5.69f)
            lineTo(5.69f, 16.9f); curveTo(4.63f, 15.55f, 4f, 13.85f, 4f, 12f); close()
            moveTo(12f, 20f); curveTo(10.15f, 20f, 8.45f, 19.37f, 7.1f, 18.31f)
            lineTo(18.31f, 7.1f); curveTo(19.37f, 8.45f, 20f, 10.15f, 20f, 12f)
            curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
        }
    }

    val CleaningServices: ImageVector by lazy {
        icon("CleaningServices") {
            moveTo(16f, 11f); horizontalLineToRelative(-1f); verticalLineTo(3f)
            curveTo(15f, 1.9f, 14.1f, 1f, 13f, 1f); horizontalLineToRelative(-2f)
            curveTo(9.9f, 1f, 9f, 1.9f, 9f, 3f); verticalLineToRelative(8f); horizontalLineTo(8f)
            curveTo(5.24f, 11f, 3f, 13.24f, 3f, 16f); verticalLineToRelative(7f); horizontalLineToRelative(18f)
            verticalLineToRelative(-7f); curveTo(21f, 13.24f, 18.76f, 11f, 16f, 11f); close()
            moveTo(19f, 21f); horizontalLineToRelative(-2f); verticalLineToRelative(-3f); horizontalLineToRelative(-2f); verticalLineToRelative(3f)
            horizontalLineToRelative(-2f); verticalLineToRelative(-3f); horizontalLineToRelative(-2f); verticalLineToRelative(3f)
            horizontalLineTo(9f); verticalLineToRelative(-3f); horizontalLineTo(7f); verticalLineToRelative(3f); horizontalLineTo(5f)
            verticalLineToRelative(-5f); curveTo(5f, 14.35f, 6.35f, 13f, 8f, 13f); horizontalLineToRelative(8f)
            curveTo(17.65f, 13f, 19f, 14.35f, 19f, 16f); verticalLineToRelative(5f); close()
        }
    }

    val Terminal: ImageVector by lazy {
        icon("Terminal") {
            moveTo(20f, 4f); horizontalLineTo(4f); curveTo(2.89f, 4f, 2f, 4.9f, 2f, 6f)
            verticalLineToRelative(12f); curveTo(2f, 19.1f, 2.89f, 20f, 4f, 20f); horizontalLineToRelative(16f)
            curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(6f)
            curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); close()
            moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(8f); horizontalLineToRelative(16f); verticalLineToRelative(10f); close()
            moveTo(18f, 17f); horizontalLineToRelative(-6f); verticalLineToRelative(-2f); horizontalLineToRelative(6f); verticalLineToRelative(2f); close()
            moveTo(7.5f, 17f); lineTo(6.09f, 15.59f); lineTo(8.67f, 13f); lineTo(6.08f, 10.41f)
            lineTo(7.5f, 9f); lineTo(11.5f, 13f); lineTo(7.5f, 17f); close()
        }
    }

    val AcUnit: ImageVector by lazy {
        icon("AcUnit") {
            moveTo(22f, 11f); horizontalLineToRelative(-4.17f); lineTo(21.07f, 7.76f); lineTo(19.66f, 6.34f)
            lineTo(15f, 11f); horizontalLineToRelative(-2f); verticalLineTo(9f); lineTo(17.66f, 4.34f); lineTo(16.24f, 2.93f)
            lineTo(13f, 6.17f); verticalLineTo(2f); horizontalLineToRelative(-2f); verticalLineToRelative(4.17f); lineTo(7.76f, 2.93f)
            lineTo(6.34f, 4.34f); lineTo(11f, 9f); verticalLineToRelative(2f); horizontalLineTo(9f); lineTo(4.34f, 6.34f)
            lineTo(2.93f, 7.76f); lineTo(6.17f, 11f); horizontalLineTo(2f); verticalLineToRelative(2f); horizontalLineToRelative(4.17f)
            lineTo(2.93f, 16.24f); lineTo(4.34f, 17.66f); lineTo(9f, 13f); horizontalLineToRelative(2f); verticalLineToRelative(2f)
            lineTo(6.34f, 19.66f); lineTo(7.76f, 21.07f); lineTo(11f, 17.83f); verticalLineTo(22f); horizontalLineToRelative(2f)
            verticalLineToRelative(-4.17f); lineTo(16.24f, 21.07f); lineTo(17.66f, 19.66f); lineTo(13f, 15f); verticalLineToRelative(-2f)
            horizontalLineToRelative(2f); lineTo(19.66f, 17.66f); lineTo(21.07f, 16.24f); lineTo(17.83f, 13f); horizontalLineTo(22f); verticalLineToRelative(-2f); close()
        }
    }

    val WbSunny: ImageVector by lazy {
        icon("WbSunny") {
            moveTo(6.76f, 4.84f); lineTo(4.96f, 3.05f); lineTo(3.55f, 4.46f); lineTo(5.34f, 6.25f); close()
            moveTo(4f, 10.5f); horizontalLineTo(1f); verticalLineToRelative(2f); horizontalLineToRelative(3f); verticalLineToRelative(-2f); close()
            moveTo(13f, 0.55f); horizontalLineToRelative(-2f); verticalLineTo(3.5f); horizontalLineToRelative(2f); verticalLineTo(0.55f); close()
            moveTo(20.45f, 4.46f); lineTo(19.04f, 3.05f); lineTo(17.25f, 4.84f); lineTo(18.66f, 6.25f); close()
            moveTo(17.24f, 18.16f); lineTo(19.03f, 19.96f); lineTo(20.44f, 18.55f); lineTo(18.64f, 16.76f); close()
            moveTo(20f, 10.5f); verticalLineToRelative(2f); horizontalLineToRelative(3f); verticalLineToRelative(-2f); horizontalLineToRelative(-3f); close()
            moveTo(12f, 5.5f); curveTo(8.69f, 5.5f, 6f, 8.19f, 6f, 11.5f); reflectiveCurveTo(8.69f, 17.5f, 12f, 17.5f)
            reflectiveCurveTo(18f, 14.81f, 18f, 11.5f); reflectiveCurveTo(15.31f, 5.5f, 12f, 5.5f); close()
            moveTo(11f, 22.45f); horizontalLineToRelative(2f); verticalLineTo(19.5f); horizontalLineToRelative(-2f); verticalLineToRelative(2.95f); close()
            moveTo(3.55f, 18.54f); lineTo(4.96f, 19.95f); lineTo(6.75f, 18.15f); lineTo(5.34f, 16.74f); close()
        }
    }

    val OpenInNew: ImageVector by lazy {
        icon("OpenInNew", autoMirror = true) {
            moveTo(19f, 19f); horizontalLineTo(5f); verticalLineTo(5f); horizontalLineToRelative(7f); verticalLineTo(3f)
            horizontalLineTo(5f); curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f); verticalLineToRelative(14f)
            curveTo(3f, 20.1f, 3.89f, 21f, 5f, 21f); horizontalLineToRelative(14f)
            curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineToRelative(-7f); horizontalLineToRelative(-2f); verticalLineToRelative(7f); close()
            moveTo(14f, 3f); verticalLineToRelative(2f); horizontalLineToRelative(3.59f); lineTo(7.76f, 14.83f)
            lineTo(9.17f, 16.24f); lineTo(19f, 6.41f); verticalLineTo(10f); horizontalLineToRelative(2f); verticalLineTo(3f); horizontalLineToRelative(-7f); close()
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            moveTo(5f, 20f); horizontalLineToRelative(14f); verticalLineToRelative(-2f); horizontalLineTo(5f); verticalLineToRelative(2f); close()
            moveTo(19f, 9f); horizontalLineToRelative(-4f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineToRelative(6f)
            horizontalLineTo(5f); lineTo(12f, 16f); lineTo(19f, 9f); close()
        }
    }

    val DeleteOutline: ImageVector by lazy {
        icon("DeleteOutline") {
            moveTo(6f, 19f); curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f); horizontalLineToRelative(8f)
            curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f); verticalLineTo(7f); horizontalLineTo(6f); verticalLineToRelative(12f); close()
            moveTo(8f, 9f); horizontalLineToRelative(8f); verticalLineToRelative(10f); horizontalLineTo(8f); verticalLineTo(9f); close()
            moveTo(15.5f, 4f); lineTo(14.5f, 3f); horizontalLineToRelative(-5f); lineTo(8.5f, 4f)
            horizontalLineTo(5f); verticalLineToRelative(2f); horizontalLineToRelative(14f); verticalLineTo(4f); horizontalLineToRelative(-3.5f); close()
        }
    }

    val DeleteSweep: ImageVector by lazy {
        icon("DeleteSweep") {
            moveTo(15f, 16f); horizontalLineToRelative(4f); verticalLineToRelative(2f); horizontalLineToRelative(-4f); close()
            moveTo(15f, 8f); horizontalLineToRelative(7f); verticalLineToRelative(2f); horizontalLineToRelative(-7f); close()
            moveTo(15f, 12f); horizontalLineToRelative(6f); verticalLineToRelative(2f); horizontalLineToRelative(-6f); close()
            moveTo(3f, 18f); curveTo(3f, 19.1f, 3.9f, 20f, 5f, 20f); horizontalLineToRelative(6f)
            curveTo(12.1f, 20f, 13f, 19.1f, 13f, 18f); verticalLineTo(8f); horizontalLineTo(3f); verticalLineToRelative(10f); close()
            moveTo(14f, 5f); horizontalLineToRelative(-3f); lineTo(10f, 4f); horizontalLineTo(6f); lineTo(5f, 5f)
            horizontalLineTo(2f); verticalLineToRelative(2f); horizontalLineToRelative(12f); close()
        }
    }

    val ContentCopy: ImageVector by lazy {
        icon("ContentCopy") {
            moveTo(16f, 1f); horizontalLineTo(4f); curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f); verticalLineToRelative(14f)
            horizontalLineToRelative(2f); verticalLineTo(3f); horizontalLineToRelative(12f); verticalLineTo(1f); close()
            moveTo(19f, 5f); horizontalLineTo(8f); curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f); verticalLineToRelative(14f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineToRelative(11f)
            curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f); verticalLineTo(7f); curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f); close()
            moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineToRelative(11f); verticalLineToRelative(14f); close()
        }
    }

    val Android: ImageVector by lazy {
        icon("Android") {
            moveTo(17.6f, 9.48f); lineTo(19.44f, 6.3f); curveTo(19.6f, 6.02f, 19.5f, 5.66f, 19.22f, 5.5f)
            curveTo(18.94f, 5.34f, 18.58f, 5.44f, 18.42f, 5.72f); lineTo(16.54f, 8.97f)
            curveTo(15.16f, 8.34f, 13.62f, 8f, 12f, 8f); reflectiveCurveTo(8.84f, 8.34f, 7.46f, 8.97f)
            lineTo(5.58f, 5.72f); curveTo(5.42f, 5.44f, 5.06f, 5.34f, 4.78f, 5.5f)
            curveTo(4.5f, 5.66f, 4.4f, 6.02f, 4.56f, 6.3f); lineTo(6.4f, 9.48f)
            curveTo(3.3f, 11.25f, 1.28f, 14.44f, 1f, 18f); horizontalLineToRelative(22f)
            curveTo(22.72f, 14.44f, 20.7f, 11.25f, 17.6f, 9.48f); close()
            moveTo(7f, 15.25f); curveTo(6.31f, 15.25f, 5.75f, 14.69f, 5.75f, 14f)
            reflectiveCurveTo(6.31f, 12.75f, 7f, 12.75f); reflectiveCurveTo(8.25f, 13.31f, 8.25f, 14f)
            reflectiveCurveTo(7.69f, 15.25f, 7f, 15.25f); close()
            moveTo(17f, 15.25f); curveTo(16.31f, 15.25f, 15.75f, 14.69f, 15.75f, 14f)
            reflectiveCurveTo(16.31f, 12.75f, 17f, 12.75f); reflectiveCurveTo(18.25f, 13.31f, 18.25f, 14f)
            reflectiveCurveTo(17.69f, 15.25f, 17f, 15.25f); close()
        }
    }

    val Language: ImageVector by lazy {
        icon("Language") {
            moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveTo(6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
            moveTo(18.92f, 8f); horizontalLineToRelative(-2.95f); curveTo(15.65f, 6.75f, 15.19f, 5.55f, 14.59f, 4.44f)
            curveTo(16.43f, 5.07f, 17.96f, 6.35f, 18.92f, 8f); close()
            moveTo(12f, 4.04f); curveTo(12.83f, 5.24f, 13.48f, 6.57f, 13.91f, 8f); horizontalLineToRelative(-3.82f)
            curveTo(10.52f, 6.57f, 11.17f, 5.24f, 12f, 4.04f); close()
            moveTo(4.26f, 14f); curveTo(4.1f, 13.36f, 4f, 12.69f, 4f, 12f); reflectiveCurveTo(4.1f, 10.64f, 4.26f, 10f)
            horizontalLineToRelative(3.38f); curveTo(7.56f, 10.66f, 7.5f, 11.32f, 7.5f, 12f); reflectiveCurveTo(7.56f, 13.34f, 7.64f, 14f); horizontalLineTo(4.26f); close()
            moveTo(5.08f, 16f); horizontalLineToRelative(2.95f); curveTo(8.35f, 17.25f, 8.81f, 18.45f, 9.41f, 19.56f)
            curveTo(7.57f, 18.93f, 6.04f, 17.66f, 5.08f, 16f); close()
            moveTo(8.03f, 8f); horizontalLineTo(5.08f); curveTo(6.04f, 6.34f, 7.57f, 5.07f, 9.41f, 4.44f)
            curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8f); close()
            moveTo(12f, 19.96f); curveTo(11.17f, 18.76f, 10.52f, 17.43f, 10.09f, 16f); horizontalLineToRelative(3.82f)
            curveTo(13.48f, 17.43f, 12.83f, 18.76f, 12f, 19.96f); close()
            moveTo(14.34f, 14f); horizontalLineTo(9.66f); curveTo(9.57f, 13.34f, 9.5f, 12.68f, 9.5f, 12f)
            reflectiveCurveTo(9.57f, 10.65f, 9.66f, 10f); horizontalLineToRelative(4.68f)
            curveTo(14.43f, 10.65f, 14.5f, 11.32f, 14.5f, 12f); reflectiveCurveTo(14.43f, 13.34f, 14.34f, 14f); close()
            moveTo(14.59f, 19.56f); curveTo(15.19f, 18.45f, 15.65f, 17.25f, 15.97f, 16f); horizontalLineToRelative(2.95f)
            curveTo(17.96f, 17.65f, 16.43f, 18.93f, 14.59f, 19.56f); close()
            moveTo(16.36f, 14f); curveTo(16.44f, 13.34f, 16.5f, 12.68f, 16.5f, 12f); reflectiveCurveTo(16.44f, 10.66f, 16.36f, 10f)
            horizontalLineToRelative(3.38f); curveTo(19.9f, 10.64f, 20f, 11.31f, 20f, 12f); reflectiveCurveTo(19.9f, 13.36f, 19.74f, 14f); horizontalLineToRelative(-3.38f); close()
        }
    }

    val LockOpen: ImageVector by lazy {
        icon("LockOpen") {
            moveTo(12f, 17f); curveTo(13.1f, 17f, 14f, 16.1f, 14f, 15f); reflectiveCurveTo(13.1f, 13f, 12f, 13f)
            reflectiveCurveTo(10f, 13.9f, 10f, 15f); reflectiveCurveTo(10.9f, 17f, 12f, 17f); close()
            moveTo(18f, 8f); horizontalLineToRelative(-1f); verticalLineTo(6f)
            curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f); reflectiveCurveTo(7f, 3.24f, 7f, 6f); horizontalLineToRelative(1.9f)
            curveTo(8.9f, 4.29f, 10.29f, 2.9f, 12f, 2.9f); reflectiveCurveTo(15.1f, 4.29f, 15.1f, 6f)
            verticalLineToRelative(2f); horizontalLineTo(6f); curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f); verticalLineToRelative(10f)
            curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineToRelative(12f)
            curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(10f); curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
            moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(10f); horizontalLineToRelative(12f); verticalLineToRelative(10f); close()
        }
    }

    val QueryStats: ImageVector by lazy {
        icon("QueryStats") {
            moveTo(19.88f, 18.47f); curveTo(20.32f, 17.75f, 20.58f, 16.91f, 20.58f, 16f)
            curveTo(20.58f, 13.42f, 18.49f, 11.33f, 15.91f, 11.33f); reflectiveCurveTo(11.24f, 13.42f, 11.24f, 16f)
            reflectiveCurveTo(13.33f, 20.67f, 15.91f, 20.67f); curveTo(16.82f, 20.67f, 17.66f, 20.41f, 18.38f, 19.97f)
            lineTo(21.41f, 23f); lineTo(22.91f, 21.5f); lineTo(19.88f, 18.47f); close()
            moveTo(15.91f, 18.67f); curveTo(14.44f, 18.67f, 13.24f, 17.47f, 13.24f, 16f)
            reflectiveCurveTo(14.44f, 13.33f, 15.91f, 13.33f); reflectiveCurveTo(18.58f, 14.53f, 18.58f, 16f)
            reflectiveCurveTo(17.38f, 18.67f, 15.91f, 18.67f); close()
            moveTo(3.5f, 18.49f); lineTo(2f, 16.99f); lineTo(9.5f, 9.48f); lineTo(13.5f, 13.48f)
            lineTo(20.59f, 5.51f); lineTo(22f, 6.92f); lineTo(13.5f, 16.48f); lineTo(9.5f, 12.48f); lineTo(3.5f, 18.49f); close()
        }
    }

    val AdminPanelSettings: ImageVector by lazy {
        icon("AdminPanelSettings") {
            moveTo(17f, 11f); curveTo(14.24f, 11f, 12f, 13.24f, 12f, 16f); reflectiveCurveTo(14.24f, 21f, 17f, 21f)
            reflectiveCurveTo(22f, 18.76f, 22f, 16f); reflectiveCurveTo(19.76f, 11f, 17f, 11f); close()
            moveTo(17f, 18f); curveTo(15.9f, 18f, 15f, 17.1f, 15f, 16f); reflectiveCurveTo(15.9f, 14f, 17f, 14f)
            reflectiveCurveTo(19f, 14.9f, 19f, 16f); reflectiveCurveTo(18.1f, 18f, 17f, 18f); close()
            moveTo(9f, 12f); curveTo(11.21f, 12f, 13f, 10.21f, 13f, 8f); reflectiveCurveTo(11.21f, 4f, 9f, 4f)
            reflectiveCurveTo(5f, 5.79f, 5f, 8f); reflectiveCurveTo(6.79f, 12f, 9f, 12f); close()
            moveTo(10.09f, 14.07f); curveTo(9.73f, 14.02f, 9.37f, 14f, 9f, 14f)
            curveTo(6.33f, 14f, 1f, 15.34f, 1f, 18f); verticalLineToRelative(2f); horizontalLineToRelative(9.51f)
            curveTo(10.18f, 19.04f, 10f, 18.04f, 10f, 17f); curveTo(10f, 15.95f, 10.03f, 14.98f, 10.09f, 14.07f); close()
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            moveTo(18f, 8f); horizontalLineToRelative(-1f); verticalLineTo(6f)
            curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f); reflectiveCurveTo(7f, 3.24f, 7f, 6f)
            verticalLineToRelative(2f); horizontalLineTo(6f); curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f)
            verticalLineToRelative(10f); curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineToRelative(12f)
            curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(10f); curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
            moveTo(12f, 17f); curveTo(10.9f, 17f, 10f, 16.1f, 10f, 15f)
            reflectiveCurveTo(10.9f, 13f, 12f, 13f); reflectiveCurveTo(14f, 13.9f, 14f, 15f)
            reflectiveCurveTo(13.1f, 17f, 12f, 17f); close()
            moveTo(15.1f, 8f); horizontalLineTo(8.9f); verticalLineTo(6f)
            curveTo(8.9f, 4.29f, 10.29f, 2.9f, 12f, 2.9f); reflectiveCurveTo(15.1f, 4.29f, 15.1f, 6f)
            verticalLineToRelative(2f); close()
        }
    }

    val ExitToApp: ImageVector by lazy {
        icon("ExitToApp", autoMirror = true) {
            moveTo(10.09f, 15.59f); lineTo(11.5f, 17f); lineTo(16.5f, 12f); lineTo(11.5f, 7f)
            lineTo(10.09f, 8.41f); lineTo(12.67f, 11f); horizontalLineTo(3f); verticalLineToRelative(2f)
            horizontalLineToRelative(9.67f); lineTo(10.09f, 15.59f); close()
            moveTo(19f, 3f); horizontalLineTo(5f); curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f)
            verticalLineToRelative(4f); horizontalLineToRelative(2f); verticalLineTo(5f); horizontalLineToRelative(14f)
            verticalLineToRelative(14f); horizontalLineTo(5f); verticalLineToRelative(-4f); horizontalLineTo(3f)
            verticalLineToRelative(4f); curveTo(3f, 20.1f, 3.89f, 21f, 5f, 21f); horizontalLineToRelative(14f)
            curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(5f); curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f); close()
        }
    }
}
