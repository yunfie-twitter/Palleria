package com.yunfie.illustia.security

import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yunfie.illustia.AndroidTestBase
import com.yunfie.illustia.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * H4: アプリが平文通信を許可していないことを実機で検証する。
 *  - 同梱の network_security_config.xml の base-config が cleartext を禁止していること
 *  - ApplicationInfo に CLEARTEXT_TRAFFIC 許可フラグが立っていないこと
 */
@RunWith(AndroidJUnit4::class)
class CleartextPolicyTest {
    @Test
    fun networkSecurityConfig_disallowsCleartextInBaseConfig() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val parser = context.resources.getXml(R.xml.network_security_config)
        var baseCleartext: String? = null
        var event = parser.next()
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "base-config") {
                baseCleartext = parser.getAttributeValue(null, "cleartextTrafficPermitted")
            }
            event = parser.next()
        }
        assertTrue(
            "base-config must disable cleartext (was $baseCleartext)",
            baseCleartext.equals("false", ignoreCase = true),
        )
    }

    @Test
    fun application_doesNotPermitCleartextTrafficByDefault() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val appInfo =
            context.packageManager.getApplicationInfo(
                AndroidTestBase.TARGET_PACKAGE,
                android.content.pm.PackageManager.GET_META_DATA,
            )
        val permitsCleartext = (appInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0
        assertFalse("usesCleartextTraffic must not be enabled", permitsCleartext)
    }
}
