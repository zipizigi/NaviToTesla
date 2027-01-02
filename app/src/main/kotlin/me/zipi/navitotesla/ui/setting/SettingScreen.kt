package me.zipi.navitotesla.ui.setting

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import me.zipi.navitotesla.BuildConfig
import me.zipi.navitotesla.R
import me.zipi.navitotesla.ui.components.AddIconButton
import me.zipi.navitotesla.ui.components.HelperText
import me.zipi.navitotesla.ui.components.ListIconButton
import me.zipi.navitotesla.ui.components.ListRowDivider
import me.zipi.navitotesla.ui.components.OnLeaveScreen
import me.zipi.navitotesla.ui.components.SectionCard
import me.zipi.navitotesla.ui.components.SectionTitle
import me.zipi.navitotesla.ui.components.SmallIconButton
import me.zipi.navitotesla.ui.components.isTabletLandscape
import me.zipi.navitotesla.ui.theme.Space
import me.zipi.navitotesla.util.AccessibilityDisclosure
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.EnablerUtil
import me.zipi.navitotesla.util.SystemSettings
import java.io.File

@Composable
fun SettingScreen(viewModel: SettingViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val isTabletLandscape = isTabletLandscape()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.resetDiagnosticsToggle() }
    }
    // 탭 이동으로 화면을 벗어난 대화상자는 버리고, 구성 변경 재생성 때만 유지함
    OnLeaveScreen(viewModel::dismissDialog)

    val serviceCard: @Composable () -> Unit = {
        val guideRestoredMessage = stringResource(R.string.a11yShowGuideAgainDone)
        ServiceCard(
            state = state,
            isTabletLandscape = isTabletLandscape,
            onHelp = { viewModel.showDialog(SettingDialog.AccessibilityHelp) },
            onAccessibilityChange = { enable ->
                if (enable) {
                    viewModel.enableAccessibility {
                        activity?.let { AccessibilityDisclosure.show(it) { enabled -> viewModel.setAccessibilityActive(enabled) } }
                    }
                } else {
                    viewModel.revokeAccessibilityConsent()
                }
            },
            onShowGuideAgain = { viewModel.restoreGuide { AnalysisUtil.makeToast(context, guideRestoredMessage) } },
            onAppEnabledChange = viewModel::setAppEnabledByUser,
        )
    }
    val behaviorCard: @Composable () -> Unit = {
        BehaviorCard(
            state = state,
            onDuplicatePoiChange = { showPopup ->
                if (showPopup && !Settings.canDrawOverlays(context)) {
                    viewModel.showDialog(SettingDialog.OverlayPermission)
                }
                viewModel.setDuplicatePoiPopup(showPopup)
            },
            onConditionEnabledChange = viewModel::setConditionEnabledByUser,
        )
    }
    val bluetoothCard: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = state.isConditionEnabled,
            enter = expandVertically(tween(ANIMATION_MS)) + fadeIn(tween(ANIMATION_MS)),
            exit = shrinkVertically(tween(ANIMATION_MS)) + fadeOut(tween(ANIMATION_MS)),
        ) {
            BluetoothCard(
                devices = state.bluetoothConditions,
                onAdd = {
                    val permission = bluetoothPermission()
                    if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
                        viewModel.showDialog(SettingDialog.AddBluetooth(EnablerUtil.getPairedBluetooth(context)))
                    } else {
                        viewModel.showDialog(SettingDialog.BluetoothPermission(permission))
                    }
                },
                onRemove = { viewModel.showDialog(SettingDialog.RemoveCondition(it)) },
            )
        }
    }
    val diagnosticsCard: @Composable () -> Unit = {
        DiagnosticsCard(
            state = state,
            onToggle = viewModel::toggleDiagnostics,
            onInfo = { title, message -> viewModel.showDialog(SettingDialog.DiagnosticGuide(title, message)) },
            onFixNotification = { openAppNotificationSettings(context) },
            onFixNotificationListener = { openNotificationListenerSettings(context) },
            onFixOverlay = { openOverlaySettings(context) },
            onOpenLog = { openLogFile(context) { viewModel.showDialog(SettingDialog.RequireLogViewer) } },
        )
    }

    val scrollModifier =
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = Space.lg, top = Space.lg, end = Space.lg, bottom = Space.scrollBottom)
    if (isTabletLandscape) {
        Row(modifier = scrollModifier) {
            Column(modifier = Modifier.weight(1f).padding(end = Space.md)) {
                serviceCard()
                diagnosticsCard()
            }
            Column(modifier = Modifier.weight(1f)) {
                behaviorCard()
                bluetoothCard()
            }
        }
    } else {
        Column(modifier = scrollModifier) {
            serviceCard()
            behaviorCard()
            bluetoothCard()
            diagnosticsCard()
        }
    }

    SettingDialogs(
        dialog = state.dialog,
        onDismiss = viewModel::dismissDialog,
        onRemoveCondition = viewModel::removeBluetoothCondition,
        onAddCondition = viewModel::addBluetoothCondition,
        onRequestPermission = { permissionLauncher.launch(arrayOf(it)) },
        onDenyOverlay = { viewModel.setDuplicatePoiPopup(false) },
        onOpenAccessibilitySettings = { activity?.let(AccessibilityDisclosure::openSettings) },
        onOpenOverlaySettings = { openOverlaySettingsOrSettings(context) },
        onInstallLogViewer = { openLogViewerStore(context) },
    )
}

