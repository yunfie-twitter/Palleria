package com.yunfie.illustia.data

import com.yunfie.illustia.models.NetworkMode
import com.yunfie.illustia.settings.AppSettings
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.util.concurrent.TimeUnit

internal object PixivNetworkSettings {
    const val APP_API_HOST = "app-api.pixiv.net"
    const val OAUTH_HOST = "oauth.secure.pixiv.net"
    const val ACCOUNT_HOST = "accounts.pixiv.net"
    const val IMAGE_HOST = "i.pximg.net"
    const val IMAGE_STATIC_HOST = "s.pximg.net"

    // Cloudflare IPs used by pixez ECH mode.
    private val ECH_IPS = listOf("104.18.10.118", "104.18.11.118")

    private val ECH_DNS_OVERRIDES =
        mapOf(
            APP_API_HOST to ECH_IPS,
            OAUTH_HOST to ECH_IPS,
            ACCOUNT_HOST to ECH_IPS,
        )

    @JvmStatic
    fun createPixivHttpClient(
        mode: NetworkMode = NetworkMode.Standard,
        dohUrl: String? = null,
        proxySelector: InternalProxySelector? = null,
    ): OkHttpClient {
        val builder =
            OkHttpClient
                .Builder()
                .dispatcher(
                    Dispatcher().apply {
                        maxRequests = 12
                        maxRequestsPerHost = 6
                    },
                ).connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)

        if (proxySelector != null) {
            builder.proxySelector(proxySelector)
        }

        val fallbackDns = if (!dohUrl.isNullOrBlank()) DohDns(dohUrl) else Dns.SYSTEM
        if (mode == NetworkMode.Ech) {
            builder.dns(StaticDns(ECH_DNS_OVERRIDES, fallbackDns))
        } else if (!dohUrl.isNullOrBlank()) {
            builder.dns(fallbackDns)
        }

        return builder.build()
    }
}

internal data class PixivNetworkClientConfig(
    val mode: NetworkMode = NetworkMode.Standard,
    val dohUrl: String? = null,
    val proxyEnabled: Boolean = false,
    val proxyType: String = "socks",
    val proxyHost: String = "",
    val proxyPort: Int = 1080,
    val proxyBypassHosts: String = "",
) {
    companion object {
        fun from(settings: AppSettings): PixivNetworkClientConfig =
            PixivNetworkClientConfig(
                mode = NetworkMode.fromCode(settings.pixivNetworkMode),
                dohUrl = DohDns.resolveUrl(settings.dohProvider, settings.dohCustomUrl),
                proxyEnabled = settings.internalProxyEnabled,
                proxyType = settings.internalProxyType,
                proxyHost = settings.internalProxyHost,
                proxyPort = settings.internalProxyPort,
                proxyBypassHosts = settings.internalProxyBypassHosts,
            )
    }
}

private class StaticDns(
    private val overrides: Map<String, List<String>>,
    private val fallbackDns: Dns = Dns.SYSTEM,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        overrides[hostname]?.let { ips ->
            return ips.map { InetAddress.getByName(it) }
        }
        return fallbackDns.lookup(hostname)
    }
}

internal fun createPixivHttpClient(mode: NetworkMode = NetworkMode.Standard): OkHttpClient =
    PixivNetworkSettings.createPixivHttpClient(mode)

internal fun createPixivHttpClient(config: PixivNetworkClientConfig): OkHttpClient {
    val proxySelector =
        InternalProxySelector.create(
            enabled = config.proxyEnabled,
            type = config.proxyType,
            host = config.proxyHost,
            port = config.proxyPort,
            bypassHostsStr = config.proxyBypassHosts,
        )
    return PixivNetworkSettings.createPixivHttpClient(config.mode, config.dohUrl, proxySelector)
}

internal fun createPixivHttpClient(settings: AppSettings): OkHttpClient = createPixivHttpClient(PixivNetworkClientConfig.from(settings))
