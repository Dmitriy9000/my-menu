package app.mymenu.ui.manual

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import app.mymenu.domain.FoodSuggestion
import app.mymenu.ui.common.toLocalDateTime
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mymenu.R
import app.mymenu.domain.Meal
import app.mymenu.ui.common.NutrientsCard
import app.mymenu.ui.common.dayLabel
import app.mymenu.ui.common.fmt
import app.mymenu.ui.common.label

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSaved: () -> Unit,
    vm: ManualViewModel = hiltViewModel(),
) {
    val form by vm.form.collectAsStateWithLifecycle()
    val ai by vm.ai.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    LaunchedEffect(saved) { if (saved) onSaved() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(if (vm.editing) R.string.manual_edit_title else R.string.manual_title))
                        form.barcode?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AutoFillCard(form, ai, vm, onOpenSettings)

            var nameFocused by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = form[Field.NAME],
                onValueChange = { vm.set(Field.NAME, it) },
                label = { Text(stringResource(R.string.entry_name)) },
                isError = form[Field.NAME].isBlank(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().onFocusChanged { nameFocused = it.isFocused },
            )
            val suggestions by vm.suggestions.collectAsStateWithLifecycle()
            if (nameFocused && suggestions.isNotEmpty()) {
                SuggestionList(suggestions, onPick = vm::pick)
            }
            WideField(form, Field.BRAND, R.string.manual_brand, vm, keyboard = KeyboardType.Text)

            Text(stringResource(R.string.manual_per_100g), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = form[Field.KCAL],
                onValueChange = { vm.set(Field.KCAL, it) },
                label = { Text(stringResource(R.string.goal_kcal)) },
                placeholder = { if (form.kcalFromMacros > 0) Text("≈ ${fmt(form.kcalFromMacros)}") },
                supportingText = { if (form[Field.KCAL].isBlank() && form.kcalFromMacros > 0) Text(stringResource(R.string.manual_kcal_auto)) },
                isError = form.invalid(Field.KCAL),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightedField(form, Field.PROTEIN, R.string.manual_protein_g, vm)
                WeightedField(form, Field.FAT, R.string.manual_fat_g, vm)
                WeightedField(form, Field.CARBS, R.string.manual_carbs_g, vm)
            }
            if (form.kcalMismatch) {
                Warning(stringResource(R.string.manual_kcal_mismatch, fmt(form.kcalFromMacros)))
            }
            if (form.macrosOver100) Warning(stringResource(R.string.manual_macros_over_100))

            var more by rememberSaveable { mutableStateOf(false) }
            val hasExtras = listOf(Field.SUGAR, Field.FIBER, Field.SATURATED_FAT, Field.SALT).any { form[it].isNotBlank() }
            if (more || hasExtras) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeightedField(form, Field.SUGAR, R.string.manual_sugar_g, vm)
                    WeightedField(form, Field.FIBER, R.string.manual_fiber_g, vm)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeightedField(form, Field.SATURATED_FAT, R.string.manual_satfat_g, vm)
                    WeightedField(form, Field.SALT, R.string.manual_salt_g, vm)
                }
            } else {
                TextButton(onClick = { more = true }) { Text(stringResource(R.string.manual_more_fields)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightedField(form, Field.PACKAGE_G, R.string.manual_package_g, vm)
                WeightedField(form, Field.SERVING_G, R.string.manual_serving_g, vm)
            }
            if (form.micros.isNotEmpty()) {
                Text(
                    pluralStringResource(R.plurals.manual_micros_kept, form.micros.size, form.micros.size),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            HorizontalDivider()

            WideField(form, Field.GRAMS, R.string.product_amount_g, vm, isError = form.grams == null)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { vm.set(Field.GRAMS, "100") }, label = { Text(stringResource(R.string.grams, "100")) })
                form.servingG?.let { g ->
                    AssistChip(onClick = { vm.set(Field.GRAMS, fmt(g)) }, label = { Text(stringResource(R.string.product_serving, fmt(g))) })
                }
                form.packageG?.let { g ->
                    AssistChip(onClick = { vm.set(Field.GRAMS, fmt(g)) }, label = { Text(stringResource(R.string.product_package, fmt(g))) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Meal.entries.forEach { meal ->
                    FilterChip(selected = form.meal == meal, onClick = { vm.setMeal(meal) }, label = { Text(stringResource(meal.label())) })
                }
            }
            form.amount?.takeIf { form.kcal > 0 }?.let { NutrientsCard(it) }
            vm.targetDate?.let {
                Text(
                    stringResource(R.string.adding_to_date, dayLabel(it)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Button(onClick = vm::save, enabled = form.valid, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.manual_save))
            }
        }
    }
}

@Composable
private fun AutoFillCard(form: ManualForm, ai: AiStatus, vm: ManualViewModel, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingPhoto
        pendingPhoto = null
        if (path != null) {
            if (ok) vm.readLabel(path) else vm.photos.delete(path)
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let(vm::readLabel)
    }
    val working = ai == AiStatus.Working

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.manual_autofill), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val file = vm.newPhotoFile()
                        pendingPhoto = file.absolutePath
                        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
                    },
                    enabled = !working,
                ) {
                    Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.manual_label_photo), Modifier.padding(start = 6.dp))
                }
                IconButton(
                    onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = !working,
                ) { Icon(Icons.Outlined.PhotoLibrary, stringResource(R.string.scan_from_gallery)) }
                OutlinedButton(onClick = vm::fillByName, enabled = !working && form[Field.NAME].isNotBlank()) {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.manual_by_name), Modifier.padding(start = 6.dp))
                }
            }
            when (ai) {
                AiStatus.Idle -> Text(stringResource(R.string.manual_autofill_hint), style = MaterialTheme.typography.bodySmall)
                AiStatus.Working -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.manual_ai_working), style = MaterialTheme.typography.bodySmall)
                }
                AiStatus.NeedsKey -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.manual_needs_key), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.nav_settings)) }
                }
                AiStatus.NothingFound -> Warning(stringResource(R.string.manual_nothing_found))
                is AiStatus.Done -> Text(
                    stringResource(R.string.manual_ai_done) + if (ai.notes.isNotBlank()) " " + ai.notes else "",
                    style = MaterialTheme.typography.bodySmall,
                )
                is AiStatus.Failed -> Warning(stringResource(R.string.meal_failed, ai.message))
            }
        }
    }
}

