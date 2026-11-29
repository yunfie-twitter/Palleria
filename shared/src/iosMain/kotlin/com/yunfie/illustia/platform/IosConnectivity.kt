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
 */
@OptIn(ExperimentalForeignApi::class)
class IosConnectivity : Connectivity {
    private val flags: UInt = readFlags()

    override fun isWifiConnected(): Boolean = isReachable() && !isCellular()

    override fun isOffline(): Boolean = !isReachable()

    override fun isMetered(): Boolean = isReachable() && isCellular()

    private fun isReachable(): Boolean =
        (flags and kSCNetworkReachabilityFlagsReachable) != 0u &&
            (flags and kSCNetworkReachabilityFlagsConnectionRequired) == 0u

    private fun isCellular(): Boolean = (flags and kSCNetworkReachabilityFlagsIsWWAN) != 0u

    private fun readFlags(): UInt =
        memScoped {
            val reachability =
                SCNetworkReachabilityCreateWithName(null, "apple.com")
                    ?: return@memScoped 0u
            val out = alloc<SCNetworkReachabilityFlagsVar>()
            if (SCNetworkReachabilityGetFlags(reachability, out.ptr)) out.value else 0u
        }
}
