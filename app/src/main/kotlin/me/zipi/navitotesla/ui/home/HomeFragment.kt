package me.zipi.navitotesla.ui.home

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.method.ScrollingMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.RadioGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.distinctUntilChanged
import androidx.lifecycle.lifecycleScope
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import com.google.android.material.button.MaterialButtonToggleGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.zipi.navitotesla.R
import me.zipi.navitotesla.background.TokenWorker
import me.zipi.navitotesla.databinding.FragmentHomeBinding
import me.zipi.navitotesla.model.SendMode
import me.zipi.navitotesla.model.Token
import me.zipi.navitotesla.model.Vehicle
import me.zipi.navitotesla.service.NaviToTeslaAccessibilityService
import me.zipi.navitotesla.service.NaviToTeslaService
import me.zipi.navitotesla.util.AccessibilityDisclosure
import me.zipi.navitotesla.util.AnalysisUtil
import me.zipi.navitotesla.util.AppUpdaterUtil
import me.zipi.navitotesla.util.PreferencesUtil
import me.zipi.navitotesla.util.RuntimePermissions
import me.zipi.navitotesla.util.TeslaAppDetector
import net.yslibrary.android.keyboardvisibilityevent.KeyboardVisibilityEvent.setEventListener
import net.yslibrary.android.keyboardvisibilityevent.KeyboardVisibilityEventListener

