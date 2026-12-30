package au.chompchamp

import kotlin.math.max

/**
 * Decides when the anchor alarm goes off: the boat has left the circle, or GPS has been gone too long to tell. No Android
 * classes, and mirrored by `AnchorWatch` in the planner's core.js. All times are from a clock that never jumps, in ms.
 */
class AnchorWatch(now: Long) {
    enum class State { OK, DRAGGING, NO_GPS }

    var state = State.OK
        private set
    /** Metres from the anchor at the last fix that could tell. */
    var distM: Double? = null
        private set
    /** When the last fix that could tell came in. */
    var lastSeen = now
        private set
    private var outside = 0
    private var silencedUntil = 0L
    private var silencedState = State.OK
    private var silencedAtM = 0.0

    /** A GPS fix [distM] from the anchor. */
    fun fix(distM: Double, accuracyM: Double?, radiusM: Double, now: Long) {
        if (!canTell(accuracyM, radiusM)) return
        lastSeen = now
        this.distM = distM
        outside = if (distM > radiusM) outside + 1 else 0
        when {
            // One stray fix isn't the boat moving.
            outside >= FIXES_OUTSIDE -> state = State.DRAGGING
            outside == 0 || state == State.NO_GPS -> state = State.OK
        }
        // Silenced, but it has gone a good deal further since.
        if (state == State.DRAGGING && silencedState == State.DRAGGING && distM > silencedAtM + radiusM / 2) silencedUntil = 0L
    }

    /** Call every few seconds: without fixes nothing else notices. A boat last seen dragging stays that way. */
    fun tick(now: Long) {
        if (state == State.OK && now - lastSeen > LOST_MS) state = State.NO_GPS
    }

    /** Should it be making noise? */
    fun sounding(now: Long) = state != State.OK && !(state == silencedState && now < silencedUntil)

    /** Quiet for [SILENCE_MS], unless something else goes wrong or the boat goes further. */
    fun silence(now: Long) {
        silencedUntil = now + SILENCE_MS
        silencedState = state
        silencedAtM = distM ?: 0.0
    }

    companion object {
        const val FIXES_OUTSIDE = 3
        const val LOST_MS = 60_000L
        const val SILENCE_MS = 10 * 60_000L
        /** GPS this good always counts, however small the circle. */
        const val GOOD_ENOUGH_M = 30.0

        /** A fix that may be further out than the circle is wide can't say whether the boat is in it. */
        fun canTell(accuracyM: Double?, radiusM: Double) = accuracyM == null || accuracyM <= max(radiusM, GOOD_ENOUGH_M)
    }
}
