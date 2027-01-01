package com.dchernykh.healthyalice.mobile.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.R

private val titles = listOf(R.string.tab_assistant, R.string.tab_memory, R.string.tab_settings)
internal const val SETTINGS_TAB = 2

@Composable
fun AssistantTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colors) { Surface(Modifier.fillMaxSize(), content = content) }
}

@Composable
fun Tabs(app: AssistantApp) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.safeDrawingPadding()) {
        PrimaryTabRow(tab) {
            titles.forEachIndexed { index, title ->
                Tab(tab == index, onClick = { tab = index }, text = { Text(stringResource(title)) })
            }
        }
        when (tab) {
            0 -> AssistantTab(app, onSettings = { tab = SETTINGS_TAB })
            1 -> MemoryTab(app)
            else -> SettingsTab(app)
        }
    }
}

/** A tab that scrolls when it does not fit. */
@Composable
internal fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
internal fun Heading(text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(top = 12.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium,
    )
}
