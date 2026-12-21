package com.yunfie.illustia.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.SystemConfiguration.SCNetworkReachabilityCreateWithName
import platform.SystemConfiguration.SCNetworkReachabilityFlagsVar
import platform.SystemConfiguration.SCNetworkReachabilityGetFlags
import platform.SystemConfiguration.kSCNetworkReachabilityFlagsConnectionRequired
import platform.SystemConfiguration.kSCNetworkReachabilityFlagsIsWWAN
import platform.SystemConfiguration.kSCNetworkReachabilityFlagsReachable

/**
 * `SCNetworkReachability` を使う iOS 実装。
 *
 * Android の `ConnectivityManager` / `NetworkCapabilities` に対応する情報を、到達性フラグから
 * 組み立てる。「接続済み」は `Reachable` が立ち、`ConnectionRequired` が無い状態と定義する。
 *
 * 以前は生成時に一度だけフラグを読むスナップショットだったため、機内モードや Wi-Fi→モバイルの
 * 切替に追従せず「オフラインなのにオンライン」等の誤判定をしていた。状態は呼び出しのたびに読み直す。
 */
@OptIn(ExperimentalForeignApi::class)
class IosConnectivity : Connectivity {
    override fun isWifiConnected(): Boolean = flags().let { isReachable(it) && !isCellular(it) }

    override fun isOffline(): Boolean = !isReachable(flags())

    override fun isMetered(): Boolean = flags().let { isReachable(it) && isCellular(it) }

    private fun isReachable(flags: UInt): Boolean =
        (flags and kSCNetworkReachabilityFlagsReachable) != 0u &&
            (flags and kSCNetworkReachabilityFlagsConnectionRequired) == 0u

    private fun isCellular(flags: UInt): Boolean = (flags and kSCNetworkReachabilityFlagsIsWWAN) != 0u

    private fun flags(): UInt =
        memScoped {
            val reachability =
                SCNetworkReachabilityCreateWithName(null, "apple.com")
                    ?: return@memScoped 0u
            val out = alloc<SCNetworkReachabilityFlagsVar>()
            if (SCNetworkReachabilityGetFlags(reachability, out.ptr)) out.value else 0u
        }
}
