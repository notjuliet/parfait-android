package social.parfait.kit

/**
 * Which of the videos on screen plays by itself: one at a time, as on the web and the iOS app, so two in view don't both
 * run. The one playing plays on until it's mostly off the screen, whatever else comes into view; then the one still there
 * nearest the middle takes over.
 */
class VideoTurns(private val changed: (Any?) -> Unit = {}) {
    var playing: Any? = null
        private set(value) {
            if (field == value) return
            field = value
            changed(value)
        }

    /** Those mostly on screen, and how far each is from the middle of it. */
    private val onScreen = mutableMapOf<Any, Float>()

    /** Those that couldn't be played, till they've left: no turn for them meanwhile. */
    private val broken = mutableSetOf<Any>()
    private var byHand: Any? = null

    /** How much of a video is on screen, from 0 to 1, and how far that is from the middle of it. */
    fun place(video: Any, shown: Float, fromMiddle: Float) {
        if (shown >= MOSTLY) {
            if (video in broken) return
            onScreen[video] = fromMiddle
            next()
        } else if (video in onScreen || video in broken || shown <= 0) {
            leave(video)
        }
    }

    /** Played by hand: its turn, whatever's playing, and however much of it is there. */
    fun byHand(video: Any) {
        broken.remove(video)
        byHand = video
        playing = video
    }

    /** It was its turn, but it can't be played: another's, rather than its standing still there. */
    fun cantPlay(video: Any) {
        if (playing != video) return
        leave(video)
        broken += video
    }

    fun leave(video: Any) {
        onScreen.remove(video)
        broken.remove(video)
        if (byHand == video) byHand = null
        if (playing == video) playing = null
        next()
    }

    private fun next() {
        val now = playing
        if (now != null && (now == byHand || now in onScreen)) return
        playing = onScreen.minByOrNull { it.value }?.key
    }

    private companion object {
        /** How much of one is on screen for it to play. */
        const val MOSTLY = 0.6f
    }
}
