package me.zipi.navitotesla.ui.favorite

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.zipi.navitotesla.AppRepository
import me.zipi.navitotesla.db.AppDatabase
import me.zipi.navitotesla.db.PoiAddressEntity
import me.zipi.navitotesla.service.NaviToTeslaService
import me.zipi.navitotesla.util.AnalysisUtil

/** 사용자 확인을 기다리는 동작. */
sealed interface FavoriteConfirm {
    data class Remove(
        val poi: PoiAddressEntity,
    ) : FavoriteConfirm

    data class Share(
        val poi: PoiAddressEntity,
    ) : FavoriteConfirm

    data object ClearRecent : FavoriteConfirm
}

data class FavoriteUiState(
    val registered: List<PoiAddressEntity> = emptyList(),
    val recent: List<PoiAddressEntity> = emptyList(),
    val confirm: FavoriteConfirm? = null,
)

class FavoriteViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(FavoriteUiState())
    val uiState: StateFlow<FavoriteUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch { load() }
    }

    fun requestConfirm(confirm: FavoriteConfirm) {
        _uiState.update { it.copy(confirm = confirm) }
    }

    fun dismissConfirm() {
        _uiState.update { it.copy(confirm = null) }
    }

    fun remove(poi: PoiAddressEntity) {
        viewModelScope.launch {
            AppDatabase.getInstance().poiAddressDao().delete(poi)
            load()
        }
    }

    fun share(poi: PoiAddressEntity) {
        viewModelScope.launch {
            try {
                NaviToTeslaService(getApplication()).share(poi.toPoi())
            } catch (e: Exception) {
                AnalysisUtil.recordException(e, "favorite: share")
            }
        }
    }

    fun clearRecent() {
        viewModelScope.launch {
            try {
                AppRepository.getInstance().clearAllPoi()
            } catch (e: Exception) {
                AnalysisUtil.recordException(e, "favorite: clear recent")
            }
            load()
        }
    }

    private suspend fun load() {
        val dao = AppDatabase.getInstance().poiAddressDao()
        val registered = dao.findRegisteredPoi()
        _uiState.update { it.copy(registered = registered) }
        val recent = dao.findRecentPoi(RECENT_LIMIT)
        _uiState.update { it.copy(recent = recent) }
    }

    private companion object {
        const val RECENT_LIMIT = 25
    }
}
