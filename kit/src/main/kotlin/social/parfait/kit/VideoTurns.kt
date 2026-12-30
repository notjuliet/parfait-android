package social.parfait.kit

/**
 * Which of the videos on screen plays by itself: one at a time, so two in view don't both run. The one playing plays on
 * while all of it's on screen, whatever else comes into view; once it's on its way off, the one nearest the middle takes
 * over. One whose sound is on, or that was played by hand, keeps its turn for as long as it's mostly there.
 */
class VideoTurns(private val changed: (Any?) -> Unit = {}) {
    var playing: Any? = null
        private set(value) {
            if (field == value) return
            field = value
            changed(value)
        }

    private class Place(val whole: Boolean, val fromMiddle: Float)

    /** Those mostly on screen. */
    private val onScreen = mutableMapOf<Any, Place>()
    private var loud: Any? = null
    private var byHand: Any? = null

    /** How much of a video is on screen, from 0 to 1, and how far that is from the middle of it. */
    fun place(video: Any, shown: Float, fromMiddle: Float) {
        if (shown >= MOSTLY) {
            onScreen[video] = Place(shown >= WHOLE, fromMiddle)
            next()
        } else if (video in onScreen || shown <= 0) {
            leave(video)
        }
    }

    /** Played by hand: its turn, whatever's playing. */
    fun byHand(video: Any) {
        byHand = video
        playing = video
    }

    fun sound(video: Any, on: Boolean) {
        if (on) loud = video else if (loud == video) loud = null
    }

    fun leave(video: Any) {
        onScreen.remove(video)
        if (loud == video) loud = null
        if (byHand == video) byHand = null
        if (playing == video) playing = null
        next()
    }

    private fun next() {
        val now = playing
        if (now != null && (now == loud || now == byHand || onScreen[now]?.whole == true)) return
        playing = onScreen.minByOrNull { it.value.fromMiddle }?.key
    }

    private companion object {
        /** How much of one is on screen for it to play. */
        const val MOSTLY = 0.6f

        /** All of it, but for what's lost in rounding. */
        const val WHOLE = 0.99f
    }
}
