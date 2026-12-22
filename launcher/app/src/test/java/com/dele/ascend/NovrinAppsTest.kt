package com.dele.ascend

import org.junit.Assert.assertEquals
import org.junit.Test

class NovrinAppsTest {
    /** The Android apps in the Novrin Store's catalog; the launcher itself is the one left out. */
    @Test fun `every Novrin Android app is listed once`() {
        assertEquals(setOf("aevora-echo", "novrin-store", "aevora-agent", "novrin-vpn", "novrin-shield", "aevora-kids", "aevora-parent",
            "circuit-lab", "aurora-pos", "wildkin", "blockwild"), NovrinApps.ALL.map { it.storeId }.toSet())
        assertEquals(NovrinApps.ALL.size, NovrinApps.ALL.map { it.pkg }.toSet().size)
        assertEquals("org.aevora.pocket", NovrinApps.ALL.first { it.storeId == "aevora-echo" }.pkg)
    }
}
