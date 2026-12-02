package com.koala.clean

/** Une appli système qu'on peut désactiver, avec son rôle en une phrase. */
class Bloat(val pkgs: List<String>, val name: String, val role: String, val safe: Boolean, val labels: List<String> = emptyList())

/** Sélection pour Galaxy S25 (One UI) : « safe » = inutile pour la plupart des gens, sinon selon l'usage. */
object BloatList {
    val all = listOf(
        // IA embarquée
        Bloat(listOf("com.google.android.aicore"), "AICore", "IA Google hors ligne (Gemini Nano) : résumés et suggestions dans les applis Google", true),
        Bloat(listOf("com.samsung.android.visionmodel", "com.samsung.android.vision.model"), "Vision Model", "IA Samsung : retouche générative, aide à la rédaction, traduction en direct", true, listOf("Vision Model")),
        // Bixby
        Bloat(listOf("com.samsung.android.bixby.agent"), "Bixby Voice", "Assistant vocal de Samsung", true),
        Bloat(listOf("com.samsung.android.bixby.wakeup"), "Réveil vocal Bixby", "Écoute de « Hi Bixby »", true),
        Bloat(listOf("com.samsung.android.visionintelligence"), "Bixby Vision", "Reconnaissance d'objets par l'appareil photo", true),
        Bloat(listOf("com.samsung.systemui.bixby2"), "Bixby (interface)", "Bouton et écran Bixby", true),
        // Réalité augmentée
        Bloat(listOf("com.samsung.android.arzone"), "AR Zone", "Effets de réalité augmentée", true),
        Bloat(listOf("com.samsung.android.aremoji"), "AR Emoji", "Avatars animés", true),
        Bloat(listOf("com.samsung.android.aremojieditor"), "Éditeur AR Emoji", "Création d'avatars", true),
        Bloat(listOf("com.samsung.android.ardrawing"), "AR Doodle", "Dessins en réalité augmentée", true),
        // Samsung divers
        Bloat(listOf("com.samsung.android.app.spage"), "Samsung Free", "Page d'actualités à gauche de l'accueil", true),
        Bloat(listOf("com.samsung.sree"), "Samsung Global Goals", "Fonds d'écran caritatifs avec publicités", true),
        Bloat(listOf("com.samsung.android.tvplus"), "Samsung TV Plus", "Chaînes TV gratuites avec publicités", true),
        Bloat(listOf("com.samsung.android.kidsinstaller"), "Samsung Kids", "Espace enfants", true),
        Bloat(listOf("com.samsung.android.app.tips"), "Astuces", "Conseils d'utilisation de Samsung", true),
        Bloat(listOf("com.samsung.android.voc"), "Samsung Members", "Communauté et diagnostics Samsung", true),
        Bloat(listOf("com.samsung.android.service.peoplestripe"), "Contacts favoris (Edge)", "Panneau latéral de contacts", true),
        Bloat(listOf("com.sec.android.app.sbrowser"), "Samsung Internet", "Navigateur Samsung (inutile si tu utilises Chrome ou Firefox)", false),
        Bloat(listOf("com.samsung.android.game.gamehome"), "Game Launcher", "Lanceur de jeux Samsung (utile si tu joues beaucoup)", false),
        Bloat(listOf("com.samsung.android.app.notes"), "Samsung Notes", "Prise de notes (garde-la si tu as des notes dedans)", false),
        Bloat(listOf("com.samsung.android.app.routines"), "Modes et routines", "Automatisations (garde-la si tu as des routines)", false),
        Bloat(listOf("com.samsung.android.app.watchmanagerstub"), "Galaxy Wearable (relais)", "Inutile sans montre Galaxy", false),
        // Applis préinstallées de partenaires
        Bloat(listOf("com.facebook.appmanager"), "Facebook App Manager", "Mises à jour de Facebook préinstallé", true),
        Bloat(listOf("com.facebook.services"), "Facebook Services", "Services Facebook en arrière-plan", true),
        Bloat(listOf("com.facebook.system"), "Facebook App Installer", "Installateur Facebook préinstallé", true),
        Bloat(listOf("com.microsoft.skydrive"), "OneDrive", "Stockage en ligne Microsoft", false),
        Bloat(listOf("com.linkedin.android"), "LinkedIn", "Réseau professionnel préinstallé", true),
        Bloat(listOf("com.netflix.partner.activation"), "Netflix (activation)", "Service d'activation Netflix préinstallé", true),
        Bloat(listOf("com.google.android.apps.youtube.music"), "YouTube Music", "Musique Google (garde-la si tu l'utilises)", false),
        Bloat(listOf("com.google.android.videos"), "Google TV", "Films et séries Google", true),
        Bloat(listOf("com.google.android.apps.tachyon"), "Google Meet", "Appels vidéo Google", false),
    )

    /** Entrées présentes et encore actives sur le téléphone, associées à l'appli trouvée. */
    fun matches(apps: List<AppItem>): List<Pair<Bloat, AppItem>> = all.mapNotNull { b ->
        val a = apps.firstOrNull { it.pkg in b.pkgs } ?: apps.firstOrNull { a -> a.system && b.labels.any { it.equals(a.label, ignoreCase = true) } }
        if (a == null || !a.enabled) null else b to a
    }.sortedWith(compareBy({ !it.first.safe }, { -it.second.total }))
}
