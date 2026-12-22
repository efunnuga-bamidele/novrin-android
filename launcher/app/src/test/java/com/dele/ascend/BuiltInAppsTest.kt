package com.dele.ascend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The built-in apps shipped broken once: their pages were listed in the menu but missing from the app. */
class BuiltInAppsTest {
    private val pages = File("src/main/assets/steam")

    @Test fun `every Steam Toolkit entry has its page in the app`() {
        assertTrue(STEAM_TOOLKIT.isNotEmpty())
        assertEquals(emptyList<String>(), STEAM_TOOLKIT.map { it.file }.filterNot { File(pages, it).isFile })
    }

    @Test fun `every page the Field Kit opens is in the app`() {
        val index = File(pages, "kit/index.html")
        val linked = Regex("\"src\": \"([^\"]+\\.html)\"").findAll(index.readText()).map { it.groupValues[1] }.toList()
        assertTrue("found only ${linked.size}", linked.size >= 19)
        assertEquals(emptyList<String>(), linked.filterNot { File(index.parentFile, it).isFile })
    }

    /** Sockets and Home Assistant on home Wi-Fi speak plain http, which Android blocks unless the app allows it. */
    @Test fun `Android lets My Home reach devices on the home network`() {
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("android:networkSecurityConfig=\"@xml/network_security\""))
        assertTrue(File("src/main/res/xml/network_security.xml").readText().contains("<base-config cleartextTrafficPermitted=\"true\""))
    }
}
