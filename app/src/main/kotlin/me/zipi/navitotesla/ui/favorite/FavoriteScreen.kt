package me.zipi.navitotesla.ui.favorite

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import me.zipi.navitotesla.R
import me.zipi.navitotesla.db.PoiAddressEntity
import me.zipi.navitotesla.ui.components.AddIconButton
import me.zipi.navitotesla.ui.components.AppAlertDialog
import me.zipi.navitotesla.ui.components.DialogAction
import me.zipi.navitotesla.ui.components.HelperText
import me.zipi.navitotesla.ui.components.ListIconButton
import me.zipi.navitotesla.ui.components.ListRowDivider
import me.zipi.navitotesla.ui.components.OnLeaveScreen
import me.zipi.navitotesla.ui.components.SectionCard
import me.zipi.navitotesla.ui.components.SectionTitle
import me.zipi.navitotesla.ui.components.SmallIconButton
import me.zipi.navitotesla.ui.components.isTabletLandscape
import me.zipi.navitotesla.ui.theme.Space

private val ListMinHeight = 220.dp
private val ListMaxHeight = 320.dp

@Composable
fun FavoriteScreen(
    viewModel: FavoriteViewModel = viewModel(),
    dialogViewModel: FavoriteDialogViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    // 알림으로 다른 탭에 강제 이동된 뒤 돌아왔을 때 이전 대화상자가 다시 뜨지 않게 비움
    OnLeaveScreen {
        viewModel.dismissConfirm()
        dialogViewModel.dismiss()
    }

    val isTabletLandscape = isTabletLandscape()
    val contentPadding = Modifier.padding(start = Space.lg, top = Space.lg, end = Space.lg, bottom = Space.scrollBottom)

    val favoriteCard: @Composable (Modifier, ColumnScope.() -> Modifier) -> Unit = { cardModifier, listModifier ->
        FavoriteCard(
            title = stringResource(R.string.favorite),
            guide = stringResource(R.string.guideFavorite),
            action = { AddIconButton(stringResource(R.string.favoriteName), onClick = { dialogViewModel.open() }) },
            modifier = cardModifier,
        ) {
            PoiList(state.registered, listModifier()) { poi ->
                PoiRow(poi) {
                    ListIconButton(R.drawable.ic_baseline_share_24, stringResource(R.string.send), Modifier.padding(end = 2.dp)) {
                        viewModel.requestConfirm(FavoriteConfirm.Share(poi))
                    }
                    ListIconButton(R.drawable.ic_baseline_remove_24, stringResource(R.string.delete), Modifier.padding(end = 4.dp)) {
                        viewModel.requestConfirm(FavoriteConfirm.Remove(poi))
                    }
                }
            }
        }
    }
    val recentCard: @Composable (Modifier, ColumnScope.() -> Modifier) -> Unit = { cardModifier, listModifier ->
        FavoriteCard(
            title = stringResource(R.string.recentDestination),
            guide = stringResource(R.string.guideRecentDestination),
            action = {
                SmallIconButton(
                    icon = R.drawable.ic_outline_delete_sweep_24,
                    contentDescription = stringResource(R.string.dialogClearRecentTitle),
                    onClick = { viewModel.requestConfirm(FavoriteConfirm.ClearRecent) },
                )
            },
            modifier = cardModifier,
        ) {
            PoiList(state.recent, listModifier()) { poi ->
                PoiRow(poi) {
                    ListIconButton(R.drawable.ic_baseline_add_24, stringResource(R.string.favorite), Modifier.padding(end = 4.dp)) {
                        dialogViewModel.open(poi.toPoi())
                    }
                }
            }
        }
    }

    if (isTabletLandscape) {
        Row(modifier = Modifier.fillMaxSize().then(contentPadding), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            val column = Modifier.weight(1f).fillMaxHeight()
            favoriteCard(column) { Modifier.weight(1f) }
            recentCard(column) { Modifier.weight(1f) }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(contentPadding),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            val list: ColumnScope.() -> Modifier = { Modifier.heightIn(min = ListMinHeight, max = ListMaxHeight) }
            favoriteCard(Modifier, list)
            recentCard(Modifier, list)
        }
    }

    state.confirm?.let { ConfirmDialog(it, viewModel) }
    FavoriteAddDialog(dialogViewModel, onSaved = viewModel::refresh)
}

@Composable
private fun FavoriteCard(
    title: String,
    guide: String,
    action: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    SectionCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(title, modifier = Modifier.weight(1f))
            // 버튼이 48dp 를 차지하면 제목 줄이 40dp 를 넘음
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) { action() }
        }
        HelperText(guide, modifier = Modifier.padding(top = Space.xs))
        Spacer(Modifier.height(Space.sm))
        content()
    }
}

@Composable
private fun PoiList(
    items: List<PoiAddressEntity>,
    modifier: Modifier,
    row: @Composable (PoiAddressEntity) -> Unit,
) {
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        LazyColumn(modifier = modifier.fillMaxWidth()) {
            items(items) { row(it) }
        }
    }
}

@Composable
private fun PoiRow(
    poi: PoiAddressEntity,
    buttons: @Composable () -> Unit,
) {
    // 줄 높이 유지를 위해 글꼴 여백 포함
    val textStyle =
        TextStyle(
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        )
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
                Text(poi.poi, style = textStyle.copy(fontSize = 14.sp))
                Text(poi.roadAddress.orEmpty(), modifier = Modifier.padding(top = 4.dp), style = textStyle.copy(fontSize = 10.sp))
            }
            buttons()
        }
        ListRowDivider()
    }
}

@Composable
private fun ConfirmDialog(
    confirm: FavoriteConfirm,
    viewModel: FavoriteViewModel,
) {
    val title: String
    val message: String
    val action: DialogAction
    when (confirm) {
        is FavoriteConfirm.Remove -> {
            title = stringResource(R.string.removeFavorite)
            message = stringResource(R.string.confirmRemoveFavorite)
            action = DialogAction(stringResource(R.string.delete)) { viewModel.remove(confirm.poi) }
        }

        is FavoriteConfirm.Share -> {
            title = stringResource(R.string.sendDestination)
            message = stringResource(R.string.confirmSendDestination) + " \n - " + confirm.poi.roadAddress.orEmpty()
            action = DialogAction(stringResource(R.string.send)) { viewModel.share(confirm.poi) }
        }

        FavoriteConfirm.ClearRecent -> {
            title = stringResource(R.string.dialogClearRecentTitle)
            message = stringResource(R.string.dialogClearRecentMessage)
            action = DialogAction(stringResource(R.string.delete)) { viewModel.clearRecent() }
        }
    }
    AppAlertDialog(
        onDismiss = viewModel::dismissConfirm,
        title = title,
        message = message,
        confirm = action,
        dismiss = DialogAction(stringResource(R.string.cancel)) {},
    )
}
