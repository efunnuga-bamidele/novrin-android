package com.dele.ascend

import android.content.Context
import android.content.Intent
import android.net.Uri

/** A Novrin app for Android, as listed in the Novrin Store (novrin-store/catalog/apps.json). */
data class NovrinApp(val storeId: String, val name: String, val tagline: String, val pkg: String, val accent: Long)

/** The whole Novrin family on Android. Mac, Windows and Linux apps are left out: they cannot run here. */
object NovrinApps {
    const val STORE = "org.novrin.store"
    const val HUB_AGENT = "org.aevora.agent"
    private const val STORE_SITE = "https://efunnuga-bamidele.github.io/novrin-store/"

    val ALL = listOf(
        NovrinApp("aevora-echo", "Novrin ECHO", "Your private assistant", "org.aevora.pocket", 0xFF3FA9FF),
        NovrinApp("novrin-store", "Novrin Store", "Install and update Novrin apps", STORE, 0xFF7C5CFF),
        NovrinApp("aevora-agent", "Novrin Hub", "Let Claude help on this device", HUB_AGENT, 0xFF5C6BC0),
        NovrinApp("novrin-vpn", "Novrin VPN", "NordVPN and Surfshark in one", "org.novrin.vpn", 0xFF3554D1),
        NovrinApp("novrin-shield", "Novrin Shield", "Checks this device is safe", "org.novrin.shield", 0xFF1F9C93),
        NovrinApp("aevora-kids", "Novrin Kids", "Learn, earn and grow", "org.novrin.kids", 0xFFFFB300),
        NovrinApp("aevora-parent", "Novrin Parent", "Guide your child's learning", "org.novrin.parent", 0xFF26A69A),
        NovrinApp("circuit-lab", "Circuit Lab", "Build and test circuits", "app.circuitlab.workbench", 0xFF3554D1),
        NovrinApp("aurora-pos", "Aurora POS", "The till for your shop", "com.dele.aurorapos", 0xFFFF7043),
        NovrinApp("wildkin", "Wildkin", "Raise and battle creatures", "com.dele.wildkin", 0xFFE8663A),
        NovrinApp("blockwild", "Blockwild", "Build anything with blocks", "com.efunnuga.blockwild", 0xFF4CAF50),
    )

    fun storeLink(storeId: String) = "novrin://app/$storeId"
    fun webLink(storeId: String) = "$STORE_SITE#/app/$storeId"

    /** Opens the app, or its page in the Novrin Store when it isn't installed (the website if the store is missing too). */
    fun open(ctx: Context, app: NovrinApp): Boolean {
        val pm = ctx.packageManager
        val tries = listOfNotNull(
            pm.getLaunchIntentForPackage(app.pkg),
            Intent(Intent.ACTION_VIEW, Uri.parse(storeLink(app.storeId))).setPackage(STORE),
            Intent(Intent.ACTION_VIEW, Uri.parse(webLink(app.storeId))),
        )
        return tries.any { i -> runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }
}
