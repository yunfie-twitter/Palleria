package com.yunfie.illustia

import android.Manifest
import android.app.ActivityManager
import android.app.HandoffActivityData
import android.app.HandoffActivityDataRequestInfo
import android.app.HandoffActivityParams
import android.app.LocaleManager
import android.app.assist.AssistContent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import coil3.SingletonImageLoader
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.yunfie.illustia.data.NativeImageAnalysis
import com.yunfie.illustia.data.proxyPixivImageUrl
import com.yunfie.illustia.nativebridge.AssistantContentProvider
import com.yunfie.illustia.nativebridge.NativeIntentRouter
import com.yunfie.illustia.nativebridge.toIncomingLink
import com.yunfie.illustia.platform.AppStrings
import com.yunfie.illustia.platform.PlatformCapabilities
import com.yunfie.illustia.platform.StringKey
import com.yunfie.illustia.settings.AppFont
import com.yunfie.illustia.settings.FeatureFlag
import com.yunfie.illustia.settings.appLanguageLocaleList
import com.yunfie.illustia.settings.isAppDarkTheme
import com.yunfie.illustia.settings.isFeatureEnabled
import com.yunfie.illustia.settings.rememberAppThemeColors
import com.yunfie.illustia.ui.IllustiaApp
import com.yunfie.illustia.ui.components.PixivImageHeaders
import com.yunfie.illustia.ui.components.ProvideSystemUiCoverage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.defaultTextStyles

internal fun disableNavigationBarContrastEnforcement(window: android.view.Window) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
    }
}

private val MiSansFontFamily by lazy {
    FontFamily(
        Font(R.font.mi_sans_light, FontWeight.Light),
        Font(R.font.mi_sans_regular, FontWeight.Normal),
        Font(R.font.mi_sans_medium, FontWeight.Medium),
        Font(R.font.mi_sans_demibold, FontWeight.SemiBold),
        Font(R.font.mi_sans_bold, FontWeight.Bold),
        Font(R.font.mi_sans_heavy, FontWeight.Black),
        Font(R.font.mi_sans_extra_light, FontWeight.ExtraLight),
        Font(R.font.mi_sans_thin, FontWeight.Thin),
    )
}

