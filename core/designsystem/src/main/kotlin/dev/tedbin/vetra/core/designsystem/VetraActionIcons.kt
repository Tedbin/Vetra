package dev.tedbin.vetra.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Extended self-contained 24dp Material-style icons for Vetra's M3E UI polish,
 * separated from [VetraIcons] to stay cleanly within the 450-line UI file guard.
 */
object VetraActionIcons {

    val Fingerprint: ImageVector by lazy {
        vector("Fingerprint") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17.81f, 4.47f)
                curveTo(17.73f, 4.47f, 17.65f, 4.45f, 17.58f, 4.41f)
                curveTo(15.66f, 3.42f, 14f, 3f, 12.01f, 3f)
                curveTo(10.02f, 3f, 8.15f, 3.47f, 6.44f, 4.41f)
                curveTo(6.2f, 4.54f, 5.9f, 4.45f, 5.76f, 4.21f)
                curveTo(5.63f, 3.97f, 5.72f, 3.66f, 5.96f, 3.53f)
                curveTo(7.82f, 2.5f, 9.86f, 2f, 12.01f, 2f)
                curveTo(14.16f, 2f, 16.01f, 2.47f, 18.04f, 3.52f)
                curveTo(18.29f, 3.65f, 18.38f, 3.95f, 18.25f, 4.2f)
                curveTo(18.16f, 4.37f, 17.99f, 4.47f, 17.81f, 4.47f)
                close()
                moveTo(12f, 7f)
                curveTo(8.69f, 7f, 6f, 9.69f, 6f, 13f)
                curveTo(6f, 16.31f, 7.5f, 19f, 9.5f, 20.5f)
                lineTo(10.7f, 18.9f)
                curveTo(9.1f, 17.7f, 8f, 15.6f, 8f, 13f)
                curveTo(8f, 10.79f, 9.79f, 9f, 12f, 9f)
                reflectiveCurveTo(16f, 10.79f, 16f, 13f)
                curveTo(16f, 15.4f, 15.2f, 17.4f, 13.8f, 18.9f)
                lineTo(15.2f, 20.3f)
                curveTo(17f, 18.4f, 18f, 15.9f, 18f, 13f)
                curveTo(18f, 9.69f, 15.31f, 7f, 12f, 7f)
                close()
                moveTo(12f, 11f)
                curveTo(10.9f, 11f, 10f, 11.9f, 10f, 13f)
                curveTo(10f, 15.2f, 10.9f, 17.1f, 12.3f, 18.4f)
                lineTo(13.7f, 17f)
                curveTo(12.6f, 16f, 12f, 14.6f, 12f, 13f)
                close()
            }
        }
    }

    val Edit: ImageVector by lazy {
        vector("Edit") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 17.25f); verticalLineTo(21f); horizontalLineTo(6.75f)
                lineTo(17.81f, 9.94f); lineTo(14.06f, 6.19f); lineTo(3f, 17.25f); close()
                moveTo(20.71f, 7.04f)
                curveTo(21.1f, 6.65f, 21.1f, 6.02f, 20.71f, 5.63f)
                lineTo(18.37f, 3.29f)
                curveTo(17.98f, 2.9f, 17.35f, 2.9f, 16.96f, 3.29f)
                lineTo(15.13f, 5.12f); lineTo(18.88f, 8.87f); lineTo(20.71f, 7.04f); close()
            }
        }
    }

    val Delete: ImageVector by lazy {
        vector("Delete") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 19f)
                curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f)
                horizontalLineTo(16f)
                curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f)
                verticalLineTo(7f); horizontalLineTo(6f); verticalLineTo(19f); close()
                moveTo(19f, 4f); horizontalLineTo(15.5f); lineTo(14.5f, 3f)
                horizontalLineTo(9.5f); lineTo(8.5f, 4f); horizontalLineTo(5f)
                verticalLineTo(6f); horizontalLineTo(19f); verticalLineTo(4f); close()
            }
        }
    }

    val CreditCard: ImageVector by lazy {
        vector("CreditCard") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 4f); horizontalLineTo(4f)
                curveTo(2.89f, 4f, 2.01f, 4.89f, 2.01f, 6f)
                lineTo(2f, 18f)
                curveTo(2f, 19.11f, 2.89f, 20f, 4f, 20f)
                horizontalLineTo(20f)
                curveTo(21.11f, 20f, 22f, 19.11f, 22f, 18f)
                verticalLineTo(6f)
                curveTo(22f, 4.89f, 21.11f, 4f, 20f, 4f); close()
                rect(4f, 12f, 20f, 18f)
                rect(4f, 6f, 20f, 8f)
            }
        }
    }

    val Badge: ImageVector by lazy {
        vector("Badge") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 4f); horizontalLineTo(4f)
                curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
                verticalLineTo(18f)
                curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
                horizontalLineTo(20f)
                curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
                verticalLineTo(6f)
                curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); close()
                moveTo(9f, 10f)
                curveTo(10.1f, 10f, 11f, 9.1f, 11f, 8f)
                reflectiveCurveTo(10.1f, 6f, 9f, 6f)
                reflectiveCurveTo(7f, 6.9f, 7f, 8f)
                reflectiveCurveTo(7.9f, 10f, 9f, 10f); close()
                moveTo(13f, 16f); horizontalLineTo(5f); verticalLineTo(15f)
                curveTo(5f, 13.34f, 7.67f, 12.5f, 9f, 12.5f)
                reflectiveCurveTo(13f, 13.34f, 13f, 15f)
                verticalLineTo(16f); close()
                rect(14f, 12f, 19f, 14f)
                rect(14f, 8f, 19f, 10f)
            }
        }
    }

    val Description: ImageVector by lazy {
        vector("Description") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(14f, 2f); horizontalLineTo(6f)
                curveTo(4.9f, 2f, 4f, 2.9f, 4f, 4f)
                verticalLineTo(20f)
                curveTo(4f, 21.1f, 4.89f, 22f, 5.99f, 22f)
                horizontalLineTo(18f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
                verticalLineTo(8f); lineTo(14f, 2f); close()
                rect(8f, 16f, 16f, 18f)
                rect(8f, 12f, 16f, 14f)
                moveTo(13f, 9f); verticalLineTo(3.5f); lineTo(18.5f, 9f); horizontalLineTo(13f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        vector("Visibility") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 4.5f)
                curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f)
                curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
                reflectiveCurveTo(21.27f, 16.39f, 23f, 12f)
                curveTo(21.27f, 7.61f, 17f, 4.5f, 12f, 4.5f); close()
                moveTo(12f, 17f)
                curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f)
                reflectiveCurveTo(9.24f, 7f, 12f, 7f)
                reflectiveCurveTo(17f, 9.24f, 17f, 12f)
                reflectiveCurveTo(14.76f, 17f, 12f, 17f); close()
                moveTo(12f, 9f)
                curveTo(10.34f, 9f, 9f, 10.34f, 9f, 12f)
                reflectiveCurveTo(10.34f, 15f, 12f, 15f)
                reflectiveCurveTo(15f, 13.66f, 15f, 12f)
                reflectiveCurveTo(13.66f, 9f, 12f, 9f); close()
            }
        }
    }

    val Sync: ImageVector by lazy {
        vector("Sync") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 4f); verticalLineTo(1f); lineTo(8f, 5f); lineTo(12f, 9f); verticalLineTo(6f)
                curveTo(15.31f, 6f, 18f, 8.69f, 18f, 12f)
                curveTo(18f, 13.01f, 17.75f, 13.97f, 17.3f, 14.8f)
                lineTo(18.76f, 16.26f)
                curveTo(19.54f, 15.03f, 20f, 13.57f, 20f, 12f)
                curveTo(20f, 7.58f, 16.42f, 4f, 12f, 4f); close()
                moveTo(12f, 18f)
                curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
                curveTo(6f, 10.99f, 6.25f, 10.03f, 6.7f, 9.2f)
                lineTo(5.24f, 7.74f)
                curveTo(4.46f, 8.97f, 4f, 10.43f, 4f, 12f)
                curveTo(4f, 16.42f, 7.58f, 20f, 12f, 20f)
                verticalLineTo(23f); lineTo(16f, 19f); lineTo(12f, 15f); verticalLineTo(18f); close()
            }
        }
    }

    val Download: ImageVector by lazy {
        vector("Download") {
            path(fill = SolidColor(Color.Black)) {
                rect(5f, 18f, 19f, 20f)
                moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f)
                horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(5f)
                lineTo(12f, 16f); lineTo(19f, 9f); close()
            }
        }
    }

    val Upload: ImageVector by lazy {
        vector("Upload") {
            path(fill = SolidColor(Color.Black)) {
                rect(5f, 18f, 19f, 20f)
                moveTo(9f, 16f); horizontalLineTo(15f); verticalLineTo(10f)
                horizontalLineTo(19f); lineTo(12f, 3f); lineTo(5f, 10f)
                horizontalLineTo(9f); verticalLineTo(16f); close()
            }
        }
    }

    val BugReport: ImageVector by lazy {
        vector("BugReport") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 8f); horizontalLineTo(17.19f)
                curveTo(16.74f, 7.22f, 16.12f, 6.55f, 15.37f, 6.04f)
                lineTo(17f, 4.41f); lineTo(15.59f, 3f); lineTo(13.42f, 5.17f)
                curveTo(12.96f, 5.06f, 12.49f, 5f, 12f, 5f)
                reflectiveCurveTo(11.04f, 5.06f, 10.59f, 5.17f)
                lineTo(8.41f, 3f); lineTo(7f, 4.41f); lineTo(8.62f, 6.04f)
                curveTo(7.88f, 6.55f, 7.26f, 7.22f, 6.81f, 8f)
                horizontalLineTo(4f); verticalLineTo(10f); horizontalLineTo(6.09f)
                curveTo(6.04f, 10.33f, 6f, 10.66f, 6f, 11f)
                verticalLineTo(12f); horizontalLineTo(4f); verticalLineTo(14f); horizontalLineTo(6f); verticalLineTo(15f)
                curveTo(6f, 15.34f, 6.04f, 15.67f, 6.09f, 16f)
                horizontalLineTo(4f); verticalLineTo(18f); horizontalLineTo(6.81f)
                curveTo(7.85f, 19.79f, 9.78f, 21f, 12f, 21f)
                reflectiveCurveTo(16.15f, 19.79f, 17.19f, 18f)
                horizontalLineTo(20f); verticalLineTo(16f); horizontalLineTo(17.91f)
                curveTo(17.96f, 15.67f, 18f, 15.34f, 18f, 15f)
                verticalLineTo(14f); horizontalLineTo(20f); verticalLineTo(12f); horizontalLineTo(18f); verticalLineTo(11f)
                curveTo(18f, 10.66f, 17.96f, 10.33f, 17.91f, 10f)
                horizontalLineTo(20f); verticalLineTo(8f); close()
                rect(10f, 14f, 14f, 16f)
                rect(10f, 10f, 14f, 12f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        vector("Tune") {
            path(fill = SolidColor(Color.Black)) {
                rect(3f, 17f, 9f, 19f)
                rect(3f, 5f, 13f, 7f)
                moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f)
                horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f)
                horizontalLineTo(13f); close()
                moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f)
                horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f)
                horizontalLineTo(7f); close()
                rect(11f, 11f, 21f, 13f)
                moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f)
                verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f)
                verticalLineTo(9f); close()
            }
        }
    }

    val Check: ImageVector by lazy {
        vector("Check") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 16.17f); lineTo(4.83f, 12f); lineTo(3.41f, 13.41f)
                lineTo(9f, 19f); lineTo(21f, 7f); lineTo(19.59f, 5.59f); close()
            }
        }
    }

    val Warning: ImageVector by lazy {
        vector("Warning") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(1f, 21f); horizontalLineTo(23f); lineTo(12f, 2f); lineTo(1f, 21f); close()
                rect(11f, 16f, 13f, 18f)
                rect(11f, 10f, 13f, 14f)
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        vector("VisibilityOff") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 7f); curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f)
                curveTo(17f, 12.65f, 16.87f, 13.26f, 16.64f, 13.83f)
                lineTo(19.56f, 16.75f); curveTo(21.07f, 15.49f, 22.27f, 13.86f, 23f, 12f)
                curveTo(21.27f, 7.61f, 17f, 4.5f, 12f, 4.5f)
                curveTo(10.6f, 4.5f, 9.26f, 4.75f, 8.02f, 5.2f)
                lineTo(10.17f, 7.35f); curveTo(10.74f, 7.13f, 11.35f, 7f, 12f, 7f); close()
                moveTo(2f, 4.27f); lineTo(4.28f, 6.55f); lineTo(4.74f, 7.01f)
                curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1f, 12f)
                curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
                curveTo(13.55f, 19.5f, 15.03f, 19.2f, 16.38f, 18.66f)
                lineTo(16.8f, 19.08f); lineTo(19.73f, 22f); lineTo(21f, 20.73f)
                lineTo(3.27f, 3f); lineTo(2f, 4.27f); close()
                moveTo(7.53f, 9.8f); lineTo(9.08f, 11.35f)
                curveTo(9.03f, 11.56f, 9f, 11.78f, 9f, 12f)
                curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
                curveTo(12.22f, 15f, 12.44f, 14.97f, 12.65f, 14.92f)
                lineTo(14.2f, 16.47f); curveTo(13.53f, 16.8f, 12.79f, 17f, 12f, 17f)
                curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f)
                curveTo(7f, 11.21f, 7.2f, 10.47f, 7.53f, 9.8f); close()
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        vector("MoreVert") {
            path(fill = SolidColor(Color.Black)) {
                rect(10.5f, 4.5f, 13.5f, 7.5f)
                rect(10.5f, 10.5f, 13.5f, 13.5f)
                rect(10.5f, 16.5f, 13.5f, 19.5f)
            }
        }
    }

    private fun PathBuilder.rect(left: Float, top: Float, right: Float, bottom: Float) {
        moveTo(left, top)
        horizontalLineTo(right)
        verticalLineTo(bottom)
        horizontalLineTo(left)
        close()
    }

    private inline fun vector(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()
}
