package com.dchernykh.healthyalice.mobile.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dchernykh.healthyalice.core.memory.Reminder
import com.dchernykh.healthyalice.core.memory.Repeat
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.R
import java.io.IOException
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Everything the assistant keeps, for the owner to look through and to delete. */
@Composable
internal fun MemoryTab(app: AssistantApp) =
    Page {
        val kept by app.kept.collectAsStateWithLifecycle()

        fun delete(id: Int) {
            try {
                app.memory.change { it.forget(id) }
            } catch (_: IOException) {
                Toast.makeText(app, R.string.not_deleted, Toast.LENGTH_LONG).show()
            }
        }

        if (kept.facts.isEmpty() && kept.reminders.isEmpty()) Text(stringResource(R.string.nothing_kept))
        if (kept.reminders.isNotEmpty()) Heading(R.string.reminders)
        kept.reminders.sortedBy { it.next }.forEach { Kept(it.text, whenItRings(it)) { delete(it.id) } }
        if (kept.facts.isNotEmpty()) Heading(R.string.facts)
        kept.facts.forEach { Kept(it.text) { delete(it.id) } }
    }

@Composable
private fun Kept(
    text: String,
    about: String? = null,
    onDelete: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text)
            if (about != null) Text(about, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onDelete) { Text(stringResource(R.string.delete)) }
    }
    HorizontalDivider()
}

@Composable
private fun whenItRings(reminder: Reminder): String {
    val next = reminder.next.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT))
    val repeat =
        when (reminder.repeat) {
            Repeat.NEVER -> return next
            Repeat.DAILY -> R.string.repeat_daily
            Repeat.WEEKLY -> R.string.repeat_weekly
            Repeat.MONTHLY -> R.string.repeat_monthly
            Repeat.YEARLY -> R.string.repeat_yearly
        }
    return "$next, ${stringResource(repeat)}"
}
