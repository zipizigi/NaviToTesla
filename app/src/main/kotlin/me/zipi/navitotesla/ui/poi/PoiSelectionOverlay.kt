package me.zipi.navitotesla.ui.poi

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.zipi.navitotesla.AppRepository
import me.zipi.navitotesla.R
import me.zipi.navitotesla.exception.ForbiddenException
import me.zipi.navitotesla.model.Poi
import me.zipi.navitotesla.service.NaviToTeslaService
import me.zipi.navitotesla.ui.theme.NaviToTeslaTheme
import me.zipi.navitotesla.util.AnalysisUtil
import java.lang.ref.WeakReference
import kotlin.coroutines.cancellation.CancellationException

object PoiSelectionOverlay {
    private var windowManager: WindowManager? = null

    @SuppressLint("StaticFieldLeak")
    private var overlayView: WeakReference<View>? = null
    private var overlayOwner: OverlayOwner? = null
    private var countDownTimer: CountDownTimer? = null
    private var dismissCallback: (() -> Unit)? = null
    private val hardTimeoutHandler by lazy { Handler(Looper.getMainLooper()) }
    private var hardTimeoutRunnable: Runnable? = null

    private const val PREFS_NAME = "overlay_position"

    /**
     * @return true if overlay permission is available and the overlay will be shown,
     *         false if permission is missing (caller should fallback to toast)
     */
    fun show(
        context: Context,
        candidates: List<Poi>,
        onDismissed: () -> Unit,
    ): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        hardTimeoutHandler.post {
            internalDismiss()
            dismissCallback = onDismissed

            val appContext = context.applicationContext
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val themedContext = ContextThemeWrapper(appContext, R.style.Theme_NaviToTesla)

            val view = ComposeView(themedContext)
            val owner = OverlayOwner()
            view.setViewTreeLifecycleOwner(owner)
            view.setViewTreeSavedStateRegistryOwner(owner)

            val dm = appContext.resources.displayMetrics

            fun Int.dp() = (this * dm.density).toInt()
            val isPortrait = appContext.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            val screenWidth = dm.widthPixels

            val cardWidth =
                if (isPortrait) {
                    minOf(300.dp(), (screenWidth * 0.72f).toInt())
                } else {
                    minOf(260.dp(), (screenWidth * 0.36f).toInt())
                }
            val listHeight = if (isPortrait) 282.dp else 182.dp

            val overlayType =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
            val params =
                WindowManager.LayoutParams(
                    cardWidth,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT,
                )
            params.gravity = Gravity.BOTTOM or Gravity.START

            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val orientationKey = if (isPortrait) "portrait" else "landscape"
            params.x = prefs.getInt("x_$orientationKey", 16.dp())
            params.y = prefs.getInt("y_$orientationKey", if (isPortrait) 130.dp() else 80.dp())

            // Slight transparency so underlying content is still visible
            view.alpha = 0.9f

            val poiName = candidates.firstOrNull()?.poiName ?: ""
            var closeLabel by mutableStateOf(appContext.getString(R.string.overlayClose))

            val onSelect: (Poi) -> Unit =
                { selectedPoi ->
                    // User made a selection — clear callback so dismiss() won't fire toast
                    dismissCallback = null
                    dismiss()
                    if (AppRepository.isInitialized()) {
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                AppRepository.getInstance().savePoi(selectedPoi, false)
                                NaviToTeslaService(appContext).share(selectedPoi)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                val reason = if (e is ForbiddenException) R.string.authFail else R.string.apiError
                                AnalysisUtil.makeToast(
                                    context = appContext,
                                    text = appContext.getString(R.string.sendDestinationFail) + "\n" + appContext.getString(reason),
                                    level = AnalysisUtil.ToastLevel.ERROR,
                                )
                                AnalysisUtil.recordException(e, "share: duplicate poi selection pkg=${selectedPoi.packageName}")
                            }
                        }
                    }
                }
            val onScrolled = {
                if (countDownTimer != null) {
                    countDownTimer?.cancel()
                    countDownTimer = null
                    closeLabel = appContext.getString(R.string.overlayClose)
                }
            }

            var dragStartRawX = 0f
            var dragStartRawY = 0f
            var dragStartParamsX = 0
            var dragStartParamsY = 0

            val onDragEvent: (MotionEvent) -> Boolean =
                { event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            dragStartRawX = event.rawX
                            dragStartRawY = event.rawY
                            dragStartParamsX = params.x
                            dragStartParamsY = params.y
                            true
                        }

                        MotionEvent.ACTION_MOVE -> {
                            val dx = (event.rawX - dragStartRawX).toInt()
                            val dy = (event.rawY - dragStartRawY).toInt()
                            // GRAVITY_BOTTOM: y increases upward, so invert dy
                            params.x = (dragStartParamsX + dx).coerceAtLeast(0)
                            params.y = (dragStartParamsY - dy).coerceAtLeast(0)
                            wm.updateViewLayout(view, params)
                            true
                        }

                        MotionEvent.ACTION_UP -> {
                            prefs
                                .edit()
                                .putInt("x_$orientationKey", params.x)
                                .putInt("y_$orientationKey", params.y)
                                .apply()
                            true
                        }

                        else -> {
                            false
                        }
                    }
                }
            view.setContent {
                NaviToTeslaTheme {
                    PoiSelectionCard(
                        title = stringResource(R.string.overlaySelectAddressTitle, poiName),
                        candidates = candidates,
                        listHeight = listHeight,
                        closeLabel = closeLabel,
                        onSelect = onSelect,
                        onClose = { dismiss() },
                        onScrolled = onScrolled,
                        onDragEvent = onDragEvent,
                    )
                }
            }

            // Hard 60s timeout — always fires regardless of scroll
            hardTimeoutRunnable?.let { hardTimeoutHandler.removeCallbacks(it) }
            hardTimeoutRunnable =
                Runnable { dismiss() }.also {
                    hardTimeoutHandler.postDelayed(it, 60_000L)
                }

            countDownTimer =
                object : CountDownTimer(30_000L, 1_000L) {
                    override fun onTick(millisUntilFinished: Long) {
                        val seconds = (millisUntilFinished / 1000).toInt()
                        closeLabel = appContext.getString(R.string.overlayCloseWithTimer, seconds)
                    }

                    override fun onFinish() {
                        dismiss()
                    }
                }.start()

            owner.start()
            wm.addView(view, params)
            windowManager = wm
            overlayView = WeakReference(view)
            overlayOwner = owner
        }
        return true
    }

    /** Dismiss and fire onDismissed callback (user closed without selecting). */
    fun dismiss() {
        val callback = dismissCallback
        dismissCallback = null
        internalDismiss()
        callback?.invoke()
    }

    /** Dismiss silently without firing any callback. */
    private fun internalDismiss() {
        countDownTimer?.cancel()
        countDownTimer = null
        hardTimeoutRunnable?.let { hardTimeoutHandler.removeCallbacks(it) }
        hardTimeoutRunnable = null
        try {
            overlayView?.get()?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
            // View may already be detached
        }
        overlayView = null
        windowManager = null
        overlayOwner?.destroy()
        overlayOwner = null
    }
}

