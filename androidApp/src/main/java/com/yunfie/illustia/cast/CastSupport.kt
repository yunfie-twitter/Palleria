package com.yunfie.illustia.cast

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.view.ContextThemeWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.images.WebImage

/**
 * Chromecast（実験的）の中核。CastContext の初期化、接続ボタン、画像送信をまとめる。
 *
 * Default Media Receiver に画像(MIME image)の URL を投げると、その画像をそのまま表示する。
 * pixiv の画像 URL は Referer 検証があるため、画像プロキシ設定済みの URL を渡す前提。
 * プロキシが無い場合は受信機側の取得に失敗することがある（ベストエフォート）。
 */
object CastSupport {
    private val initGate = CastInitializationGate()

    /** 明示的に開始した探索のコールバック。二重登録を避けるため保持する。 */
    private var discoveryCallback: androidx.mediarouter.media.MediaRouter.Callback? = null

    /** CastContext はプロセスで 1 度だけ初期化する。フラグ OFF でも呼ばれた時だけ動く。 */
    fun ensureInitialized(context: Context) {
        // 初回失敗（MediaRouter 未準備など）で以後ずっと使えなくならないよう、成功時のみ確定する。
        val ok =
            initGate.runInitialization {
                val castContext = CastContext.getSharedInstance(context.applicationContext)
                android.util.Log.i(
                    "PalleriaCast",
                    "CastContext initialized; mergedSelector=${runCatching { castContext.mergedSelector }.getOrNull()}",
                )
                val router = androidx.mediarouter.media.MediaRouter.getInstance(context.applicationContext)
                android.util.Log.i("PalleriaCast", "DIAG defaultRoute=${router.defaultRoute?.name}")
                android.util.Log.i("PalleriaCast", "DIAG routeCount=${router.routes.size}")
                router.routes.forEach { r ->
                    android.util.Log.i(
                        "PalleriaCast",
                        "DIAG route name=${r.name} desc=${r.description} connState=${r.connectionState} enabled=${r.isEnabled} deviceType=${r.deviceType} playbackType=${r.playbackType}",
                    )
                }
                val selector = runCatching { castContext.mergedSelector }.getOrNull()
                android.util.Log.i(
                    "PalleriaCast",
                    "DIAG selectableByCast=${
                        selector?.let { s -> router.routes.count { runCatching { it.matchesSelector(s) }.getOrDefault(false) } }
                    }",
                )
            }
        if (!ok) android.util.Log.w("PalleriaCast", "CastContext init failed; will retry on next call")
    }

    /**
     * Cast デバイスの探索を明示的に開始する。
     *
     * `MediaRouteButton` は自分に合うルートが 0 件のあいだ自身を GONE にして探索も
     * 止めてしまうため、初回起動時（mDNS 結果がまだ出ていない）に固定されると
     * 一覧が永久に空になる。MediaRouter のコールバックを直接登録して探索を回し、
     * 発見できたら止める。
     */
    fun startDiscovery(
        context: Context,
        selector: androidx.mediarouter.media.MediaRouteSelector,
    ) {
        val router = androidx.mediarouter.media.MediaRouter.getInstance(context)
        discoveryCallback?.let { router.removeCallback(it) }
        val callback =
            object : androidx.mediarouter.media.MediaRouter.Callback() {
                override fun onRouteAdded(
                    router: androidx.mediarouter.media.MediaRouter,
                    route: androidx.mediarouter.media.MediaRouter.RouteInfo,
                ) {
                    if (!runCatching { route.matchesSelector(selector) }.getOrDefault(false)) return
                    android.util.Log.i("PalleriaCast", "discovered route: ${route.name}")
                    // 1 件でも見つかればボタンは自前で表示に切り替わる。探索は止めてよい。
                    router.removeCallback(this)
                    if (discoveryCallback === this) discoveryCallback = null
                }
            }
        discoveryCallback = callback
        runCatching {
            router.addCallback(
                selector,
                callback,
                androidx.mediarouter.media.MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY,
            )
            android.util.Log.i("PalleriaCast", "startDiscovery: callback registered")
        }.onFailure {
            android.util.Log.e("PalleriaCast", "startDiscovery failed", it)
        }
    }

    /** 現在のキャストセッション（未接続なら null）。未初期化でも安全に null を返す。 */
    fun currentSession(context: Context): CastSession? {
        ensureInitialized(context)
        return runCatching {
            CastContext.getSharedInstance(context.applicationContext).sessionManager.currentCastSession
        }.getOrNull()
    }

    /**
     * 接続中のレシーバーへ画像を送る。未接続なら false を返す（呼び出し側でトースト表示など）。
     */
    fun castImage(
        context: Context,
        title: String,
        url: String,
        contentType: String,
    ): Boolean {
        val session = if (url.isBlank()) null else currentSession(context)
        val client = session?.remoteMediaClient
        if (client == null) return false
        val metadata =
            MediaMetadata(MediaMetadata.MEDIA_TYPE_PHOTO).apply {
                putString(MediaMetadata.KEY_TITLE, title)
                if (url.startsWith("https://")) addImage(WebImage(android.net.Uri.parse(url)))
            }
        val info =
            MediaInfo
                .Builder(url, contentType)
                .setMetadata(metadata)
                .setStreamType(MediaInfo.STREAM_TYPE_NONE)
                .build()
        client.load(info)
        return true
    }

    /** 接続状態が変化したときに呼ばれるリスナーを登録する。解除用のリスナーを返す。 */
    fun addSessionListener(
        context: Context,
        listener: SessionManagerListener<CastSession>,
    ): Boolean {
        ensureInitialized(context)
        return runCatching {
            CastContext
                .getSharedInstance(context.applicationContext)
                .sessionManager
                .addSessionManagerListener(listener, CastSession::class.java)
            true
        }.getOrDefault(false)
    }

    fun removeSessionListener(
        context: Context,
        listener: SessionManagerListener<CastSession>,
    ) {
        runCatching {
            CastContext
                .getSharedInstance(context.applicationContext)
                .sessionManager
                .removeSessionManagerListener(listener, CastSession::class.java)
        }
    }

    /** 接続状態を Compose の state として購読する。SessionManagerListener を登録/解除する。 */
    @Composable
    fun rememberCastConnected(context: Context): Boolean {
        ensureInitialized(context)
        var connected by remember(context) {
            mutableStateOf(runCatching { currentSession(context) != null }.getOrDefault(false))
        }
        DisposableEffect(context) {
            val listener =
                object : SessionManagerListener<CastSession> {
                    override fun onSessionStarted(
                        session: CastSession,
                        sessionId: String,
                    ) {
                        connected = true
                    }

                    override fun onSessionResumed(
                        session: CastSession,
                        wasSuspended: Boolean,
                    ) {
                        connected = true
                    }

                    override fun onSessionEnded(
                        session: CastSession,
                        error: Int,
                    ) {
                        connected = false
                    }

                    override fun onSessionSuspended(
                        session: CastSession,
                        reason: Int,
                    ) {
                        connected = false
                    }

                    override fun onSessionStarting(session: CastSession) = Unit

                    override fun onSessionStartFailed(
                        session: CastSession,
                        error: Int,
                    ) {
                        connected = false
                    }

                    override fun onSessionEnding(session: CastSession) = Unit

                    override fun onSessionResuming(
                        session: CastSession,
                        sessionId: String,
                    ) = Unit

                    override fun onSessionResumeFailed(
                        session: CastSession,
                        error: Int,
                    ) {
                        connected = false
                    }
                }
            addSessionListener(context, listener)
            onDispose { removeSessionListener(context, listener) }
        }
        return connected
    }
}

