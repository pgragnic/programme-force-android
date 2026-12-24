package fr.pgragnic.force

/**
 * Part du poids du corps soulevée par répétition, comptée dans le volume par semaine (Philippe, 19 décembre 2026 7 h 52 : « Comment
 * pourrait-on faire pour que les exercices au poids du corps compte dans les charges ? » ; à « Exercices lestés : que compter ? » :
 * « Haltère + part du corps (Recommandé) »). Valeurs proposées par Claude, d'après les mesures publiées quand elles existent (pompes environ
 * 64 %, pompes sur les genoux environ 49 %), sinon estimées par la part du corps déplacée.
 * Gainage en secondes : 3 s tenues = 1 répétition ; élastiques : 5 kg par niveau (Philippe, 19 décembre 2026 8 h 06 : « Gainage (3 s = 1 rép.),
 * Élastiques (5/10/15 kg) »).
 * Les variantes lestées gardent la même part, plus la charge (passer au goblet squat ne fait pas baisser le volume).
 */
object Volume {
    val PART: Map<String, Double> = mapOf(
        // haut du corps, poids du corps
        "pushup" to .64, "closepush" to .64, "incline" to .49, "wallpush" to .25, "pike" to .60,
        "dips" to .95, "chairdip" to .50, "pullup" to 1.0, "towelrow" to .50, "pronet" to .10,
        // jambes (poids du corps et lestés)
        "squatpdc" to .70, "medsquat" to .70, "bosusquat" to .70, "squat" to .70, "kbgoblet" to .70, "kbsumo" to .70,
        "lungebw" to .70, "lunge" to .70, "kblunge" to .70, "fwdlunge" to .70, "bulgarian" to .80, "stepup" to .90,
        "calfbw" to 1.0, "calf" to 1.0, "calf1" to 1.0, "kbcalf" to 1.0,
        "bridge" to .60, "hipthrust" to .50, "ballcurl" to .30, "sldlbw" to .50, "sldl" to .50,
        // abdominaux et dos
        "crunchbw" to .30, "crunch" to .30, "medcrunch" to .30, "kneeraise" to .30, "abwheel" to .45,
        "deadbug" to .15, "dbugw" to .15, "birddog" to .15, "superman" to .30, "supermanw" to .30,
        // gainage en secondes
        "plank" to .50, "wallsit" to .70,
        // élastiques qui déplacent aussi le corps
        "mbsquat" to .70, "bandsquat" to .70, "mbbridge" to .50,
    )
    /** gainage : secondes tenues pour une répétition */
    const val SEC_PAR_REP = 3.0
    /** élastiques : kg comptés par niveau de résistance (1 = 5 kg, 2 = 10 kg, 3 = 15 kg) */
    const val KG_NIVEAU = 5.0

    /** kg du poids du corps comptés par répétition, avec le poids du jour de la séance, sinon celui du profil */
    fun corps(id: String, bw: Double?) = (PART[id] ?: 0.0) * (bw ?: 0.0)
}
