package app.mymenu.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mymenu.R
import app.mymenu.domain.Nutrients

/** Calories, macros and any reported micronutrients (with % of daily value) for an amount of food. */
@Composable
fun NutrientsCard(n: Nutrients) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${fmt(n.kcal)} ${stringResource(R.string.kcal)}", style = MaterialTheme.typography.headlineSmall)
            NutrientRow(stringResource(R.string.protein), n.protein)
            NutrientRow(stringResource(R.string.fat), n.fat)
            n.saturatedFat?.let { NutrientRow("  " + stringResource(R.string.saturated_fat), it) }
            NutrientRow(stringResource(R.string.carbs), n.carbs)
            n.sugar?.let { NutrientRow("  " + stringResource(R.string.sugar), it) }
            n.fiber?.let { NutrientRow(stringResource(R.string.fiber), it) }
            n.salt?.let { NutrientRow(stringResource(R.string.salt), it) }
            val micros = n.micros.filterValues { it > 0 }
            if (micros.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                micros.entries.sortedBy { it.key.ordinal }.forEach { (micro, value) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(micro.label()), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${fmt(value)} ${stringResource(micro.unit.label())} · ${(value / micro.dailyValue * 100).toInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NutrientRow(label: String, grams: Double) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.grams, fmt(grams)), style = MaterialTheme.typography.bodyMedium)
    }
}
