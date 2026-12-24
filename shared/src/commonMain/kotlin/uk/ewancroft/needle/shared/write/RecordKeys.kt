package uk.ewancroft.needle.shared.write

import kotlin.random.Random
import kotlin.time.Instant

private const val SORTABLE = "234567abcdefghijklmnopqrstuvwxyz"
private val TID = Regex("[234567abcdefghij][$SORTABLE]{12}")

internal fun isTid(value: String) = TID.matches(value)

/** A TID, the key the post and comment lexicons require: microseconds and a random clock ID. */
internal fun newTid(now: Instant, clockId: Int = Random.nextInt(1024)): String {
    var value = ((now.epochSeconds * 1_000_000 + now.nanosecondsOfSecond / 1_000) shl 10) or
        (clockId and 1023).toLong()
    val characters = CharArray(13)
    for (index in 12 downTo 0) {
        characters[index] = SORTABLE[(value and 31).toInt()]
        value = value ushr 5
    }
    return characters.concatToString()
}
