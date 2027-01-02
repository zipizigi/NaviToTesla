package me.zipi.navitotesla.ui.home

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.zipi.navitotesla.R
import me.zipi.navitotesla.model.SendMode
import me.zipi.navitotesla.ui.components.AppAlertDialog
import me.zipi.navitotesla.ui.components.DialogAction
import me.zipi.navitotesla.ui.components.HelperText
import me.zipi.navitotesla.ui.components.RadioOptions
import me.zipi.navitotesla.ui.components.SectionCard
import me.zipi.navitotesla.ui.components.SectionLabel
import me.zipi.navitotesla.ui.components.SectionTitle
import me.zipi.navitotesla.ui.components.isTabletLandscape
import me.zipi.navitotesla.ui.theme.Space
import me.zipi.navitotesla.util.AccessibilityDisclosure
import me.zipi.navitotesla.util.AppUpdaterUtil
import me.zipi.navitotesla.util.SystemSettings

private val REFRESH_TOKEN_PATTERN = "(^[\\w-]*\\.[\\w-]*\\.[\\w-]*$)".toRegex()
private const val CARD_TRANSITION_MS = 220

@Composable
fun HomeScreen(viewModel: HomeViewModel = viewModel(viewModelStoreOwner = LocalActivity.current as FragmentActivity)) {
    val activity = LocalActivity.current as FragmentActivity
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    HomeEffects(activity, viewModel)
    HomeContent(activity, viewModel, state)

    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.isCheckingToken) { if (state.isCheckingToken) keyboard?.hide() }
}

/** 생명주기 전달과 안내 창. */
@Composable
private fun HomeEffects(
    activity: FragmentActivity,
    viewModel: HomeViewModel,
) {
    // 화면 재생성 뒤에 온 결과를 받도록 생명주기 효과보다 먼저 등록함.
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.onRuntimePermissionResult(it)
        }
    LaunchedEffect(viewModel) { viewModel.onViewCreated() }
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    LaunchedEffect(viewModel, activity) {
        viewModel.updateCheckRequests.collect {
            activity.lifecycleScope.launch { AppUpdaterUtil.dialog(activity, false) }
        }
    }

    val prompt by viewModel.currentPrompt.collectAsStateWithLifecycle()
    // 접근성 안내 창은 Activity 가 사라질 때 스스로 닫히므로 새 Activity 에서 다시 띄움.
    LaunchedEffect(prompt, activity) {
        if (AccessibilityDisclosure.isShowing()) return@LaunchedEffect
        when (prompt) {
            Prompt.AccessibilityTeaser -> AccessibilityDisclosure.showTeaser(activity) { viewModel.onAccessibilityPromptFinished() }
            Prompt.AccessibilityConsent -> AccessibilityDisclosure.show(activity) { viewModel.onAccessibilityPromptFinished() }
            else -> Unit
        }
    }
    PromptDialog(activity, viewModel, prompt) { permissions ->
        viewModel.onRuntimePermissionRequested()
        permissionLauncher.launch(permissions.toTypedArray())
    }
}

