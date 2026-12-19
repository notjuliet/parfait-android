package social.parfait.android.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/**
 * Marks that aren't parfait's signs but stand for a place, as the iOS app draws them where a link leads there: Bluesky's
 * butterfly, parfait's own three bands in their disc, and PDSls's. Filled, and tinted where they're drawn, as the signs are.
 */
object Marks {
    private fun nodes(d: String) = PathParser().parsePathString(d).toNodes()

    val Bluesky: ImageVector by lazy {
        // Drawn on a larger grid of its own, as its maker drew it, set in the same square the signs take.
        ImageVector.Builder("bluesky", 24.dp, 24.dp, 608f, 608f).apply {
            group(translationX = 20f, translationY = 52f) {
                addPath(
                    nodes(
                        "M123.1 33.7C188.2 82.6 258.3 181.7 284 234.9C309.7 181.7 379.8 82.6 444.9 33.7C491.9 -1.6 568 -28.9 568 57.9" +
                            "C568 75.3 558.1 203.7 552.2 224.5C531.9 297 458.1 315.4 392.3 304.2C507.2 323.8 536.4 388.6 473.3 453.3" +
                            "C353.5 576.3 301.1 422.5 287.6 383C285.2 375.8 284 372.4 284 375.3C284 372.4 282.8 375.8 280.4 383" +
                            "C266.9 422.5 214.5 576.3 94.7 453.3C31.6 388.6 60.8 323.8 175.7 304.2C109.9 315.4 36.1 297 15.8 224.5" +
                            "C9.9 203.7 0 75.3 0 57.9C0 -28.9 76.1 -1.6 123.1 33.7Z",
                    ),
                    fill = SolidColor(Color.Black),
                )
            }
        }.build()
    }

    val Parfait: ImageVector by lazy {
        ImageVector.Builder("parfait", 24.dp, 24.dp, 24f, 24f).apply {
            group(clipPathData = nodes("M2.5 12A9.5 9.5 0 1 0 21.5 12A9.5 9.5 0 1 0 2.5 12Z")) {
                for (band in listOf("M2 2H22V8.6H2Z", "M2 10H22V14H2Z", "M2 15.4H22V22H2Z")) addPath(nodes(band), fill = SolidColor(Color.Black))
            }
        }.build()
    }

    val PDSls: ImageVector by lazy {
        ImageVector.Builder("pdsls", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                nodes(
                    "M14 1a3 3 0 0 1 2.348 4.868l2 3.203Q18.665 9 19 9a3 3 0 1 1-2.347 1.132l-2-3.203a3 3 0 0 1-1.304 0l-2.001 3.203" +
                        "c.408.513.652 1.162.652 1.868s-.244 1.356-.653 1.868l2.002 3.203Q13.664 17 14 17a3 3 0 1 1-2.347 1.132L9.65 14.929" +
                        "a3 3 0 0 1-1.302 0l-2.002 3.203a3 3 0 1 1-1.696-1.06l2.002-3.204A3 3 0 0 1 9.65 9.07l2.002-3.202A3 3 0 0 1 14 1",
                ),
                fill = SolidColor(Color.Black),
            )
        }.build()
    }
}
