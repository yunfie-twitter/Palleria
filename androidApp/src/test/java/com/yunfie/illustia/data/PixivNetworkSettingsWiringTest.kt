package com.yunfie.illustia.data

import com.yunfie.illustia.models.NetworkMode
import com.yunfie.illustia.settings.AppSettings
import com.yunfie.illustia.settings.resolveRebasedSettingsForWrite
import com.yunfie.illustia.settings.store.STARTUP_LOGGED_IN_TOKEN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PixivNetworkSettingsWiringTest {
    @Test
    fun clientConfigDistinguishesDohAndInternalProxyChanges() {
        val plain = PixivNetworkClientConfig.from(AppSettings(pixivNetworkMode = "standard"))
        val withDoh = PixivNetworkClientConfig.from(AppSettings(pixivNetworkMode = "standard", dohProvider = "cloudflare"))
        val withProxy =
            PixivNetworkClientConfig.from(
                AppSettings(
                    pixivNetworkMode = "standard",
                    internalProxyEnabled = true,
                    internalProxyHost = "127.0.0.1",
                    internalProxyPort = 1080,
                ),
            )

        assertNotEquals(plain, withDoh)
        assertNotEquals(plain, withProxy)
        assertNotEquals(withDoh, withProxy)
    }

    @Test
    fun compatModePreservesConfiguredDohAndProxyOnHttpClient() {
        val config =
            PixivNetworkClientConfig.from(
                AppSettings(
                    pixivNetworkMode = "compat",
                    dohProvider = "cloudflare",
                    internalProxyEnabled = true,
                    internalProxyType = "socks",
                    internalProxyHost = "127.0.0.1",
                    internalProxyPort = 9050,
                ),
            )
        assertEquals(NetworkMode.Compat, config.mode)
        val client = createPixivHttpClient(config)
        try {
            assertTrue("Compat mode must preserve DohDns", client.dns is DohDns)
            assertTrue("Proxy must be InternalProxySelector", client.proxySelector is InternalProxySelector)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test
    fun resolveUrlRejectsNonHttpsCustomDohUrl() {
        assertNull(DohDns.resolveUrl("custom", "http://127.0.0.1/dns-query"))
        assertNull(DohDns.resolveUrl("custom", "ftp://dns.example/dns-query"))
        assertEquals("https://dns.example/dns-query", DohDns.resolveUrl("custom", "  https://dns.example/dns-query  "))
    }

    @Test
    fun rebasedSettingsAllowsClearingDiscordTokenWhilePreservingOnStartupSnapshot() {
        val persisted = AppSettings(refreshToken = "real-token", discordToken = "secret-discord")
        val clearedFromHydrated =
            resolveRebasedSettingsForWrite(
                settings = persisted.copy(discordToken = ""),
                base = persisted,
                persisted = persisted,
            )
        assertEquals("", clearedFromHydrated.discordToken)

        val startupSnapshot = AppSettings(refreshToken = STARTUP_LOGGED_IN_TOKEN, discordToken = "", lastSeenAppVersionCode = 235)
        val preservedFromStartup =
            resolveRebasedSettingsForWrite(
                settings = startupSnapshot,
                base = persisted,
                persisted = persisted,
            )
        assertEquals("secret-discord", preservedFromStartup.discordToken)
    }
}
