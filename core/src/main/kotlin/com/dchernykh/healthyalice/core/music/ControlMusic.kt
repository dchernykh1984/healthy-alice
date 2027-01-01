package com.dchernykh.healthyalice.core.music

import com.dchernykh.healthyalice.core.tools.Parameter
import com.dchernykh.healthyalice.core.tools.Tool
import com.dchernykh.healthyalice.core.tools.parameters
import com.dchernykh.healthyalice.core.tools.text
import kotlinx.serialization.json.JsonObject

/** What to play is for the tools of the harness to find; this one is for whatever they put on. */
class ControlMusic(
    private val music: Music,
) : Tool {
    override val name = "control_music"
    override val description =
        "Control the music, radio or story that is on. \"next\" is the next song or another station or story."
    override val parameters = parameters(Parameter("action", "What to do with it", oneOf = actions.keys.toList()))

    override fun run(arguments: JsonObject): String {
        val act = actions[arguments.text("action")] ?: return "Nothing was done: choose one of ${actions.keys}."
        if (!music.isOn) return "Nothing was done: nothing is on. What was stopped has to be put on anew."
        act(music)
        return "Done."
    }

    private companion object {
        val actions =
            mapOf("pause" to Music::pause, "resume" to Music::resume, "next" to Music::next, "stop" to Music::stop)
    }
}
