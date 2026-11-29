package app.mymenu.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.mymenu.R
import app.mymenu.data.settings.AppSettings
import app.mymenu.domain.ActivityLevel
import app.mymenu.domain.BodyMeasurement
import app.mymenu.domain.BodyProfile
import app.mymenu.domain.GoalCalculator
import app.mymenu.domain.WeightGoal
import java.time.Year
import java.util.Locale
import kotlin.math.roundToInt

/** Height, birth year and sex (the scale needs them) plus the remembered scale. */
@Composable
internal fun BodyProfileSection(profile: BodyProfile, vm: SettingsViewModel) {
    var height by rememberSaveable(profile.heightCm) { mutableStateOf(profile.heightCm?.roundToInt()?.toString() ?: "") }
    var year by rememberSaveable(profile.birthYear) { mutableStateOf(profile.birthYear?.toString() ?: "") }
    var male by rememberSaveable(profile.male) { mutableStateOf(profile.male) }

    val h = height.replace(',', '.').toDoubleOrNull()
    val y = year.toIntOrNull()
    val thisYear = Year.now().value
    val heightOk = h != null && h in 100.0..230.0
    val yearOk = y != null && y in (thisYear - 99)..(thisYear - 6)
    val changed = h != profile.heightCm || y != profile.birthYear || male != profile.male

    Text(stringResource(R.string.body_profile_hint), style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = height,
            onValueChange = { height = it.filter(Char::isDigit).take(3) },
            label = { Text(stringResource(R.string.height_cm)) },
            isError = height.isNotEmpty() && !heightOk,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = year,
            onValueChange = { year = it.filter(Char::isDigit).take(4) },
            label = { Text(stringResource(R.string.birth_year)) },
            isError = year.length == 4 && !yearOk,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(selected = male, onClick = { male = true }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
            Text(stringResource(R.string.male))
        }
        SegmentedButton(selected = !male, onClick = { male = false }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
            Text(stringResource(R.string.female))
        }
    }
    Button(onClick = { vm.saveBodyProfile(h!!, y!!, male) }, enabled = heightOk && yearOk && changed) {
        Text(stringResource(R.string.save))
    }

    SubTitle(R.string.scale_title)
    if (profile.scaleAddress != null) {
        Text(
            stringResource(R.string.scale_remembered, profile.scaleName ?: "InBody H20", profile.scaleAddress),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = vm::forgetScale) { Text(stringResource(R.string.forget_scale)) }
    } else {
        Text(stringResource(R.string.scale_none), style = MaterialTheme.typography.bodySmall)
    }
}

/** Calorie and macro targets from the latest weigh-in: BMR × activity, adjusted for the goal. */
@Composable
internal fun GoalSuggestionSection(settings: AppSettings, latest: BodyMeasurement?, vm: SettingsViewModel) {
    val suggestion = latest?.let {
        GoalCalculator.suggest(it, settings.body, Year.now().value, settings.activity, settings.weightGoal)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.suggest_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.activity_label), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActivityLevel.entries.forEach { level ->
                    FilterChip(selected = settings.activity == level, onClick = { vm.setActivity(level) }, label = { Text(stringResource(level.label())) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightGoal.entries.forEach { goal ->
                    FilterChip(selected = settings.weightGoal == goal, onClick = { vm.setWeightGoal(goal) }, label = { Text(stringResource(goal.label())) })
                }
            }
            if (suggestion == null) {
                Text(stringResource(R.string.suggest_need_data), style = MaterialTheme.typography.bodySmall)
            } else {
                val g = suggestion.goals
                Text(stringResource(R.string.suggest_result, g.kcal, g.proteinG, g.fatG, g.carbsG), style = MaterialTheme.typography.titleMedium)
                val factor = String.format(Locale.getDefault(), "%.2f", settings.activity.factor * settings.weightGoal.kcalFactor)
                Text(
                    if (suggestion.fromLeanMass) {
                        stringResource(R.string.suggest_basis, suggestion.bmr.roundToInt(), String.format(Locale.getDefault(), "%.1f", latest.fatFreeMass), factor)
                    } else {
                        stringResource(R.string.suggest_basis_estimated, suggestion.bmr.roundToInt(), factor)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = { vm.saveGoals(g) }, enabled = g != settings.goals) { Text(stringResource(R.string.apply_goals)) }
            }
        }
    }
}

private fun ActivityLevel.label() = when (this) {
    ActivityLevel.SEDENTARY -> R.string.activity_sedentary
    ActivityLevel.LIGHT -> R.string.activity_light
    ActivityLevel.MODERATE -> R.string.activity_moderate
    ActivityLevel.ACTIVE -> R.string.activity_active
}

private fun WeightGoal.label() = when (this) {
    WeightGoal.LOSE -> R.string.goal_lose
    WeightGoal.MAINTAIN -> R.string.goal_maintain
    WeightGoal.GAIN -> R.string.goal_gain
}
