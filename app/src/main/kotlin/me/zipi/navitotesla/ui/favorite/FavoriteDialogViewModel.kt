package me.zipi.navitotesla.ui.favorite

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.zipi.navitotesla.R
import me.zipi.navitotesla.db.AppDatabase
import me.zipi.navitotesla.db.PoiAddressEntity
import me.zipi.navitotesla.model.Poi
import me.zipi.navitotesla.service.poifinder.KakaoPoiFinder
import me.zipi.navitotesla.util.AnalysisUtil
import java.util.Date

enum class AddressType { Road, Lot, Gps }

data class FavoriteDialogUiState(
    val visible: Boolean = false,
    val poiList: List<Poi> = emptyList(),
    val selectedIndex: Int = 0,
    val selectedPoi: Poi? = null,
    val addressType: AddressType = AddressType.Road,
)

class FavoriteDialogViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(FavoriteDialogUiState())
    val uiState: StateFlow<FavoriteDialogUiState> = _uiState.asStateFlow()

    // 한글 조합 중 커서가 튀지 않도록 입력값은 StateFlow 대신 TextFieldState 로 보관
    val destination = TextFieldState()
    val address = TextFieldState()

    private var searchJob: Job? = null

    /** [prefill] 이 있으면 저장된 주소를 그대로 채우고 재검색하지 않음. */
    fun open(prefill: Poi? = null) {
        searchJob?.cancel()
        destination.setTextAndPlaceCursorAtEnd(prefill?.poiName.orEmpty())
        address.setTextAndPlaceCursorAtEnd(prefill?.getRoadAddress().orEmpty())
        _uiState.value = FavoriteDialogUiState(visible = true, selectedPoi = prefill)
    }

    fun dismiss() {
        searchJob?.cancel()
        _uiState.update { it.copy(visible = false) }
    }

    fun search() {
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                try {
                    val pois = KakaoPoiFinder().listPoiAddress(destination.text.toString().trim())
                    _uiState.update { it.copy(poiList = pois, selectedIndex = 0) }
                    pois.firstOrNull()?.let(::applyPoi)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AnalysisUtil.recordException(e, "favorite: search destination")
                }
            }
    }

    fun selectPoi(index: Int) {
        val state = _uiState.value
        val poi = state.poiList.getOrNull(index) ?: return
        if (index == state.selectedIndex) return
        _uiState.update { it.copy(selectedIndex = index) }
        applyPoi(poi)
    }

    fun selectAddressType(type: AddressType) {
        if (type == _uiState.value.addressType) return
        _uiState.update { it.copy(addressType = type) }
        _uiState.value.selectedPoi?.let(::fillAddress)
    }

    fun save(onSaved: () -> Unit) {
        val poiName = destination.text.toString().trim()
        if (poiName.isEmpty()) {
            warn(R.string.emptyPoiName)
            return
        }
        val roadAddress = address.text.toString().trim()
        if (roadAddress.isEmpty() || roadAddress == EMPTY_COORDS) {
            warn(R.string.addressNotFound)
            return
        }
        // 주소 종류와 무관하게 입력란의 값을 roadAddress 에 저장하고 전송에도 그대로 사용
        val entity =
            PoiAddressEntity(
                poi = poiName,
                packageName = "",
                roadAddress = roadAddress,
                registered = true,
                created = Date(),
            )
        viewModelScope.launch {
            val dao = AppDatabase.getInstance().poiAddressDao()
            if (dao.findRegisteredByPoi(entity.poi) != null) {
                warn(R.string.duplicatedPoiName)
                return@launch
            }
            dao.insertPoi(entity)
            dismiss()
            onSaved()
        }
    }

    private fun applyPoi(poi: Poi) {
        _uiState.update { it.copy(selectedPoi = poi) }
        fillAddress(poi)
    }

    private fun fillAddress(poi: Poi) {
        val value =
            when (_uiState.value.addressType) {
                AddressType.Road -> poi.getRoadAddress()
                AddressType.Lot -> poi.getAddress()
                AddressType.Gps -> poi.getGpsAddress()
            }
        if (value.isEmpty() || value == EMPTY_COORDS) return
        address.setTextAndPlaceCursorAtEnd(value)
    }

    private fun warn(
        @StringRes message: Int,
    ) {
        val context = getApplication<Application>()
        AnalysisUtil.makeToast(context = context, text = context.getString(message), level = AnalysisUtil.ToastLevel.WARN)
    }

    private companion object {
        const val EMPTY_COORDS = "null,null"
    }
}