/** 액티비티 밖(WindowManager)에 올린 ComposeView 가 필요로 하는 수명 주기·상태 저장 소유자. */
private class OverlayOwner :
    LifecycleOwner,
    SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    fun start() {
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PoiSelectionCard(
    title: String,
    candidates: List<Poi>,
    listHeight: Dp,
    closeLabel: String,
    onSelect: (Poi) -> Unit,
    onClose: () -> Unit,
    onScrolled: () -> Unit,
    onDragEvent: (MotionEvent) -> Boolean,
) {
    val context = LocalContext.current
    val icon = remember { ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.toBitmap()?.asImageBitmap() }
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        // 끌기만 하고 목록이 움직이지 않은 경우는 스크롤로 보지 않음.
        val start = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }.first { it != start }
        onScrolled()
    }
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 8.dp, shadowElevation = 8.dp) {
        Column {
            // 창 자체가 손가락을 따라 움직이므로 화면 기준 좌표(rawX/rawY)가 필요함.
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .pointerInteropFilter(onTouchEvent = onDragEvent)
                        .padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icon?.let { Image(it, contentDescription = stringResource(R.string.app_name), modifier = Modifier.size(22.dp)) }
                Text(
                    title,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().height(listHeight)) {
                items(candidates) { poi ->
                    Text(
                        poi.getRoadAddress(),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(poi) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        fontSize = 14.sp,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                Text(closeLabel.uppercase())
            }
        }
    }
}
