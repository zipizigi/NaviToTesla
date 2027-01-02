package me.zipi.navitotesla.ui.home

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.zipi.navitotesla.model.Vehicle
import me.zipi.navitotesla.ui.components.SelectBox

data class Segment(
    val label: String,
    val selected: Boolean,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

/** 두 칸 토글. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SegmentedToggle(
    start: Segment,
    end: Segment,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        listOf(start, end).forEachIndexed { index, segment ->
            SegmentedButton(
                selected = segment.selected,
                onClick = segment.onClick,
                shape = SegmentedButtonDefaults.itemShape(index, 2),
                enabled = segment.enabled,
            ) {
                Text(segment.label)
            }
        }
    }
}

@Composable
fun VehicleSelector(
    vehicles: List<Vehicle>,
    selectedId: Long?,
    enabled: Boolean,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    SelectBox(
        labels = vehicles.map { it.displayName },
        selectedIndex = vehicles.indexOfFirst { it.id == selectedId },
        onSelect = { onSelect(vehicles[it].id) },
        modifier = modifier,
        enabled = enabled,
    )
}
