package com.dchernykh.healthyalice.core.talk

/** What the service that keeps the app alive does now. */
data class Duty(
    val listens: Boolean,
    /** Android keeps the microphone from an app its owner does not look at, and a tap is what it takes. */
    val asksForTap: Boolean,
    /** Otherwise it is over. */
    val goesOn: Boolean,
)

/**
 * [comeForward] shows Android the notification of the service, to listen and play with or only to play, and is false
 * when Android refuses. It is asked even when there is nothing to do: an app whose service was started and ends
 * without that is closed.
 */
fun dutyOf(
    hasToListen: Boolean,
    hasToPlay: Boolean,
    comeForward: (listens: Boolean) -> Boolean,
): Duty {
    val listens = hasToListen && comeForward(true)
    val mayPlay = listens || comeForward(false)
    return Duty(listens, asksForTap = hasToListen && !listens, goesOn = listens || (mayPlay && hasToPlay))
}
