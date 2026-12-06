package my.ourtech.route

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import my.ourtech.route.R
import org.xmlpull.v1.XmlPullParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManifestSecurityTest {
    @Test fun cleartextTrafficAndApplicationBackupAreDisabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val flags = context.applicationInfo.flags
        assertEquals(0, flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
        assertEquals(0, flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test fun allSupportedBackupAndTransferModesExcludeAppData() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rules = context.resources.getXml(R.xml.data_extraction_rules)
        val excludedDomains = mutableMapOf<String, MutableSet<String>>()
        var currentSection: String? = null
        var foundInclude = false
        var event = rules.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (rules.name) {
                    "cloud-backup", "device-transfer", "cross-platform-transfer" -> {
                        currentSection = rules.name
                        excludedDomains[currentSection!!] = mutableSetOf()
                    }
                    "exclude" -> currentSection?.let {
                        excludedDomains.getValue(it).add(rules.getAttributeValue(null, "domain"))
                        assertEquals(".", rules.getAttributeValue(null, "path"))
                    }
                    "include" -> foundInclude = true
                }
            }
            event = rules.next()
        }
        val expectedModes = setOf("cloud-backup", "device-transfer", "cross-platform-transfer")
        val expectedDomains = setOf("root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref")
        assertEquals(expectedModes, excludedDomains.keys)
        assertEquals(true, excludedDomains.values.all { it == expectedDomains })
        assertEquals(false, foundInclude)
    }

    @Test fun legacyBackupRulesExcludeAppData() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rules = context.resources.getXml(R.xml.full_backup_content)
        val excludedDomains = mutableSetOf<String>()
        var foundInclude = false
        var event = rules.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) when (rules.name) {
                "exclude" -> {
                    excludedDomains.add(rules.getAttributeValue(null, "domain"))
                    assertEquals(".", rules.getAttributeValue(null, "path"))
                }
                "include" -> foundInclude = true
            }
            event = rules.next()
        }
        assertEquals(setOf("root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref"), excludedDomains)
        assertEquals(false, foundInclude)
    }

    @Test fun android14PlusConnectionServiceDeclaresSpecialUseAndSubtype() {
        if (Build.VERSION.SDK_INT < 34) return
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = ComponentName(context, ConnectionService::class.java)
        val info = context.packageManager.getServiceInfo(
            component,
            PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong())
        )
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, info.foregroundServiceType)
        assertEquals(
            "Keep the user-initiated VPN connection running",
            context.packageManager.getProperty(PackageManager.PROPERTY_SPECIAL_USE_FGS_SUBTYPE, component).string
        )
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
        )
        assertTrue(packageInfo.requestedPermissions.orEmpty().contains("android.permission.FOREGROUND_SERVICE_SPECIAL_USE"))
    }

    @Test fun wireGuardVpnServiceOptsOutUntilAlwaysOnLifecycleIsIntegrated() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = ComponentName(context, com.wireguard.android.backend.GoBackend.VpnService::class.java)
        val info = context.packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)
        val key = "android.net.VpnService.SUPPORTS_ALWAYS_ON"
        assertTrue("The always-on opt-out must remain explicit until restoration is implemented", info.metaData?.containsKey(key) == true)
        assertFalse("Incomplete always-on restoration must not be exposed in Android Settings", info.metaData?.getBoolean(key, true) ?: true)
    }
}
