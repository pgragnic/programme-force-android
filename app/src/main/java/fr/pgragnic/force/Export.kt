package fr.pgragnic.force

import android.content.Context
import android.net.Uri
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.*

/**
 * Export des données de l'utilisateur (droit à la portabilité du RGPD) : tout en JSON, ou les séances en CSV pour un tableur.
 * Le fichier est écrit là où l'utilisateur l'a choisi (sélecteur de fichiers d'Android).
 */
object Export {
    private val pretty = Json { prettyPrint = true; encodeDefaults = false; explicitNulls = false }

    fun json(): String = pretty.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("appli", "UpRep ${BuildConfig.VERSION_NAME}")
        put("exporte_le", java.time.OffsetDateTime.now().toString())
        Store.user.value?.let { put("compte", it) }
        put("profil_et_materiel", Store.json.encodeToJsonElement(Gear.serializer(), GearStore.g.value))
        put("seances", Store.json.encodeToJsonElement(Store.log.value.map { it.copy(_id = null) }))
        put("journees", Store.json.encodeToJsonElement(Store.days.value))
        // coach (revue du 12 décembre 2026, point C12) : discussion, mémoire, objectifs, décisions et bilans, décisions qui durent
        CoachData.d.let { d -> putJsonObject("coach") {
            put("discussion", Store.json.encodeToJsonElement(ListSerializer(CMsg.serializer()), d.msgs))
            put("ce_que_sait_le_coach", Store.json.encodeToJsonElement(ListSerializer(CMemo.serializer()), d.memo))
            put("objectifs", Store.json.encodeToJsonElement(ListSerializer(CGoal.serializer()), d.goals))
            put("decisions", Store.json.encodeToJsonElement(ListSerializer(CDecision.serializer()), d.journal))
            put("bilans", JsonObject(d.bilans.mapValues { JsonPrimitive(it.value) }))
            put("decisions_en_cours", Store.json.encodeToJsonElement(CoachSt.serializer(), CoachState.snap))
            put("ton", d.ton)
        } }
    })

    /** Une ligne par exercice de chaque séance ; séparateur point-virgule (Excel en français). */
    fun csv(): String {
        val f = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        // semaine : rang dans le bloc de 4 semaines (1 à 4), comme à l'écran, et plus le numéro interne (9, 10…) (point C12)
        val head = listOf("date", "cycle", "semaine", "seance", "exercice", "charge_kg", "objectif", "fait", "series", "ressenti", "poids_corps_kg").joinToString(";")
        // séance : rang dans la semaine (1, 2…) à la place de la lettre (Philippe, 12 décembre 2026 : « Rang dans la semaine »)
        val log = Store.log.value
        val rows = log.sortedBy { it.d }.flatMap { e ->
            val d = java.time.Instant.ofEpochMilli(e.d).atZone(java.time.ZoneId.systemDefault()).format(f)
            e.ex.map { x ->
                listOf(d, e.c.toString(), Prog.weekNo(e.w).toString(), Prog.rang(e, log).toString(), q(tr(x.n)), Prog.fk(x.kg), x.target.toString(), x.done.toString(),
                    q(x.sets.joinToString(" / ") { it.r.toString() }), q(tr(x.f)), e.bw?.let { Prog.fk(it) } ?: "").joinToString(";")
            }
        }
        return (listOf(head) + rows).joinToString("\r\n")
    }

    fun write(ctx: Context, uri: Uri, text: String): Boolean = runCatching {
        ctx.contentResolver.openOutputStream(uri)!!.use { it.write(("﻿" + text).toByteArray(Charsets.UTF_8)) }
    }.isSuccess
}