@Composable
private fun Warning(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun RowScope.WeightedField(
    form: ManualForm,
    field: Field,
    @StringRes label: Int,
    vm: ManualViewModel,
    keyboard: KeyboardType = KeyboardType.Decimal,
    isError: Boolean = form.invalid(field),
) = FormField(form, field, label, vm, keyboard, isError, Modifier.weight(1f))

@Composable
private fun WideField(
    form: ManualForm,
    field: Field,
    @StringRes label: Int,
    vm: ManualViewModel,
    keyboard: KeyboardType = KeyboardType.Decimal,
    isError: Boolean = form.invalid(field),
) = FormField(form, field, label, vm, keyboard, isError, Modifier.fillMaxWidth())

@Composable
private fun FormField(
    form: ManualForm,
    field: Field,
    @StringRes label: Int,
    vm: ManualViewModel,
    keyboard: KeyboardType,
    isError: Boolean,
    modifier: Modifier,
) {
    OutlinedTextField(
        value = form[field],
        onValueChange = { vm.set(field, it) },
        label = { Text(stringResource(label)) },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier,
    )
}

/** Past foods matching the typed name (or the most recent ones when it's empty). */
@Composable
private fun SuggestionList(items: List<FoodSuggestion>, onPick: (FoodSuggestion) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column {
            Text(
                stringResource(R.string.suggestions_title),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
            items.forEach { s ->
                ListItem(
                    headlineContent = { Text(s.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val parts = listOfNotNull(
                            s.brand,
                            stringResource(R.string.suggestion_per_100g, s.per100g.kcal.roundToInt()),
                            dayLabel(s.lastUsed.toLocalDateTime().toLocalDate()),
                        )
                        Text(parts.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onPick(s) },
                )
            }
        }
    }
}
