package fr.pgragnic.force

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Voix (synthèse vocale du téléphone, en français), bips et vibrations. */
class Voice(ctx: Context) : TextToSpeech.OnInitListener {
    private val app = ctx.applicationContext
    private var tts = TextToSpeech(app, this)
    /** erreur de la synthèse (moteur arrêté par le téléphone, appli en arrière-plan) : voix recréée à l'annonce suivante */
    @Volatile private var casse = false
    private var ready = false
    var on = true
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull()
    private val vib: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)

    // Musique baissée le temps d'une annonce ou d'un bip, puis remise (revue du 12 décembre 2026, B12 : voix et bips par-dessus la
    // musique) : demande de « focus audio » passager avec baisse du volume des autres applis, rendu peu après la fin de l'annonce.
    private val am = runCatching { ctx.getSystemService(AudioManager::class.java) }.getOrNull()
    private val focus = runCatching { AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener { }.build() }.getOrNull()
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var held = false
    private var releaseAt = 0L
    private val release = Runnable { releaseAt = 0L; if (held) { runCatching { focus?.let { am?.abandonAudioFocusRequest(it) } }; held = false } }
    /** baisse la musique et la rend dans [ms] millisecondes ; [extend] : jamais plus tôt que prévu (bip pendant une annonce) */
    private fun duck(ms: Long, extend: Boolean = true) {
        val now = android.os.SystemClock.uptimeMillis(); val at = if (extend) maxOf(releaseAt, now + ms) else now + ms
        h.removeCallbacks(release)
        if (!held) held = runCatching { focus?.let { am?.requestAudioFocus(it) } == AudioManager.AUDIOFOCUS_REQUEST_GRANTED }.getOrDefault(false)
        releaseAt = at; h.postAtTime(release, at)
    }
    private var n = 0
    @Volatile private var cur = ""

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.setLanguage(L.loc); tts.setSpeechRate(1.05f); ready = true; casse = false
            // voix jouée comme un guidage (GPS) : faite pour parler par-dessus les autres applis et quand UpRep est en arrière-plan
            // (Philippe, 22 décembre 2026 11 h 44 : « Quand je switche sur une autre application, je n'ai plus le son venant de l'application UpRep » ;
            // notification qui décompte toujours, autre appli eToro, sans son)
            runCatching { tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()) }
            runCatching { tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { h.post { if (id == cur) duck(400, extend = false) } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { casse = true; h.post { if (id == cur) duck(400, extend = false) } }
                override fun onError(id: String?, code: Int) { casse = true; h.post { if (id == cur) duck(400, extend = false) } }
            }) }
        }
    }

    fun say(t: String) {
        if (!on || t.isBlank()) return
        if (casse) { casse = false; ready = false; runCatching { tts.shutdown() }; tts = TextToSpeech(app, this); return }
        if (!ready) return
        if (tts.voice?.locale?.language != L.loc.language) runCatching { tts.setLanguage(L.loc) }
        val id = "pf${++n}"; cur = id
        duck(8000)
        if (tts.speak(tr(t), TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) casse = true
    }

    /** Bip court (aigu) ou long (grave). */
    fun beep(kind: Int) {
        if (!on) return
        duck(700)
        when (kind) {
            0 -> tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            1 -> tone?.startTone(ToneGenerator.TONE_PROP_ACK, 300)
            2 -> tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
        }
    }

    fun buzz(vararg ms: Long) {
        val v = vib ?: return
        if (ms.isEmpty()) return
        runCatching {
            if (ms.size == 1) v.vibrate(VibrationEffect.createOneShot(ms[0], VibrationEffect.DEFAULT_AMPLITUDE))
            else v.vibrate(VibrationEffect.createWaveform(longArrayOf(0) + ms, -1))
        }
    }

    /** Coupe la phrase et le bip en cours et rend tout de suite le son aux autres applis : bouton Pause du lecteur (Philippe, 21 décembre 2026
     *  12 h 29 : « Quand je clique sur le bouton Stop, le son continue » ; à ma question : « Bouton pause », « La voix continue »). */
    fun stop() { runCatching { tts.stop(); tone?.stopTone(); h.removeCallbacks(release); release.run() } }
    fun close() { runCatching { h.removeCallbacks(release); release.run(); tts.stop(); tts.shutdown(); tone?.release() } }
}
