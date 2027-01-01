package com.dchernykh.healthyalice.core.talk

import kotlinx.serialization.json.JsonObject
import java.time.Duration

/**
 * What was said in the last few minutes, so that "and tomorrow?" makes sense.
 *
 * It lives in memory only and is never written down: this is where passing questions stay, and where they end.
 * Two threads may hold it at once: a call that was stopped may still be ending when the next one begins.
 */
class Conversation(
    private val keepFor: Duration = Duration.ofMinutes(10),
    private val keepTurns: Int = 10,
) {
    private val turns = ArrayDeque<List<JsonObject>>()
    private var lastAtMs = 0L

    @Synchronized
    fun recent(nowMs: Long): List<JsonObject> {
        if (nowMs - lastAtMs > keepFor.toMillis()) turns.clear()
        return turns.flatten()
    }

    /** A turn goes in and out whole: a service refuses a tool's answer without the question it belongs to. */
    @Synchronized
    fun add(
        turn: List<JsonObject>,
        nowMs: Long,
    ) {
        turns.addLast(turn)
        while (turns.size > keepTurns) turns.removeFirst()
        lastAtMs = nowMs
    }
}