@Suppress("LargeClass")
class MainActivity : FragmentActivity() {
    private companion object {
        const val LEGACY_STORAGE_PERMISSION_REQUEST_CODE = 25
        const val STARTUP_POST_WORK_DELAY_MS = 400L
        const val CRASH_GUARD_STABLE_UPTIME_MS = 8_000L
        const val SPLASH_EXIT_ANIMATION_DURATION_MS = 140L
        const val SPLASH_MIN_ANIMATION_DURATION_MS = 60L
        const val SPLASH_ICON_EXIT_TARGET_SCALE = 1.15f
        const val SPLASH_EASING_CONTROL_X1 = 0.4f
        const val SPLASH_EASING_CONTROL_X2 = 0.2f
        const val REFRESH_RATE_NORMAL = 60f
        const val REFRESH_RATE_HIGH_MAX = 120f
        const val REFRESH_RATE_CATEGORY_HIGH = 3
        const val TASK_SNAPSHOT_BLUR_RADIUS = 60f
        const val SYSTEM_UI_TRANSITION_SETTLE_MS = 300L

        val hasArrSupportMethod by lazy(LazyThreadSafetyMode.NONE) {
            runCatching { Display::class.java.getMethod("hasArrSupport") }.getOrNull()
        }
        val getSuggestedFrameRateMethod by lazy(LazyThreadSafetyMode.NONE) {
            runCatching { Display::class.java.getMethod("getSuggestedFrameRate", Int::class.javaPrimitiveType) }.getOrNull()
        }
        val taskSnapshotBlurEffect: RenderEffect? by lazy(LazyThreadSafetyMode.NONE) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                RenderEffect.createBlurEffect(
                    TASK_SNAPSHOT_BLUR_RADIUS,
                    TASK_SNAPSHOT_BLUR_RADIUS,
                    Shader.TileMode.CLAMP,
                )
            } else {
                null
            }
        }
    }

    private val viewModel by viewModels<IllustiaViewModel> {
        IllustiaViewModelFactory(application)
    }
    private val dynamicHzController =
        com.yunfie.illustia.platform
            .DefaultDynamicHzController()
    private var lastHandledClipboardText: String? = null
    private var appliedRefreshRateHint: Float? = null
    private var processLifecycleObserver: DefaultLifecycleObserver? = null
    private var appliedAppLanguage: String? = null
    private var appliedDarkTheme: Boolean? = null

    // 設定変更時に書き戻すための、解決済みのアプリテーマ。デバイスのナイトモードではなく
    // アプリ設定（themeMode）から決まるため、onConfigurationChanged ではこちらを使う。
    private var resolvedAppDarkTheme: Boolean? = null
    private var isSnapshotBlurApplied = false
    private var appliedSecureWindowFlag: Boolean? = null
    private var appliedRecentsScreenshotEnabled: Boolean? = null
    private var clipboardDetectionJob: Job? = null
    private var isSystemUiTransitionSettling = false
    private var pendingSystemUiRestore: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // プライバシーモード ON 時はスプラッシュも電卓アプリ風にする
        if (DummyAppIconSwitcher.isPrivacyLauncherEnabled(applicationContext)) {
            setTheme(R.style.AppTheme_Splash_Calculator)
        }
        val splashScreen = installSplashScreen()

        // core-splashscreen の互換実装を使い、API 25 以降で同じフェードアウト＆ズームアウトにする。
        splashScreen.setOnExitAnimationListener { splashScreenView ->
            val splashView = splashScreenView.view
            val iconView = splashScreenView.iconView

            val animDurationScale =
                runCatching {
                    android.provider.Settings.Global.getFloat(
                        contentResolver,
                        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    )
                }.getOrDefault(1f)
            if (animDurationScale == 0f) {
                splashScreenView.remove()
                return@setOnExitAnimationListener
            }

            val iconScaleX =
                android.animation.ObjectAnimator.ofFloat(
                    iconView,
                    android.view.View.SCALE_X,
                    1f,
                    SPLASH_ICON_EXIT_TARGET_SCALE,
                )
            val iconScaleY =
                android.animation.ObjectAnimator.ofFloat(
                    iconView,
                    android.view.View.SCALE_Y,
                    1f,
                    SPLASH_ICON_EXIT_TARGET_SCALE,
                )
            val iconAlpha = android.animation.ObjectAnimator.ofFloat(iconView, android.view.View.ALPHA, 1f, 0f)
            val splashAlpha = android.animation.ObjectAnimator.ofFloat(splashView, android.view.View.ALPHA, 1f, 0f)

            android.animation.AnimatorSet().apply {
                duration =
                    (SPLASH_EXIT_ANIMATION_DURATION_MS * animDurationScale)
                        .toLong()
                        .coerceAtLeast(SPLASH_MIN_ANIMATION_DURATION_MS)
                interpolator =
                    android.view.animation.PathInterpolator(
                        SPLASH_EASING_CONTROL_X1,
                        0f,
                        SPLASH_EASING_CONTROL_X2,
                        1f,
                    )
                playTogether(splashAlpha, iconScaleX, iconScaleY, iconAlpha)
                addListener(
                    object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            splashScreenView.remove()
                        }
                    },
                )
                start()
            }
        }
        val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        // 設定ロード前の暫定値。ロード後にアプリ設定から解決した値で上書きされる。
        resolvedAppDarkTheme = isDark
        applySystemBarAppearance(isDark)
        super.onCreate(savedInstanceState)
        // Warm up ViewModel immediately so settings/cache loading starts in parallel with window setup.
        viewModel
        // OSデフォルトのWindow背景を破棄し、最下層のオーバードローを消滅させる
        window.setBackgroundDrawable(null)
        // Keep the first frame protected until the async settings/lock state is known.
        setWindowSecureFlag(true)
        lastHandledClipboardText = null

        setContent {
            val presentation =
                remember(viewModel) {
                    viewModel.uiState.map { it.activityPresentation() }.distinctUntilChanged()
                }
            val uiState by presentation.collectAsStateWithLifecycle(initialValue = viewModel.uiState.value.activityPresentation())
            val settings = uiState.settings
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && resources.configuration.isScreenWideColorGamut) {
                LaunchedEffect(settings.wideColorGamutEnabled) {
                    window.colorMode =
                        if (settings.wideColorGamutEnabled) {
                            ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
                        } else {
                            ActivityInfo.COLOR_MODE_DEFAULT
                        }
                }
            }
            val appLocked = uiState.appLocked
            val settingsLoaded = uiState.settingsLoaded
            val imageLoaderReady by (application as IllustiaApplication).imageLoaderReady.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            var artworkAccent by remember { mutableStateOf<Int?>(null) }
            val selectedArtwork = uiState.selectedIllust
            LaunchedEffect(
                settings.artworkThemeEnabled,
                selectedArtwork?.id,
                settings.pixivImageProxyBaseUrl,
            ) {
                artworkAccent = null
                if (!settings.artworkThemeEnabled || selectedArtwork == null) return@LaunchedEffect
                runCatching {
                    val url = selectedArtwork.previewUrl.ifBlank { selectedArtwork.imageUrl }
                    val request =
                        ImageRequest
                            .Builder(this@MainActivity)
                            .data(proxyPixivImageUrl(url, settings.pixivImageProxyBaseUrl))
                            .httpHeaders(PixivImageHeaders)
                            .size(160)
                            .build()
                    val result = SingletonImageLoader.get(this@MainActivity).execute(request)
                    if (result is SuccessResult) {
                        withContext(Dispatchers.Default) {
                            NativeImageAnalysis.dominantColor(result.image.toBitmap())
                        }
                    } else {
                        null
                    }
                }.getOrNull()?.let { artworkAccent = it }
            }
            val themeColors = rememberAppThemeColors(settings, artworkAccent)

            // Force FLAG_SECURE while locked so the app is obscured in recents
            // and screenshots are blocked, regardless of secureWindow setting.
            // Also clear the clipboard to prevent sensitive data leakage.
            LaunchedEffect(settingsLoaded, appLocked, uiState.privacyLocked, settings.secureWindow, settings.appLockEnabled) {
                if (!settingsLoaded) return@LaunchedEffect
                if ((appLocked && settings.appLockEnabled) || uiState.privacyLocked) {
                    setWindowSecureFlag(true)
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (PlatformCapabilities.supportsClipboardClear()) {
                        clipboard?.clearPrimaryClip()
                    } else {
                        @Suppress("DEPRECATION")
                        clipboard?.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                } else {
                    applySecureWindow(settings.secureWindow)
                }
            }

            LaunchedEffect(settingsLoaded, settings.appLanguage) {
                if (!settingsLoaded) return@LaunchedEffect
                applyAppLanguage(settings.appLanguage)
            }

            LaunchedEffect(settingsLoaded, settings.notchOptimization) {
                if (!settingsLoaded) return@LaunchedEffect
                applyNotchOptimization(settings.notchOptimization)
            }

            LaunchedEffect(settingsLoaded, settings.themeMode, systemDark) {
                if (!settingsLoaded) return@LaunchedEffect
                val isDarkTheme = isAppDarkTheme(settings.themeMode, systemDark)
                resolvedAppDarkTheme = isDarkTheme
                applySystemBarAppearance(isDarkTheme)
            }

            // システム ナビゲーションバーの帯はルートの Compose（appNavigationScrim）が
            // アプリ色で塗る。window 側で色を持たせると、全画面からの復帰や各画面の
            // SystemBarAppearanceEffect が透過と不透明を交互に書き込み、帯が点滅し、
            // 透過になった瞬間に前のフレームが残像として見える（#647）。
            // window は常に透過のままにし、色の所有権を Compose 側へ一本化する。
            LaunchedEffect(Unit) {
                window.navigationBarColor = Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
            }

            LaunchedEffect(
                settingsLoaded,
                settings.privacyModeEnabled,
                settings.hideRecents,
                settings.dummyAppName,
                settings.dummyIconVariant,
            ) {
                if (!settingsLoaded) return@LaunchedEffect
                updateRecentsTaskDescription(settings)
            }

            LaunchedEffect(
                settingsLoaded,
                settings.privacyModeEnabled,
                settings.appIconVariant,
                settings.dummyAppName,
                settings.dummyIconVariant,
            ) {
                if (!settingsLoaded) return@LaunchedEffect
                viewModel.applyDummyIconSettings()
            }

            LaunchedEffect(
                settingsLoaded,
                appLocked,
                uiState.privacyLocked,
                settings.dummyAppName,
                uiState.selectedIllust?.title,
                uiState.selectedUserName,
                uiState.activeSearchWord,
                uiState.showUserPage,
            ) {
                if (!settingsLoaded) return@LaunchedEffect
                val appName = AppStrings.get(StringKey.AppName)
                val pageTitle =
                    when {
                        uiState.privacyLocked -> {
                            settings.dummyAppName.ifBlank { appName }
                        }

                        appLocked -> {
                            appName
                        }

                        uiState.selectedIllust != null -> {
                            val illustTitle = uiState.selectedIllust?.title.orEmpty()
                            val artist = uiState.selectedIllust?.artistName.orEmpty()
                            if (artist.isNotBlank()) "$illustTitle - $artist | $appName" else "$illustTitle | $appName"
                        }

                        uiState.showUserPage && uiState.selectedUserName != null -> {
                            "${uiState.selectedUserName} | $appName"
                        }

                        uiState.activeSearchWord.isNotBlank() -> {
                            "${uiState.activeSearchWord} | $appName"
                        }

                        else -> {
                            appName
                        }
                    }
                title = pageTitle
            }

            LaunchedEffect(settingsLoaded) {
                if (!settingsLoaded) return@LaunchedEffect
                androidx.compose.runtime.withFrameNanos { }
                this@MainActivity.lifecycleScope.launch {
                    reportFullyDrawn()
                    registerProcessLifecycleObserverIfNeeded()
                    enableHandoffIfSupported()
                    kotlinx.coroutines.delay(STARTUP_POST_WORK_DELAY_MS)
                    viewModel.loadDeferredStartupData()
                    (application as IllustiaApplication).startPostStartupWork()
                    // 起動直後のフレームだけでなく、レイアウト確定後もしばらく安定して動いていることを
                    // 確認できたら「正常起動」とみなして連続クラッシュ判定をリセットする。
                    // （ガラス UI のネイティブクラッシュは初回フレーム後に起きることがあるため）
                    kotlinx.coroutines.delay(CRASH_GUARD_STABLE_UPTIME_MS)
                    GlassCrashGuard.markHealthy(this@MainActivity)
                }
            }

            val fontFamily =
                remember(settings.appFont) {
                    resolveAppFontFamily(settings.appFont)
                }
            val textStyles =
                remember(settings.appFont) {
                    resolveAppTextStyles(fontFamily)
                }
            LaunchedEffect(dynamicHzController) {
                dynamicHzController.currentMode.collect { mode ->
                    applyAdaptiveRefreshRateHint(mode)
                }
            }
            LaunchedEffect(settingsLoaded, settings.featureFlags) {
                if (settingsLoaded) {
                    applyAdaptiveRefreshRateHint(dynamicHzController.currentMode.value)
                }
            }

            MiuixTheme(colors = themeColors, textStyles = textStyles) {
                CompositionLocalProvider(
                    LocalTextStyle provides LocalTextStyle.current.merge(TextStyle(fontFamily = fontFamily)),
                    com.yunfie.illustia.platform.LocalDynamicHzController provides dynamicHzController,
                ) {
                    ProvideSystemUiCoverage {
                        if (settingsLoaded && imageLoaderReady) {
                            IllustiaApp(viewModel)
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MiuixTheme.colorScheme.surface,
                            ) { }
                        }
                    }
                }
            }
        }
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            AppShortcutRouter.accept(intent)
            viewModel.handleIncomingIntent(intent?.toIncomingLink())
            intent.data = null
            intent.removeExtra(NativeIntentRouter.EXTRA_HANDOFF_URI)
            intent.action = Intent.ACTION_MAIN
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // フォーカス喪失はクイック設定・通知シェード・権限ダイアログ・IME でも発生するが、
        // それらはアプリを背景化しない。ここでタスクスナップショットブラーを適用すると
        // ウィンドウ全体（半径 60px）の RenderEffect が毎回張られ、SystemUI を触るたびに
        // 重くなる。背景化の適用は onStop に一本化し、ここでは戻ってきたときの解除だけを行う。
        //
        // preferredRefreshRate も同じ理由で、SystemUI が前面に出ている間は外す。
        // クイック設定/通知シェードはアクティビティを pause させないため、Boost の
        // ヒントを残したままだと SystemUI のアニメーションがそのレートに引きずられる。
        if (hasFocus) {
            scheduleSystemUiRestore()
        } else {
            markSystemUiTransition()
            clearAdaptiveRefreshRateHint()
        }
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        // クイック設定の展開でも false になる機種があるため、フォーカスが戻る経路
        // (onWindowFocusChanged(true) / onResume) で解除できることを前提に、
        // ここでは背景化を確定させない。実背景化は onStop が担う。
        if (isTopResumedActivity) {
            scheduleSystemUiRestore()
        } else {
            markSystemUiTransition()
            clearAdaptiveRefreshRateHint()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // ランチャー/タスク切替アニメーション中に全画面 RenderEffect を適用すると、
        // 遷移中の GPU 描画とスナップショット生成が重なる。リフレッシュレートだけ先に外し、
        // タスクスナップショットの保護は背景化が確定する onStop で適用する。
        markSystemUiTransition()
        clearAdaptiveRefreshRateHint()
    }

    override fun onResume() {
        super.onResume()
        scheduleSystemUiRestore()
        openPixivUrlFromClipboardIfNeeded()
    }

    override fun onPause() {
        clipboardDetectionJob?.cancel()
        clipboardDetectionJob = null
        markSystemUiTransition()
        clearAdaptiveRefreshRateHint()
        // onPause はクイック設定の展開でも呼ばれることがあり、そのままブラーを張ると
        // SystemUI 操作のたびにウィンドウ全体の RenderEffect を構築してしまう。
        // 実際に背景へ回る場合は onStop が続けて呼ばれるので、そちらで適用する。
        super.onPause()
    }

    override fun onStop() {
        // 背景化が確定した地点。クイック設定や通知シェードでは到達しない。
        cancelPendingSystemUiRestore()
        isSystemUiTransitionSettling = true
        applyTaskSnapshotBlur(isEnteringBackground = true)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            AppShortcutRouter.accept(intent)
            viewModel.handleIncomingIntent(intent?.toIncomingLink())
            intent.data = null
            intent.removeExtra(NativeIntentRouter.EXTRA_HANDOFF_URI)
            intent.action = Intent.ACTION_MAIN
        }
    }

    override fun onProvideAssistContent(outContent: AssistContent) {
        super.onProvideAssistContent(outContent)
        val snapshot = AssistantContentProvider.resolve(viewModel.uiState.value) ?: return
        outContent.webUri = snapshot.webUri.toUri()
        snapshot.structuredData?.let(outContent::setStructuredData)
    }

    @RequiresApi(PlatformCapabilities.HANDOFF_API)
    override fun onHandoffActivityDataRequested(handoffRequestInfo: HandoffActivityDataRequestInfo): HandoffActivityData {
        val state = viewModel.uiState.value
        val activityComponent = ComponentName(this, MainActivity::class.java)
        val handoffUri = currentHandoffUri(state)
        val fallbackUri =
            when {
                state.appLocked || state.privacyLocked -> "https://www.pixiv.net/".toUri()
                handoffUri?.host == "users" -> "https://www.pixiv.net/users/${handoffUri.lastPathSegment}".toUri()
                handoffUri?.host == "illusts" -> "https://www.pixiv.net/artworks/${handoffUri.lastPathSegment}".toUri()
                else -> "https://www.pixiv.net/".toUri()
            }
        val extras =
            PersistableBundle().apply {
                handoffUri?.let { putString(NativeIntentRouter.EXTRA_HANDOFF_URI, it.toString()) }
            }
        return HandoffActivityData
            .Builder(activityComponent)
            .setExtras(extras)
            .setFallbackUri(fallbackUri)
            .build()
    }

    private fun enableHandoffIfSupported() {
        if (!PlatformCapabilities.supportsActivityHandoff()) return

        val params =
            HandoffActivityParams
                .Builder()
                .setAllowHandoffWithoutPackageInstalled(true)
                .build()
        setHandoffEnabled(true, params)
    }

    private fun registerProcessLifecycleObserverIfNeeded() {
        if (processLifecycleObserver != null) return
        val lifecycleObserver =
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    if (viewModel.shouldLockOnReturn()) {
                        viewModel.lockApp()
                    }
                }
            }
        processLifecycleObserver = lifecycleObserver
        androidx.lifecycle.ProcessLifecycleOwner
            .get()
            .lifecycle
            .addObserver(lifecycleObserver)
    }

    private fun requestLegacyStoragePermissionIfNeeded() {
        if (
            PlatformCapabilities.requiresLegacyStoragePermission() &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                LEGACY_STORAGE_PERMISSION_REQUEST_CODE,
            )
        }
    }

    private fun currentHandoffUri(state: IllustiaUiState): Uri? {
        if (state.appLocked || state.privacyLocked) return null
        val selectedUser = state.selectedUser
        val imageViewerIllust = state.imageViewerIllust
        val selectedIllust = state.selectedIllust
        return when {
            state.showUserPage && selectedUser != null -> {
                "pixiv://users/${selectedUser.id}".toUri()
            }

            imageViewerIllust != null -> {
                "pixiv://illusts/${imageViewerIllust.id}?page=${state.imageViewerCurrentPage}".toUri()
            }

            selectedIllust != null -> {
                "pixiv://illusts/${selectedIllust.id}".toUri()
            }

            else -> {
                null
            }
        }
    }

    private fun openPixivUrlFromClipboardIfNeeded() {
        val currentState = viewModel.uiState.value
        if (currentState.appLocked || currentState.privacyLocked || !currentState.settings.autoDetectClipboard) return
        clipboardDetectionJob?.cancel()
        clipboardDetectionJob =
            lifecycleScope.launch {
                val text =
                    withContext(Dispatchers.IO) {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        runCatching {
                            clipboard.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(this@MainActivity)
                                ?.toString()
                                ?.trim()
                        }.getOrNull().orEmpty()
                    }
                if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@launch
                if (text.isNotBlank() && text != lastHandledClipboardText && NativeIntentRouter.parseText(text) != null) {
                    lastHandledClipboardText = text
                    viewModel.handleClipboardText(text)
                }
            }
    }

    private fun setWindowSecureFlag(secure: Boolean) {
        if (appliedSecureWindowFlag == secure) return
        appliedSecureWindowFlag = secure
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun updateRecentsScreenshotEnabled(enabled: Boolean) {
        if (!PlatformCapabilities.supportsRecentsScreenshotControl()) return
        if (appliedRecentsScreenshotEnabled == enabled) return
        appliedRecentsScreenshotEnabled = enabled
        setRecentsScreenshotEnabled(enabled)
    }

    private fun applySecureWindow(secure: Boolean) {
        setWindowSecureFlag(secure)
        // Android 13+ ではタスク切替画面のスクリーンショットも無効化
        updateRecentsScreenshotEnabled(!secure)
    }

    private fun applyTaskSnapshotBlur(isEnteringBackground: Boolean) {
        // Finishing this activity removes its task snapshot; applying a full-window blur
        // during the exit transition only adds GPU work to the Back path.
        if (isFinishing && isEnteringBackground) return
        val settings = viewModel.uiState.value.settings
        if (settings.secureWindow) return

        if (isEnteringBackground) {
            val isBlurEnabled = settings.isFeatureEnabled(com.yunfie.illustia.settings.FeatureFlag.TaskSnapshotBlur)
            if (!isBlurEnabled || isSnapshotBlurApplied) return
            updateRecentsScreenshotEnabled(false)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                window.decorView.setRenderEffect(taskSnapshotBlurEffect)
                window.decorView.invalidate()
            } else {
                setWindowSecureFlag(true)
            }
            isSnapshotBlurApplied = true
        } else {
            if (!isSnapshotBlurApplied) return
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                window.decorView.setRenderEffect(null)
                window.decorView.invalidate()
            } else {
                val appLocked = viewModel.uiState.value.appLocked
                if (!settings.secureWindow && !(appLocked && settings.appLockEnabled)) {
                    setWindowSecureFlag(false)
                }
            }
            updateRecentsScreenshotEnabled(true)
            isSnapshotBlurApplied = false
        }
    }

    private fun applyNotchOptimization(enabled: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val desiredMode =
                if (enabled) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
                }
            if (window.attributes.layoutInDisplayCutoutMode != desiredMode) {
                window.attributes =
                    window.attributes.apply {
                        layoutInDisplayCutoutMode = desiredMode
                    }
            }
        }
    }

    private fun hasDisplayArrSupport(display: Display): Boolean =
        runCatching {
            val method = hasArrSupportMethod ?: return false
            (method.invoke(display) as? Boolean) == true
        }.getOrDefault(false)

    private fun resolveArrRefreshRate(display: Display): Float =
        runCatching {
            val method = getSuggestedFrameRateMethod ?: return REFRESH_RATE_NORMAL
            // Only Boost reaches this helper; Normal clears the hint first.
            (method.invoke(display, REFRESH_RATE_CATEGORY_HIGH) as? Float) ?: REFRESH_RATE_NORMAL
        }.getOrDefault(REFRESH_RATE_NORMAL)

    private fun resolveLegacyRefreshRate(display: Display): Float =
        display.supportedModes.maxOfOrNull { it.refreshRate } ?: REFRESH_RATE_HIGH_MAX

    private fun applyAdaptiveRefreshRateHint(mode: com.yunfie.illustia.platform.DynamicHzMode = dynamicHzController.currentMode.value) {
        if (!PlatformCapabilities.supportsRefreshRateHint()) return
        if (
            mode == com.yunfie.illustia.platform.DynamicHzMode.Normal ||
            viewModel.uiState.value.settings
                .isFeatureEnabled(FeatureFlag.DisableAdaptiveRefreshRate)
        ) {
            clearAdaptiveRefreshRateHint()
            return
        }

        if (isSystemUiTransitionSettling) {
            clearAdaptiveRefreshRateHint()
            return
        }

        // SystemUI のウィンドウ（クイック設定・通知シェード・電源メニュー）が前面にある間は
        // このウィンドウにフォーカスがない。その状態で preferredRefreshRate を張ると
        // ディスプレイ全体のモードが固定され、SystemUI 自身のアニメーションがそのレートに
        // 引きずられる。
        if (!window.decorView.hasWindowFocus()) {
            clearAdaptiveRefreshRateHint()
            return
        }

        val display = window.decorView.display ?: return
        val preferredRefreshRate =
            if (PlatformCapabilities.supportsAdaptiveRefreshRate() && hasDisplayArrSupport(display)) {
                resolveArrRefreshRate(display)
            } else {
                resolveLegacyRefreshRate(display)
            }

        if (preferredRefreshRate <= 0f || appliedRefreshRateHint == preferredRefreshRate) return

        window.attributes =
            window.attributes.apply {
                this.preferredRefreshRate = preferredRefreshRate
            }
        appliedRefreshRateHint = preferredRefreshRate
    }

    private fun clearAdaptiveRefreshRateHint() {
        if (appliedRefreshRateHint == null || !PlatformCapabilities.supportsRefreshRateHint()) return

        window.attributes =
            window.attributes.apply {
                preferredRefreshRate = 0f
            }
        appliedRefreshRateHint = null
    }

    private fun markSystemUiTransition() {
        cancelPendingSystemUiRestore()
        isSystemUiTransitionSettling = true
    }

    private fun scheduleSystemUiRestore() {
        cancelPendingSystemUiRestore()
        isSystemUiTransitionSettling = true
        val decorView = window.decorView
        val restore =
            Runnable {
                pendingSystemUiRestore = null
                if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) || !decorView.hasWindowFocus()) {
                    return@Runnable
                }
                isSystemUiTransitionSettling = false
                applyTaskSnapshotBlur(isEnteringBackground = false)
                applyAdaptiveRefreshRateHint(dynamicHzController.currentMode.value)
            }
        pendingSystemUiRestore = restore
        decorView.postDelayed(restore, SYSTEM_UI_TRANSITION_SETTLE_MS)
    }

    private fun cancelPendingSystemUiRestore() {
        pendingSystemUiRestore?.let(window.decorView::removeCallbacks)
        pendingSystemUiRestore = null
    }

    private suspend fun updateRecentsTaskDescription(settings: com.yunfie.illustia.settings.AppSettings) {
        if (!settings.privacyModeEnabled) return

        val title =
            if (settings.hideRecents) {
                settings.dummyAppName.ifBlank { AppStrings.get(StringKey.AppNameDummy) }
            } else {
                AppStrings.get(StringKey.AppName)
            }

        val iconRes =
            if (settings.hideRecents) {
                resources.getIdentifier(settings.dummyIconVariant, "mipmap", packageName)
            } else {
                R.mipmap.ic_launcher
            }

        val iconBitmap =
            withContext(Dispatchers.IO) {
                if (iconRes != 0) {
                    BitmapFactory.decodeResource(resources, iconRes)
                } else {
                    BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
                }
            }

        val taskDesc =
            ActivityManager.TaskDescription
                .Builder()
                .setLabel(title)
                .setIcon(Icon.createWithBitmap(iconBitmap))
                .build()
        setTaskDescription(taskDesc)
    }

    private fun applySystemBarAppearance(isDarkTheme: Boolean) {
        appliedDarkTheme = isDarkTheme
        enableEdgeToEdge(
            statusBarStyle =
                if (isDarkTheme) {
                    SystemBarStyle.dark(
                        Color.TRANSPARENT,
                    )
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                },
            navigationBarStyle =
                if (isDarkTheme) {
                    SystemBarStyle.dark(
                        Color.TRANSPARENT,
                    )
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                },
        )
        // 全画面（リーダー/ビューア）から戻った直後は OS がバーを不透明色で塗り直す
        // ことがあるため、透明色・コントラスト無効・外観はここで一括して再適用する。
        // ナビゲーションバーの塗り色は常に透過にする。帯の色は Compose 側
        // （appNavigationScrim）が塗るため、ここで不透明色を書くと点滅と残像の原因になる（#647）。
        com.yunfie.illustia.ui.components.TransparentSystemBars
            .applySystemBars(window, isDarkTheme, Color.TRANSPARENT)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // デバイスのナイトモードではなく、アプリ設定から解決済みのテーマを書き戻す。
        // themeMode が "light"/"dark" 固定のとき、デバイス設定で上書きしないため。
        val isDark = resolvedAppDarkTheme ?: return
        if (appliedDarkTheme != isDark) {
            applySystemBarAppearance(isDark)
        }
    }

    private fun applyAppLanguage(language: String) {
        if (appliedAppLanguage == language) return
        appliedAppLanguage = language
        val isSystemAlreadyConfigured =
            language == "system" &&
                if (PlatformCapabilities.supportsPlatformLocaleManager()) {
                    getSystemService(LocaleManager::class.java)?.applicationLocales?.isEmpty != false
                } else {
                    AppCompatDelegate.getApplicationLocales().isEmpty
                }
        if (isSystemAlreadyConfigured) return

        if (PlatformCapabilities.supportsPlatformLocaleManager()) {
            val localeManager = getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                localeManager.applicationLocales = appLanguageLocaleList(language)
            }
        } else {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags(
                    when (language) {
                        "ja" -> "ja-JP"
                        "en" -> "en-US"
                        "ko" -> "ko-KR"
                        "zh-Hans" -> "zh-Hans"
                        "zh-Hant" -> "zh-Hant"
                        else -> ""
                    },
                ),
            )
        }
    }

    private fun resolveAppFontFamily(value: String): FontFamily =
        when (AppFont.fromValue(value)) {
            AppFont.System -> {
                FontFamily.Default
            }

            AppFont.MiSans -> {
                MiSansFontFamily
            }
        }

    private fun resolveAppTextStyles(fontFamily: FontFamily): TextStyles {
        val base = defaultTextStyles()
        if (fontFamily == FontFamily.Default) return base
        return base.copy(
            main = base.main.copy(fontFamily = fontFamily),
            paragraph = base.paragraph.copy(fontFamily = fontFamily),
            body1 = base.body1.copy(fontFamily = fontFamily),
            body2 = base.body2.copy(fontFamily = fontFamily),
            button = base.button.copy(fontFamily = fontFamily),
            footnote1 = base.footnote1.copy(fontFamily = fontFamily),
            footnote2 = base.footnote2.copy(fontFamily = fontFamily),
            headline1 = base.headline1.copy(fontFamily = fontFamily),
            headline2 = base.headline2.copy(fontFamily = fontFamily),
            subtitle = base.subtitle.copy(fontFamily = fontFamily),
            title1 = base.title1.copy(fontFamily = fontFamily),
            title2 = base.title2.copy(fontFamily = fontFamily),
            title3 = base.title3.copy(fontFamily = fontFamily),
            title4 = base.title4.copy(fontFamily = fontFamily),
        )
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_SCROLL &&
            event.metaState and KeyEvent.META_CTRL_ON == 0 &&
            (event.source and InputDevice.SOURCE_CLASS_POINTER != 0)
        ) {
            val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            val hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
            if (vScroll != 0f || hScroll != 0f) {
                val pointerCount = event.pointerCount
                val pointerProperties =
                    Array(pointerCount) { i ->
                        MotionEvent.PointerProperties().also { event.getPointerProperties(i, it) }
                    }
                val pointerCoords =
                    Array(pointerCount) { i ->
                        MotionEvent.PointerCoords().also {
                            event.getPointerCoords(i, it)
                            it.setAxisValue(MotionEvent.AXIS_VSCROLL, it.getAxisValue(MotionEvent.AXIS_VSCROLL) * 2.2f)
                            it.setAxisValue(MotionEvent.AXIS_HSCROLL, it.getAxisValue(MotionEvent.AXIS_HSCROLL) * 2.2f)
                        }
                    }
                val modifiedEvent =
                    MotionEvent.obtain(
                        event.downTime,
                        event.eventTime,
                        event.action,
                        pointerCount,
                        pointerProperties,
                        pointerCoords,
                        event.metaState,
                        event.buttonState,
                        event.xPrecision,
                        event.yPrecision,
                        event.deviceId,
                        event.edgeFlags,
                        event.source,
                        event.flags,
                    )
                val handled = super.dispatchGenericMotionEvent(modifiedEvent)
                modifiedEvent.recycle()
                if (handled) return true
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    var desktopShortcutHandler: ((com.yunfie.illustia.platform.DesktopCommand) -> Boolean)? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && handleKeyDown(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleKeyDown(event: KeyEvent): Boolean {
        com.yunfie.illustia.platform.desktopCommand(event)?.let { command ->
            return event.repeatCount > 0 || desktopShortcutHandler?.invoke(command) == true
        }
        val isAlt = event.isAltPressed
        return when {
            event.keyCode == KeyEvent.KEYCODE_ESCAPE ||
                (isAlt && event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -> {
                if (onBackPressedDispatcher.hasEnabledCallbacks()) {
                    onBackPressedDispatcher.onBackPressed()
                    true
                } else {
                    false
                }
            }

            else -> {
                false
            }
        }
    }

    override fun onDestroy() {
        processLifecycleObserver?.let { observer ->
            androidx.lifecycle.ProcessLifecycleOwner
                .get()
                .lifecycle
                .removeObserver(observer)
            processLifecycleObserver = null
        }
        super.onDestroy()
    }
}
