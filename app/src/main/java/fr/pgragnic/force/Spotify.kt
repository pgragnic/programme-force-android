package fr.pgragnic.force

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/** Musique de la séance sur le compte Spotify Premium de Philippe (Philippe, 19 décembre 2026 18 h 19 : « Je souhaiterais pouvoir associer
 *  l'application à mon compte Spotify » ; 20 h 47 : « Partons sur l'utilisation de mon compte Spotify premium » ; 20 h 48 : « Dès maintenant » ;
 *  à mes questions : « Selon la séance et mes goûts », « Bouton dans le lecteur », « Seulement mon compte UpRep », « Durée de la séance »).
 *  Spotify ne permet en mode développement que 5 comptes Premium inscrits par le développeur : la fonction n'est montrée qu'aux comptes UpRep
 *  de COMPTES. Connexion sans secret (PKCE) : seul l'identifiant public de l'appli Spotify (CLIENT_ID) est dans le code.
 *  Le coach choisit les morceaux (mode « musique » de la fonction coach), l'appli les cherche sur Spotify, les range dans une playlist
 *  privée « UpRep » du compte (remplacée à chaque séance) et lance la lecture. */
object Spotify {
    /** Identifiant de l'appli créée par Philippe sur developer.spotify.com (pas un secret). Vide : fonction cachée. */
    const val CLIENT_ID = "f62784196c924988b9991f99f10b6511"
    /** Adresses des comptes UpRep qui voient la fonction (Philippe : « Seulement mon compte UpRep »). */
    private val COMPTES = setOf("pgragnic@hotmail.com")
    private const val REDIRECT = "fr.pgragnic.force://spotify"
    private const val SCOPES = "playlist-modify-private playlist-modify-public user-modify-playback-state user-read-playback-state"
    private val json = Json { ignoreUnknownKeys = true }
    /** Change à chaque connexion ou déconnexion : relu par Réglages → Coach. */
    var v by androidx.compose.runtime.mutableIntStateOf(0)

    fun visible() = CLIENT_ID.isNotBlank() && Store.user.value?.lowercase() in COMPTES
    private fun p(ctx: Context) = ctx.getSharedPreferences("spotify", Context.MODE_PRIVATE)
    fun connecte(ctx: Context) = p(ctx).getString("rt", null) != null
    fun gouts(ctx: Context) = p(ctx).getString("gouts", "") ?: ""
    fun setGouts(ctx: Context, s: String) = p(ctx).edit().putString("gouts", s.take(200)).apply()
    fun deconnecter(ctx: Context) { p(ctx).edit().remove("rt").remove("at").remove("exp").remove("pl").remove("ses").apply(); v++ }

