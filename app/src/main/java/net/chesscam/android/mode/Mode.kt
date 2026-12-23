package net.chesscam.android.mode

import androidx.annotation.StringRes
import net.chesscam.android.R

enum class Mode(
    @StringRes val title: Int,
    @StringRes val description: Int,
    /** Why it needs a Lichess account, if it does */
    @StringRes val lichessReason: Int? = null
) {
    RECORD(R.string.home_record, R.string.home_recordDescription),
    UPLOAD(R.string.home_upload, R.string.home_uploadDescription),
    PLAY(R.string.home_play, R.string.home_playDescription, R.string.lichess_playReason),
    BROADCAST(R.string.home_broadcast, R.string.home_broadcastDescription, R.string.lichess_broadcastReason)
}

/** A PGN TimeControl tag, from which Lichess works out the clocks from each move's time */
@JvmInline
value class TimeControl(val tag: String) {
    /** e.g. 15+10, in minutes and seconds, or null for no clock or one not chosen */
    val name: String?
        get() {
            val (seconds, increment) = tag.split("+").takeIf { it.size == 2 } ?: return null
            return "${seconds.toInt() / 60}+$increment"
        }

    companion object {
        val UNKNOWN = TimeControl("?")
        val NO_CLOCK = TimeControl("-")

        fun of(minutes: Int, increment: Int) = TimeControl("${minutes * 60}+$increment")

        val PRESETS = listOf(
            of(3, 2), of(5, 3), of(10, 0), of(10, 5), of(15, 10), of(25, 10), of(30, 0), of(30, 30), of(45, 15),
            of(60, 30), of(90, 30)
        )
    }
}
