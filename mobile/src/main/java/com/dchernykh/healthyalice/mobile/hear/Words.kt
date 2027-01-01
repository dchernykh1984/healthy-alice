package com.dchernykh.healthyalice.mobile.hear

import org.json.JSONObject

/** The recogniser answers with JSON: `text` for a whole phrase, `partial` for one still going on. */
object Words {
    fun of(answer: String): String = JSONObject(answer).let { it.optString("text").ifEmpty { it.optString("partial") } }
}
