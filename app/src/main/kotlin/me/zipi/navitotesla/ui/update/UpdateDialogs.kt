package me.zipi.navitotesla.ui.update

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.zipi.navitotesla.R
import me.zipi.navitotesla.ui.components.AppAlertDialog
import me.zipi.navitotesla.ui.components.DialogAction
import me.zipi.navitotesla.util.AppUpdaterUtil
import me.zipi.navitotesla.util.AppUpdaterUtil.UpdatePrompt
import me.zipi.navitotesla.util.UpdateChannel

/** 업데이트 안내와, flavor 에 따라 내려받기 진행 창을 그림. */
@Composable
fun UpdateDialogs() {
    val prompt by AppUpdaterUtil.prompt.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    // 안내 상태는 프로세스가 사는 동안 남으므로, 화면을 닫고 나가면 비움. 다시 만들어지는 경우는 유지.
    DisposableEffect(activity) {
        onDispose { if (activity?.isFinishing == true) AppUpdaterUtil.dismissPrompt() }
    }
    when (val current = prompt) {
        is UpdatePrompt.Available -> {
            AppAlertDialog(
                onDismiss = AppUpdaterUtil::dismissPrompt,
                title = stringResource(R.string.existsUpdate),
                message = current.description,
                confirm =
                    DialogAction(stringResource(R.string.update)) {
                        activity?.let { AppUpdaterUtil.startUpdate(it, current.release) }
                    },
                neutral = DialogAction(stringResource(R.string.ignoreUpdate), AppUpdaterUtil::showIgnoreGuide),
                dismiss = DialogAction(stringResource(R.string.close)) {},
            )
        }

        UpdatePrompt.IgnoreGuide -> {
            AppAlertDialog(
                onDismiss = AppUpdaterUtil::dismissPrompt,
                title = stringResource(R.string.guide),
                message = stringResource(R.string.guideIgnoreUpdate),
                confirm = DialogAction(stringResource(R.string.confirm), AppUpdaterUtil::doNotShow),
                cancelable = false,
            )
        }

        null -> {
            Unit
        }
    }
    UpdateChannel.DownloadDialog()
}
