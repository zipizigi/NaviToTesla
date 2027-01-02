package me.zipi.navitotesla.util

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import kotlinx.coroutines.CancellationException
import me.zipi.navitotesla.R
import me.zipi.navitotesla.ui.components.AppAlertDialog
import me.zipi.navitotesla.ui.components.DialogAction

/** 내려받는 동안 진행 창을 보이고, 끝나면 설치 화면을 띄움. */
@Composable
internal fun ApkDownloadDialog() {
    val activity = LocalActivity.current ?: return
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by ApkUpdater.state.collectAsStateWithLifecycle()

    // 화면을 닫고 나가면 받던 것을 버림. 회전처럼 다시 만들어지는 경우는 이어서 받음.
    DisposableEffect(activity) {
        onDispose { if (activity.isFinishing) ApkUpdater.cancel() }
    }

    when (val current = state) {
        is ApkUpdater.State.Downloading -> {
            AppAlertDialog(
                onDismiss = {},
                title = stringResource(R.string.updateDownloading),
                dismiss = DialogAction(stringResource(R.string.cancel), ApkUpdater::cancel),
                cancelable = false,
            ) {
                val modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                if (current.percent == ApkUpdater.UNKNOWN_PROGRESS) {
                    LinearProgressIndicator(modifier = modifier)
                } else {
                    LinearProgressIndicator(progress = { current.percent / 100f }, modifier = modifier)
                }
            }
        }

        is ApkUpdater.State.Ready -> {
            LaunchedEffect(current) {
                try {
                    // 백그라운드에서는 설치 화면을 띄울 수 없으므로 앱으로 돌아올 때까지 기다림.
                    lifecycleOwner.lifecycle.withResumed { activity.startActivity(ApkUpdater.installIntent(activity, current.apk)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AnalysisUtil.recordException(e, "update: launch installer")
                    Toast.makeText(activity, R.string.updateDownloadFailed, Toast.LENGTH_LONG).show()
                }
                ApkUpdater.clear()
            }
        }

        ApkUpdater.State.Failed -> {
            LaunchedEffect(current) {
                Toast.makeText(activity, R.string.updateDownloadFailed, Toast.LENGTH_LONG).show()
                ApkUpdater.clear()
            }
        }

        null -> {
            Unit
        }
    }
}
