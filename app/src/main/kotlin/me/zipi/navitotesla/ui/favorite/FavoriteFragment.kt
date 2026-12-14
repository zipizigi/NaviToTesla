package me.zipi.navitotesla.ui.favorite

import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import me.zipi.navitotesla.AppRepository
import me.zipi.navitotesla.R
import me.zipi.navitotesla.databinding.FragmentFavoriteBinding
import me.zipi.navitotesla.db.AppDatabase
import me.zipi.navitotesla.service.NaviToTeslaService
import me.zipi.navitotesla.ui.favorite.PoiAddressRecyclerAdapter.OnFavoriteButtonClicked
import me.zipi.navitotesla.util.AnalysisUtil

class FavoriteFragment :
    Fragment(),
    View.OnClickListener {
    private lateinit var favoriteViewModel: FavoriteViewModel
    private lateinit var binding: FragmentFavoriteBinding
    private lateinit var poiHistoryRecyclerAdapter: PoiAddressRecyclerAdapter
    private lateinit var poiRegisteredRecyclerAdapter: PoiAddressRecyclerAdapter
    private lateinit var naviToTeslaService: NaviToTeslaService
    private lateinit var appDatabase: AppDatabase

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        favoriteViewModel = ViewModelProvider(this)[FavoriteViewModel::class.java]
        binding = FragmentFavoriteBinding.inflate(inflater, container, false)
        val root = binding.root
        poiHistoryRecyclerAdapter =
            PoiAddressRecyclerAdapter(
                object : OnFavoriteButtonClicked {
                    override fun onClick(position: Int) {
                        addFavoriteLocation(position)
                    }

                    override fun onShareClick(position: Int) {}
                },
            )
        binding.recylerHistory.adapter = poiHistoryRecyclerAdapter
        binding.recylerHistory.layoutManager = LinearLayoutManager(context)
        poiRegisteredRecyclerAdapter =
            PoiAddressRecyclerAdapter(
                object : OnFavoriteButtonClicked {
                    override fun onClick(position: Int) {
                        removeFavoriteLocation(position)
                    }

                    override fun onShareClick(position: Int) {
                        shareLocation(position)
                    }
                },
            )
        binding.recylerRegistered.adapter = poiRegisteredRecyclerAdapter
        binding.recylerRegistered.layoutManager = LinearLayoutManager(context)
        binding.btnFavoriteAdd.setOnClickListener(this)
        binding.btnRecentClear.setOnClickListener(this)
        favoriteViewModel.recentPoiAddress.observe(
            viewLifecycleOwner,
        ) { items -> poiHistoryRecyclerAdapter.setItems(items) }
        favoriteViewModel.registeredPoiAddress.observe(
            viewLifecycleOwner,
        ) { items -> poiRegisteredRecyclerAdapter.setItems(items) }
        appDatabase = AppDatabase.getInstance()
        naviToTeslaService = NaviToTeslaService(requireActivity())
        return root
    }

    override fun onResume() {
        super.onResume()
        updatePoiAddress()
    }

    private fun updatePoiAddress() {
        viewLifecycleOwner.lifecycleScope.launch {
            favoriteViewModel.registeredPoiAddress.postValue(
                appDatabase.poiAddressDao().findRegisteredPoi(),
            )
            favoriteViewModel.recentPoiAddress.postValue(
                appDatabase.poiAddressDao().findRecentPoi(25),
            )
        }
    }

    private fun addFavoriteLocation(position: Int) {
        // recent 항목이 이미 도로명/지번/GPS/packageName 풀세트를 갖고 있으므로
        // entity 그대로 dialog 에 prefill — Kakao 재검색 skip.
        val entity = favoriteViewModel.recentPoiAddress.value?.get(position) ?: return
        if (activity == null) return
        val dialog = FavoriteDialogFragment(entity.toPoi())
        dialog.onDismissListener = Runnable(::updatePoiAddress)
        dialog.show(childFragmentManager, FavoriteDialogFragment::class.java.name)
    }

    private fun removeFavoriteLocation(position: Int) {
        if (activity == null || context == null) {
            return
        }
        AlertDialog
            .Builder(requireActivity())
            .setCancelable(true)
            .setTitle(getString(R.string.removeFavorite))
            .setMessage(getString(R.string.confirmRemoveFavorite))
            .setPositiveButton(getString(R.string.delete)) { _: DialogInterface?, _: Int ->
                removeFavorite(
                    position,
                )
            }.setNegativeButton(getString(R.string.cancel)) { _: DialogInterface?, _: Int -> }
            .show()
    }

    private fun shareLocation(position: Int) {
        if (activity == null) return
        val poiEntity = favoriteViewModel.registeredPoiAddress.value?.get(position) ?: return
        AlertDialog
            .Builder(requireActivity())
            .setCancelable(true)
            .setTitle(getString(R.string.sendDestination))
            .setMessage(getString(R.string.confirmSendDestination) + " \n - " + (poiEntity.roadAddress ?: ""))
            .setPositiveButton(getString(R.string.send)) { _: DialogInterface?, _: Int ->
                viewLifecycleOwner.lifecycleScope.launch {
                    if (activity == null) {
                        return@launch
                    }
                    try {
                        naviToTeslaService.share(poiEntity.toPoi())
                    } catch (e: Exception) {
                        AnalysisUtil.recordException(e, "favorite: share")
                    }
                }
            }.setNegativeButton(getString(R.string.cancel)) { _: DialogInterface?, _: Int -> }
            .show()
    }

    private fun removeFavorite(position: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            val poi = favoriteViewModel.registeredPoiAddress.value?.get(position) ?: return@launch
            appDatabase.poiAddressDao().delete(poi)
            updatePoiAddress()
        }
    }

    private fun addFavorite(dest: String? = null) {
        if (activity == null) {
            return
        }
        val dialog = FavoriteDialogFragment(dest)
        dialog.onDismissListener = Runnable(::updatePoiAddress)
        dialog.show(childFragmentManager, FavoriteDialogFragment::class.java.name)
    }

    override fun onClick(v: View) {
        if (activity == null || context == null) {
            return
        }
        if (v.id == binding.btnFavoriteAdd.id) {
            addFavorite()
        } else if (v.id == binding.btnRecentClear.id) {
            onBtnRecentClearClick()
        }
    }

    private fun onBtnRecentClearClick() {
        if (activity == null) return
        AlertDialog
            .Builder(requireActivity())
            .setTitle(getString(R.string.dialogClearRecentTitle))
            .setMessage(getString(R.string.dialogClearRecentMessage))
            .setCancelable(true)
            .setPositiveButton(getString(R.string.delete)) { _: DialogInterface?, _: Int ->
                performRecentClear()
            }.setNegativeButton(getString(R.string.cancel)) { _: DialogInterface?, _: Int -> }
            .show()
    }

    private fun performRecentClear() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                AppRepository.getInstance().clearAllPoi()
            } catch (e: Exception) {
                AnalysisUtil.recordException(e, "favorite: clear recent")
            }
            updatePoiAddress()
        }
    }
}
