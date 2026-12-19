package fr.pgragnic.force

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Tests des corrections du coach, du compte et de la synchronisation (revue du 12 décembre 2026, accord de Philippe : « GO pour le tout ! »). */
class CoachTest {
    @Before fun fr() { L.en = false }

    // C1 : jamais plus de 19 messages, jamais une réponse du coach en tête
    @Test fun historiqueCommenceParLUtilisateur() {
        val h = (1..30).map { (if (it % 2 == 1) "user" else "assistant") to "m$it" } + ("user" to "dernier")
        val out = CoachApi.lastTurns(h)
        assertTrue(out.size <= 19)
        assertEquals("user", out.first().first)
        assertEquals("dernier", out.last().second)
        // liste paire (le coach en tête après coupe) : la réponse du coach en tête est retirée
        val h2 = (1..20).map { (if (it % 2 == 0) "user" else "assistant") to "m$it" }
        assertEquals("user", CoachApi.lastTurns(h2).first().first)
        assertEquals(2000, CoachApi.lastTurns(listOf("user" to "x".repeat(5000))).first().second.length)
    }

    // C13 : rien sur la santé dans ce que le coach retient
    @Test fun preferencesSensiblesNonRetenues() {
        assertTrue(CoachApi.sensible("A mal au genou droit"))
        assertTrue(CoachApi.sensible("Suit un traitement pour la tension"))
        assertTrue(CoachApi.sensible("Has knee pain"))
        assertFalse(CoachApi.sensible("N'aime pas les burpees"))
        assertFalse(CoachApi.sensible("Préfère les exercices au poids du corps"))
        assertFalse(CoachApi.sensible("S'entraîne le matin, séance normale"))
    }

    // C10 : messages distincts
    @Test fun messagesDErreurDuCoach() {
        assertTrue(CoachApi.errText("quota_commun").contains("très demandé"))
        assertTrue(CoachApi.errText("session").contains("expiré"))
        assertFalse(CoachApi.errText("trop_long").contains("Réessaie"))
        assertFalse(CoachApi.errText("absent").contains("Réessaie"))
    }

    // A7 : erreurs de connexion traduites
    @Test fun erreursDeConnexionTraduites() {
        assertEquals("E-mail ou mot de passe incorrect.", Store.authMsg("Invalid login credentials", false))
        assertTrue(Store.authMsg("User already registered", false).contains("déjà un compte"))
        assertTrue(Store.authMsg("Unable to resolve host \"x.supabase.co\": No address associated with hostname", false).contains("Pas de connexion"))
        assertTrue(Store.authMsg(null, true).contains("Pas de connexion"))
        assertTrue(Store.authMsg("Password should be at least 6 characters", false).contains("trop faible"))
        L.en = true
        assertEquals("Wrong e-mail or password.", Store.authMsg("Invalid login credentials", false))
        L.en = false
    }

    // D12 : une journée supprimée hors ligne ne revient pas
    @Test fun journeeSupprimeeHorsLigneNeRevientPas() {
        val a = DayRec("2026-12-01", steps = 1000); val b = DayRec("2026-12-02", steps = 2000); val bLocal = b.copy(steps = 2500)
        val out = Store.mergeDays(local = listOf(bLocal), server = listOf(a, b), pend = setOf("2026-12-02"), del = setOf("2026-12-01"))
        assertEquals(listOf("2026-12-02"), out.map { it.date })
        assertEquals(2500, out.first().steps)
    }

    // C3 / C4 : fusion des données du coach de deux téléphones, décisions qui durent comprises
    @Test fun fusionDesDonneesDuCoach() {
        val ici = CoachSaved(msgs = listOf(CMsg(1, false, "a"), CMsg(3, true, "c")), upd = 10, ton = "direct",
            st = CoachSt(genes = mapOf("genou" to "2026-12-20"), t = 5))
        val compte = CoachSaved(msgs = listOf(CMsg(1, false, "a"), CMsg(2, false, "b")), upd = 20, ton = "neutre",
            st = CoachSt(noGear = "2026-12-25", t = 8))
        val m = CoachData.merge(ici, compte)
        assertEquals(listOf(1L, 2L, 3L), m.msgs.map { it.t })
        assertEquals("neutre", m.ton)
        assertEquals("2026-12-25", m.st?.noGear)
        assertEquals(ici, CoachData.merge(ici, null))
    }

    @Test fun lettreDeSeanceRetiree() {
        // Philippe, 19 décembre 2026 14 h : « Le coach écrit encore « ta séance E »
        assertEquals("Aujourd'hui, ta séance (bas du corps) est prévue.", CoachApi.sansLettre("Aujourd'hui, ta séance E (bas du corps) est prévue."))
        assertEquals("la séance reste une bonne option", CoachApi.sansLettre("la séance D reste une bonne option"))
        assertEquals("Your workout is planned.", CoachApi.sansLettre("Your workout E is planned."))
        // « séance à » et les mots ordinaires ne bougent pas
        assertEquals("une séance à 18 h, Séance Express", CoachApi.sansLettre("une séance à 18 h, Séance Express"))
    }
}