@Composable
private fun ServiceCard(
    state: SettingUiState,
    isTabletLandscape: Boolean,
    onHelp: () -> Unit,
    onAccessibilityChange: (Boolean) -> Unit,
    onShowGuideAgain: () -> Unit,
    onAppEnabledChange: (Boolean) -> Unit,
) {
    SectionCard(modifier = Modifier.padding(bottom = Space.md)) {
        SectionTitle(stringResource(R.string.sectionService))
        Row(modifier = Modifier.fillMaxWidth().padding(top = Space.md), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.accessibilityService),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
            )
            SmallIconButton(R.drawable.ic_baseline_help_outline_24, stringResource(R.string.guide), onHelp)
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            EnableRadios(
                selected = state.isAccessibilityActive,
                onSelect = onAccessibilityChange,
                modifier = Modifier.weight(1f),
            )
            if (state.isGuideDismissed) {
                TextButton(onClick = onShowGuideAgain) {
                    Text(stringResource(R.string.a11yShowGuideAgain), maxLines = 1)
                }
            }
        }
        // 태블릿 가로는 오른쪽 열과 높이를 맞추려고 구분선 위아래를 더 띄움
        if (isTabletLandscape) Spacer(Modifier.height(Space.lg))
        SectionDivider()
        if (isTabletLandscape) Spacer(Modifier.height(Space.lg))
        Text(stringResource(R.string.appActive), style = MaterialTheme.typography.titleSmall)
        HelperText(stringResource(R.string.guideAppEnable), modifier = Modifier.padding(top = Space.xs))
        EnableRadios(
            selected = state.isAppEnabled,
            onSelect = onAppEnabledChange,
            modifier = Modifier.padding(top = Space.xs),
        )
    }
}

@Composable
private fun BehaviorCard(
    state: SettingUiState,
    onDuplicatePoiChange: (Boolean) -> Unit,
    onConditionEnabledChange: (Boolean) -> Unit,
) {
    SectionCard(modifier = Modifier.padding(bottom = Space.md)) {
        SectionTitle(stringResource(R.string.sectionBehavior))
        Text(
            stringResource(R.string.duplicatePoiSelection),
            modifier = Modifier.padding(top = Space.md),
            style = MaterialTheme.typography.titleSmall,
        )
        HelperText(stringResource(R.string.guideDuplicatePoiSelection), modifier = Modifier.padding(top = Space.xs))
        Row(modifier = Modifier.padding(top = Space.xs)) {
            RadioItem(
                label = stringResource(R.string.duplicatePoiShowPopup),
                selected = state.showDuplicatePoiPopup == true,
                onClick = { onDuplicatePoiChange(true) },
                modifier = Modifier.padding(end = Space.lg),
            )
            RadioItem(
                label = stringResource(R.string.duplicatePoiIgnoreOption),
                selected = state.showDuplicatePoiPopup == false,
                onClick = { onDuplicatePoiChange(false) },
            )
        }
        SectionDivider()
        Text(stringResource(R.string.condition), style = MaterialTheme.typography.titleSmall)
        HelperText(stringResource(R.string.guideCondition), modifier = Modifier.padding(top = Space.xs))
        EnableRadios(
            selected = state.isConditionEnabled,
            onSelect = onConditionEnabledChange,
            modifier = Modifier.padding(top = Space.xs),
        )
    }
}

@Composable
private fun BluetoothCard(
    devices: List<String>,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
) {
    SectionCard(modifier = Modifier.padding(bottom = Space.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.bluetooth), modifier = Modifier.weight(1f))
            AddIconButton(stringResource(R.string.titleAddCondition), onAdd)
        }
        Box(modifier = Modifier.fillMaxWidth().padding(top = Space.sm).height(160.dp)) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(devices) { name -> ConditionRow(name, onRemove = { onRemove(name) }) }
            }
            if (devices.isEmpty()) {
                Text(
                    stringResource(R.string.emptyBluetoothList),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ConditionRow(
    name: String,
    onRemove: () -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                modifier = Modifier.weight(1f).padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ListIconButton(
                R.drawable.ic_baseline_remove_24,
                stringResource(R.string.delete),
                Modifier.padding(top = 2.dp, bottom = 2.dp, end = 4.dp),
                onRemove,
            )
        }
        ListRowDivider()
    }
}