@Composable
private fun PromptDialog(
    activity: FragmentActivity,
    viewModel: HomeViewModel,
    prompt: Prompt?,
    requestPermissions: (List<String>) -> Unit,
) {
    when (prompt) {
        is Prompt.RuntimePermission -> {
            AppAlertDialog(
                onDismiss = {},
                title = stringResource(R.string.grantPermission),
                message = stringResource(prompt.rationale),
                confirm = DialogAction(stringResource(R.string.confirm)) { requestPermissions(prompt.permissions) },
                cancelable = false,
            )
        }

        Prompt.PermissionDenied -> {
            AppAlertDialog(
                onDismiss = {},
                message = stringResource(R.string.guidePermissionDeny),
                confirm =
                    DialogAction(stringResource(R.string.openAppSettings)) {
                        viewModel.onPromptConfirmed()
                        openAppSettings(activity)
                    },
                dismiss = DialogAction(stringResource(R.string.close), viewModel::onPermissionDeniedClosed),
                cancelable = false,
            )
        }

        Prompt.NotificationListener -> {
            AppAlertDialog(
                onDismiss = {},
                title = stringResource(R.string.grantPermission),
                message = stringResource(R.string.guideGrantPermission),
                confirm =
                    DialogAction(stringResource(R.string.confirm)) {
                        viewModel.onPromptConfirmed()
                        activity.startActivity(SystemSettings.notificationListener())
                    },
                cancelable = false,
            )
        }

        Prompt.Overlay -> {
            AppAlertDialog(
                onDismiss = {},
                title = stringResource(R.string.grantPermission),
                message = stringResource(R.string.guideGrantOverlayPermission),
                confirm =
                    DialogAction(stringResource(R.string.confirm)) {
                        viewModel.onPromptConfirmed()
                        activity.startActivity(SystemSettings.overlay(activity))
                    },
                dismiss = DialogAction(stringResource(R.string.deny), viewModel::onOverlayDenied),
                cancelable = false,
            )
        }

        Prompt.ClearToken -> {
            AppAlertDialog(
                onDismiss = viewModel::dismissTokenClear,
                title = stringResource(R.string.dialogClearTokenTitle),
                message = stringResource(R.string.dialogClearTokenMessage),
                confirm = DialogAction(stringResource(R.string.delete), viewModel::clearToken),
                dismiss = DialogAction(stringResource(R.string.cancel)) {},
            )
        }

        // 접근성 안내는 View 대화상자라 [HomeEffects] 에서 띄움.
        Prompt.AccessibilityTeaser, Prompt.AccessibilityConsent, null -> {
        }
    }
}

private fun openAppSettings(activity: FragmentActivity) {
    val intent = SystemSettings.appDetails(activity)
    try {
        activity.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        activity.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

@Composable
private fun HomeContent(
    activity: FragmentActivity,
    viewModel: HomeViewModel,
    state: HomeUiState,
) {
    val twoColumns = isTabletLandscape()
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = Space.lg, top = Space.lg, end = Space.lg, bottom = Space.scrollBottom),
    ) {
        if (twoColumns) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                Column(modifier = Modifier.weight(1f)) { ConnectionCards(activity, viewModel, state) }
                Column(modifier = Modifier.weight(1f)) { AddressFormatCard(viewModel, state) }
            }
        } else {
            ConnectionCards(activity, viewModel, state)
            AddressFormatCard(viewModel, state)
        }
        VersionText(activity, state, Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun ConnectionCards(
    activity: FragmentActivity,
    viewModel: HomeViewModel,
    state: HomeUiState,
) {
    if (state.showAccessibilityCard) {
        AccessibilityCard(
            onClose = viewModel::dismissAccessibilityGuide,
            onDetail = { AccessibilityDisclosure.showTeaser(activity) { viewModel.refreshAccessibilityGuide() } },
        )
    }
    ShareModeCard(viewModel, state)
    ApiCard(state.showApiCards) { TokenCard(activity, viewModel, state) }
    ApiCard(state.showApiCards) {
        SectionCard(Modifier.padding(bottom = Space.md)) {
            SectionTitle(stringResource(R.string.vehicle))
            VehicleSelector(
                vehicles = state.vehicles,
                selectedId = state.selectedVehicleId,
                enabled = state.useApi,
                onSelect = viewModel::selectVehicle,
                modifier = Modifier.padding(top = Space.sm),
            )
        }
    }
}

@Composable
private fun ApiCard(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(CARD_TRANSITION_MS)) + expandVertically(tween(CARD_TRANSITION_MS)),
        exit = fadeOut(tween(CARD_TRANSITION_MS)) + shrinkVertically(tween(CARD_TRANSITION_MS)),
    ) {
        content()
    }
}

