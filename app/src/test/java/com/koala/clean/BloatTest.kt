package com.koala.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BloatTest {
    private fun app(pkg: String, label: String, size: Long, system: Boolean = true, enabled: Boolean = true) =
        AppItem(pkg, label, system, size, 0, 0, 0, 0, enabled)

    @Test fun matching() {
        val apps = listOf(
            app("com.google.android.aicore", "AICore", 3000),
            app("com.samsung.android.vm.unknown", "Vision Model", 2000),
            app("com.samsung.android.bixby.agent", "Bixby Voice", 300, enabled = false),
            app("com.sec.android.app.sbrowser", "Samsung Internet", 500),
            app("com.whatsapp", "WhatsApp", 4000, system = false),
            app("com.samsung.android.arzone", "AR Zone", 10),
        )
        val m = BloatList.matches(apps)
        // Bixby déjà désactivée : absente ; Vision Model trouvée par son nom ; « sans risque » d'abord, par taille
        assertEquals(listOf("AICore", "Vision Model", "AR Zone", "Samsung Internet"), m.map { it.second.label })
        assertTrue(m.last().first.safe.not())
        assertTrue(BloatList.all.all { it.role.isNotBlank() && it.pkgs.isNotEmpty() })
    }
}
