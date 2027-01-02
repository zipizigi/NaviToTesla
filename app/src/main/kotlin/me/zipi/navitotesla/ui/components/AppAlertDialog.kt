package me.zipi.navitotesla.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties

/** 대화상자의 버튼 하나. */
data class DialogAction(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * 앱 공통 대화상자.
 * 버튼을 누르면 [onDismiss] 가 먼저 불린 뒤 버튼 동작이 실행됨.
 * [cancelable] 이 false 면 바깥을 누르거나 뒤로 가기로 닫히지 않음.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppAlertDialog(
    onDismiss: () -> Unit,
    title: String? = null,
    message: String? = null,
    confirm: DialogAction? = null,
    dismiss: DialogAction? = null,
    neutral: DialogAction? = null,
    cancelable: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = { if (cancelable) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = cancelable, dismissOnClickOutside = cancelable),
        title = title?.let { { Text(it) } },
        text =
            if (message != null || content != null) {
                {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        message?.let { Text(it) }
                        content?.invoke(this)
                    }
                }
            } else {
                null
            },
        confirmButton = { confirm?.let { DialogButton(it, onDismiss) } },
        dismissButton = {
            Row {
                neutral?.let { DialogButton(it, onDismiss) }
                dismiss?.let { DialogButton(it, onDismiss) }
            }
        },
    )
}

@Composable
private fun DialogButton(
    action: DialogAction,
    onDismiss: () -> Unit,
) {
    TextButton(onClick = {
        onDismiss()
        action.onClick()
    }) {
        Text(action.label)
    }
}
