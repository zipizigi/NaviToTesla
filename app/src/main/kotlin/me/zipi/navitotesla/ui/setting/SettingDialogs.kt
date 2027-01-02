package me.zipi.navitotesla.ui.setting

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.zipi.navitotesla.R
import me.zipi.navitotesla.ui.components.AppAlertDialog
import me.zipi.navitotesla.ui.components.DialogAction
import me.zipi.navitotesla.ui.components.SelectBox

@Composable
internal fun SettingDialogs(
    dialog: SettingDialog?,
    onDismiss: () -> Unit,
    onRemoveCondition: (String) -> Unit,
    onAddCondition: (String) -> Unit,
    onRequestPermission: (String) -> Unit,
    onDenyOverlay: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onInstallLogViewer: () -> Unit,
) {
    val confirmOnly = DialogAction(stringResource(R.string.confirm)) {}
    when (dialog) {
        null, SettingDialog.AccessibilityConsent -> {
            Unit
        }

        SettingDialog.AccessibilityHelp -> {
            AppAlertDialog(
                onDismiss = onDismiss,
                title = stringResource(R.string.guide),
                message = stringResource(R.string.accessibility_description),
                confirm = confirmOnly,
            )
        }

        SettingDialog.DisableAccessibility -> {
            AppAlertDialog(
                onDismiss = onDismiss,
                title = stringResource(R.string.guide),
                message = stringResource(R.string.disableAccessibility),
                confirm = confirmOnly,
                dismiss = DialogAction(stringResource(R.string.openAndroidSettings), onOpenAccessibilitySettings),
            )
        }

        is SettingDialog.RemoveCondition -> {
            AppAlertDialog(
                onDismiss = onDismiss,
                title = stringResource(R.string.removeCondition),
                message = stringResource(R.string.dialogRemoveCondition),
                confirm = DialogAction(stringResource(R.string.delete)) { onRemoveCondition(dialog.name) },
                dismiss = DialogAction(stringResource(R.string.cancel)) {},
            )
        }

        is SettingDialog.AddBluetooth -> {
            AddBluetoothDialog(dialog.devices, onDismiss, onAddCondition)
        }

        is SettingDialog.BluetoothPermission -> {
            AppAlertDialog(
                onDismiss = onDismiss,
                title = stringResource(R.string.grantPermission),
                message = stringResource(R.string.guideGrantBluetoothPermission),
                confirm = DialogAction(stringResource(R.string.confirm)) { onRequestPermission(dialog.permission) },
                cancelable = false,
            )
        }

        SettingDialog.OverlayPermission -> {
            AppAlertDialog(
                onDismiss = onDismiss,
                title = stringResource(R.string.grantPermission),
                message = stringResource(R.string.guideGrantOverlayPermissionForSelection),
                confirm = DialogAction(stringResource(R.string.allow), onOpenOverlaySettings),
                dismiss = DialogAction(stringResource(R.string.deny), onDenyOverlay),
            )
        }

        is SettingDialog.DiagnosticGuide -> {
            AppAlertDialog(
                onDismiss = onDismiss,
                title = stringResource(dialog.title),
                message = stringResource(dialog.message),
                confirm = confirmOnly,
            )
        }

        SettingDialog.RequireLogViewer -> {
            AppAlertDialog(
                onDismiss = onDismiss,
                title = stringResource(R.string.requireLogViewApp),
                message = stringResource(R.string.guideRequireLogViewApp),
                confirm = DialogAction(stringResource(R.string.install), onInstallLogViewer),
                dismiss = DialogAction(stringResource(R.string.cancel)) {},
            )
        }
    }
}

@Composable
private fun AddBluetoothDialog(
    devices: List<String>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    AppAlertDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.titleAddCondition),
        message = stringResource(R.string.guideAddCondition),
        confirm = DialogAction(stringResource(R.string.save)) { devices.getOrNull(selected)?.let(onAdd) },
        dismiss = DialogAction(stringResource(R.string.close)) {},
    ) {
        SelectBox(devices, selected, onSelect = { selected = it }, modifier = Modifier.padding(top = 12.dp))
    }
}