@Composable
private fun AccessibilityCard(
    onClose: () -> Unit,
    onDetail: () -> Unit,
) {
    SectionCard(Modifier.padding(bottom = Space.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.a11yCardTitle), Modifier.weight(1f))
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(
                    painterResource(R.drawable.ic_baseline_clear_24),
                    stringResource(R.string.close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HelperText(stringResource(R.string.a11yCardBody), Modifier.padding(top = Space.sm))
        TextButton(onClick = onDetail, modifier = Modifier.align(Alignment.End).padding(top = Space.sm)) {
            Text(stringResource(R.string.a11yDetail))
        }
    }
}

@Composable
private fun ShareModeCard(
    viewModel: HomeViewModel,
    state: HomeUiState,
) {
    SectionCard(Modifier.padding(bottom = Space.md)) {
        SectionTitle(stringResource(R.string.shareMode))
        SegmentedToggle(
            start =
                Segment(
                    label = stringResource(R.string.usingTeslaApi),
                    selected = state.shareMode == SHARE_MODE_API,
                    enabled = true,
                ) { viewModel.setShareMode(SHARE_MODE_API) },
            end =
                Segment(
                    label = stringResource(R.string.usingTeslaApp),
                    selected = state.shareMode == SHARE_MODE_APP,
                    enabled = state.isTeslaAppInstalled,
                ) { viewModel.setShareMode(SHARE_MODE_APP) },
            modifier = Modifier.padding(top = Space.md),
        )
        HelperText(stringResource(R.string.helperShareMode), Modifier.padding(top = Space.sm))
    }
}

@Composable
private fun TokenCard(
    activity: FragmentActivity,
    viewModel: HomeViewModel,
    state: HomeUiState,
) {
    SectionCard(Modifier.padding(bottom = Space.md)) {
        SectionTitle(stringResource(R.string.sectionToken))
        RefreshTokenField(viewModel.refreshTokenInput, state.useApi, Modifier.padding(top = Space.md))
        Row(modifier = Modifier.fillMaxWidth().padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            TokenOutlinedButton(
                onClick = { pasteRefreshToken(activity, viewModel) },
                modifier = Modifier.weight(1f).alignByBaseline(),
                enabled = state.useApi,
            ) {
                TokenButtonContent(R.drawable.ic_baseline_content_paste_24, stringResource(R.string.paste))
            }
            Button(
                onClick = viewModel::saveRefreshToken,
                modifier = Modifier.weight(1f).alignByBaseline(),
                enabled = state.useApi && !state.isCheckingToken,
                contentPadding = TokenButtonPadding,
            ) {
                TokenButtonContent(
                    R.drawable.ic_baseline_save_24,
                    stringResource(if (state.isCheckingToken) R.string.checking else R.string.save),
                )
            }
            TokenOutlinedButton(
                onClick = viewModel::requestTokenClear,
                modifier = Modifier.weight(1f).alignByBaseline(),
                enabled = state.useApi && state.hasToken,
            ) {
                TokenButtonContent(R.drawable.ic_baseline_clear_24, stringResource(R.string.clearToken))
            }
        }
        SectionLabel(stringResource(R.string.accessToken), Modifier.padding(top = Space.lg))
        AccessTokenText(state.accessToken, Modifier.padding(top = Space.xs))
    }
}

/** 입력 글자와 안내 글자는 monospace 13sp. 라벨 크기는 typography 로만 바꿀 수 있음. */
@Composable
private fun RefreshTokenField(
    input: TextFieldState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val typography = MaterialTheme.typography
    val textStyle = typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
    MaterialTheme(typography = typography.copy(bodyLarge = textStyle)) {
        OutlinedTextField(
            state = input,
            // 상자 높이 51dp. 기본 최소 높이는 56dp.
            modifier = modifier.fillMaxWidth().heightIn(min = 51.dp),
            enabled = enabled,
            textStyle = textStyle,
            label = { Text(stringResource(R.string.refreshToken), fontFamily = FontFamily.Monospace) },
            supportingText = { Text(stringResource(R.string.helperRefreshToken)) },
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 4),
        )
    }
}

