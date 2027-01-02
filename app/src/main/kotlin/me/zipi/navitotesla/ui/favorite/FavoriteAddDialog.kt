package me.zipi.navitotesla.ui.favorite

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.zipi.navitotesla.R
import me.zipi.navitotesla.model.Poi
import me.zipi.navitotesla.ui.components.RadioOptions
import me.zipi.navitotesla.ui.components.SectionLabel
import me.zipi.navitotesla.ui.components.SelectBox
import me.zipi.navitotesla.ui.theme.Space

@Composable
internal fun FavoriteAddDialog(
    viewModel: FavoriteDialogViewModel,
    onSaved: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.visible) return

    val widthFraction = if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) 0.7f else 0.92f
    val screenWidthPx = LocalResources.current.displayMetrics.widthPixels
    val width = with(LocalDensity.current) { (screenWidthPx * widthFraction).toDp() }

    Dialog(onDismissRequest = viewModel::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.width(width).padding(Space.lg),
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(Space.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        state = viewModel.destination,
                        modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.destination)) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                    FilledTonalButton(
                        onClick = viewModel::search,
                        modifier = Modifier.padding(start = Space.sm).widthIn(min = 92.dp).height(50.dp),
                    ) {
                        Text(stringResource(R.string.search))
                    }
                }

                SectionLabel(stringResource(R.string.searchResult), modifier = Modifier.padding(top = Space.md))
                PoiSpinner(state.poiList, state.selectedIndex, viewModel::selectPoi, Modifier.padding(top = Space.xs))

                SectionLabel(stringResource(R.string.address), modifier = Modifier.padding(top = Space.md))
                RadioOptions(
                    options =
                        listOf(
                            AddressType.Road to stringResource(R.string.roadAddress),
                            AddressType.Lot to stringResource(R.string.lotNumberAddress),
                            AddressType.Gps to stringResource(R.string.gps),
                        ),
                    selected = state.addressType,
                    onSelect = viewModel::selectAddressType,
                    modifier = Modifier.padding(top = Space.xs),
                )

                OutlinedTextField(
                    state = viewModel.address,
                    modifier = Modifier.fillMaxWidth().padding(top = Space.sm),
                    label = { Text(stringResource(R.string.addressOrCord)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = Space.lg),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.End),
                ) {
                    TextButton(onClick = viewModel::dismiss, modifier = Modifier.widthIn(min = 92.dp)) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(onClick = { viewModel.save(onSaved) }, modifier = Modifier.widthIn(min = 92.dp)) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
        }
    }
}

@Composable
private fun PoiSpinner(
    items: List<Poi>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    SelectBox(
        labels = items.map { "${it.poiName}\n${it.getRoadAddress()}" },
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
        selectedLabel = items.getOrNull(selectedIndex)?.let { "${it.poiName}\n${it.shortRoadAddress()}" }.orEmpty(),
        textStyle = MaterialTheme.typography.bodySmall,
    )
}

/** 선택된 항목은 주소를 앞 세 마디까지만 표시. */
private fun Poi.shortRoadAddress(): String {
    val parts = getRoadAddress().split(" ")
    return if (parts.size > 3) parts.take(3).joinToString(" ") else getRoadAddress()
}