/**
 * Android の MediaRouteButton を Compose に埋め込む。
 * MediaRouteButton は AppCompat テーマを要求するため、Theme.AppCompat でラップする。
 * 接続可能なデバイスが無いときは MediaRouteButton が自動的に非表示になる。
 */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val themedContext: Context =
        remember(context) { ContextThemeWrapper(context, com.yunfie.illustia.R.style.CastMediaRouteButton) }
    // Cast の mDNS 探索には近くのデバイス権限 (Android 13+) / 位置情報権限 (12 以下) が要る。
    // 未許可だと探索が空のままなので、ボタン表示時に一度だけ要求する。
    val requiredPermission = remember(context) { nearbyPermission() }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(requiredPermission) {
        if (requiredPermission != null &&
            ContextCompat.checkSelfPermission(context, requiredPermission) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(requiredPermission)
        }
    }
    CastSupport.ensureInitialized(context)
    android.util.Log.i("PalleriaCast", "CastButton composed")
    AndroidView(
        modifier = modifier,
        factory = {
            MediaRouteButton(themedContext).apply {
                dialogFactory = CastRouteDialogFactory()
                // MediaRouteButton は onAttachedToWindow の時点で routeSelector を見て
                // MediaRouter に探索を登録する。factory 時点ではまだ空セレクタなので、
                // ここで同期的に Cast のセレクタを入れてからアタッチさせる必要がある。
                // 空のままアタッチすると探索が登録されず、一覧が永久に空になる。
                val initialSelector =
                    runCatching {
                        CastContext.getSharedInstance(context.applicationContext).mergedSelector
                    }.getOrNull()
                if (initialSelector != null) {
                    setRouteSelector(initialSelector)
                    // MediaRouteButton は「自分のセレクタに合うルートが1つも無い」間は
                    // 自分自身を GONE にして探索も止める。初回起動時はまだ mDNS 結果が
                    // 無いため必ずこの状態に入り、押せない・出ないまま固定されてしまう。
                    // 探索を明示的に開始して結果が届くようにする（結果が来れば SDK が
                    // 自身の visible を更新する）。
                    CastSupport.startDiscovery(context.applicationContext, initialSelector)
                } else {
                    android.util.Log.w("PalleriaCast", "mergedSelector unavailable; not set before attach")
                }
                // Cast デバイスの探索を有効にする。セレクタは上で同期設定済みだが、
                // CastContext の初期化タイミング次第では空のことがあるため、
                // Executor 版でも再設定して取りこぼしを防ぐ。
                CastButtonFactory
                    .setUpMediaRouteButton(
                        context,
                        ContextCompat.getMainExecutor(context),
                        this,
                    ).addOnSuccessListener {
                        android.util.Log.i(
                            "PalleriaCast",
                            "setUpMediaRouteButton success: routeSelector=$routeSelector; visible=$visibility attached=$isAttachedToWindow",
                        )
                    }.addOnFailureListener {
                        android.util.Log.e("PalleriaCast", "setUpMediaRouteButton failed", it)
                    }
            }
        },
    )
}

/** この端末で Cast 探索に必要な実行時権限。不要なら null。 */
private fun nearbyPermission(): String? =
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> android.Manifest.permission.NEARBY_WIFI_DEVICES
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> android.Manifest.permission.ACCESS_FINE_LOCATION
        else -> null
    }
