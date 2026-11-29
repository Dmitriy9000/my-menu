package app.mymenu.ui.product

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mymenu.R
import app.mymenu.domain.Meal
import app.mymenu.ui.common.NutrientsCard
import app.mymenu.ui.common.dayLabel
import app.mymenu.ui.common.fmt
import app.mymenu.ui.common.label
import coil3.compose.AsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductScreen(
    onBack: () -> Unit,
    onScanAgain: () -> Unit,
    onLogged: () -> Unit,
    onManual: (barcode: String) -> Unit,
    onEdit: (productId: Long) -> Unit,
    vm: ProductViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val logged by vm.logged.collectAsStateWithLifecycle()
    LaunchedEffect(logged) { if (logged) onLogged() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(vm.barcode) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    (state as? ProductUiState.Found)?.let { found ->
                        IconButton(onClick = { onEdit(found.product.id) }) {
                            Icon(Icons.Outlined.Edit, stringResource(R.string.manual_edit_title))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                ProductUiState.Loading -> CenterMessage {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.product_looking_up))
                }
                is ProductUiState.NotFound -> CenterMessage {
                    Text(stringResource(R.string.product_not_found, s.barcode), textAlign = TextAlign.Center)
                    Button(onClick = { onManual(s.barcode) }) { Text(stringResource(R.string.manual_enter)) }
                    OutlinedButton(onClick = onScanAgain) { Text(stringResource(R.string.scan_again)) }
                }
                is ProductUiState.Failed -> CenterMessage {
                    Text(stringResource(R.string.product_failed, s.message), textAlign = TextAlign.Center)
                    Button(onClick = { vm.lookup() }) { Text(stringResource(R.string.retry)) }
                    OutlinedButton(onClick = onScanAgain) { Text(stringResource(R.string.scan_again)) }
                }
                is ProductUiState.Found -> FoundContent(s, vm)
            }
        }
    }
}

@Composable
private fun CenterMessage(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun FoundContent(s: ProductUiState.Found, vm: ProductViewModel) {
    val p = s.product
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.imageUrl != null) {
                AsyncImage(
                    model = p.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(88.dp).clip(RoundedCornerShape(12.dp)),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleLarge)
                p.brand?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    stringResource(R.string.product_source, stringResource(p.source.label())),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Text(
            stringResource(
                R.string.product_per_100g,
                fmt(p.per100g.kcal), fmt(p.per100g.protein), fmt(p.per100g.fat), fmt(p.per100g.carbs),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )

        OutlinedTextField(
            value = s.gramsText,
            onValueChange = vm::setGrams,
            label = { Text(stringResource(R.string.product_amount_g)) },
            isError = s.grams == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { vm.setGrams("100") }, label = { Text(stringResource(R.string.grams, "100")) })
            p.servingSizeG?.let { g ->
                AssistChip(onClick = { vm.setGrams(fmt(g)) }, label = { Text(stringResource(R.string.product_serving, fmt(g))) })
            }
            p.packageSizeG?.let { g ->
                AssistChip(onClick = { vm.setGrams(fmt(g)) }, label = { Text(stringResource(R.string.product_package, fmt(g))) })
            }
        }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Meal.entries.forEach { meal ->
                FilterChip(
                    selected = s.meal == meal,
                    onClick = { vm.setMeal(meal) },
                    label = { Text(stringResource(meal.label())) },
                )
            }
        }

        s.amount?.let { NutrientsCard(it) }

        vm.targetDate?.let {
            Text(
                stringResource(R.string.adding_to_date, dayLabel(it)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Button(
            onClick = vm::addToLog,
            enabled = s.grams != null && !s.saving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.add_to_log)) }
    }
}