    // ---------- connexion (PKCE) ----------
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Ouvre la page de connexion Spotify ; le retour arrive par fr.pgragnic.force://spotify (handleLink). */
    fun connecter(ctx: Context) {
        val v = b64(ByteArray(48).also { SecureRandom().nextBytes(it) })
        val st = b64(ByteArray(16).also { SecureRandom().nextBytes(it) })
        p(ctx).edit().putString("verifier", v).putString("state", st).apply()
        val ch = b64(MessageDigest.getInstance("SHA-256").digest(v.toByteArray()))
        val u = "https://accounts.spotify.com/authorize?client_id=${enc(CLIENT_ID)}&response_type=code&redirect_uri=${enc(REDIRECT)}" +
            "&code_challenge_method=S256&code_challenge=$ch&state=$st&scope=${enc(SCOPES)}"
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Retour de la page de connexion. Renvoie vrai si le lien était pour Spotify. */
    fun isLink(i: Intent?) = i?.data?.scheme == "fr.pgragnic.force" && i.data?.host == "spotify"

    suspend fun finirConnexion(ctx: Context, i: Intent): String? = withContext(Dispatchers.IO) {
        val d = i.data ?: return@withContext "lien"
        val pr = p(ctx)
        if (d.getQueryParameter("error") != null) return@withContext "refus"
        if (d.getQueryParameter("state") != pr.getString("state", null)) return@withContext "lien"
        val code = d.getQueryParameter("code") ?: return@withContext "lien"
        val v = pr.getString("verifier", null) ?: return@withContext "lien"
        val r = jeton("grant_type=authorization_code&code=${enc(code)}&redirect_uri=${enc(REDIRECT)}&client_id=${enc(CLIENT_ID)}&code_verifier=${enc(v)}")
            ?: return@withContext "reseau"
        garder(ctx, r); pr.edit().remove("verifier").remove("state").apply(); null
    }

    private fun jeton(form: String): JsonObject? = runCatching {
        val c = URL("https://accounts.spotify.com/api/token").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15_000; c.readTimeout = 15_000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { it.write(form.toByteArray()) }
        if (c.responseCode !in 200..299) null else json.parseToJsonElement(c.inputStream.bufferedReader().use { it.readText() }).jsonObject
    }.getOrNull()

    private fun garder(ctx: Context, r: JsonObject) {
        val e = p(ctx).edit().putString("at", r["access_token"]?.jsonPrimitive?.content)
            .putLong("exp", System.currentTimeMillis() + ((r["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600) - 60) * 1000)
        r["refresh_token"]?.jsonPrimitive?.contentOrNull?.let { e.putString("rt", it) }   // Spotify peut renouveler le jeton de rafraîchissement
        e.apply()
    }

    private fun acces(ctx: Context): String? {
        val pr = p(ctx)
        pr.getString("at", null)?.takeIf { System.currentTimeMillis() < pr.getLong("exp", 0) }?.let { return it }
        val rt = pr.getString("rt", null) ?: return null
        val r = jeton("grant_type=refresh_token&refresh_token=${enc(rt)}&client_id=${enc(CLIENT_ID)}") ?: return null
        garder(ctx, r); return pr.getString("at", null)
    }

    // ---------- API ----------
    private fun api(ctx: Context, method: String, path: String, body: String? = null): Pair<Int, String> {
        val tok = acces(ctx) ?: return 401 to ""
        val c = URL("https://api.spotify.com/v1$path").openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 15_000; c.readTimeout = 15_000
        c.setRequestProperty("Authorization", "Bearer $tok")
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val txt = runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull() ?: ""
        return code to txt
    }

    /** Premier morceau trouvé : uri et durée en ms. */
    private fun chercher(ctx: Context, q: String): Pair<String, Long>? {
        val (code, txt) = api(ctx, "GET", "/search?type=track&limit=1&q=${enc(q)}")
        if (code !in 200..299) return null
        val t = runCatching { json.parseToJsonElement(txt).jsonObject["tracks"]!!.jsonObject["items"]!!.jsonArray.firstOrNull()?.jsonObject }.getOrNull() ?: return null
        return (t["uri"]?.jsonPrimitive?.content ?: return null) to (t["duration_ms"]?.jsonPrimitive?.longOrNull ?: 200_000)
    }

    /** Playlist privée « UpRep », créée une fois puis réutilisée. */
    private fun playlist(ctx: Context, neuve: Boolean = false): String? {
        if (!neuve) p(ctx).getString("pl", null)?.let { return it }
        val b = buildJsonObject { put("name", "UpRep"); put("public", false); put("description", t("Musique de ta séance, choisie par le coach UpRep", "Your workout music, picked by the UpRep coach")) }
        val (code, txt) = api(ctx, "POST", "/me/playlists", b.toString())
        if (code !in 200..299) return null
        val id = runCatching { json.parseToJsonElement(txt).jsonObject["id"]!!.jsonPrimitive.content }.getOrNull() ?: return null
        p(ctx).edit().putString("pl", id).apply(); return id
    }

    private fun remplir(ctx: Context, id: String, uris: List<String>): Int =
        api(ctx, "PUT", "/playlists/$id/items", buildJsonObject { putJsonArray("uris") { uris.take(100).forEach { add(it) } } }.toString()).first

    /** Prépare la playlist de la séance (une fois par séance : cle) et lance la lecture.
     *  Renvoie null si tout va bien, sinon un message à afficher. */
    suspend fun musique(ctx: Context, cle: String, exercices: List<String>, minutes: Int): String? = withContext(Dispatchers.IO) {
        if (!connecte(ctx)) return@withContext t("Connecte Spotify dans Réglages → Coach.", "Connect Spotify in Settings → Coach.")
        val pr = p(ctx)
        var id = pr.getString("pl", null)
        if (pr.getString("ses", null) != cle || id == null) {
            // le coach choisit les morceaux : séance, durée et goûts
            val cx = buildJsonObject {
                putJsonArray("exercices") { exercices.forEach { add(it) } }
                put("duree_minutes", minutes); put("gouts_musicaux", gouts(ctx).ifBlank { t("non précisés", "not given") })
            }
            val r = CoachApi.ask(listOf("user" to t("Musique pour ma séance", "Music for my workout")), "musique", cx)
            if (r.erreur != null) return@withContext CoachApi.errText(r.erreur)
            val uris = mutableListOf<String>(); var ms = 0L
            for (m in r.musique) {
                if (ms >= minutes * 60_000L) break
                val q = (if (m.titre.isNotBlank()) "track:\"${m.titre}\" " else "") + (if (m.artiste.isNotBlank()) "artist:\"${m.artiste}\"" else "")
                chercher(ctx, q.trim())?.takeIf { it.first !in uris }?.let { uris += it.first; ms += it.second }
            }
            if (uris.isEmpty()) return@withContext t("Aucun morceau trouvé sur Spotify.", "No track found on Spotify.")
            id = playlist(ctx) ?: return@withContext t("Spotify refuse de créer la playlist.", "Spotify refused to create the playlist.")
            var code = remplir(ctx, id, uris)
            if (code == 404) { id = playlist(ctx, neuve = true) ?: return@withContext t("Spotify refuse de créer la playlist.", "Spotify refused to create the playlist."); code = remplir(ctx, id, uris) }
            if (code == 401) { deconnecter(ctx); return@withContext t("Reconnecte Spotify dans Réglages → Coach.", "Reconnect Spotify in Settings → Coach.") }
            if (code == 403) return@withContext t("Spotify refuse l'accès à ce compte (inscrit dans l'appli Spotify ? Premium ?).", "Spotify denied access to this account (registered in the Spotify app? Premium?).")
            if (code !in 200..299) return@withContext t("Spotify n'a pas rempli la playlist ($code).", "Spotify didn't fill the playlist ($code).")
            pr.edit().putString("ses", cle).apply()
        }
        jouer(ctx, id!!)
    }

    /** Lecture sur l'appareil Spotify actif ; sans appareil actif, ouvre la playlist dans l'appli Spotify. */
    private suspend fun jouer(ctx: Context, id: String): String? {
        val b = buildJsonObject { put("context_uri", "spotify:playlist:$id") }.toString()
        val (code, _) = api(ctx, "PUT", "/me/player/play", b)
        if (code in 200..299) return null
        if (code == 403) return t("La lecture à distance demande Spotify Premium.", "Remote playback requires Spotify Premium.")
        // pas d'appareil actif (404) : Spotify ouvert sur la playlist, puis nouvel essai de lecture une fois l'appli lancée
        withContext(Dispatchers.Main) {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:playlist:$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { return@withContext }
        }
        kotlinx.coroutines.delay(3000)
        val dev = runCatching { json.parseToJsonElement(api(ctx, "GET", "/me/player/devices").second).jsonObject["devices"]!!.jsonArray
            .firstOrNull { it.jsonObject["type"]?.jsonPrimitive?.content == "Smartphone" }?.jsonObject?.get("id")?.jsonPrimitive?.content }.getOrNull()
        val (c2, _) = api(ctx, "PUT", "/me/player/play" + (dev?.let { "?device_id=${enc(it)}" } ?: ""), b)
        return if (c2 in 200..299) null else t("Lance la playlist « UpRep » dans Spotify.", "Start the “UpRep” playlist in Spotify.")
    }
}
