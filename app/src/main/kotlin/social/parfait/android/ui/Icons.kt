package social.parfait.android.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Made by tools/icons.py from the iOS app's icons: change those, and run it again, rather than this.

/**
 * The app's signs, as the web and the iOS app draw them: parfait's own, round and matched to its type, by the names
 * the iOS app uses for them, each made the first time it's drawn. Outlines with round ends and corners, a few filled,
 * all tinted where they're drawn.
 */
object Icons {
    private class Part(val d: String, val stroked: Boolean, val filled: Boolean, val width: Float)

    private fun icon(name: String, vararg parts: Part): ImageVector {
        val builder = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (part in parts) {
            builder.addPath(
                pathData = PathParser().parsePathString(part.d).toNodes(),
                fill = if (part.filled) SolidColor(Color.Black) else null,
                stroke = if (part.stroked) SolidColor(Color.Black) else null,
                strokeLineWidth = part.width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }

    /** `account` */
    val Account: ImageVector by lazy {
        icon(
            "account",
            Part("M 12 2.99 C 14.76 2.99 16.5 4.74 16.5 7.5 C 16.5 10.25 14.76 12 12 12 C 9.24 12 7.5 10.25 7.5 7.5 C 7.5 4.74 9.24 2.99 12 2.99 Z M 4.05 21.01 C 4.05 17.3 7.65 15.18 12 15.18 C 16.35 15.18 19.95 17.3 19.95 21.01", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `add` */
    val Add: ImageVector by lazy {
        icon(
            "add",
            Part("M 12 5 V 19 M 5 12 H 19", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `add-person` */
    val AddPerson: ImageVector by lazy {
        icon(
            "add-person",
            Part("M 9 4.34 C 11.35 4.34 12.83 5.83 12.83 8.17 C 12.83 10.52 11.35 12 9 12 C 6.66 12 5.17 10.52 5.17 8.17 C 5.17 5.83 6.66 4.34 9 4.34 M 2.24 19.66 C 2.24 16.5 5.31 14.7 9 14.7 C 12.69 14.7 15.76 16.5 15.76 19.66 M 19 7.25 V 12.75 M 16.25 10 H 21.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `add-picture` */
    val AddPicture: ImageVector by lazy {
        icon(
            "add-picture",
            Part("M 5.5 7 H 8 L 9.5 4.75 C 9.8 4.3 10.3 4 10.9 4 H 13.1 C 13.7 4 14.2 4.3 14.5 4.75 L 16 7 H 18.5 C 20.34 7 21.5 8.16 21.5 10 V 17 C 21.5 18.84 20.34 20 18.5 20 H 5.5 C 3.66 20 2.5 18.84 2.5 17 V 10 C 2.5 8.16 3.66 7 5.5 7 Z M 12 9.25 C 14.14 9.25 15.5 10.61 15.5 12.75 C 15.5 14.89 14.14 16.25 12 16.25 C 9.86 16.25 8.5 14.89 8.5 12.75 C 8.5 10.61 9.86 9.25 12 9.25 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `airplay` */
    val Airplay: ImageVector by lazy {
        icon(
            "airplay",
            Part("M 5 17 H 4 a 2 2 0 0 1 -2 -2 V 5 a 2 2 0 0 1 2 -2 h 16 a 2 2 0 0 1 2 2 v 10 a 2 2 0 0 1 -2 2 h -1", stroked = true, filled = false, width = 1.75f),
            Part("m 12 15 5 6 H 7 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `back` */
    val Back: ImageVector by lazy {
        icon(
            "back",
            Part("M 15.25 5.5 L 8.75 12 L 15.25 18.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `bell` */
    val Bell: ImageVector by lazy {
        icon(
            "bell",
            Part("M 3.25 17.04 H 20.75 C 19.63 16.35 18.89 15.29 18.89 13.86 V 10.14 C 18.89 5.6 16.22 2.73 12 2.73 C 7.78 2.73 5.11 5.6 5.11 10.14 V 13.86 C 5.11 15.29 4.37 16.35 3.25 17.04 Z M 9.88 20.21 C 10.41 20.9 11.15 21.27 12 21.27 C 12.85 21.27 13.59 20.9 14.12 20.21", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `bell-off` */
    val BellOff: ImageVector by lazy {
        icon(
            "bell-off",
            Part("M 3.25 17.04 H 12.79 M 19 14.75 C 18.93 14.47 18.89 14.17 18.89 13.86 V 10.14 C 18.89 5.6 16.22 2.73 12 2.73 C 10.47 2.73 9.14 3.1 8.07 3.81 M 5.14 9.39 C 5.12 9.63 5.11 9.89 5.11 10.14 V 13.86 C 5.11 15.29 4.37 16.35 3.25 17.04 M 9.88 20.21 C 10.41 20.9 11.15 21.27 12 21.27 C 12.85 21.27 13.59 20.9 14.12 20.21 M 3.5 3.5 L 20.5 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `block` */
    val Block: ImageVector by lazy {
        icon(
            "block",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 5.6 5.6 L 18.4 18.4", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `bold` */
    val Bold: ImageVector by lazy {
        icon(
            "bold",
            Part("M 6.5 12 H 13.5 C 15.8 12 17.5 13.6 17.5 16 C 17.5 18.4 15.8 20 13.5 20 H 6.5 V 4 H 12.5 C 14.6 4 16 5.5 16 8 C 16 10.5 14.6 12 12.5 12 M 7.75 5.25 H 12.5 C 13.9 5.25 14.75 6.3 14.75 8 C 14.75 9.7 13.9 10.75 12.5 10.75 H 7.75 M 7.75 13.25 H 13.5 C 15.1 13.25 16.25 14.35 16.25 16 C 16.25 17.65 15.1 18.75 13.5 18.75 H 7.75 M 7.75 5.25 V 18.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `bookmark` */
    val Bookmark: ImageVector by lazy {
        icon(
            "bookmark",
            Part("M 5 21.5 V 6.5 C 5 4.66 6.16 3.5 8 3.5 H 16 C 17.84 3.5 19 4.66 19 6.5 V 21.5 C 17 19.6 14.6 18.25 12 18.25 C 9.4 18.25 7 19.6 5 21.5 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `bookmark-filled` */
    val BookmarkFilled: ImageVector by lazy {
        icon(
            "bookmark-filled",
            Part("M 5 21.5 V 6.5 C 5 4.66 6.16 3.5 8 3.5 H 16 C 17.84 3.5 19 4.66 19 6.5 V 21.5 C 17 19.6 14.6 18.25 12 18.25 C 9.4 18.25 7 19.6 5 21.5 Z", stroked = true, filled = true, width = 1.75f),
        )
    }

    /** `camera` */
    val Camera: ImageVector by lazy {
        icon(
            "camera",
            Part("M 5.5 7 H 8 L 9.5 4.75 C 9.8 4.3 10.3 4 10.9 4 H 13.1 C 13.7 4 14.2 4.3 14.5 4.75 L 16 7 H 18.5 C 20.34 7 21.5 8.16 21.5 10 V 17 C 21.5 18.84 20.34 20 18.5 20 H 5.5 C 3.66 20 2.5 18.84 2.5 17 V 10 C 2.5 8.16 3.66 7 5.5 7 Z M 12 9.25 C 14.14 9.25 15.5 10.61 15.5 12.75 C 15.5 14.89 14.14 16.25 12 16.25 C 9.86 16.25 8.5 14.89 8.5 12.75 C 8.5 10.61 9.86 9.25 12 9.25 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `captions` */
    val Captions: ImageVector by lazy {
        icon(
            "captions",
            Part("M 5.5 4.5 H 18.5 C 20.34 4.5 21.5 5.66 21.5 7.5 V 16.5 C 21.5 18.34 20.34 19.5 18.5 19.5 H 5.5 C 3.66 19.5 2.5 18.34 2.5 16.5 V 7.5 C 2.5 5.66 3.66 4.5 5.5 4.5 Z M 7 9.75 H 9.5 M 12.5 9.75 H 17 M 7 14.25 H 11.5 M 14.5 14.25 H 17", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `chats` */
    val Chats: ImageVector by lazy {
        icon(
            "chats",
            Part("M 5.5 4.5 H 18.5 C 20.34 4.5 21.5 5.66 21.5 7.5 V 16.5 C 21.5 18.34 20.34 19.5 18.5 19.5 H 5.5 C 3.66 19.5 2.5 18.34 2.5 16.5 V 7.5 C 2.5 5.66 3.66 4.5 5.5 4.5 Z M 2.5 7.5 L 10.85 12.75 Q 12 13.5 13.15 12.75 L 21.5 7.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `clear` */
    val Clear: ImageVector by lazy {
        icon(
            "clear",
            Part("M 6 6 L 18 18 M 18 6 L 6 18", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `close` */
    val Close: ImageVector by lazy {
        icon(
            "close",
            Part("M 6 6 L 18 18 M 18 6 L 6 18", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `code` */
    val Code: ImageVector by lazy {
        icon(
            "code",
            Part("M 8.5 6.5 L 3 12 L 8.5 17.5 M 15.5 6.5 L 21 12 L 15.5 17.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `comment` */
    val Comment: ImageVector by lazy {
        icon(
            "comment",
            Part("M 2.46 12 C 2.46 6.48 6.16 2.99 12 2.99 C 17.84 2.99 21.54 6.48 21.54 12 C 21.54 17.52 17.84 21.01 12 21.01 H 2.46 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `compose` */
    val Compose: ImageVector by lazy {
        icon(
            "compose",
            Part("M 4.49 15.76 L 15.69 4.56 A 2.65 2.65 0 0 1 19.44 8.31 L 8.24 19.51 L 2.99 21.01 Z M 13.06 21.01 H 21.01", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `contact` */
    val Contact: ImageVector by lazy {
        icon(
            "contact",
            Part("M 7 3 H 17 C 18.84 3 20 4.16 20 6 V 18 C 20 19.84 18.84 21 17 21 H 7 C 5.16 21 4 19.84 4 18 V 6 C 4 4.16 5.16 3 7 3 Z M 12 6.75 C 13.53 6.75 14.5 7.72 14.5 9.25 C 14.5 10.78 13.53 11.75 12 11.75 C 10.47 11.75 9.5 10.78 9.5 9.25 C 9.5 7.72 10.47 6.75 12 6.75 Z M 7.75 17.75 C 7.75 15.9 9.6 14.75 12 14.75 C 14.4 14.75 16.25 15.9 16.25 17.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `content-warning` */
    val ContentWarning: ImageVector by lazy {
        icon(
            "content-warning",
            Part("M 12 2.75 C 14 4.35 16.6 5.25 19.5 5.25 V 12.25 C 19.5 16.75 16.6 19.65 12 21.25 C 7.4 19.65 4.5 16.75 4.5 12.25 V 5.25 C 7.4 5.25 10 4.35 12 2.75 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `copy` */
    val Copy: ImageVector by lazy {
        icon(
            "copy",
            Part("M 6 7.5 H 13.5 C 15.34 7.5 16.5 8.66 16.5 10.5 V 18 C 16.5 19.84 15.34 21 13.5 21 H 6 C 4.16 21 3 19.84 3 18 V 10.5 C 3 8.66 4.16 7.5 6 7.5 Z M 10.5 3 H 18 C 19.84 3 21 4.16 21 6 V 13.5 C 21 14.77 20.45 15.71 19.51 16.18 M 7.82 4.49 C 8.29 3.55 9.23 3 10.5 3", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `date` */
    val Date: ImageVector by lazy {
        icon(
            "date",
            Part("M 6 5 H 18 C 19.84 5 21 6.16 21 8 V 18 C 21 19.84 19.84 21 18 21 H 6 C 4.16 21 3 19.84 3 18 V 8 C 3 6.16 4.16 5 6 5 Z M 8 3 V 7 M 16 3 V 7 M 3 10.5 H 21", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `delete` */
    val Delete: ImageVector by lazy {
        icon(
            "delete",
            Part("M 4.1 6.21 H 19.9 M 9.37 6.21 V 4.36 C 9.37 3.64 9.96 3.05 10.68 3.05 H 13.32 C 14.04 3.05 14.63 3.64 14.63 4.36 V 6.21 M 5.15 6.21 L 6.21 18.85 C 6.31 20.11 7.16 20.95 8.42 20.95 H 15.58 C 16.84 20.95 17.69 20.11 17.79 18.85 L 18.85 6.21 M 9.89 10.42 V 16.74 M 14.11 10.42 V 16.74", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `delete-thread` */
    val DeleteThread: ImageVector by lazy {
        icon(
            "delete-thread",
            Part("M 4.1 6.21 H 19.9 M 9.37 6.21 V 4.36 C 9.37 3.64 9.96 3.05 10.68 3.05 H 13.32 C 14.04 3.05 14.63 3.64 14.63 4.36 V 6.21 M 5.15 6.21 L 6.21 18.85 C 6.31 20.11 7.16 20.95 8.42 20.95 H 15.58 C 16.84 20.95 17.69 20.11 17.79 18.85 L 18.85 6.21 M 9.89 10.42 V 16.74 M 14.11 10.42 V 16.74", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `detach` */
    val Detach: ImageVector by lazy {
        icon(
            "detach",
            Part("M 13.48 17.73 L 12.36 18.85 C 10.37 20.84 7.72 20.7 5.51 18.49 C 3.3 16.28 3.16 13.63 5.15 11.64 L 6.27 10.52 M 10.52 6.27 L 11.64 5.15 C 13.63 3.16 16.28 3.3 18.49 5.51 C 20.7 7.72 20.84 10.37 18.85 12.36 L 17.73 13.48 M 3.5 3.5 L 20.5 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `discover` */
    val Discover: ImageVector by lazy {
        icon(
            "discover",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 12 6.75 L 13.6 10.4 L 17.25 12 L 13.6 13.6 L 12 17.25 L 10.4 13.6 L 6.75 12 L 10.4 10.4 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `done` */
    val Done: ImageVector by lazy {
        icon(
            "done",
            Part("M 4.5 12.5 L 9.5 17.5 L 19.5 6.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `download` */
    val Download: ImageVector by lazy {
        icon(
            "download",
            Part("M 12 3.5 V 15 M 6.5 9.5 L 12 15 L 17.5 9.5 M 3.5 15 V 17.5 C 3.5 19.34 4.66 20.5 6.5 20.5 H 17.5 C 19.34 20.5 20.5 19.34 20.5 17.5 V 15", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `drafts` */
    val Drafts: ImageVector by lazy {
        icon(
            "drafts",
            Part("M 14 3 H 7.5 C 5.66 3 4.5 4.16 4.5 6 V 18 C 4.5 19.84 5.66 21 7.5 21 H 16.5 C 18.34 21 19.5 19.84 19.5 18 V 8.5 Z M 14 3 V 7 C 14 7.9 14.6 8.5 15.5 8.5 H 19.5 M 8.5 13 H 15.5 M 8.5 16.5 H 12.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `edit` */
    val Edit: ImageVector by lazy {
        icon(
            "edit",
            Part("M 4.15 15.73 L 16.56 3.31 A 2.92 2.92 0 0 1 20.69 7.44 L 8.27 19.85 L 2.46 21.54 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `emoji` */
    val Emoji: ImageVector by lazy {
        icon(
            "emoji",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 8.91 9.05 C 9.18 9.05 9.36 9.22 9.36 9.5 C 9.36 9.78 9.18 9.95 8.91 9.95 C 8.63 9.95 8.46 9.78 8.46 9.5 C 8.46 9.22 8.63 9.05 8.91 9.05 Z M 15.09 9.05 C 15.37 9.05 15.54 9.22 15.54 9.5 C 15.54 9.78 15.37 9.95 15.09 9.95 C 14.82 9.95 14.64 9.78 14.64 9.5 C 14.64 9.22 14.82 9.05 15.09 9.05 Z M 8.06 13.84 C 9.07 15.31 10.43 16.09 12 16.09 C 13.57 16.09 14.93 15.31 15.94 13.84", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `everyone` */
    val Everyone: ImageVector by lazy {
        icon(
            "everyone",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 12 3 C 14.3 3 15.75 6.49 15.75 12 C 15.75 17.51 14.3 21 12 21 C 9.7 21 8.25 17.51 8.25 12 C 8.25 6.49 9.7 3 12 3 Z M 3 12 H 21", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `expand` */
    val Expand: ImageVector by lazy {
        icon(
            "expand",
            Part("M 5.5 8.75 L 12 15.25 L 18.5 8.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `feed` */
    val Feed: ImageVector by lazy {
        icon(
            "feed",
            Part("M 7.4 20 L 10.6 4 M 13.4 20 L 16.6 4 M 5.6 9 H 19.6 M 4.4 15 H 18.4", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `filter` */
    val Filter: ImageVector by lazy {
        icon(
            "filter",
            Part("M 15 4 C 16.23 4 17 4.78 17 6 C 17 7.22 16.23 8 15 8 C 13.78 8 13 7.22 13 6 C 13 4.78 13.78 4 15 4 Z M 3.5 6 H 13 M 17 6 H 20.5 M 8.5 10 C 9.72 10 10.5 10.78 10.5 12 C 10.5 13.22 9.72 14 8.5 14 C 7.28 14 6.5 13.22 6.5 12 C 6.5 10.78 7.28 10 8.5 10 Z M 3.5 12 H 6.5 M 10.5 12 H 20.5 M 13.5 16 C 14.72 16 15.5 16.77 15.5 18 C 15.5 19.23 14.72 20 13.5 20 C 12.28 20 11.5 19.23 11.5 18 C 11.5 16.77 12.28 16 13.5 16 Z M 3.5 18 H 11.5 M 15.5 18 H 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `filters` */
    val Filters: ImageVector by lazy {
        icon(
            "filters",
            Part("M 15 4 C 16.23 4 17 4.78 17 6 C 17 7.22 16.23 8 15 8 C 13.78 8 13 7.22 13 6 C 13 4.78 13.78 4 15 4 Z M 3.5 6 H 13 M 17 6 H 20.5 M 8.5 10 C 9.72 10 10.5 10.78 10.5 12 C 10.5 13.22 9.72 14 8.5 14 C 7.28 14 6.5 13.22 6.5 12 C 6.5 10.78 7.28 10 8.5 10 Z M 3.5 12 H 6.5 M 10.5 12 H 20.5 M 13.5 16 C 14.72 16 15.5 16.77 15.5 18 C 15.5 19.23 14.72 20 13.5 20 C 12.28 20 11.5 19.23 11.5 18 C 11.5 16.77 12.28 16 13.5 16 Z M 3.5 18 H 11.5 M 15.5 18 H 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `followed` */
    val Followed: ImageVector by lazy {
        icon(
            "followed",
            Part("M 9 4.34 C 11.35 4.34 12.83 5.83 12.83 8.17 C 12.83 10.52 11.35 12 9 12 C 6.66 12 5.17 10.52 5.17 8.17 C 5.17 5.83 6.66 4.34 9 4.34 M 2.24 19.66 C 2.24 16.5 5.31 14.7 9 14.7 C 12.69 14.7 15.76 16.5 15.76 19.66 M 19 7.25 V 12.75 M 16.25 10 H 21.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `forward` */
    val Forward: ImageVector by lazy {
        icon(
            "forward",
            Part("M 8.75 5.5 L 15.25 12 L 8.75 18.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `gif` */
    val Gif: ImageVector by lazy {
        icon(
            "gif",
            Part("M 5.5 4.5 H 18.5 C 20.34 4.5 21.5 5.66 21.5 7.5 V 16.5 C 21.5 18.34 20.34 19.5 18.5 19.5 H 5.5 C 3.66 19.5 2.5 18.34 2.5 16.5 V 7.5 C 2.5 5.66 3.66 4.5 5.5 4.5 Z M 9.25 10 C 8.95 9.35 8.3 9 7.45 9 C 6.2 9 5.5 10.15 5.5 12 C 5.5 13.85 6.2 15 7.45 15 C 8.55 15 9.25 14.3 9.25 13.1 V 12.4 H 7.85 M 12.5 9 V 15 M 15.75 15 V 9 H 18.5 M 15.75 12 H 18", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `go` */
    val Go: ImageVector by lazy {
        icon(
            "go",
            Part("M 5 12 H 19 M 13.5 6.5 L 19 12 L 13.5 17.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `hide` */
    val Hide: ImageVector by lazy {
        icon(
            "hide",
            Part("M 2.5 12 C 4.5 7.8 8 5.5 12 5.5 C 16 5.5 19.5 7.8 21.5 12 C 19.5 16.2 16 18.5 12 18.5 C 8 18.5 4.5 16.2 2.5 12 Z M 4.75 4 L 20.75 20 M 14.52 13.77 C 14.02 14.55 13.14 15 12 15 C 10.16 15 9 13.84 9 12 C 9 10.86 9.45 9.98 10.23 9.48", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `history` */
    val History: ImageVector by lazy {
        icon(
            "history",
            Part("M 3.25 12 C 3.25 17.36 6.64 20.75 12 20.75 C 17.36 20.75 20.75 17.36 20.75 12 C 20.75 6.64 17.36 3.25 12 3.25 C 8.25 3.25 5.46 4.91 4.13 7.75 M 4.13 3.5 L 4.13 7.75 L 8.38 7.75 M 12 7 V 12 L 15.67 14.14", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `home` */
    val Home: ImageVector by lazy {
        icon(
            "home",
            Part("M 1.93 10.94 L 9.85 3.65 C 11.2 2.41 12.8 2.41 14.15 3.65 L 22.07 10.94 M 19.95 8.99 V 18.89 C 19.95 20.19 19.13 21.01 17.83 21.01 H 15.31 C 14.66 21.01 14.25 20.6 14.25 19.95 V 15.18 C 14.25 14.21 13.64 13.59 12.66 13.59 H 11.34 C 10.36 13.59 9.75 14.21 9.75 15.18 V 19.95 C 9.75 20.6 9.34 21.01 8.69 21.01 H 6.17 C 4.87 21.01 4.05 20.19 4.05 18.89 V 8.99", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `info` */
    val Info: ImageVector by lazy {
        icon(
            "info",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 12 7.15 C 12.37 7.15 12.6 7.38 12.6 7.75 C 12.6 8.12 12.37 8.35 12 8.35 C 11.63 8.35 11.4 8.12 11.4 7.75 C 11.4 7.38 11.63 7.15 12 7.15 Z M 12 11 V 16.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `italic` */
    val Italic: ImageVector by lazy {
        icon(
            "italic",
            Part("M 13.6 4 L 10.4 20 M 9.6 4 H 17.6 M 6.4 20 H 14.4", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `labels` */
    val Labels: ImageVector by lazy {
        icon(
            "labels",
            Part("M 3.08 4.12 V 10.53 C 3.08 11.37 3.39 12.11 4.02 12.73 L 11.27 19.98 C 12.53 21.24 14.31 21.24 15.57 19.98 L 19.98 15.57 C 21.24 14.31 21.24 12.53 19.98 11.27 L 12.73 4.02 C 12.11 3.39 11.37 3.08 10.53 3.08 H 4.12 C 3.5 3.08 3.08 3.5 3.08 4.12 Z M 7.8 6.91 C 8.35 6.91 8.69 7.25 8.69 7.8 C 8.69 8.35 8.35 8.69 7.8 8.69 C 7.25 8.69 6.91 8.35 6.91 7.8 C 6.91 7.25 7.25 6.91 7.8 6.91 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `language` */
    val Language: ImageVector by lazy {
        icon(
            "language",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 12 3 C 14.3 3 15.75 6.49 15.75 12 C 15.75 17.51 14.3 21 12 21 C 9.7 21 8.25 17.51 8.25 12 C 8.25 6.49 9.7 3 12 3 Z M 3 12 H 21", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `less-like-this` */
    val LessLikeThis: ImageVector by lazy {
        icon(
            "less-like-this",
            Part("M 7.5 13.5 V 3.5 M 7.5 13.5 L 11 20.25 C 12.6 20.25 13.75 19.1 13.6 17.5 L 13.25 14.5 H 18.25 C 19.9 14.5 20.95 13.1 20.55 11.5 L 19 5.5 C 18.6 4.2 17.6 3.5 16.3 3.5 H 5.5 C 4.12 3.5 3.5 4.12 3.5 5.5 V 11.5 C 3.5 12.88 4.12 13.5 5.5 13.5 H 7.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `like` */
    val Like: ImageVector by lazy {
        icon(
            "like",
            Part("M 12 20.75 C 9.03 18.89 2.19 14.76 2.19 8.93 C 2.19 5.75 4.47 3.25 7.39 3.25 C 9.51 3.25 11.21 4.58 12 6.43 C 12.79 4.58 14.49 3.25 16.61 3.25 C 19.53 3.25 21.8 5.75 21.8 8.93 C 21.8 14.76 14.97 18.89 12 20.75 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `like-filled` */
    val LikeFilled: ImageVector by lazy {
        icon(
            "like-filled",
            Part("M 12 20.75 C 9.03 18.89 2.19 14.76 2.19 8.93 C 2.19 5.75 4.47 3.25 7.39 3.25 C 9.51 3.25 11.21 4.58 12 6.43 C 12.79 4.58 14.49 3.25 16.61 3.25 C 19.53 3.25 21.8 5.75 21.8 8.93 C 21.8 14.76 14.97 18.89 12 20.75 Z", stroked = true, filled = true, width = 1.75f),
        )
    }

    /** `link` */
    val Link: ImageVector by lazy {
        icon(
            "link",
            Part("M 13.8 17.41 L 12.36 18.85 C 10.37 20.84 7.72 20.7 5.51 18.49 C 3.3 16.28 3.16 13.63 5.15 11.64 L 6.59 10.2 M 10.2 6.59 L 11.64 5.15 C 13.63 3.16 16.28 3.3 18.49 5.51 C 20.7 7.72 20.84 10.37 18.85 12.36 L 17.41 13.8 M 9.48 14.52 L 14.52 9.48", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `list` */
    val List: ImageVector by lazy {
        icon(
            "list",
            Part("M 4.2 5.55 C 4.48 5.55 4.65 5.72 4.65 6 C 4.65 6.28 4.48 6.45 4.2 6.45 C 3.92 6.45 3.75 6.28 3.75 6 C 3.75 5.72 3.92 5.55 4.2 5.55 Z M 4.2 11.55 C 4.48 11.55 4.65 11.72 4.65 12 C 4.65 12.28 4.48 12.45 4.2 12.45 C 3.92 12.45 3.75 12.28 3.75 12 C 3.75 11.72 3.92 11.55 4.2 11.55 Z M 4.2 17.55 C 4.48 17.55 4.65 17.72 4.65 18 C 4.65 18.28 4.48 18.45 4.2 18.45 C 3.92 18.45 3.75 18.28 3.75 18 C 3.75 17.72 3.92 17.55 4.2 17.55 Z M 8.7 6 H 20.25 M 8.7 12 H 20.25 M 8.7 18 H 20.25", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `make-default` */
    val MakeDefault: ImageVector by lazy {
        icon(
            "make-default",
            Part("M 4.5 12.5 L 9.5 17.5 L 19.5 6.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `mention` */
    val Mention: ImageVector by lazy {
        icon(
            "mention",
            Part("M 12 8.5 C 14.14 8.5 15.5 9.86 15.5 12 C 15.5 14.14 14.14 15.5 12 15.5 C 9.86 15.5 8.5 14.14 8.5 12 C 8.5 9.86 9.86 8.5 12 8.5 Z M 15.5 8.75 V 13.25 C 15.5 14.85 16.4 15.75 17.75 15.75 C 19.75 15.75 21 14.2 21 12 C 21 6.49 17.51 3 12 3 C 6.49 3 3 6.49 3 12 C 3 17.51 6.49 21 12 21 C 13.75 21 15.3 20.6 16.5 19.9", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `moderation` */
    val Moderation: ImageVector by lazy {
        icon(
            "moderation",
            Part("M 12 2.75 C 14 4.35 16.6 5.25 19.5 5.25 V 12.25 C 19.5 16.75 16.6 19.65 12 21.25 C 7.4 19.65 4.5 16.75 4.5 12.25 V 5.25 C 7.4 5.25 10 4.35 12 2.75 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `moderation-lists` */
    val ModerationLists: ImageVector by lazy {
        icon(
            "moderation-lists",
            Part("M 4.2 5.55 C 4.48 5.55 4.65 5.72 4.65 6 C 4.65 6.28 4.48 6.45 4.2 6.45 C 3.92 6.45 3.75 6.28 3.75 6 C 3.75 5.72 3.92 5.55 4.2 5.55 Z M 4.2 11.55 C 4.48 11.55 4.65 11.72 4.65 12 C 4.65 12.28 4.48 12.45 4.2 12.45 C 3.92 12.45 3.75 12.28 3.75 12 C 3.75 11.72 3.92 11.55 4.2 11.55 Z M 4.2 17.55 C 4.48 17.55 4.65 17.72 4.65 18 C 4.65 18.28 4.48 18.45 4.2 18.45 C 3.92 18.45 3.75 18.28 3.75 18 C 3.75 17.72 3.92 17.55 4.2 17.55 Z M 8.7 6 H 20.25 M 8.7 12 H 20.25 M 8.7 18 H 20.25", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `more` */
    val More: ImageVector by lazy {
        icon(
            "more",
            Part("M 3.653 12 A 0.927 0.927 0 1 0 5.507 12 A 0.927 0.927 0 1 0 3.653 12 Z", stroked = true, filled = false, width = 1.75f),
            Part("M 11.073 12 A 0.927 0.927 0 1 0 12.927 12 A 0.927 0.927 0 1 0 11.073 12 Z", stroked = true, filled = false, width = 1.75f),
            Part("M 18.493 12 A 0.927 0.927 0 1 0 20.347 12 A 0.927 0.927 0 1 0 18.493 12 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `more-like-this` */
    val MoreLikeThis: ImageVector by lazy {
        icon(
            "more-like-this",
            Part("M 7.5 10.5 V 20.5 M 7.5 10.5 L 11 3.75 C 12.6 3.75 13.75 4.9 13.6 6.5 L 13.25 9.5 H 18.25 C 19.9 9.5 20.95 10.9 20.55 12.5 L 19 18.5 C 18.6 19.8 17.6 20.5 16.3 20.5 H 5.5 C 4.12 20.5 3.5 19.88 3.5 18.5 V 12.5 C 3.5 11.12 4.12 10.5 5.5 10.5 H 7.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `mute` */
    val Mute: ImageVector by lazy {
        icon(
            "mute",
            Part("M 2.99 9.88 C 2.99 9.24 3.41 8.82 4.05 8.82 H 6.7 L 10.41 5.38 C 11.05 4.79 11.73 5.06 11.73 5.91 V 18.09 C 11.73 18.94 11.05 19.21 10.41 18.62 L 6.7 15.18 H 4.05 C 3.41 15.18 2.99 14.76 2.99 14.12 Z M 16.24 9.35 L 21.54 14.65 M 21.54 9.35 L 16.24 14.65", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `new-chat` */
    val NewChat: ImageVector by lazy {
        icon(
            "new-chat",
            Part("M 17.39 4.38 L 4.34 9.63 C 2.77 10.26 2.75 12.13 4.3 12.8 L 9.11 14.89 L 11.2 19.7 C 11.87 21.25 13.74 21.23 14.37 19.66 L 19.62 6.61 C 20.25 5.05 18.95 3.75 17.39 4.38 Z M 9.11 14.89 L 19.13 4.87", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `no-one` */
    val NoOne: ImageVector by lazy {
        icon(
            "no-one",
            Part("M 2.46 12 C 2.46 10.36 2.79 8.9 3.4 7.66 M 7.93 3.66 C 9.12 3.22 10.49 2.99 12 2.99 C 17.84 2.99 21.54 6.48 21.54 12 C 21.54 13.64 21.21 15.1 20.61 16.34 M 16.07 20.34 C 14.88 20.78 13.51 21.01 12 21.01 H 2.46 V 12 M 3.5 3.5 L 20.5 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `no-replies` */
    val NoReplies: ImageVector by lazy {
        icon(
            "no-replies",
            Part("M 2.46 12 C 2.46 10.36 2.79 8.9 3.4 7.66 M 7.93 3.66 C 9.12 3.22 10.49 2.99 12 2.99 C 17.84 2.99 21.54 6.48 21.54 12 C 21.54 13.64 21.21 15.1 20.61 16.34 M 16.07 20.34 C 14.88 20.78 13.51 21.01 12 21.01 H 2.46 V 12 M 3.5 3.5 L 20.5 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `nobody` */
    val Nobody: ImageVector by lazy {
        icon(
            "nobody",
            Part("M 2.46 12 C 2.46 10.36 2.79 8.9 3.4 7.66 M 7.93 3.66 C 9.12 3.22 10.49 2.99 12 2.99 C 17.84 2.99 21.54 6.48 21.54 12 C 21.54 13.64 21.21 15.1 20.61 16.34 M 16.07 20.34 C 14.88 20.78 13.51 21.01 12 21.01 H 2.46 V 12 M 3.5 3.5 L 20.5 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `notified` */
    val Notified: ImageVector by lazy {
        icon(
            "notified",
            Part("M 4.3 17.5 H 19.7 C 18.72 16.89 18.06 15.96 18.06 14.7 V 11.43 C 18.06 7.43 15.71 4.9 12 4.9 C 8.29 4.9 5.94 7.43 5.94 11.43 V 14.7 C 5.94 15.96 5.28 16.89 4.3 17.5 M 10.13 20.3 C 10.6 20.9 11.25 21.23 12 21.23 C 12.75 21.23 13.4 20.9 13.87 20.3 M 3.34 6.43 A 10 10 0 0 1 7 2.77 M 17 2.77 A 10 10 0 0 1 20.66 6.43", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `offline` */
    val Offline: ImageVector by lazy {
        icon(
            "offline",
            Part("M 7 18.5 H 14.25 M 20.56 16.32 C 20.84 15.77 21 15.15 21 14.5 C 21 12.4 19.4 10.7 17.4 10.5 C 16.8 7.6 14.6 5.5 11.75 5.5 C 11.14 5.5 10.55 5.59 10.01 5.75 M 6.05 10.3 C 6.03 10.43 6.01 10.56 6 10.7 C 4.3 11.2 3 12.7 3 14.6 C 3 16.8 4.8 18.5 7 18.5 M 3.5 3.5 L 20.5 20.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `open-elsewhere` */
    val OpenElsewhere: ImageVector by lazy {
        icon(
            "open-elsewhere",
            Part("M 7 17 L 17 7 M 8.5 7 H 17 V 15.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `outward` */
    val Outward: ImageVector by lazy {
        icon(
            "outward",
            Part("M 7 17 L 17 7 M 8.5 7 H 17 V 15.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `pause` */
    val Pause: ImageVector by lazy {
        icon(
            "pause",
            Part("M 6.5 4.25 H 8 C 8.77 4.25 9.25 4.73 9.25 5.5 V 18.5 C 9.25 19.27 8.77 19.75 8 19.75 H 6.5 C 5.73 19.75 5.25 19.27 5.25 18.5 V 5.5 C 5.25 4.73 5.73 4.25 6.5 4.25 Z M 16 4.25 H 17.5 C 18.27 4.25 18.75 4.73 18.75 5.5 V 18.5 C 18.75 19.27 18.27 19.75 17.5 19.75 H 16 C 15.23 19.75 14.75 19.27 14.75 18.5 V 5.5 C 14.75 4.73 15.23 4.25 16 4.25 Z", stroked = true, filled = true, width = 1.75f),
        )
    }

    /** `people` */
    val People: ImageVector by lazy {
        icon(
            "people",
            Part("M 9.25 4.34 C 11.6 4.34 13.08 5.83 13.08 8.17 C 13.08 10.52 11.6 12 9.25 12 C 6.91 12 5.42 10.52 5.42 8.17 C 5.42 5.83 6.91 4.34 9.25 4.34 M 2.49 19.66 C 2.49 16.5 5.56 14.7 9.25 14.7 C 12.94 14.7 16.01 16.5 16.01 19.66 M 15.04 4.35 C 17.22 4.47 18.58 5.92 18.58 8.17 C 18.58 10.42 17.22 11.87 15.04 11.99 M 17.39 15.04 C 19.8 15.7 21.51 17.3 21.51 19.66", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `person` */
    val Person: ImageVector by lazy {
        icon(
            "person",
            Part("M 12 2.99 C 14.76 2.99 16.5 4.74 16.5 7.5 C 16.5 10.25 14.76 12 12 12 C 9.24 12 7.5 10.25 7.5 7.5 C 7.5 4.74 9.24 2.99 12 2.99 Z M 4.05 21.01 C 4.05 17.3 7.65 15.18 12 15.18 C 16.35 15.18 19.95 17.3 19.95 21.01", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `picture` */
    val Picture: ImageVector by lazy {
        icon(
            "picture",
            Part("M 6 4 H 18 C 19.84 4 21 5.16 21 7 V 17 C 21 18.84 19.84 20 18 20 H 6 C 4.16 20 3 18.84 3 17 V 7 C 3 5.16 4.16 4 6 4 Z M 3.5 17 L 9 10.5 L 13.25 15 L 15.75 12.5 L 20.5 17.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `picture-missing` */
    val PictureMissing: ImageVector by lazy {
        icon(
            "picture-missing",
            Part("M 6 4 H 18 C 19.84 4 21 5.16 21 7 V 17 C 21 18.84 19.84 20 18 20 H 6 C 4.16 20 3 18.84 3 17 V 7 C 3 5.16 4.16 4 6 4 Z M 3.5 17 L 9 10.5 L 13.25 15 L 15.75 12.5 L 20.5 17.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `pictures` */
    val Pictures: ImageVector by lazy {
        icon(
            "pictures",
            Part("M 6 7.5 H 13.5 C 15.34 7.5 16.5 8.66 16.5 10.5 V 18 C 16.5 19.84 15.34 21 13.5 21 H 6 C 4.16 21 3 19.84 3 18 V 10.5 C 3 8.66 4.16 7.5 6 7.5 Z M 10.5 3 H 18 C 19.84 3 21 4.16 21 6 V 13.5 C 21 14.77 20.45 15.71 19.51 16.18 M 7.82 4.49 C 8.29 3.55 9.23 3 10.5 3 M 3.5 18.47 L 7.5 12.98 L 10.69 16.78 L 12.56 14.67 L 16 18.89", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `pin` */
    val Pin: ImageVector by lazy {
        icon(
            "pin",
            Part("M 8.08 3.82 H 15.92 M 9.48 3.82 V 9.42 L 5.56 13.62 V 15.58 H 18.44 V 13.62 L 14.52 9.42 V 3.82 M 12 15.58 V 21.18", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `pin-filled` */
    val PinFilled: ImageVector by lazy {
        icon(
            "pin-filled",
            Part("M 8.08 3.82 H 15.92 M 9.48 3.82 V 9.42 L 5.56 13.62 V 15.58 H 18.44 V 13.62 L 14.52 9.42 V 3.82 M 12 15.58 V 21.18", stroked = true, filled = true, width = 1.75f),
        )
    }

    /** `play` */
    val Play: ImageVector by lazy {
        icon(
            "play",
            Part("M 7.4 3.95 L 19.35 10.65 C 20.82 11.48 20.82 12.52 19.35 13.35 L 7.4 20.05 C 5.93 20.88 5 20.33 5 18.65 L 5 5.35 C 5 3.67 5.93 3.12 7.4 3.95 Z", stroked = true, filled = true, width = 1.75f),
        )
    }

    /** `quote` */
    val Quote: ImageVector by lazy {
        icon(
            "quote",
            Part("M 4.81 4.46 H 8.46 C 9.54 4.46 10.21 5.13 10.21 6.21 V 13.39 C 10.21 17.33 8.07 19.47 3.42 20.54 C 5.35 19.11 6.28 16.97 6.28 12.32 H 4.81 C 3.74 12.32 3.06 11.64 3.06 10.57 V 6.21 C 3.06 5.13 3.74 4.46 4.81 4.46 Z M 15.54 4.46 H 19.19 C 20.26 4.46 20.94 5.13 20.94 6.21 V 13.39 C 20.94 17.33 18.79 19.47 14.14 20.54 C 16.07 19.11 17 16.97 17 12.32 H 15.54 C 14.46 12.32 13.79 11.64 13.79 10.57 V 6.21 C 13.79 5.13 14.46 4.46 15.54 4.46 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `quote-mark` */
    val QuoteMark: ImageVector by lazy {
        icon(
            "quote-mark",
            Part("M 4.81 4.46 H 8.46 C 9.54 4.46 10.21 5.13 10.21 6.21 V 13.39 C 10.21 17.33 8.07 19.47 3.42 20.54 C 5.35 19.11 6.28 16.97 6.28 12.32 H 4.81 C 3.74 12.32 3.06 11.64 3.06 10.57 V 6.21 C 3.06 5.13 3.74 4.46 4.81 4.46 Z M 15.54 4.46 H 19.19 C 20.26 4.46 20.94 5.13 20.94 6.21 V 13.39 C 20.94 17.33 18.79 19.47 14.14 20.54 C 16.07 19.11 17 16.97 17 12.32 H 15.54 C 14.46 12.32 13.79 11.64 13.79 10.57 V 6.21 C 13.79 5.13 14.46 4.46 15.54 4.46 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `read` */
    val Read: ImageVector by lazy {
        icon(
            "read",
            Part("M 3 6 H 21 M 3 12 H 14.5 M 3 18 H 17.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `remove-person` */
    val RemovePerson: ImageVector by lazy {
        icon(
            "remove-person",
            Part("M 9 4.34 C 11.35 4.34 12.83 5.83 12.83 8.17 C 12.83 10.52 11.35 12 9 12 C 6.66 12 5.17 10.52 5.17 8.17 C 5.17 5.83 6.66 4.34 9 4.34 M 2.24 19.66 C 2.24 16.5 5.31 14.7 9 14.7 C 12.69 14.7 15.76 16.5 15.76 19.66 M 16.25 10 H 21.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `reorder` */
    val Reorder: ImageVector by lazy {
        icon(
            "reorder",
            Part("M 9 4.65 C 9.52 4.65 9.85 4.98 9.85 5.5 C 9.85 6.02 9.52 6.35 9 6.35 C 8.48 6.35 8.15 6.02 8.15 5.5 C 8.15 4.98 8.48 4.65 9 4.65 Z M 9 11.15 C 9.52 11.15 9.85 11.48 9.85 12 C 9.85 12.52 9.52 12.85 9 12.85 C 8.48 12.85 8.15 12.52 8.15 12 C 8.15 11.48 8.48 11.15 9 11.15 Z M 9 17.65 C 9.52 17.65 9.85 17.98 9.85 18.5 C 9.85 19.02 9.52 19.35 9 19.35 C 8.48 19.35 8.15 19.02 8.15 18.5 C 8.15 17.98 8.48 17.65 9 17.65 Z M 15 4.65 C 15.52 4.65 15.85 4.98 15.85 5.5 C 15.85 6.02 15.52 6.35 15 6.35 C 14.48 6.35 14.15 6.02 14.15 5.5 C 14.15 4.98 14.48 4.65 15 4.65 Z M 15 11.15 C 15.52 11.15 15.85 11.48 15.85 12 C 15.85 12.52 15.52 12.85 15 12.85 C 14.48 12.85 14.15 12.52 14.15 12 C 14.15 11.48 14.48 11.15 15 11.15 Z M 15 17.65 C 15.52 17.65 15.85 17.98 15.85 18.5 C 15.85 19.02 15.52 19.35 15 19.35 C 14.48 19.35 14.15 19.02 14.15 18.5 C 14.15 17.98 14.48 17.65 15 17.65 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `reply` */
    val Reply: ImageVector by lazy {
        icon(
            "reply",
            Part("M 9.25 6 L 3.75 11.5 L 9.25 17 M 3.75 11.5 H 14.75 C 18.12 11.5 20.25 13.63 20.25 17 V 18", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `report` */
    val Report: ImageVector by lazy {
        icon(
            "report",
            Part("M 5.4 20.7 V 4.2 M 5.4 4.2 C 7.4 3.2 9.4 3.2 11.9 4.2 C 14.4 5.2 16.4 5.2 19.4 4.2 V 13.7 C 16.4 14.7 14.4 14.7 11.9 13.7 C 9.4 12.7 7.4 12.7 5.4 13.7", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `repost` */
    val Repost: ImageVector by lazy {
        icon(
            "repost",
            Part("M 13.75 20.25 H 8.5 C 5.74 20.25 4 18.51 4 15.75 V 3.75 M 1 6.75 L 4 3.75 L 7 6.75 M 10.25 3.75 H 15.5 C 18.26 3.75 20 5.49 20 8.25 V 20.25 M 23 17.25 L 20 20.25 L 17 17.25", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `reset` */
    val Reset: ImageVector by lazy {
        icon(
            "reset",
            Part("M 3.25 12 C 3.25 17.36 6.64 20.75 12 20.75 C 17.36 20.75 20.75 17.36 20.75 12 C 20.75 6.64 17.36 3.25 12 3.25 C 8.25 3.25 5.46 4.91 4.13 7.75 M 4.13 3.5 L 4.13 7.75 L 8.38 7.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `retry` */
    val Retry: ImageVector by lazy {
        icon(
            "retry",
            Part("M 20.75 12 C 20.75 17.36 17.36 20.75 12 20.75 C 6.64 20.75 3.25 17.36 3.25 12 C 3.25 6.64 6.64 3.25 12 3.25 C 15.75 3.25 18.54 4.91 19.87 7.75 M 19.87 3.5 L 19.87 7.75 L 15.62 7.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `search` */
    val Search: ImageVector by lazy {
        icon(
            "search",
            Part("M 10.41 2.99 C 14.96 2.99 17.83 5.87 17.83 10.41 C 17.83 14.96 14.96 17.83 10.41 17.83 C 5.87 17.83 2.99 14.96 2.99 10.41 C 2.99 5.87 5.87 2.99 10.41 2.99 Z M 15.82 15.82 L 21.01 21.01", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-bookmarks` */
    val SectionBookmarks: ImageVector by lazy {
        icon(
            "section-bookmarks",
            Part("M 5 21.5 V 6.5 C 5 4.66 6.16 3.5 8 3.5 H 16 C 17.84 3.5 19 4.66 19 6.5 V 21.5 C 17 19.6 14.6 18.25 12 18.25 C 9.4 18.25 7 19.6 5 21.5 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-chats` */
    val SectionChats: ImageVector by lazy {
        icon(
            "section-chats",
            Part("M 2.5 14.6 C 2.5 10.68 5.18 8.2 9.4 8.2 C 13.62 8.2 16.3 10.68 16.3 14.6 C 16.3 18.52 13.62 21 9.4 21 H 2.5 V 14.6 Z M 8.37 6.33 C 9.41 4.23 11.62 3 14.6 3 C 18.82 3 21.5 5.48 21.5 9.4 V 15.8 H 18.15", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-feeds` */
    val SectionFeeds: ImageVector by lazy {
        icon(
            "section-feeds",
            Part("M 7.4 20 L 10.6 4 M 13.4 20 L 16.6 4 M 5.6 9 H 19.6 M 4.4 15 H 18.4", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-follows` */
    val SectionFollows: ImageVector by lazy {
        icon(
            "section-follows",
            Part("M 9 4.34 C 11.35 4.34 12.83 5.83 12.83 8.17 C 12.83 10.52 11.35 12 9 12 C 6.66 12 5.17 10.52 5.17 8.17 C 5.17 5.83 6.66 4.34 9 4.34 M 2.24 19.66 C 2.24 16.5 5.31 14.7 9 14.7 C 12.69 14.7 15.76 16.5 15.76 19.66 M 19 7.25 V 12.75 M 16.25 10 H 21.75", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-labels` */
    val SectionLabels: ImageVector by lazy {
        icon(
            "section-labels",
            Part("M 3.08 4.12 V 10.53 C 3.08 11.37 3.39 12.11 4.02 12.73 L 11.27 19.98 C 12.53 21.24 14.31 21.24 15.57 19.98 L 19.98 15.57 C 21.24 14.31 21.24 12.53 19.98 11.27 L 12.73 4.02 C 12.11 3.39 11.37 3.08 10.53 3.08 H 4.12 C 3.5 3.08 3.08 3.5 3.08 4.12 Z M 7.8 6.91 C 8.35 6.91 8.69 7.25 8.69 7.8 C 8.69 8.35 8.35 8.69 7.8 8.69 C 7.25 8.69 6.91 8.35 6.91 7.8 C 6.91 7.25 7.25 6.91 7.8 6.91 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-latest` */
    val SectionLatest: ImageVector by lazy {
        icon(
            "section-latest",
            Part("M 3.25 12 C 3.25 17.36 6.64 20.75 12 20.75 C 17.36 20.75 20.75 17.36 20.75 12 C 20.75 6.64 17.36 3.25 12 3.25 C 8.25 3.25 5.46 4.91 4.13 7.75 M 4.13 3.5 L 4.13 7.75 L 8.38 7.75 M 12 7 V 12 L 15.67 14.14", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-likes` */
    val SectionLikes: ImageVector by lazy {
        icon(
            "section-likes",
            Part("M 12 20.75 C 9.03 18.89 2.19 14.76 2.19 8.93 C 2.19 5.75 4.47 3.25 7.39 3.25 C 9.51 3.25 11.21 4.58 12 6.43 C 12.79 4.58 14.49 3.25 16.61 3.25 C 19.53 3.25 21.8 5.75 21.8 8.93 C 21.8 14.76 14.97 18.89 12 20.75 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-lists` */
    val SectionLists: ImageVector by lazy {
        icon(
            "section-lists",
            Part("M 4.2 5.55 C 4.48 5.55 4.65 5.72 4.65 6 C 4.65 6.28 4.48 6.45 4.2 6.45 C 3.92 6.45 3.75 6.28 3.75 6 C 3.75 5.72 3.92 5.55 4.2 5.55 Z M 4.2 11.55 C 4.48 11.55 4.65 11.72 4.65 12 C 4.65 12.28 4.48 12.45 4.2 12.45 C 3.92 12.45 3.75 12.28 3.75 12 C 3.75 11.72 3.92 11.55 4.2 11.55 Z M 4.2 17.55 C 4.48 17.55 4.65 17.72 4.65 18 C 4.65 18.28 4.48 18.45 4.2 18.45 C 3.92 18.45 3.75 18.28 3.75 18 C 3.75 17.72 3.92 17.55 4.2 17.55 Z M 8.7 6 H 20.25 M 8.7 12 H 20.25 M 8.7 18 H 20.25", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-media` */
    val SectionMedia: ImageVector by lazy {
        icon(
            "section-media",
            Part("M 6 7.5 H 13.5 C 15.34 7.5 16.5 8.66 16.5 10.5 V 18 C 16.5 19.84 15.34 21 13.5 21 H 6 C 4.16 21 3 19.84 3 18 V 10.5 C 3 8.66 4.16 7.5 6 7.5 Z M 10.5 3 H 18 C 19.84 3 21 4.16 21 6 V 13.5 C 21 14.77 20.45 15.71 19.51 16.18 M 7.82 4.49 C 8.29 3.55 9.23 3 10.5 3 M 3.5 18.47 L 7.5 12.98 L 10.69 16.78 L 12.56 14.67 L 16 18.89", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-moderated` */
    val SectionModerated: ImageVector by lazy {
        icon(
            "section-moderated",
            Part("M 12 2.75 C 14 4.35 16.6 5.25 19.5 5.25 V 12.25 C 19.5 16.75 16.6 19.65 12 21.25 C 7.4 19.65 4.5 16.75 4.5 12.25 V 5.25 C 7.4 5.25 10 4.35 12 2.75 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-notifications` */
    val SectionNotifications: ImageVector by lazy {
        icon(
            "section-notifications",
            Part("M 3.25 17.04 H 20.75 C 19.63 16.35 18.89 15.29 18.89 13.86 V 10.14 C 18.89 5.6 16.22 2.73 12 2.73 C 7.78 2.73 5.11 5.6 5.11 10.14 V 13.86 C 5.11 15.29 4.37 16.35 3.25 17.04 Z M 9.88 20.21 C 10.41 20.9 11.15 21.27 12 21.27 C 12.85 21.27 13.59 20.9 14.12 20.21", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-people` */
    val SectionPeople: ImageVector by lazy {
        icon(
            "section-people",
            Part("M 9.25 4.34 C 11.6 4.34 13.08 5.83 13.08 8.17 C 13.08 10.52 11.6 12 9.25 12 C 6.91 12 5.42 10.52 5.42 8.17 C 5.42 5.83 6.91 4.34 9.25 4.34 M 2.49 19.66 C 2.49 16.5 5.56 14.7 9.25 14.7 C 12.94 14.7 16.01 16.5 16.01 19.66 M 15.04 4.35 C 17.22 4.47 18.58 5.92 18.58 8.17 C 18.58 10.42 17.22 11.87 15.04 11.99 M 17.39 15.04 C 19.8 15.7 21.51 17.3 21.51 19.66", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-posts` */
    val SectionPosts: ImageVector by lazy {
        icon(
            "section-posts",
            Part("M 6 3.5 H 18 C 19.84 3.5 21 4.66 21 6.5 V 17.5 C 21 19.34 19.84 20.5 18 20.5 H 3 V 6.5 C 3 4.66 4.16 3.5 6 3.5 Z M 7.5 9.5 H 16.5 M 7.5 14.5 H 13", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-quotes` */
    val SectionQuotes: ImageVector by lazy {
        icon(
            "section-quotes",
            Part("M 4.81 4.46 H 8.46 C 9.54 4.46 10.21 5.13 10.21 6.21 V 13.39 C 10.21 17.33 8.07 19.47 3.42 20.54 C 5.35 19.11 6.28 16.97 6.28 12.32 H 4.81 C 3.74 12.32 3.06 11.64 3.06 10.57 V 6.21 C 3.06 5.13 3.74 4.46 4.81 4.46 Z M 15.54 4.46 H 19.19 C 20.26 4.46 20.94 5.13 20.94 6.21 V 13.39 C 20.94 17.33 18.79 19.47 14.14 20.54 C 16.07 19.11 17 16.97 17 12.32 H 15.54 C 14.46 12.32 13.79 11.64 13.79 10.57 V 6.21 C 13.79 5.13 14.46 4.46 15.54 4.46 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-replies` */
    val SectionReplies: ImageVector by lazy {
        icon(
            "section-replies",
            Part("M 2.46 12 C 2.46 6.48 6.16 2.99 12 2.99 C 17.84 2.99 21.54 6.48 21.54 12 C 21.54 17.52 17.84 21.01 12 21.01 H 2.46 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-reports` */
    val SectionReports: ImageVector by lazy {
        icon(
            "section-reports",
            Part("M 5.4 20.7 V 4.2 M 5.4 4.2 C 7.4 3.2 9.4 3.2 11.9 4.2 C 14.4 5.2 16.4 5.2 19.4 4.2 V 13.7 C 16.4 14.7 14.4 14.7 11.9 13.7 C 9.4 12.7 7.4 12.7 5.4 13.7", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-reposts` */
    val SectionReposts: ImageVector by lazy {
        icon(
            "section-reposts",
            Part("M 13.75 20.25 H 8.5 C 5.74 20.25 4 18.51 4 15.75 V 3.75 M 1 6.75 L 4 3.75 L 7 6.75 M 10.25 3.75 H 15.5 C 18.26 3.75 20 5.49 20 8.25 V 20.25 M 23 17.25 L 20 20.25 L 17 17.25", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-requests` */
    val SectionRequests: ImageVector by lazy {
        icon(
            "section-requests",
            Part("M 3 12.5 L 5.77 5.97 C 6.16 5.07 7.02 4.5 8 4.5 H 16 C 16.98 4.5 17.84 5.07 18.23 5.97 L 21 12.5 V 17 C 21 18.84 19.84 20 18 20 H 6 C 4.16 20 3 18.84 3 17 V 12.5 Z M 3 12.5 H 7 C 9.25 12.5 9.25 15.25 12 15.25 C 14.75 15.25 14.75 12.5 17 12.5 H 21", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-settings` */
    val SectionSettings: ImageVector by lazy {
        icon(
            "section-settings",
            Part("M 18.15 12 C 18.15 12.16 18.16 12.31 18.2 12.47 C 18.23 12.62 18.27 12.78 18.37 12.96 C 18.45 13.13 18.4 13.27 18.74 13.54 C 19.08 13.81 20.08 14.28 20.39 14.59 C 20.69 14.89 20.59 15.13 20.61 15.38 C 20.63 15.64 20.59 15.88 20.53 16.11 C 20.48 16.35 20.39 16.57 20.26 16.77 C 20.14 16.97 19.99 17.17 19.82 17.33 C 19.65 17.5 19.46 17.66 19.23 17.77 C 19 17.87 18.85 18.08 18.43 17.97 C 18.01 17.85 17.11 17.23 16.71 17.07 C 16.3 16.91 16.22 17.02 16.02 17.04 C 15.82 17.05 15.66 17.09 15.5 17.14 C 15.35 17.18 15.21 17.25 15.07 17.32 C 14.94 17.41 14.82 17.49 14.69 17.6 C 14.58 17.71 14.46 17.83 14.35 18 C 14.25 18.16 14.11 18.18 14.04 18.6 C 13.97 19.04 14.07 20.13 13.95 20.55 C 13.84 20.98 13.59 21 13.38 21.15 C 13.17 21.3 12.93 21.38 12.71 21.45 C 12.48 21.51 12.23 21.54 12 21.54 C 11.77 21.54 11.52 21.51 11.29 21.45 C 11.07 21.38 10.83 21.3 10.62 21.15 C 10.41 21 10.16 20.98 10.05 20.55 C 9.93 20.13 10.03 19.04 9.96 18.6 C 9.89 18.18 9.75 18.16 9.65 18 C 9.54 17.83 9.42 17.71 9.31 17.6 C 9.18 17.49 9.06 17.41 8.93 17.32 C 8.79 17.25 8.65 17.18 8.5 17.14 C 8.34 17.09 8.18 17.05 7.98 17.04 C 7.78 17.02 7.7 16.91 7.29 17.07 C 6.89 17.23 5.99 17.85 5.57 17.97 C 5.15 18.08 5 17.87 4.77 17.77 C 4.54 17.66 4.35 17.5 4.18 17.33 C 4.01 17.17 3.86 16.97 3.74 16.77 C 3.62 16.57 3.52 16.35 3.47 16.11 C 3.41 15.88 3.37 15.64 3.39 15.38 C 3.41 15.13 3.31 14.89 3.62 14.59 C 3.92 14.28 4.92 13.81 5.26 13.54 C 5.6 13.27 5.54 13.13 5.63 12.96 C 5.72 12.78 5.77 12.62 5.8 12.47 C 5.84 12.31 5.85 12.16 5.85 12 C 5.85 11.84 5.84 11.69 5.8 11.53 C 5.77 11.38 5.72 11.22 5.63 11.04 C 5.54 10.87 5.6 10.73 5.26 10.46 C 4.92 10.19 3.92 9.72 3.62 9.41 C 3.31 9.11 3.41 8.87 3.39 8.62 C 3.37 8.36 3.41 8.12 3.47 7.89 C 3.52 7.65 3.62 7.43 3.74 7.23 C 3.86 7.03 4.01 6.83 4.18 6.67 C 4.35 6.5 4.54 6.34 4.77 6.23 C 5 6.13 5.15 5.92 5.57 6.03 C 5.99 6.15 6.89 6.77 7.29 6.93 C 7.7 7.09 7.78 6.98 7.98 6.96 C 8.18 6.95 8.34 6.91 8.5 6.86 C 8.65 6.82 8.79 6.75 8.93 6.68 C 9.06 6.59 9.18 6.51 9.31 6.4 C 9.42 6.29 9.54 6.17 9.65 6 C 9.75 5.84 9.89 5.82 9.96 5.4 C 10.03 4.96 9.93 3.87 10.05 3.45 C 10.16 3.02 10.41 3 10.62 2.85 C 10.83 2.7 11.07 2.62 11.29 2.56 C 11.52 2.49 11.77 2.46 12 2.46 C 12.23 2.46 12.48 2.49 12.71 2.56 C 12.93 2.62 13.17 2.7 13.38 2.85 C 13.59 3 13.84 3.02 13.95 3.45 C 14.07 3.87 13.97 4.96 14.04 5.4 C 14.11 5.82 14.25 5.84 14.35 6 C 14.46 6.17 14.58 6.29 14.69 6.4 C 14.82 6.51 14.94 6.59 15.07 6.68 C 15.21 6.75 15.35 6.82 15.5 6.86 C 15.66 6.91 15.82 6.95 16.02 6.96 C 16.22 6.98 16.3 7.09 16.71 6.93 C 17.11 6.77 18.01 6.15 18.43 6.03 C 18.85 5.92 19 6.13 19.23 6.23 C 19.46 6.34 19.65 6.5 19.82 6.67 C 19.99 6.83 20.14 7.03 20.26 7.23 C 20.39 7.43 20.48 7.65 20.53 7.89 C 20.59 8.12 20.63 8.36 20.61 8.62 C 20.59 8.87 20.69 9.11 20.39 9.41 C 20.08 9.72 19.08 10.19 18.74 10.46 C 18.4 10.73 18.45 10.87 18.37 11.04 C 18.27 11.22 18.23 11.38 18.2 11.53 C 18.16 11.69 18.15 11.84 18.15 12 Z M 12 9.35 C 13.62 9.35 14.65 10.38 14.65 12 C 14.65 13.62 13.62 14.65 12 14.65 C 10.38 14.65 9.35 13.62 9.35 12 C 9.35 10.38 10.38 9.35 12 9.35 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-starter-packs` */
    val SectionStarterPacks: ImageVector by lazy {
        icon(
            "section-starter-packs",
            Part("M 6.8 7.58 H 17.2 C 19.11 7.58 20.32 8.79 20.32 10.7 V 17.46 C 20.32 19.37 19.11 20.58 17.2 20.58 H 6.8 C 4.89 20.58 3.68 19.37 3.68 17.46 V 10.7 C 3.68 8.79 4.89 7.58 6.8 7.58 Z M 3.68 11.74 H 20.32 M 12 7.58 V 20.58 M 12 7.58 C 10.96 5.08 9.5 3.42 8.1 3.42 C 7.01 3.42 6.28 4.15 6.28 5.24 C 6.28 6.75 8.1 7.58 12 7.58 M 12 7.58 C 13.04 5.08 14.5 3.42 15.9 3.42 C 16.99 3.42 17.72 4.15 17.72 5.24 C 17.72 6.75 15.9 7.58 12 7.58", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `section-top` */
    val SectionTop: ImageVector by lazy {
        icon(
            "section-top",
            Part("M 3 17 L 9 11 L 13 15 L 21 7 M 15.5 7 H 21 V 12.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `send` */
    val Send: ImageVector by lazy {
        icon(
            "send",
            Part("M 17.39 4.38 L 4.34 9.63 C 2.77 10.26 2.75 12.13 4.3 12.8 L 9.11 14.89 L 11.2 19.7 C 11.87 21.25 13.74 21.23 14.37 19.66 L 19.62 6.61 C 20.25 5.05 18.95 3.75 17.39 4.38 Z M 9.11 14.89 L 19.13 4.87", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `send-up` */
    val SendUp: ImageVector by lazy {
        icon(
            "send-up",
            Part("M 12 19 V 5 M 6.5 10.5 L 12 5 L 17.5 10.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `settings` */
    val Settings: ImageVector by lazy {
        icon(
            "settings",
            Part("M 18.15 12 C 18.15 12.16 18.16 12.31 18.2 12.47 C 18.23 12.62 18.27 12.78 18.37 12.96 C 18.45 13.13 18.4 13.27 18.74 13.54 C 19.08 13.81 20.08 14.28 20.39 14.59 C 20.69 14.89 20.59 15.13 20.61 15.38 C 20.63 15.64 20.59 15.88 20.53 16.11 C 20.48 16.35 20.39 16.57 20.26 16.77 C 20.14 16.97 19.99 17.17 19.82 17.33 C 19.65 17.5 19.46 17.66 19.23 17.77 C 19 17.87 18.85 18.08 18.43 17.97 C 18.01 17.85 17.11 17.23 16.71 17.07 C 16.3 16.91 16.22 17.02 16.02 17.04 C 15.82 17.05 15.66 17.09 15.5 17.14 C 15.35 17.18 15.21 17.25 15.07 17.32 C 14.94 17.41 14.82 17.49 14.69 17.6 C 14.58 17.71 14.46 17.83 14.35 18 C 14.25 18.16 14.11 18.18 14.04 18.6 C 13.97 19.04 14.07 20.13 13.95 20.55 C 13.84 20.98 13.59 21 13.38 21.15 C 13.17 21.3 12.93 21.38 12.71 21.45 C 12.48 21.51 12.23 21.54 12 21.54 C 11.77 21.54 11.52 21.51 11.29 21.45 C 11.07 21.38 10.83 21.3 10.62 21.15 C 10.41 21 10.16 20.98 10.05 20.55 C 9.93 20.13 10.03 19.04 9.96 18.6 C 9.89 18.18 9.75 18.16 9.65 18 C 9.54 17.83 9.42 17.71 9.31 17.6 C 9.18 17.49 9.06 17.41 8.93 17.32 C 8.79 17.25 8.65 17.18 8.5 17.14 C 8.34 17.09 8.18 17.05 7.98 17.04 C 7.78 17.02 7.7 16.91 7.29 17.07 C 6.89 17.23 5.99 17.85 5.57 17.97 C 5.15 18.08 5 17.87 4.77 17.77 C 4.54 17.66 4.35 17.5 4.18 17.33 C 4.01 17.17 3.86 16.97 3.74 16.77 C 3.62 16.57 3.52 16.35 3.47 16.11 C 3.41 15.88 3.37 15.64 3.39 15.38 C 3.41 15.13 3.31 14.89 3.62 14.59 C 3.92 14.28 4.92 13.81 5.26 13.54 C 5.6 13.27 5.54 13.13 5.63 12.96 C 5.72 12.78 5.77 12.62 5.8 12.47 C 5.84 12.31 5.85 12.16 5.85 12 C 5.85 11.84 5.84 11.69 5.8 11.53 C 5.77 11.38 5.72 11.22 5.63 11.04 C 5.54 10.87 5.6 10.73 5.26 10.46 C 4.92 10.19 3.92 9.72 3.62 9.41 C 3.31 9.11 3.41 8.87 3.39 8.62 C 3.37 8.36 3.41 8.12 3.47 7.89 C 3.52 7.65 3.62 7.43 3.74 7.23 C 3.86 7.03 4.01 6.83 4.18 6.67 C 4.35 6.5 4.54 6.34 4.77 6.23 C 5 6.13 5.15 5.92 5.57 6.03 C 5.99 6.15 6.89 6.77 7.29 6.93 C 7.7 7.09 7.78 6.98 7.98 6.96 C 8.18 6.95 8.34 6.91 8.5 6.86 C 8.65 6.82 8.79 6.75 8.93 6.68 C 9.06 6.59 9.18 6.51 9.31 6.4 C 9.42 6.29 9.54 6.17 9.65 6 C 9.75 5.84 9.89 5.82 9.96 5.4 C 10.03 4.96 9.93 3.87 10.05 3.45 C 10.16 3.02 10.41 3 10.62 2.85 C 10.83 2.7 11.07 2.62 11.29 2.56 C 11.52 2.49 11.77 2.46 12 2.46 C 12.23 2.46 12.48 2.49 12.71 2.56 C 12.93 2.62 13.17 2.7 13.38 2.85 C 13.59 3 13.84 3.02 13.95 3.45 C 14.07 3.87 13.97 4.96 14.04 5.4 C 14.11 5.82 14.25 5.84 14.35 6 C 14.46 6.17 14.58 6.29 14.69 6.4 C 14.82 6.51 14.94 6.59 15.07 6.68 C 15.21 6.75 15.35 6.82 15.5 6.86 C 15.66 6.91 15.82 6.95 16.02 6.96 C 16.22 6.98 16.3 7.09 16.71 6.93 C 17.11 6.77 18.01 6.15 18.43 6.03 C 18.85 5.92 19 6.13 19.23 6.23 C 19.46 6.34 19.65 6.5 19.82 6.67 C 19.99 6.83 20.14 7.03 20.26 7.23 C 20.39 7.43 20.48 7.65 20.53 7.89 C 20.59 8.12 20.63 8.36 20.61 8.62 C 20.59 8.87 20.69 9.11 20.39 9.41 C 20.08 9.72 19.08 10.19 18.74 10.46 C 18.4 10.73 18.45 10.87 18.37 11.04 C 18.27 11.22 18.23 11.38 18.2 11.53 C 18.16 11.69 18.15 11.84 18.15 12 Z M 12 9.35 C 13.62 9.35 14.65 10.38 14.65 12 C 14.65 13.62 13.62 14.65 12 14.65 C 10.38 14.65 9.35 13.62 9.35 12 C 9.35 10.38 10.38 9.35 12 9.35 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `share` */
    val Share: ImageVector by lazy {
        icon(
            "share",
            Part("M 12 15 V 3.5 M 6.5 9 L 12 3.5 L 17.5 9 M 3.5 15 V 17.5 C 3.5 19.34 4.66 20.5 6.5 20.5 H 17.5 C 19.34 20.5 20.5 19.34 20.5 17.5 V 15", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `show` */
    val Show: ImageVector by lazy {
        icon(
            "show",
            Part("M 2.5 12 C 4.5 7.8 8 5.5 12 5.5 C 16 5.5 19.5 7.8 21.5 12 C 19.5 16.2 16 18.5 12 18.5 C 8 18.5 4.5 16.2 2.5 12 Z M 12 9 C 13.84 9 15 10.16 15 12 C 15 13.84 13.84 15 12 15 C 10.16 15 9 13.84 9 12 C 9 10.16 10.16 9 12 9 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `show-alone` */
    val ShowAlone: ImageVector by lazy {
        icon(
            "show-alone",
            Part("M 7 4 H 17 C 18.84 4 20 5.16 20 7 V 17 C 20 18.84 18.84 20 17 20 H 7 C 5.16 20 4 18.84 4 17 V 7 C 4 5.16 5.16 4 7 4 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `side-by-side` */
    val SideBySide: ImageVector by lazy {
        icon(
            "side-by-side",
            Part("M 6 4 H 18 C 19.84 4 21 5.16 21 7 V 17 C 21 18.84 19.84 20 18 20 H 6 C 4.16 20 3 18.84 3 17 V 7 C 3 5.16 4.16 4 6 4 Z M 12 4 V 20", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `sign-out` */
    val SignOut: ImageVector by lazy {
        icon(
            "sign-out",
            Part("M 9.5 3.5 H 6 C 4.16 3.5 3 4.66 3 6.5 V 17.5 C 3 19.34 4.16 20.5 6 20.5 H 9.5 M 16.5 7.5 L 21 12 L 16.5 16.5 M 9.5 12 H 21", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `sound-off` */
    val SoundOff: ImageVector by lazy {
        icon(
            "sound-off",
            Part("M 2.99 9.88 C 2.99 9.24 3.41 8.82 4.05 8.82 H 6.7 L 10.41 5.38 C 11.05 4.79 11.73 5.06 11.73 5.91 V 18.09 C 11.73 18.94 11.05 19.21 10.41 18.62 L 6.7 15.18 H 4.05 C 3.41 15.18 2.99 14.76 2.99 14.12 Z M 16.24 9.35 L 21.54 14.65 M 21.54 9.35 L 16.24 14.65", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `sound-on` */
    val SoundOn: ImageVector by lazy {
        icon(
            "sound-on",
            Part("M 2.99 9.88 C 2.99 9.24 3.41 8.82 4.05 8.82 H 6.7 L 10.41 5.38 C 11.05 4.79 11.73 5.06 11.73 5.91 V 18.09 C 11.73 18.94 11.05 19.21 10.41 18.62 L 6.7 15.18 H 4.05 C 3.41 15.18 2.99 14.76 2.99 14.12 Z M 14.92 8.81 A 4.5 4.5 0 0 1 14.92 15.19 M 17.73 6 A 8.48 8.48 0 0 1 17.73 18", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `starter-pack` */
    val StarterPack: ImageVector by lazy {
        icon(
            "starter-pack",
            Part("M 6.8 7.58 H 17.2 C 19.11 7.58 20.32 8.79 20.32 10.7 V 17.46 C 20.32 19.37 19.11 20.58 17.2 20.58 H 6.8 C 4.89 20.58 3.68 19.37 3.68 17.46 V 10.7 C 3.68 8.79 4.89 7.58 6.8 7.58 Z M 3.68 11.74 H 20.32 M 12 7.58 V 20.58 M 12 7.58 C 10.96 5.08 9.5 3.42 8.1 3.42 C 7.01 3.42 6.28 4.15 6.28 5.24 C 6.28 6.75 8.1 7.58 12 7.58 M 12 7.58 C 13.04 5.08 14.5 3.42 15.9 3.42 C 16.99 3.42 17.72 4.15 17.72 5.24 C 17.72 6.75 15.9 7.58 12 7.58", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `strikethrough` */
    val Strikethrough: ImageVector by lazy {
        icon(
            "strikethrough",
            Part("M 16.9 7 C 16.2 5.3 14.4 4.5 12 4.5 C 8.8 4.5 6.9 6 6.9 8.2 C 6.9 10.6 9.1 11.3 12 12 C 14.9 12.7 17.1 13.4 17.1 15.8 C 17.1 18 15.2 19.5 12 19.5 C 9.6 19.5 7.8 18.7 7.1 17 M 4 12 H 20", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `text-style` */
    val TextStyle: ImageVector by lazy {
        icon(
            "text-style",
            Part("M 6.07 15.75 L 12 4.25 L 17.93 15.75 M 8.19 12 H 15.81 M 4 19.75 H 20", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `to-latest` */
    val ToLatest: ImageVector by lazy {
        icon(
            "to-latest",
            Part("M 12 5 V 19 M 6.5 13.5 L 12 19 L 17.5 13.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `to-top` */
    val ToTop: ImageVector by lazy {
        icon(
            "to-top",
            Part("M 5.5 15.25 L 12 8.75 L 18.5 15.25", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `unblock` */
    val Unblock: ImageVector by lazy {
        icon(
            "unblock",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 5.6 5.6 L 18.4 18.4", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `unknown` */
    val Unknown: ImageVector by lazy {
        icon(
            "unknown",
            Part("M 12 3 C 17.51 3 21 6.49 21 12 C 21 17.51 17.51 21 12 21 C 6.49 21 3 17.51 3 12 C 3 6.49 6.49 3 12 3 Z M 9.25 9.25 C 9.25 7.6 10.4 6.75 12 6.75 C 13.6 6.75 14.75 7.65 14.75 9.1 C 14.75 10.4 13.9 10.9 13 11.4 C 12.3 11.8 12 12.3 12 13.25 M 12 16.15 C 12.37 16.15 12.6 16.38 12.6 16.75 C 12.6 17.12 12.37 17.35 12 17.35 C 11.63 17.35 11.4 17.12 11.4 16.75 C 11.4 16.38 11.63 16.15 12 16.15 Z", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `unmute` */
    val Unmute: ImageVector by lazy {
        icon(
            "unmute",
            Part("M 2.99 9.88 C 2.99 9.24 3.41 8.82 4.05 8.82 H 6.7 L 10.41 5.38 C 11.05 4.79 11.73 5.06 11.73 5.91 V 18.09 C 11.73 18.94 11.05 19.21 10.41 18.62 L 6.7 15.18 H 4.05 C 3.41 15.18 2.99 14.76 2.99 14.12 Z M 14.92 8.81 A 4.5 4.5 0 0 1 14.92 15.19 M 17.73 6 A 8.48 8.48 0 0 1 17.73 18", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `unverified` */
    val Unverified: ImageVector by lazy {
        icon(
            "unverified",
            Part("M 12 3.05 C 12.29 3.05 12.59 3.13 12.86 3.25 C 13.13 3.37 13.39 3.58 13.64 3.76 C 13.88 3.94 14.1 4.17 14.32 4.33 C 14.55 4.5 14.76 4.65 15 4.75 C 15.25 4.85 15.5 4.89 15.78 4.93 C 16.05 4.98 16.37 4.97 16.67 5.02 C 16.97 5.06 17.3 5.1 17.58 5.21 C 17.85 5.32 18.13 5.47 18.33 5.67 C 18.53 5.87 18.68 6.15 18.79 6.42 C 18.9 6.7 18.94 7.03 18.98 7.33 C 19.03 7.63 19.02 7.95 19.07 8.22 C 19.11 8.5 19.15 8.75 19.25 9 C 19.35 9.24 19.5 9.45 19.67 9.68 C 19.83 9.9 20.06 10.12 20.24 10.36 C 20.42 10.61 20.63 10.87 20.75 11.14 C 20.86 11.41 20.95 11.71 20.95 12 C 20.95 12.29 20.86 12.59 20.75 12.86 C 20.63 13.13 20.42 13.39 20.24 13.64 C 20.06 13.88 19.83 14.1 19.67 14.32 C 19.5 14.55 19.35 14.76 19.25 15 C 19.15 15.25 19.11 15.5 19.07 15.78 C 19.02 16.05 19.03 16.37 18.98 16.67 C 18.94 16.97 18.9 17.3 18.79 17.58 C 18.68 17.85 18.53 18.13 18.33 18.33 C 18.13 18.53 17.85 18.68 17.58 18.79 C 17.3 18.9 16.97 18.94 16.67 18.98 C 16.37 19.03 16.05 19.02 15.78 19.07 C 15.5 19.11 15.25 19.15 15 19.25 C 14.76 19.35 14.55 19.5 14.32 19.67 C 14.1 19.83 13.88 20.06 13.64 20.24 C 13.39 20.42 13.13 20.63 12.86 20.75 C 12.59 20.86 12.29 20.95 12 20.95 C 11.71 20.95 11.41 20.86 11.14 20.75 C 10.87 20.63 10.61 20.42 10.36 20.24 C 10.12 20.06 9.9 19.83 9.68 19.67 C 9.45 19.5 9.24 19.35 9 19.25 C 8.75 19.15 8.5 19.11 8.22 19.07 C 7.95 19.02 7.63 19.03 7.33 18.98 C 7.03 18.94 6.7 18.9 6.42 18.79 C 6.15 18.68 5.87 18.53 5.67 18.33 C 5.47 18.13 5.32 17.85 5.21 17.58 C 5.1 17.3 5.06 16.97 5.02 16.67 C 4.97 16.37 4.98 16.05 4.93 15.78 C 4.89 15.5 4.85 15.25 4.75 15 C 4.65 14.76 4.5 14.55 4.33 14.32 C 4.17 14.1 3.94 13.88 3.76 13.64 C 3.58 13.39 3.37 13.13 3.25 12.86 C 3.13 12.59 3.05 12.29 3.05 12 C 3.05 11.71 3.13 11.41 3.25 11.14 C 3.37 10.87 3.58 10.61 3.76 10.36 C 3.94 10.12 4.17 9.9 4.33 9.68 C 4.5 9.45 4.65 9.24 4.75 9 C 4.85 8.75 4.89 8.5 4.93 8.22 C 4.98 7.95 4.97 7.63 5.02 7.33 C 5.06 7.03 5.1 6.7 5.21 6.42 C 5.32 6.15 5.47 5.87 5.67 5.67 C 5.87 5.47 6.15 5.32 6.42 5.21 C 6.7 5.1 7.03 5.06 7.33 5.02 C 7.63 4.97 7.95 4.98 8.22 4.93 C 8.5 4.89 8.75 4.85 9 4.75 C 9.24 4.65 9.45 4.5 9.68 4.33 C 9.9 4.17 10.12 3.94 10.36 3.76 C 10.61 3.58 10.87 3.37 11.14 3.25 C 11.41 3.13 11.71 3.05 12 3.05 Z M 9.5 9.5 L 14.5 14.5 M 14.5 9.5 L 9.5 14.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `verified` */
    val Verified: ImageVector by lazy {
        icon(
            "verified",
            Part("M 12 3.05 C 12.29 3.05 12.59 3.13 12.86 3.25 C 13.13 3.37 13.39 3.58 13.64 3.76 C 13.88 3.94 14.1 4.17 14.32 4.33 C 14.55 4.5 14.76 4.65 15 4.75 C 15.25 4.85 15.5 4.89 15.78 4.93 C 16.05 4.98 16.37 4.97 16.67 5.02 C 16.97 5.06 17.3 5.1 17.58 5.21 C 17.85 5.32 18.13 5.47 18.33 5.67 C 18.53 5.87 18.68 6.15 18.79 6.42 C 18.9 6.7 18.94 7.03 18.98 7.33 C 19.03 7.63 19.02 7.95 19.07 8.22 C 19.11 8.5 19.15 8.75 19.25 9 C 19.35 9.24 19.5 9.45 19.67 9.68 C 19.83 9.9 20.06 10.12 20.24 10.36 C 20.42 10.61 20.63 10.87 20.75 11.14 C 20.86 11.41 20.95 11.71 20.95 12 C 20.95 12.29 20.86 12.59 20.75 12.86 C 20.63 13.13 20.42 13.39 20.24 13.64 C 20.06 13.88 19.83 14.1 19.67 14.32 C 19.5 14.55 19.35 14.76 19.25 15 C 19.15 15.25 19.11 15.5 19.07 15.78 C 19.02 16.05 19.03 16.37 18.98 16.67 C 18.94 16.97 18.9 17.3 18.79 17.58 C 18.68 17.85 18.53 18.13 18.33 18.33 C 18.13 18.53 17.85 18.68 17.58 18.79 C 17.3 18.9 16.97 18.94 16.67 18.98 C 16.37 19.03 16.05 19.02 15.78 19.07 C 15.5 19.11 15.25 19.15 15 19.25 C 14.76 19.35 14.55 19.5 14.32 19.67 C 14.1 19.83 13.88 20.06 13.64 20.24 C 13.39 20.42 13.13 20.63 12.86 20.75 C 12.59 20.86 12.29 20.95 12 20.95 C 11.71 20.95 11.41 20.86 11.14 20.75 C 10.87 20.63 10.61 20.42 10.36 20.24 C 10.12 20.06 9.9 19.83 9.68 19.67 C 9.45 19.5 9.24 19.35 9 19.25 C 8.75 19.15 8.5 19.11 8.22 19.07 C 7.95 19.02 7.63 19.03 7.33 18.98 C 7.03 18.94 6.7 18.9 6.42 18.79 C 6.15 18.68 5.87 18.53 5.67 18.33 C 5.47 18.13 5.32 17.85 5.21 17.58 C 5.1 17.3 5.06 16.97 5.02 16.67 C 4.97 16.37 4.98 16.05 4.93 15.78 C 4.89 15.5 4.85 15.25 4.75 15 C 4.65 14.76 4.5 14.55 4.33 14.32 C 4.17 14.1 3.94 13.88 3.76 13.64 C 3.58 13.39 3.37 13.13 3.25 12.86 C 3.13 12.59 3.05 12.29 3.05 12 C 3.05 11.71 3.13 11.41 3.25 11.14 C 3.37 10.87 3.58 10.61 3.76 10.36 C 3.94 10.12 4.17 9.9 4.33 9.68 C 4.5 9.45 4.65 9.24 4.75 9 C 4.85 8.75 4.89 8.5 4.93 8.22 C 4.98 7.95 4.97 7.63 5.02 7.33 C 5.06 7.03 5.1 6.7 5.21 6.42 C 5.32 6.15 5.47 5.87 5.67 5.67 C 5.87 5.47 6.15 5.32 6.42 5.21 C 6.7 5.1 7.03 5.06 7.33 5.02 C 7.63 4.97 7.95 4.98 8.22 4.93 C 8.5 4.89 8.75 4.85 9 4.75 C 9.24 4.65 9.45 4.5 9.68 4.33 C 9.9 4.17 10.12 3.94 10.36 3.76 C 10.61 3.58 10.87 3.37 11.14 3.25 C 11.41 3.13 11.71 3.05 12 3.05 Z M 8.25 12.25 L 10.75 14.75 L 15.75 9.25", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `video` */
    val Video: ImageVector by lazy {
        icon(
            "video",
            Part("M 6.1 6 H 13.1 C 14.94 6 16.1 7.16 16.1 9 V 15 C 16.1 16.84 14.94 18 13.1 18 H 6.1 C 4.26 18 3.1 16.84 3.1 15 V 9 C 3.1 7.16 4.26 6 6.1 6 Z M 16.1 10.5 L 21.1 7.5 V 16.5 L 16.1 13.5", stroked = true, filled = false, width = 1.75f),
        )
    }

    /** `who-can-reply` */
    val WhoCanReply: ImageVector by lazy {
        icon(
            "who-can-reply",
            Part("M 9.25 4.34 C 11.6 4.34 13.08 5.83 13.08 8.17 C 13.08 10.52 11.6 12 9.25 12 C 6.91 12 5.42 10.52 5.42 8.17 C 5.42 5.83 6.91 4.34 9.25 4.34 M 2.49 19.66 C 2.49 16.5 5.56 14.7 9.25 14.7 C 12.94 14.7 16.01 16.5 16.01 19.66 M 15.04 4.35 C 17.22 4.47 18.58 5.92 18.58 8.17 C 18.58 10.42 17.22 11.87 15.04 11.99 M 17.39 15.04 C 19.8 15.7 21.51 17.3 21.51 19.66", stroked = true, filled = false, width = 1.75f),
        )
    }
}
