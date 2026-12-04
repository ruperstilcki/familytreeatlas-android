package app.familytreeatlas.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.familytreeatlas.AppLocale
import app.familytreeatlas.FamilyTreeAtlasApp
import app.familytreeatlas.R
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.ui.common.SectionTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val settings = (context.applicationContext as FamilyTreeAtlasApp).container.settings
    var name by remember { mutableStateOf(settings.displayName) }
    val current = remember { AppLocale.current(context) }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionTitle(stringResource(R.string.settings_language))
            val names = mapOf(
                AppLocale.SYSTEM to R.string.language_system,
                "en" to R.string.language_en,
                "sr-Latn" to R.string.language_sr_latn,
                "sr" to R.string.language_sr_cyrl,
            )
            AppLocale.choices.forEach { tag ->
                ListItem(
                    headlineContent = { Text(stringResource(names.getValue(tag))) },
                    leadingContent = { RadioButton(selected = current == tag, onClick = null) },
                    modifier = Modifier.selectable(selected = current == tag) {
                        if (tag != current && activity != null) AppLocale.set(activity, settings, tag)
                    },
                )
            }

            SectionTitle(stringResource(R.string.settings_dates))
            // SPEC §5.2: one calendar for every date shown and typed; stored dates keep their own.
            val calendar by settings.calendar.collectAsState()
            val julian = calendar == DateCalendar.JULIAN
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_julian)) },
                supportingContent = { Text(stringResource(R.string.settings_julian_hint)) },
                trailingContent = { Switch(checked = julian, onCheckedChange = null) },
                modifier = Modifier.toggleable(value = julian, role = Role.Switch) { on ->
                    settings.setCalendar(if (on) DateCalendar.JULIAN else DateCalendar.GREGORIAN)
                }.testTag("julianCalendar"),
            )

            SectionTitle(stringResource(R.string.settings_persons))
            // SPEC §5.2: off by default; turning it off only hides graves, the tree keeps them.
            val graves by settings.graveLocations.collectAsState()
            ListItem(
                headlineContent = { Text(stringResource(R.string.grave_location)) },
                supportingContent = { Text(stringResource(R.string.settings_graves_hint)) },
                trailingContent = { Switch(checked = graves, onCheckedChange = null) },
                modifier = Modifier.toggleable(value = graves, role = Role.Switch, onValueChange = settings::setGraveLocations).testTag("graveLocations"),
            )

            SectionTitle(stringResource(R.string.settings_name))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; settings.displayName = it },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.settings_name_hint)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )

            Text(
                stringResource(R.string.settings_privacy) + "\n" + stringResource(R.string.settings_version, version),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