class HomeFragment :
    Fragment(),
    AdapterView.OnItemSelectedListener,
    View.OnClickListener,
    MaterialButtonToggleGroup.OnButtonCheckedListener {
    private lateinit var homeViewModel: HomeViewModel
    private lateinit var binding: FragmentHomeBinding
    private lateinit var naviToTeslaService: NaviToTeslaService

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        if (this.activity != null) {
            this.requireActivity().window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        homeViewModel = ViewModelProvider(requireActivity())[HomeViewModel::class.java]
        binding = FragmentHomeBinding.inflate(inflater, container, false)
        val root: View = binding.root

        // 첫 프레임 깜빡임 방지: shareMode 를 동기로 읽어 cardToken/cardVehicle visibility 즉시 적용.
        // LiveData observer 가 이후 같은 값으로 재호출해도 멱등.
        val initialShareMode = PreferencesUtil.getStringSync("shareMode", "app") ?: "app"
        applyShareModeVisibility(useApi = initialShareMode == "api")

        homeViewModel.vehicleListLiveData.distinctUntilChanged().observe(viewLifecycleOwner) { updateSpinner() }
        homeViewModel.tokenLiveData.distinctUntilChanged().observe(viewLifecycleOwner) { renderToken() }
        homeViewModel.appVersion.distinctUntilChanged().observe(viewLifecycleOwner) { renderVersion() }
        homeViewModel.isUpdateAvailable.distinctUntilChanged().observe(viewLifecycleOwner) { renderVersion() }
        homeViewModel.refreshToken.distinctUntilChanged().observe(viewLifecycleOwner) { refreshToken: String ->
            getAccessTokenAndVehicles(refreshToken)
        }
        homeViewModel.isInstalledTeslaApp.distinctUntilChanged().observe(viewLifecycleOwner) { isInstalled: Boolean ->
            onChangeTeslaAppInstalled(isInstalled)
        }
        homeViewModel.shareMode.distinctUntilChanged().observe(viewLifecycleOwner) { mode: String ->
            onChangedTeslaShareMode(
                mode,
            )
        }
        binding.txtAccessToken.movementMethod = ScrollingMovementMethod()
        binding.radioGroupShareMode.addOnButtonCheckedListener(this)
        setEventListener(
            requireActivity(),
            KeyboardVisibilityEventListener { isOpen: Boolean ->
                binding.txtVersion.visibility = if (isOpen) View.INVISIBLE else View.VISIBLE
            },
        )
        binding.btnSave.setOnClickListener(this)
        binding.btnPaste.setOnClickListener(this)
        binding.btnTokenClear.setOnClickListener(this)
        binding.txtVersion.setOnClickListener(this)
        binding.btnAccessibilityDetail.setOnClickListener { showAccessibilityTeaser() }
        binding.btnAccessibilityCardClose.setOnClickListener {
            lifecycleScope.launch {
                AccessibilityDisclosure.dismissGuide()
                bindAccessibilityGuide()
            }
        }
        setupSendModeRadios()
        loadSendModeRadios()
        return root
    }

    override fun onDestroyView() {
        permissionAlertDialog?.dismiss()
        permissionAlertDialog = null
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            if (PreferencesUtil.isAvailable()) bindAccessibilityGuide()
        }
        advancePrompts()
        lifecycleScope.launch(Dispatchers.Default) {
            launch { updateVersion() }
            launch { updateToken() }
            launch { updateLatestVersion() }
            launch { updateShareMode() }
            launch { homeViewModel.isInstalledTeslaApp.postValue(isTeslaAppInstalled) }
        }
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        naviToTeslaService = NaviToTeslaService(context)
    }

    override fun onClick(view: View) {
        when (view.id) {
            binding.txtVersion.id -> {
                onTxtVersionClicked()
            }

            binding.btnPaste.id -> {
                onBtnPasteClick()
            }

            binding.btnTokenClear.id -> {
                onBtnTokenClearClick()
            }

            binding.btnSave.id -> {
                onBtnSaveClick(binding.txtRefreshToken.text.toString().trim())
            }
        }
    }

    private var permissionAlertDialog: AlertDialog? = null
    private var runtimePermissionInFlight = false
    private val promptMutex = Mutex()

    private val runtimePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onRuntimePermissionResult(it) }

    /** 안내 창은 한 번에 하나만, [showNextPrompt] 순서로 띄운다. 창이 닫히거나 화면으로 돌아오면 다음 순서로 넘어간다. */
    private fun advancePrompts() {
        lifecycleScope.launch { promptMutex.withLock { showNextPrompt() } }
    }

    private suspend fun showNextPrompt() {
        // 저장소를 못 읽으면 기본값으로 권한·안내 창이 떠서 MainActivity 의 초기화 안내를 가림.
        if (!PreferencesUtil.isAvailable()) return
        if (!canShowPrompt()) return
        // 알림을 눌러 들어온 동의 요청은 다른 안내보다 먼저 처리.
        if (nextAction == "requireAccessibility" && promptAccessibility()) return
        if (promptRuntimePermission()) return
        if (promptNotificationListener()) return
        if (resolveShareMode() == "app" && promptOverlayPermission()) return
        if (promptAccessibility()) return
        // 릴리스 조회가 끝날 때까지 다음 안내가 밀리지 않게 따로 돌림.
        lifecycleScope.launch { AppUpdaterUtil.dialog(activity, false) }
    }

    private fun canShowPrompt(): Boolean =
        isResumed &&
            activity?.isFinishing == false &&
            !runtimePermissionInFlight &&
            permissionAlertDialog?.isShowing != true &&
            !AccessibilityDisclosure.isShowing()

    private fun showPrompt(configure: AlertDialog.Builder.() -> Unit) {
        permissionAlertDialog =
            AlertDialog
                .Builder(requireContext())
                .setCancelable(false)
                .apply(configure)
                .show()
    }

    /** 알림 경로는 전문으로 직행하고, 그 외에는 버전당 한 번 1단계 안내를 띄운다. */
    private suspend fun promptAccessibility(): Boolean {
        val activity = activity ?: return false
        if (AccessibilityDisclosure.isActiveAsync(activity)) {
            nextAction = null
            return false
        }
        val fromNotification = nextAction == "requireAccessibility"
        if (!fromNotification && !AccessibilityDisclosure.shouldAutoShow(activity)) return false
        if (!canShowPrompt()) return true
        if (fromNotification) {
            nextAction = null
            AccessibilityDisclosure.show(activity) { onAccessibilityPromptFinished() }
        } else {
            AccessibilityDisclosure.showTeaser(activity) { onAccessibilityPromptFinished() }
        }
        // 전문을 본 뒤 설정으로 넘어가는 사이 1단계 안내가 다시 뜨지 않게 두 경로 모두 기록.
        AccessibilityDisclosure.markAutoShown()
        return true
    }

    private fun onAccessibilityPromptFinished() {
        refreshAccessibilityGuide()
        advancePrompts()
    }

    private fun showAccessibilityTeaser() {
        val activity = activity ?: return
        AccessibilityDisclosure.showTeaser(activity) { refreshAccessibilityGuide() }
    }

    private fun refreshAccessibilityGuide() {
        if (!isAdded) return
        lifecycleScope.launch { bindAccessibilityGuide() }
    }

    private suspend fun bindAccessibilityGuide() {
        val ctx = context ?: return
        if (!isAdded) return
        val visible =
            !AccessibilityDisclosure.isActiveAsync(ctx) && !AccessibilityDisclosure.isGuideDismissedSync()
        binding.cardAccessibility.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private suspend fun promptRuntimePermission(): Boolean {
        val ctx = context ?: return false
        val prompt = RuntimePermissions.firstRunPrompt()
        val missing = withContext(Dispatchers.Default) { RuntimePermissions.missing(ctx, prompt.permissions) }
        if (missing.isEmpty() || PreferencesUtil.getBoolean(prompt.denyKey, false)) return false
        if (!canShowPrompt()) return true
        showPrompt {
            setTitle(R.string.grantPermission)
            setMessage(prompt.rationale)
            setPositiveButton(R.string.confirm) { _: DialogInterface?, _: Int ->
                runtimePermissionInFlight = true
                runtimePermissionLauncher.launch(missing.toTypedArray())
            }
        }
        return true
    }

    private fun onRuntimePermissionResult(result: Map<String, Boolean>) {
        val ctx = context
        val prompt = RuntimePermissions.firstRunPrompt()
        // 요청이 중단되면 빈 결과가 옴. 거부로 남기지 않고 다음에 다시 물음.
        if (ctx == null || result.isEmpty() || RuntimePermissions.missing(ctx, prompt.permissions).isEmpty()) {
            runtimePermissionInFlight = false
            return
        }
        // 화면이 재생성된 뒤 결과가 오면 꺼져 있음. 거부 기록이 끝나기 전에 같은 권한을 다시 묻지 않게 잡아 둠.
        runtimePermissionInFlight = true
        lifecycleScope.launch {
            PreferencesUtil.put(prompt.denyKey, true)
            runtimePermissionInFlight = false
            if (activity?.isFinishing == false && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                showPermissionDeniedDialog()
            }
        }
    }

    private fun showPermissionDeniedDialog() {
        showPrompt {
            setMessage(R.string.guidePermissionDeny)
            setNegativeButton(R.string.close) { _: DialogInterface?, _: Int -> advancePrompts() }
            setPositiveButton(R.string.openAppSettings) { _: DialogInterface?, _: Int -> openAppSettings() }
        }
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ("package:" + requireContext().packageName).toUri())
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private suspend fun promptNotificationListener(): Boolean {
        val ctx = context ?: return false
        val enabled =
            withContext(Dispatchers.IO) {
                NotificationManagerCompat.getEnabledListenerPackages(ctx)
            }
        if (enabled.contains(ctx.packageName)) return false
        if (!canShowPrompt()) return true
        showPrompt {
            setTitle(R.string.grantPermission)
            setMessage(R.string.guideGrantPermission)
            setPositiveButton(R.string.confirm) { _: DialogInterface?, _: Int ->
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        return true
    }

    private suspend fun updateToken() {
        homeViewModel.tokenLiveData.postValue(naviToTeslaService.getToken())
    }

    private fun renderToken() {
        val token: Token? = homeViewModel.tokenLiveData.value
        if (token == null) {
            binding.txtRefreshToken.setText("")
            binding.txtAccessToken.text = ""
        } else {
            binding.txtRefreshToken.setText(token.refreshToken)
            binding.txtAccessToken.text = token.accessToken
            if (homeViewModel.refreshToken.value != token.refreshToken || homeViewModel.vehicleListLiveData.value.isNullOrEmpty()) {
                homeViewModel.refreshToken.postValue(token.refreshToken)
            } else {
                AnalysisUtil.log("skip refresh token fetch, token unchanged and vehicles loaded")
            }
        }
        refreshTokenButtonEnabled()
    }

    private fun onTxtVersionClicked() {
        lifecycleScope.launch(Dispatchers.Default) { AppUpdaterUtil.dialog(activity, true) }
    }

    private fun onBtnPasteClick() {
        if (activity != null) {
            val clipboard = requireActivity().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

            if (clipboard.primaryClip?.getItemAt(0)?.text != null) {
                val pasteData = clipboard.primaryClip!!.getItemAt(0).text.toString().trim()
                if (pasteData.matches("(^[\\w-]*\\.[\\w-]*\\.[\\w-]*$)".toRegex())) {
                    binding.txtRefreshToken.setText(pasteData)
                }
            }
        }
    }

    private fun onBtnTokenClearClick() {
        if (activity == null) return
        AlertDialog
            .Builder(requireActivity())
            .setTitle(getString(R.string.dialogClearTokenTitle))
            .setMessage(getString(R.string.dialogClearTokenMessage))
            .setCancelable(true)
            .setPositiveButton(getString(R.string.delete)) { _: DialogInterface?, _: Int ->
                performTokenClear()
            }.setNegativeButton(getString(R.string.cancel)) { _: DialogInterface?, _: Int -> }
            .show()
    }

    private fun performTokenClear() {
        lifecycleScope.launch(Dispatchers.Default) {
            homeViewModel.vehicleListLiveData.postValue(mutableListOf())
            homeViewModel.refreshToken.postValue("")
            if (context != null) {
                // 다른 사용자 설정 (shareMode, defaultSendMode 등) 보존을 위해 토큰/차량 키만 삭제.
                PreferencesUtil.remove("refreshToken")
                PreferencesUtil.remove("accessToken")
                PreferencesUtil.remove("tokenUpdated")
                PreferencesUtil.remove("vehicleId")
                homeViewModel.tokenLiveData.postValue(naviToTeslaService.getToken())
                TokenWorker.cancelBackgroundWork(requireContext())
                withContext(Dispatchers.Main) {
                    refreshTokenButtonEnabled()
                }
            }
        }
    }

    private fun onBtnSaveClick(refreshToken: String?) {
        if (refreshToken.isNullOrEmpty()) {
            return
        }
        if (homeViewModel.refreshToken.value == refreshToken) {
            return
        }
        homeViewModel.refreshToken.postValue(refreshToken)
    }

    private fun getAccessTokenAndVehicles(refreshToken: String?) {
        if (refreshToken.isNullOrEmpty()) {
            return
        }
        // App 모드는 토큰을 쓰지 않는다. 조회하면 차량 없음 토스트만 뜬다.
        if (PreferencesUtil.getStringSync("shareMode", "app") != "api") {
            return
        }
        if (!binding.btnSave.isEnabled) {
            return
        }
        // Cooldown gate: refreshToken observer → renderToken → may post refreshToken back,
        // which would re-enter this method. tokenChanged + cooldown breaks that loop.
        // Do not remove without re-introducing equivalent loop guard.
        val tokenChanged = homeViewModel.lastFetchedToken != refreshToken
        val noVehicles = homeViewModel.vehicleListLiveData.value.isNullOrEmpty()
        val withinCooldown = (System.currentTimeMillis() - homeViewModel.lastTokenFetchTime) < 10 * 60 * 1000L
        if (!tokenChanged && !noVehicles && withinCooldown) {
            return
        }
        binding.btnSave.isEnabled = false
        binding.btnSave.text = getString(R.string.checking)
        if (activity != null) {
            val focusView = requireActivity().currentFocus
            if (focusView != null) {
                val imm = requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(focusView.windowToken, 0)
            }
        }
        val context: Activity = requireActivity()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val token = naviToTeslaService.refreshToken(refreshToken)
                if (homeViewModel.tokenLiveData.value != token) {
                    homeViewModel.tokenLiveData.postValue(token)
                    TokenWorker.startBackgroundWork(context)
                }
                val vehicleList = naviToTeslaService.getVehicles(token)
                if (vehicleList.isNotEmpty()) {
                    if (naviToTeslaService.loadVehicleId() == 0L) {
                        naviToTeslaService.saveVehicleId(vehicleList[0].id)
                    }
                }
                homeViewModel.lastFetchedToken = refreshToken
                homeViewModel.lastTokenFetchTime = System.currentTimeMillis()
                homeViewModel.vehicleListLiveData.postValue(vehicleList)
                withContext(Dispatchers.Main) {
                    binding.btnSave.isEnabled = true
                    binding.btnSave.text = context.getString(R.string.save)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    binding.btnSave.isEnabled = true
                }
                AnalysisUtil.error("thread inside error", e)
                AnalysisUtil.recordException(e, "home: refresh token and load vehicles")
            }
        }
    }

    private fun updateSpinner() =
        lifecycleScope.launch {
            val id = naviToTeslaService.loadVehicleId()
            val spinnerArray: MutableList<String> = ArrayList()
            if (homeViewModel.vehicleListLiveData.value == null) {
                return@launch
            }
            var spinnerIndex = 0
            for (i in 0 until homeViewModel.vehicleListLiveData.value!!.size) {
                val v: Vehicle = homeViewModel.vehicleListLiveData.value!![i]
                spinnerArray.add(v.displayName)
                if (v.id == id) {
                    spinnerIndex = i
                }
            }
            val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, spinnerArray)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            val spinner = binding.vehicleSelector
            spinner.adapter = adapter
            spinner.setSelection(spinnerIndex)
            spinner.onItemSelectedListener = this@HomeFragment
        }

    override fun onItemSelected(
        adapterView: AdapterView<*>?,
        view: View?,
        i: Int,
        l: Long,
    ) {
        if (homeViewModel.vehicleListLiveData.value != null) {
            val vid: Long = homeViewModel.vehicleListLiveData.value!![i].id
            lifecycleScope.launch(Dispatchers.IO) { naviToTeslaService.saveVehicleId(vid) }
        }
    }

    override fun onNothingSelected(adapterView: AdapterView<*>?) {}

    private fun updateVersion() {
        homeViewModel.appVersion.postValue(AppUpdaterUtil.getCurrentVersion(this.context))
    }

    private suspend fun updateLatestVersion() {
        homeViewModel.isUpdateAvailable.postValue(AppUpdaterUtil.isUpdateAvailable(context))
    }

    private fun renderVersion() {
        val sb = StringBuilder()
        sb.append(homeViewModel.appVersion.value)
        if (homeViewModel.isUpdateAvailable.value == true) {
            sb.append("\n").append("(").append(getString(R.string.updateAvailable)).append(")")
            binding.txtVersion.setTextColor(
                com.google.android.material.color.MaterialColors.getColor(
                    binding.txtVersion,
                    androidx.appcompat.R.attr.colorError,
                ),
            )
        }
        binding.txtVersion.text = sb.toString()
    }

    private val isTeslaAppInstalled: Boolean
        get() = TeslaAppDetector.isInstalled()

    override fun onButtonChecked(
        group: MaterialButtonToggleGroup,
        checkedId: Int,
        isChecked: Boolean,
    ) {
        if (!isChecked) {
            return
        }
        lifecycleScope.launch {
            val shareMode =
                if (checkedId == binding.radioUsingTeslaApp.id) {
                    "app"
                } else {
                    "api"
                }
            if (homeViewModel.shareMode.value == shareMode) {
                return@launch
            }
            homeViewModel.shareMode.postValue(shareMode)
            if (context != null) {
                PreferencesUtil.put("shareMode", shareMode)
            }
            advancePrompts()
        }
    }

    /** 저장된 값이 없으면 Tesla 앱 설치 여부로 정해 저장한다. */
    private suspend fun resolveShareMode(): String {
        PreferencesUtil.getString("shareMode", null)?.let { return it }
        val shareMode = if (isTeslaAppInstalled) "app" else "api"
        PreferencesUtil.put("shareMode", shareMode)
        return shareMode
    }

    private suspend fun updateShareMode() {
        if (activity == null) {
            return
        }
        val shareMode = resolveShareMode()
        homeViewModel.shareMode.postValue(shareMode)
        if (activity == null) {
            return
        }

        withContext(Dispatchers.Main) {
            val targetId =
                if (shareMode == "api") {
                    binding.radioUsingTeslaApi.id
                } else {
                    binding.radioUsingTeslaApp.id
                }
            if (binding.radioGroupShareMode.checkedButtonId != targetId) {
                binding.radioGroupShareMode.check(targetId)
            }
        }
    }

    private fun onChangeTeslaAppInstalled(isInstalled: Boolean) {
        binding.radioUsingTeslaApp.isEnabled = isInstalled
    }

    private fun onChangedTeslaShareMode(mode: String) {
        val useApi = mode != "app"
        applyShareModeVisibility(useApi)
        binding.txtRefreshToken.isEnabled = useApi
        binding.btnPaste.isEnabled = useApi
        binding.btnSave.isEnabled = useApi
        binding.vehicleSelector.isEnabled = useApi
        refreshTokenButtonEnabled()
        if (mode != "app") {
            getAccessTokenAndVehicles(homeViewModel.refreshToken.value)
        }
    }

    private var shareModeVisibilityApplied = false

    private fun applyShareModeVisibility(useApi: Boolean) {
        val visibility = if (useApi) View.VISIBLE else View.GONE
        // cold start (첫 호출) 에는 animation 없이 즉시 적용 — XML 기본 GONE 과 일치하면 noop, Api 모드면 즉시 VISIBLE.
        // 이후 사용자 토글 시 fade + slide bounds (AutoTransition) 으로 자연스럽게 전환.
        if (shareModeVisibilityApplied) {
            val parent = binding.cardToken.parent as? ViewGroup
            if (parent != null) {
                TransitionManager.beginDelayedTransition(
                    parent,
                    AutoTransition().apply { duration = 220 },
                )
            }
        }
        binding.cardToken.visibility = visibility
        binding.cardVehicle.visibility = visibility
        shareModeVisibilityApplied = true
    }

    private fun refreshTokenButtonEnabled() {
        if (!isAdded || view == null) return
        val useApi = binding.radioGroupShareMode.checkedButtonId == binding.radioUsingTeslaApi.id
        // loadTokenSync 는 초기화 대기로 메인을 막을 수 있음.
        lifecycleScope.launch {
            val hasToken = PreferencesUtil.loadToken() != null
            if (!isAdded || view == null) return@launch
            binding.btnTokenClear.isEnabled = useApi && hasToken
        }
    }

    private fun promptOverlayPermission(): Boolean {
        val ctx = context ?: return false
        if (Settings.canDrawOverlays(ctx)) return false
        if (!canShowPrompt()) return true
        showPrompt {
            setTitle(R.string.grantPermission)
            setMessage(R.string.guideGrantOverlayPermission)
            setPositiveButton(R.string.confirm) { _: DialogInterface?, _: Int ->
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, ("package:" + ctx.packageName).toUri()))
            }
            setNegativeButton(R.string.deny) { _: DialogInterface?, _: Int ->
                // 저장이 끝난 뒤 onButtonChecked 가 다음 안내로 넘김.
                binding.radioGroupShareMode.check(binding.radioUsingTeslaApi.id)
            }
        }
        return true
    }

    private fun setupSendModeRadios() {
        binding.radioGroupDefaultSendMode.setOnCheckedChangeListener { _: RadioGroup?, checkedId: Int ->
            when (checkedId) {
                R.id.radioDefaultSendModeRoad -> persistDefaultSendMode(SendMode.ROAD)
                R.id.radioDefaultSendModeJibun -> persistDefaultSendMode(SendMode.JIBUN)
                R.id.radioDefaultSendModeName -> persistDefaultSendMode(SendMode.NAME)
            }
        }
        binding.radioGroupFallbackSendMode.setOnCheckedChangeListener { _: RadioGroup?, checkedId: Int ->
            when (checkedId) {
                R.id.radioFallbackSendModeRoad -> persistFallbackSendMode(SendMode.ROAD)
                R.id.radioFallbackSendModeJibun -> persistFallbackSendMode(SendMode.JIBUN)
                R.id.radioFallbackSendModeName -> persistFallbackSendMode(SendMode.NAME)
            }
        }
    }

    private fun radioIdForDefaultMode(mode: SendMode): Int =
        when (mode) {
            SendMode.JIBUN -> binding.radioDefaultSendModeJibun.id
            SendMode.NAME -> binding.radioDefaultSendModeName.id
            else -> binding.radioDefaultSendModeRoad.id
        }

    private fun radioIdForFallbackMode(mode: SendMode): Int =
        when (mode) {
            SendMode.JIBUN -> binding.radioFallbackSendModeJibun.id
            SendMode.NAME -> binding.radioFallbackSendModeName.id
            else -> binding.radioFallbackSendModeRoad.id
        }

    private fun persistDefaultSendMode(mode: SendMode) {
        lifecycleScope.launch { PreferencesUtil.setDefaultSendMode(mode) }
    }

    private fun persistFallbackSendMode(mode: SendMode) {
        lifecycleScope.launch { PreferencesUtil.setFallbackSendMode(mode) }
    }

    private fun loadSendModeRadios() {
        viewLifecycleOwner.lifecycleScope.launch {
            val default = PreferencesUtil.getDefaultSendMode()
            val fallback = PreferencesUtil.getFallbackSendMode()
            withContext(Dispatchers.Main) {
                if (!isAdded || view == null) return@withContext
                binding.radioGroupDefaultSendMode.setOnCheckedChangeListener(null)
                binding.radioGroupDefaultSendMode.check(radioIdForDefaultMode(default))
                binding.radioGroupFallbackSendMode.setOnCheckedChangeListener(null)
                binding.radioGroupFallbackSendMode.check(radioIdForFallbackMode(fallback))
                setupSendModeRadios()
            }
        }
    }

    companion object {
        var nextAction: String? = null
    }
}
