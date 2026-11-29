package app.mymenu.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import app.mymenu.BuildConfig
import app.mymenu.ui.body.whenLabel
import kotlin.math.roundToInt
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mymenu.R
import app.mymenu.data.settings.AppSettings
import app.mymenu.domain.Goals

enum class SettingsPage(@StringRes val title: Int, val icon: ImageVector) {
    GOALS(R.string.goals_title, Icons.Outlined.Flag),
    BODY(R.string.body_profile_title, Icons.Outlined.Person),
    AI(R.string.settings_ai, Icons.Outlined.AutoAwesome),
    BACKUP(R.string.settings_backup, Icons.Outlined.CloudUpload),
}

/** The Settings tab: one row per page, each showing its current state. */
@Composable
fun SettingsScreen(onOpen: (SettingsPage) -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val loaded = settings ?: return

    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Text(
            stringResource(R.string.nav_settings),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        SettingsPage.entries.forEach { page ->
            ListItem(
                headlineContent = { Text(stringResource(page.title)) },
                supportingContent = { Text(summary(page, loaded), maxLines = 2) },
                leadingContent = { Icon(page.icon, null, tint = MaterialTheme.colorScheme.primary) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                modifier = Modifier.clickable { onOpen(page) },
            )
        }
        Text(
            stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun summary(page: SettingsPage, s: AppSettings): String = when (page) {
    SettingsPage.GOALS -> stringResource(R.string.summary_goals, s.goals.kcal, s.goals.proteinG, s.goals.fatG, s.goals.carbsG)
    SettingsPage.BODY -> {
        val b = s.body
        if (!b.isComplete) {
            stringResource(R.string.summary_body_missing)
        } else {
            listOfNotNull(
                stringResource(R.string.summary_height, b.heightCm!!.roundToInt()),
                b.birthYear.toString(),
                stringResource(if (b.male) R.string.male else R.string.female),
                b.scaleName?.let { stringResource(R.string.summary_scale, it) },
            ).joinToString(" · ")
        }
    }
    SettingsPage.AI ->
        if (s.hasApiKey) stringResource(R.string.summary_ai, s.model) else stringResource(R.string.api_key_missing)
    SettingsPage.BACKUP -> when {
        !s.backup.isConfigured -> stringResource(R.string.summary_backup_off)
        s.backup.lastError != null -> stringResource(R.string.backup_last_failed, s.backup.lastError)
        s.backup.lastAt != null -> stringResource(R.string.backup_last, whenLabel(s.backup.lastAt))
        else -> stringResource(R.string.backup_never)
    }
}

/** One settings page with its own top bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPageScreen(page: SettingsPage, onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val keyTest by vm.keyTest.collectAsStateWithLifecycle()
    val latestBody by vm.latestBody.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(page.title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        val loaded = settings ?: return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (page) {
                SettingsPage.GOALS -> {
                    GoalsSection(loaded.goals, vm::saveGoals)
                    GoalSuggestionSection(loaded, latestBody, vm)
                }
                SettingsPage.BODY -> BodyProfileSection(loaded.body, vm)
                SettingsPage.AI -> OpenAiSection(loaded, models, keyTest, vm)
                SettingsPage.BACKUP -> BackupSection(loaded.backup, vm)
            }
        }
    }
}

/** A heading inside a page, for pages with more than one part. */
@Composable
internal fun SubTitle(@StringRes text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun OpenAiSection(
    settings: AppSettings,
    models: List<String>,
    keyTest: KeyTestStatus,
    vm: SettingsViewModel,
) {
    var keyInput by rememberSaveable { mutableStateOf("") }
    var modelInput by rememberSaveable(settings.model) { mutableStateOf(settings.model) }
    var menuOpen by remember { mutableStateOf(false) }

    Text(stringResource(R.string.ai_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        stringResource(if (settings.hasApiKey) R.string.api_key_saved else R.string.api_key_missing),
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedTextField(
        value = keyInput,
        onValueChange = { keyInput = it },
        label = { Text(stringResource(R.string.api_key)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { vm.saveApiKey(keyInput); keyInput = "" }, enabled = keyInput.isNotBlank()) {
            Text(stringResource(R.string.save))
        }
        if (settings.hasApiKey) {
            OutlinedButton(onClick = vm::removeApiKey) { Text(stringResource(R.string.remove)) }
        }
    }
    OutlinedButton(
        onClick = vm::testKey,
        enabled = settings.hasApiKey && keyTest != KeyTestStatus.Running,
    ) { Text(stringResource(R.string.test_key)) }
    when (keyTest) {
        KeyTestStatus.Idle -> Unit
        KeyTestStatus.Running -> Text(stringResource(R.string.test_running))
        is KeyTestStatus.Ok -> Text(stringResource(R.string.test_ok, keyTest.modelCount))
        is KeyTestStatus.Failed -> Text(
            stringResource(R.string.test_failed, keyTest.message),
            color = MaterialTheme.colorScheme.error,
        )
    }

    Box {
        OutlinedTextField(
            value = modelInput,
            onValueChange = { modelInput = it },
            label = { Text(stringResource(R.string.model)) },
            singleLine = true,
            trailingIcon = {
                if (models.isNotEmpty()) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.choose_model))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            models.forEach { id ->
                DropdownMenuItem(text = { Text(id) }, onClick = {
                    modelInput = id
                    vm.setModel(id)
                    menuOpen = false
                })
            }
        }
    }
    if (modelInput.isNotBlank() && modelInput != settings.model) {
        Button(onClick = { vm.setModel(modelInput) }) { Text(stringResource(R.string.save)) }
    }
}

@Composable
private fun GoalsSection(goals: Goals, onSave: (Goals) -> Unit) {
    var kcal by rememberSaveable(goals) { mutableStateOf(goals.kcal.toString()) }
    var protein by rememberSaveable(goals) { mutableStateOf(goals.proteinG.toString()) }
    var fat by rememberSaveable(goals) { mutableStateOf(goals.fatG.toString()) }
    var carbs by rememberSaveable(goals) { mutableStateOf(goals.carbsG.toString()) }

    val parsed = listOf(kcal, protein, fat, carbs).map { it.toIntOrNull()?.takeIf { v -> v > 0 } }
    val edited = Goals(
        kcal = parsed[0] ?: goals.kcal,
        proteinG = parsed[1] ?: goals.proteinG,
        fatG = parsed[2] ?: goals.fatG,
        carbsG = parsed[3] ?: goals.carbsG,
    )

    NumberField(R.string.goal_kcal, kcal) { kcal = it }
    NumberField(R.string.goal_protein, protein) { protein = it }
    NumberField(R.string.goal_fat, fat) { fat = it }
    NumberField(R.string.goal_carbs, carbs) { carbs = it }
    Button(
        onClick = { onSave(edited) },
        enabled = parsed.all { it != null } && edited != goals,
    ) { Text(stringResource(R.string.save)) }
}

@Composable
private fun NumberField(@StringRes label: Int, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { new -> onChange(new.filter(Char::isDigit).take(5)) },
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = value.toIntOrNull()?.let { it <= 0 } ?: true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
