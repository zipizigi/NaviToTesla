package me.zipi.navitotesla.ui.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    BasicAlertDialog(
        onDismissRequest = { if (cancelable) onDismiss() },
        properties =
            DialogProperties(
                dismissOnBackPress = cancelable,
                dismissOnClickOutside = cancelable,
                usePlatformDefaultWidth = false,
            ),
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(WIDTH_FRACTION),
            shape = RoundedCornerShape(3.dp),
            color = dialogContainerColor(),
            shadowElevation = 24.dp,
        ) {
            Column(modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)) {
                // 긴 본문은 버튼을 밀어내지 않고 안에서 스크롤.
                Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                    if (title != null) {
                        Text(title, style = TextStyle(fontSize = 20.sp, lineHeight = 26.sp), color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                    }
                    if (message != null) {
                        Text(message, style = TextStyle(fontSize = 16.sp, lineHeight = 22.sp), color = MaterialTheme.colorScheme.onSurface)
                    }
                    content?.invoke(this)
                }
                Spacer(Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    neutral?.let { DialogButton(it, onDismiss) }
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        dismiss?.let { DialogButton(it, onDismiss) }
                        confirm?.let { DialogButton(it, onDismiss) }
                    }
                }
            }
        }
    }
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

@Composable
internal fun dialogContainerColor(): Color = if (isSystemInDarkTheme()) DarkDialogBackground else Color.White

private val DarkDialogBackground = Color(0xFF424242)

// 세로 화면에서의 대화상자 폭.
private const val WIDTH_FRACTION = 0.867f