/** 아이콘 버튼용 테두리 버튼. 글자는 primary, 테두리는 outline 색. */
@Composable
private fun TokenOutlinedButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors =
            ButtonDefaults.outlinedButtonColors(
                contentColor = colors.primary,
                disabledContentColor = colors.onSurface.copy(alpha = 0.38f),
            ),
        border = BorderStroke(1.dp, if (enabled) colors.outline else colors.onSurface.copy(alpha = 0.12f)),
        contentPadding = TokenButtonPadding,
        content = content,
    )
}

private val TokenButtonPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 24.dp, bottom = 6.dp)

@Composable
private fun RowScope.TokenButtonContent(
    @DrawableRes icon: Int,
    label: String,
) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(Space.sm))
    Text(label, textAlign = TextAlign.Center)
}

private fun pasteRefreshToken(
    context: Context,
    viewModel: HomeViewModel,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val text =
        clipboard.primaryClip
            ?.getItemAt(0)
            ?.text
            ?.toString()
            ?.trim() ?: return
    if (text.matches(REFRESH_TOKEN_PATTERN)) viewModel.pasteRefreshToken(text)
}

/** 최대 3줄까지 보이고 그 안에서 스크롤·선택이 되는 읽기 전용 글자. */
@Composable
private fun AccessTokenText(
    token: String,
    modifier: Modifier = Modifier,
) {
    val field = rememberTextFieldState()
    LaunchedEffect(token) {
        field.edit {
            replace(0, length, token)
            selection = TextRange.Zero
        }
    }
    BasicTextField(
        state = field,
        modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh),
        readOnly = true,
        textStyle =
            MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 3),
        decorator = { inner -> Box(Modifier.padding(Space.md)) { inner() } },
    )
}

@Composable
private fun AddressFormatCard(
    viewModel: HomeViewModel,
    state: HomeUiState,
) {
    val options =
        listOf(
            SendMode.ROAD to stringResource(R.string.sendModeRoad),
            SendMode.JIBUN to stringResource(R.string.sendModeJibun),
            SendMode.NAME to stringResource(R.string.sendModeName),
        )
    SectionCard(Modifier.padding(bottom = Space.md)) {
        SectionTitle(stringResource(R.string.sectionAddressFormat))
        Text(
            stringResource(R.string.defaultSendModeTitle),
            modifier = Modifier.padding(top = Space.md),
            style = MaterialTheme.typography.titleSmall,
        )
        HelperText(stringResource(R.string.guideDefaultSendMode), Modifier.padding(top = Space.xs))
        RadioOptions(options, state.defaultSendMode?.shownIn(options), viewModel::setDefaultSendMode, Modifier.padding(top = Space.xs))
        HorizontalDivider(modifier = Modifier.padding(vertical = Space.md), color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(R.string.fallbackSendModeTitle), style = MaterialTheme.typography.titleSmall)
        HelperText(stringResource(R.string.guideFallbackSendMode), Modifier.padding(top = Space.xs))
        RadioOptions(options, state.fallbackSendMode?.shownIn(options), viewModel::setFallbackSendMode, Modifier.padding(top = Space.xs))
    }
}

/** GPS 등 선택지에 없는 저장값은 첫 번째(도로명)로 표시. */
private fun SendMode.shownIn(options: List<Pair<SendMode, String>>): SendMode =
    if (options.any { it.first == this }) this else options.first().first

@Composable
private fun VersionText(
    activity: FragmentActivity,
    state: HomeUiState,
    modifier: Modifier = Modifier,
) {
    val text =
        if (state.isUpdateAvailable) {
            state.appVersion + "\n(" + stringResource(R.string.updateAvailable) + ")"
        } else {
            state.appVersion
        }
    Spacer(Modifier.height(Space.xl))
    Text(
        text,
        modifier = modifier.clickable { activity.lifecycleScope.launch { AppUpdaterUtil.dialog(activity, true) } },
        style = MaterialTheme.typography.labelSmall,
        color = if (state.isUpdateAvailable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