@Composable
private fun DiagnosticsCard(
    state: SettingUiState,
    onToggle: () -> Unit,
    onInfo: (title: Int, message: Int) -> Unit,
    onFixNotification: () -> Unit,
    onFixNotificationListener: () -> Unit,
    onFixOverlay: () -> Unit,
    onOpenLog: () -> Unit,
) {
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(stringResource(R.string.sectionDiagnostics), modifier = Modifier.weight(1f))
            Icon(
                painterResource(R.drawable.ic_expand_more_20),
                contentDescription = null,
                modifier = Modifier.size(20.dp).rotate(if (state.isDiagnosticsExpanded) 180f else 0f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(
            visible = state.isDiagnosticsExpanded,
            // 처음 읽은 상태로 펼쳐질 때는 움직이지 않음
            enter =
                if (state.diagnosticsUserExpanded == null) {
                    EnterTransition.None
                } else {
                    expandVertically(tween(ANIMATION_MS)) + fadeIn(tween(ANIMATION_MS))
                },
            exit = shrinkVertically(tween(ANIMATION_MS)) + fadeOut(tween(ANIMATION_MS)),
        ) {
            Column(modifier = Modifier.padding(top = Space.sm)) {
                val status = state.diagnostics
                DiagnosticRow(
                    label = R.string.diagPermNotification,
                    guide = R.string.guideGrantNotificationPermission,
                    ok = status?.notification == true,
                    onInfo = onInfo,
                    onFix = onFixNotification,
                )
                DiagnosticRow(
                    label = R.string.diagPermNotificationListener,
                    guide = R.string.guideGrantPermission,
                    ok = status?.notificationListener == true,
                    onInfo = onInfo,
                    onFix = onFixNotificationListener,
                )
                DiagnosticRow(
                    label = R.string.diagPermOverlay,
                    guide = R.string.guideGrantOverlayPermission,
                    ok = status?.overlay == true,
                    onInfo = onInfo,
                    onFix = onFixOverlay,
                )
                if (state.logFileSize > 0L) {
                    LogRow(state.logFileSize, onOpenLog)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    @StringRes label: Int,
    @StringRes guide: Int,
    ok: Boolean,
    onInfo: (title: Int, message: Int) -> Unit,
    onFix: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(if (ok) R.drawable.ic_check_circle_20 else R.drawable.ic_warning_20),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Text(
            stringResource(label),
            modifier = Modifier.weight(1f).padding(start = Space.md),
            style = MaterialTheme.typography.bodyMedium,
        )
        Box(
            modifier =
                Modifier
                    .padding(end = Space.xs)
                    .size(32.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false),
                        role = Role.Button,
                    ) { onInfo(label, guide) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_info_outline_20),
                contentDescription = stringResource(R.string.diagInfo),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (ok) {
            Text(
                stringResource(R.string.diagOk),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            SmallOutlinedButton(stringResource(R.string.diagFix), onFix)
        }
    }
}

@Composable
private fun LogRow(
    size: Long,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.diagLogFile),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            Formatter.formatShortFileSize(context, size),
            modifier = Modifier.padding(end = Space.md),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SmallOutlinedButton(stringResource(R.string.open), onOpen)
    }
}

/** 점검 행의 작은 테두리 버튼. Material3 기본 최소 크기(58x40dp)를 쓰지 않음. */
@Composable
private fun SmallOutlinedButton(
    label: String,
    onClick: () -> Unit,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.padding(vertical = 6.dp).defaultMinSize(minWidth = 1.dp, minHeight = 24.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.xs),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = Space.md),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun EnableRadios(
    selected: Boolean?,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        RadioItem(
            label = stringResource(R.string.enable),
            selected = selected == true,
            onClick = { onSelect(true) },
            modifier = Modifier.padding(end = Space.xl),
        )
        RadioItem(
            label = stringResource(R.string.disable),
            selected = selected == false,
            onClick = { onSelect(false) },
        )
    }
}

/** 버튼 폭 32dp, 높이 48dp 의 라디오 선택지. */
@Composable
private fun RadioItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(32.dp), contentAlignment = Alignment.Center) {
            RadioButton(selected = selected, onClick = null)
        }
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun bluetoothPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_CONNECT else Manifest.permission.BLUETOOTH

private fun openAppNotificationSettings(context: Context) {
    runCatching { context.startActivity(SystemSettings.appNotification(context)) }
}

private fun openNotificationListenerSettings(context: Context) {
    runCatching { context.startActivity(SystemSettings.notificationListener()) }
}

private fun openOverlaySettings(context: Context) {
    runCatching { context.startActivity(SystemSettings.overlay(context)) }
}

private fun openOverlaySettingsOrSettings(context: Context) {
    try {
        context.startActivity(SystemSettings.overlay(context))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

private fun openLogFile(
    context: Context,
    onNoViewer: () -> Unit,
) {
    if (!AnalysisUtil.isWritableLog) return
    try {
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.provider", File(AnalysisUtil.logFilePath))
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "text/plain")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    } catch (_: ActivityNotFoundException) {
        onNoViewer()
    }
}

private fun openLogViewerStore(context: Context) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, "market://search?q=log viewer".toUri()))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/search?q=log viewer".toUri()))
    }
}

private const val ANIMATION_MS = 220
