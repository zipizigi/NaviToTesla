package me.zipi.navitotesla.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import me.zipi.navitotesla.model.Vehicle
import me.zipi.navitotesla.ui.components.DropdownArrow

private const val DISABLED_CONTENT_ALPHA = 0.38f

// 비활성 칸 테두리. 버튼의 비활성 테두리(12%)보다 옅음.
private const val DISABLED_BORDER_ALPHA = 0.02f

data class Segment(
    val label: String,
    val selected: Boolean,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

/** 두 칸 토글. */
@Composable
fun SegmentedToggle(
    start: Segment,
    end: Segment,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy((-1).dp)) {
        SegmentButton(
            start,
            RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50),
            Modifier.weight(1f).zIndex(if (start.selected) 1f else 0f),
        )
        SegmentButton(
            end,
            RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50),
            Modifier.weight(1f).zIndex(if (end.selected) 1f else 0f),
        )
    }
}

@Composable
private fun SegmentButton(
    segment: Segment,
    shape: RoundedCornerShape,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val content =
        when {
            !segment.enabled -> colors.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
            segment.selected -> colors.onSecondaryContainer
            else -> colors.primary
        }
    val border = if (segment.enabled) colors.outline else colors.onSurface.copy(alpha = DISABLED_BORDER_ALPHA)
    Box(
        modifier =
            modifier
                .fillMaxHeight()
                .selectable(selected = segment.selected, enabled = segment.enabled, role = Role.RadioButton, onClick = segment.onClick)
                .padding(vertical = 4.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            shape = shape,
            color = if (segment.selected) colors.secondaryContainer else Color.Transparent,
            contentColor = content,
            border = BorderStroke(1.dp, border),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(segment.label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** 글자와 펼침 화살표로 된 드롭다운. */
@Composable
fun VehicleSelector(
    vehicles: List<Vehicle>,
    selectedId: Long?,
    enabled: Boolean,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = enabled && vehicles.isNotEmpty(), role = Role.DropdownList) { expanded = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                vehicles.firstOrNull { it.id == selectedId }?.displayName.orEmpty(),
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            DropdownArrow(Modifier.padding(end = 20.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            vehicles.forEach { vehicle ->
                DropdownMenuItem(
                    text = { Text(vehicle.displayName) },
                    onClick = {
                        expanded = false
                        onSelect(vehicle.id)
                    },
                )
            }
        }
    }
}
