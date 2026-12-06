package com.shortfilm.app

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class MergedManifestForegroundServiceTest {

    private fun locateMergedManifest(): File {
        val candidates = listOf(
            File("build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml"),
            File("app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Merged debug AndroidManifest.xml not found in: ${candidates.joinToString { it.absolutePath }}"
            )
    }

    @Test
    fun `merged manifest declares all required foreground service permissions and dataSync mediaProcessing types`() {
        val manifestFile = locateMergedManifest()
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile)
        val androidNs = "http://schemas.android.com/apk/res/android"

        val permissions = mutableSetOf<String>()
        val permissionNodes = doc.getElementsByTagName("uses-permission")
        for (i in 0 until permissionNodes.length) {
            val node = permissionNodes.item(i)
            val nameAttr = node.attributes?.getNamedItemNS(androidNs, "name")?.nodeValue
                ?: node.attributes?.getNamedItem("android:name")?.nodeValue
            if (nameAttr != null) permissions += nameAttr
        }

        assertThat(permissions).containsAtLeast(
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING",
            "android.permission.POST_NOTIFICATIONS"
        )

        var renderServiceType: String? = null
        var renderServiceExported: String? = null
        val serviceNodes = doc.getElementsByTagName("service")
        for (i in 0 until serviceNodes.length) {
            val node = serviceNodes.item(i)
            val nameAttr = node.attributes?.getNamedItemNS(androidNs, "name")?.nodeValue
                ?: node.attributes?.getNamedItem("android:name")?.nodeValue
            if (nameAttr == "com.shortfilm.engine.renderer.FilmRenderForegroundService") {
                renderServiceType = node.attributes?.getNamedItemNS(androidNs, "foregroundServiceType")?.nodeValue
                    ?: node.attributes?.getNamedItem("android:foregroundServiceType")?.nodeValue
                renderServiceExported = node.attributes?.getNamedItemNS(androidNs, "exported")?.nodeValue
                    ?: node.attributes?.getNamedItem("android:exported")?.nodeValue
                break
            }
        }

        assertThat(renderServiceExported).isEqualTo("false")
        assertThat(renderServiceType).isNotNull()
        val declaredTypes = renderServiceType!!.split("|").toSet()
        assertThat(declaredTypes).containsExactly("dataSync", "mediaProcessing")
        assertThat(declaredTypes).doesNotContain("shortService")

        // Phase 6 product decision: 100% free app without Play Billing permission
        assertThat(permissions).doesNotContain("com.android.vending.BILLING")

        val usesSdk = doc.getElementsByTagName("uses-sdk").item(0)
        assertThat(usesSdk).isNotNull()
        val targetSdkAttr = usesSdk.attributes?.getNamedItemNS(androidNs, "targetSdkVersion")?.nodeValue
            ?: usesSdk.attributes?.getNamedItem("android:targetSdkVersion")?.nodeValue
        assertThat(targetSdkAttr).isEqualTo("36")
    }
}
