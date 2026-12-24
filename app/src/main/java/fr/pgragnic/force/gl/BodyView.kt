package fr.pgragnic.force.gl

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import fr.pgragnic.force.Prog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

/** Ce que la vue 3D doit afficher. */
data class BodyState(
    val pose: String? = null, val k: Double = 0.0, val mirror: Boolean = false, val ghost: Boolean = false, val nodb: Boolean = false,
    val hl: String? = null, val colors: Map<String, Int>? = null, val az: Float? = null, val map: Boolean = false,
    /** écran Corps : muscle touché sur le personnage (nom, position du doigt en pixels), ou null si le doigt n'est sur aucun muscle */
    val onPick: ((String?, Float, Float) -> Unit)? = null,
    /** écran Corps : vue de dos (true) ou de face, signalée quand elle change au doigt ; viewKey : un nouveau numéro remet la vue demandée */
    val onView: ((Boolean) -> Unit)? = null, val viewKey: Int = 0,
    val bg: Int = 0x0C0F12, val ground: Int = 0x181C21, val mat: Int = 0x21262C, val db: Int = 0x2EC089,
    val base: Int = 0xE8DAD5, val acc: Int = 0xE0453A,
    /** exercice affiché : donne l'outil (haltère, kettlebell, élastique) */
    val ex: String? = null, val band: Int = 0xE3A33E, val prop: Int = 0x6B7680,
    /** vignette : cadrage serré, vue fixe ; les poses allongées sont vues plus de trois quarts pour paraître plus grandes */
    val thumb: Boolean = false,
)

private fun fb(n: Int): FloatBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
private fun rgb(c: Int) = floatArrayOf(((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f)

/** Maillage simple (sol, tapis, haltères) : positions + normales entrelacées. */
private class Mesh(data: FloatArray, idx: ShortArray) {
    val n = idx.size; val vbo = IntArray(1); val ibo = IntArray(1)
    init {
        glGenBuffers(1, vbo, 0); glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        glBufferData(GL_ARRAY_BUFFER, data.size * 4, fb(data.size).put(data).position(0), GL_STATIC_DRAW)
        glGenBuffers(1, ibo, 0); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo[0])
        val sb = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(idx).position(0)
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, idx.size * 2, sb, GL_STATIC_DRAW)
    }
    fun draw() {
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0)
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12)
        glDisableVertexAttribArray(2); glVertexAttrib3f(2, 1f, 1f, 1f)
        noFib()
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo[0]); glDrawElements(GL_TRIANGLES, n, GL_UNSIGNED_SHORT, 0)
    }
    companion object {
        /** Cylindre d'axe x, longueur 1, rayon 1, centré. */
        fun cylinder(seg: Int = 28): Mesh {
            val d = ArrayList<Float>(); val ix = ArrayList<Short>()
            fun v(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float) { d += listOf(x, y, z, nx, ny, nz) }
            for (i in 0..seg) { val a = 2 * PI.toFloat() * i / seg; val c = cos(a); val s = sin(a); v(-.5f, c, s, 0f, c, s); v(.5f, c, s, 0f, c, s) }
            for (i in 0 until seg) { val a = (i * 2).toShort(); ix += listOf(a, (a + 2).toShort(), (a + 1).toShort(), (a + 1).toShort(), (a + 2).toShort(), (a + 3).toShort()) }
            listOf(-.5f, .5f).forEach { x ->
                val c0 = (d.size / 6).toShort(); v(x, 0f, 0f, sign(x), 0f, 0f)
                for (i in 0..seg) { val a = 2 * PI.toFloat() * i / seg; v(x, cos(a), sin(a), sign(x), 0f, 0f) }
                for (i in 0 until seg) ix += if (x > 0) listOf(c0, (c0 + 1 + i).toShort(), (c0 + 2 + i).toShort()) else listOf(c0, (c0 + 2 + i).toShort(), (c0 + 1 + i).toShort())
            }
            return Mesh(d.toFloatArray(), ix.toShortArray())
        }
        /** Disque horizontal de rayon 1 au niveau y = 0. */
        fun disc(seg: Int = 72): Mesh {
            val d = ArrayList<Float>(); val ix = ArrayList<Short>()
            d += listOf(0f, 0f, 0f, 0f, 1f, 0f)
            for (i in 0..seg) { val a = 2 * PI.toFloat() * i / seg; d += listOf(cos(a), 0f, sin(a), 0f, 1f, 0f) }
            for (i in 0 until seg) ix += listOf(0, (i + 2).toShort(), (i + 1).toShort())
            return Mesh(d.toFloatArray(), ix.toShortArray())
        }
        /** Sphère de rayon 1. */
        fun sphere(seg: Int = 20): Mesh {
            val d = ArrayList<Float>(); val ix = ArrayList<Short>()
            for (i in 0..seg) { val t = PI.toFloat() * i / seg
                for (j in 0..seg) { val p = 2 * PI.toFloat() * j / seg; val x = sin(t) * cos(p); val y = cos(t); val z = sin(t) * sin(p); d += listOf(x, y, z, x, y, z) } }
            for (i in 0 until seg) for (j in 0 until seg) { val a = (i * (seg + 1) + j).toShort(); val b = (a + seg + 1).toShort()
                ix += listOf(a, (a + 1).toShort(), b, (a + 1).toShort(), (b + 1).toShort(), b) }
            return Mesh(d.toFloatArray(), ix.toShortArray())
        }
        /** Boîte unité centrée. */
        fun box(): Mesh {
            val d = ArrayList<Float>(); val ix = ArrayList<Short>()
            val faces = listOf(
                floatArrayOf(1f, 0f, 0f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, -1f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 0f, -1f))
            faces.forEach { n ->
                val u = if (abs(n[1]) > .5f) floatArrayOf(1f, 0f, 0f) else floatArrayOf(0f, 1f, 0f)
                val w = floatArrayOf(n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0])
                val b = (d.size / 6).toShort()
                listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).forEach { (s, t) ->
                    d += listOf((n[0] + u[0] * s + w[0] * t) * .5f, (n[1] + u[1] * s + w[1] * t) * .5f, (n[2] + u[2] * s + w[2] * t) * .5f, n[0], n[1], n[2]) }
                ix += listOf(b, (b + 1).toShort(), (b + 2).toShort(), b, (b + 2).toShort(), (b + 3).toShort())
            }
            return Mesh(d.toFloatArray(), ix.toShortArray())
        }
    }
}

/** Objets sans fibres ni sillons (matériel, sol, peau sans données) */
fun noFib() {
    glDisableVertexAttribArray(3); glVertexAttrib3f(3, 0f, 0f, 0f)
    glDisableVertexAttribArray(4); glVertexAttrib3f(4, 0f, 0f, 0f)
    glDisableVertexAttribArray(5); glVertexAttrib2f(5, 1f, 0f)
}

class BodyRenderer(private val ctx: Context) : GLSurfaceView.Renderer {
    @Volatile var state = BodyState()
    @Volatile var user = 0f; @Volatile var uel = 0f
    @Volatile var snap = true
    /** toucher à analyser (x, y en pixels, rayon de recherche en pixels), traité au prochain dessin */
    @Volatile var tapReq: FloatArray? = null
    private var body: Body? = null
    private var prog = 0
    private val gbuf = ArrayList<IntArray>() // vbo pos, nrm, col, ibo
    private val fbs = ArrayList<Triple<FloatBuffer, FloatBuffer, FloatBuffer>>()
    private lateinit var cyl: Mesh; private lateinit var disc: Mesh; private lateinit var box: Mesh; private lateinit var ball: Mesh
    private var W = 1; private var H = 1
    private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16)
    private var lastKey = ""; private var lastId: String? = null
    private var az: Float? = null; private var ta = 1.05f; private var elx = 0f; private var dist = 360f
    /** caméra remise à zéro (vignettes : une image par exercice, sans transition) */
    private var lastBack: Boolean? = null
    fun reset() { az = null; lastId = null; lastKey = ""; snap = true; user = 0f; uel = 0f }
    private val tgt = V3(0f, 80f, 0f)
    private val t0 = System.currentTimeMillis()
    private var uMVP = 0; private var uM = 0; private var uN = 0; private var uCol = 0; private var uUse = 0; private var uAlpha = 0; private var uFlat = 0; private var uEye = 0
    private val fibBuf = ArrayList<IntArray?>() // vbo repos, fibres, marge
    private var ropeK = 0f; private var ropeUp = true

    // Rendu « écorché » (Philippe : « Comment on pourrait faire pour avoir un bonhomme ressemblant à ça ? », « Voie 1 ») :
    // muscles anatomiques (atlas BodyParts3D) avec sillons entre muscles, relief bombé, fibres, reflet et lumière de contour.
    private val VS = """#version 300 es
        layout(location=0) in vec3 aP; layout(location=1) in vec3 aN; layout(location=2) in vec3 aC;
        layout(location=3) in vec3 aR; layout(location=4) in vec3 aF; layout(location=5) in vec2 aL;
        uniform mat4 uMVP; uniform mat4 uM; uniform mat3 uN;
        out vec3 vN; out vec3 vC; out vec3 vW; out vec3 vR; out vec3 vF; out float vL; out float vU;
        void main(){ vN = normalize(uN * aN); vC = aC; vW = (uM * vec4(aP,1.0)).xyz; vR = aR; vF = aF; vL = aL.x; vU = aL.y; gl_Position = uMVP * vec4(aP,1.0); }"""
    private val FS = """#version 300 es
        precision highp float;
        in vec3 vN; in vec3 vC; in vec3 vW; in vec3 vR; in vec3 vF; in float vL; in float vU;
        uniform vec3 uCol; uniform float uUse; uniform float uAlpha; uniform float uFlat; uniform vec3 uEye;
        out vec4 o;
        float h(vec3 p){ p = fract(p*0.3183099+0.1); p *= 17.0; return fract(p.x*p.y*p.z*(p.x+p.y+p.z)); }
        float vn(vec3 x){ vec3 i = floor(x), f = fract(x); f = f*f*(3.0-2.0*f);
          return mix(mix(mix(h(i),h(i+vec3(1,0,0)),f.x),mix(h(i+vec3(0,1,0)),h(i+vec3(1,1,0)),f.x),f.y),
                     mix(mix(h(i+vec3(0,0,1)),h(i+vec3(1,0,1)),f.x),mix(h(i+vec3(0,1,1)),h(i+vec3(1,1,1)),f.x),f.y),f.z); }
        void main(){
          if (uFlat > 0.5) { o = vec4(uCol, uAlpha); return; }
          vec3 n = normalize(vN); vec3 v = normalize(uEye - vW);
          vec3 c = mix(uCol, vC, uUse); vec3 base = c;
          float fl = length(vF); float fib = 1.0; float dl = vL * 3.0;
          // stries régulières le long des fibres : vU croît perpendiculairement aux fibres (calculé hors ligne, tools/corps/muscles.py)
          if (fl > 0.3) { vec3 F = vF / fl; float a = dot(vR, F); float u = vU;
            float w = u*2.4 + 0.45*vn(vec3(u*0.7, a*0.18, 0.0)) + 0.25*vn(vec3(u*2.0, a*0.6, 1.0));
            float st = smoothstep(0.15, 1.0, 0.5 + 0.5*sin(w*6.2831));
            float am = mix(0.35, 1.0, vn(vec3(u*0.9, a*0.2, 2.0)));
            float br = vn(vec3(u*3.5, a*0.4, 0.0));
            fib = mix(1.0 - 0.14*am, 1.03, 1.0 - st*0.85) * mix(0.93, 1.03, br); }
          float groove = 1.0 - smoothstep(0.0, 0.35, dl);
          float dome = fl > 0.3 ? smoothstep(0.1, 2.0, dl) : 1.0;
          c *= fib * (1.0 - 0.5*groove) * mix(0.80, 1.06, dome);
          vec3 hemi = mix(vec3(0.30,0.33,0.38), vec3(0.95), n.y*0.5+0.5) * 0.45;
          vec3 L1 = normalize(vec3(120.0,260.0,160.0)); vec3 L2 = normalize(vec3(-120.0,160.0,-200.0));
          float d = 0.80*max(dot(n,L1),0.0) + 0.42*max(dot(n,L2),0.0);
          float spec = uUse > 0.5 ? pow(max(dot(n, normalize(L1+v)),0.0), 28.0) * 0.20 * fib : 0.0;
          float rim = uUse > 0.5 ? pow(1.0 - max(dot(n,v),0.0), 2.5) * 0.24 : 0.0;
          vec3 lit = c*(hemi + vec3(d));
          // muscles : couleur plus franche (Philippe, 14 novembre 21 h 39 : « Les couleurs ne ressortent pas assez ») —
          // une part de la couleur pure, éclairée doucement, puis saturation renforcée
          if (uUse > 0.5) { lit = mix(lit, base*(0.72 + 0.38*clamp(d, 0.0, 1.0)), 0.45);
            float g = dot(lit, vec3(0.299, 0.587, 0.114)); lit = max(mix(vec3(g), lit, 1.35), vec3(0.0)); }
          o = vec4(min(lit + vec3(spec + rim), vec3(1.0)), uAlpha);
        }"""

    private fun shader(t: Int, src: String) = glCreateShader(t).also { glShaderSource(it, src); glCompileShader(it) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        prog = glCreateProgram()
        glAttachShader(prog, shader(GL_VERTEX_SHADER, VS)); glAttachShader(prog, shader(GL_FRAGMENT_SHADER, FS)); glLinkProgram(prog)
        uMVP = glGetUniformLocation(prog, "uMVP"); uM = glGetUniformLocation(prog, "uM"); uN = glGetUniformLocation(prog, "uN")
        uCol = glGetUniformLocation(prog, "uCol"); uUse = glGetUniformLocation(prog, "uUse"); uAlpha = glGetUniformLocation(prog, "uAlpha"); uFlat = glGetUniformLocation(prog, "uFlat"); uEye = glGetUniformLocation(prog, "uEye")
        cyl = Mesh.cylinder(); disc = Mesh.disc(); box = Mesh.box(); ball = Mesh.sphere()
        val b = body ?: Body(ctx).also { body = it }
        gbuf.clear(); fbs.clear(); fibBuf.clear(); lastKey = ""; b.groups.forEach { it.key = null }
        b.groups.forEach { G ->
            val ids = IntArray(4); glGenBuffers(4, ids, 0)
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ids[3])
            val sb: ShortBuffer = ByteBuffer.allocateDirect(G.idx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(G.idx)
            sb.position(0); glBufferData(GL_ELEMENT_ARRAY_BUFFER, G.idx.size * 2, sb, GL_STATIC_DRAW)
            gbuf += ids; fbs += Triple(fb(G.pos.size), fb(G.nrm.size), fb(G.col.size))
            // données fixes du rendu écorché : position au repos, sens des fibres, marge à la frontière du muscle
            val F = G.fib
            if (F == null) fibBuf += null else {
                val fx = IntArray(3); glGenBuffers(3, fx, 0); val nv = G.rp.size / 3
                glBindBuffer(GL_ARRAY_BUFFER, fx[0]); glBufferData(GL_ARRAY_BUFFER, G.rp.size * 4, fb(G.rp.size).put(G.rp).position(0), GL_STATIC_DRAW)
                val dir = FloatArray(nv * 3) { i -> ((F[(i / 3) * 4 + i % 3].toInt() and 0xFF) - 128) / 127f }
                glBindBuffer(GL_ARRAY_BUFFER, fx[1]); glBufferData(GL_ARRAY_BUFFER, dir.size * 4, fb(dir.size).put(dir).position(0), GL_STATIC_DRAW)
                val ph = G.ph
                val ln = FloatArray(nv * 2) { i -> if (i % 2 == 0) (F[(i / 2) * 4 + 3].toInt() and 0xFF) / 255f else ph?.get(i / 2) ?: 0f }
                glBindBuffer(GL_ARRAY_BUFFER, fx[2]); glBufferData(GL_ARRAY_BUFFER, ln.size * 4, fb(ln.size).put(ln).position(0), GL_STATIC_DRAW)
                fibBuf += fx
            }
        }
        glEnable(GL_DEPTH_TEST)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { W = max(1, width); H = max(1, height); glViewport(0, 0, W, H) }

    private fun setM(m: FloatArray, col: FloatArray, use: Float, alpha: Float, flat: Boolean = false) {
        val mvp = FloatArray(16); Matrix.multiplyMM(mvp, 0, vp, 0, m, 0)
        glUniformMatrix4fv(uMVP, 1, false, mvp, 0); glUniformMatrix4fv(uM, 1, false, m, 0)
        // matrice des normales : inverse transposée de la partie 3×3
        val inv = FloatArray(16); val nt = FloatArray(16); Matrix.invertM(inv, 0, m, 0); Matrix.transposeM(nt, 0, inv, 0)
        glUniformMatrix3fv(uN, 1, false, floatArrayOf(nt[0], nt[1], nt[2], nt[4], nt[5], nt[6], nt[8], nt[9], nt[10]), 0)
        glUniform3f(uCol, col[0], col[1], col[2]); glUniform1f(uUse, use); glUniform1f(uAlpha, alpha); glUniform1f(uFlat, if (flat) 1f else 0f)
    }

    private fun drawBody(b: Body) {
        b.groups.forEachIndexed { i, G ->
            val ids = gbuf[i]
            val fx = fibBuf.getOrNull(i)
            if (fx == null) noFib() else {
                glBindBuffer(GL_ARRAY_BUFFER, fx[0]); glEnableVertexAttribArray(3); glVertexAttribPointer(3, 3, GL_FLOAT, false, 0, 0)
                glBindBuffer(GL_ARRAY_BUFFER, fx[1]); glEnableVertexAttribArray(4); glVertexAttribPointer(4, 3, GL_FLOAT, false, 0, 0)
                glBindBuffer(GL_ARRAY_BUFFER, fx[2]); glEnableVertexAttribArray(5); glVertexAttribPointer(5, 2, GL_FLOAT, false, 0, 0)
            }
            glBindBuffer(GL_ARRAY_BUFFER, ids[0]); glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 0, 0)
            glBindBuffer(GL_ARRAY_BUFFER, ids[1]); glEnableVertexAttribArray(1); glVertexAttribPointer(1, 3, GL_FLOAT, false, 0, 0)
            glBindBuffer(GL_ARRAY_BUFFER, ids[2]); glEnableVertexAttribArray(2); glVertexAttribPointer(2, 3, GL_FLOAT, false, 0, 0)
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ids[3]); glDrawElements(GL_TRIANGLES, G.idx.size, GL_UNSIGNED_SHORT, 0)
        }
    }

    /** Matrice qui écrase un objet sur le sol selon la lumière principale (ombre portée). */
    private fun shadowM(): FloatArray {
        val lx = 120f; val ly = 260f; val lz = 160f; val y0 = 1.3f
        // P' = P - L * (P.y - y0) / L.y
        return floatArrayOf(1f, 0f, 0f, 0f, -lx / ly, 0f, -lz / ly, 0f, 0f, 0f, 1f, 0f, lx / ly * y0, y0, lz / ly * y0, 1f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val s = state; val b = body ?: return
        val bg = rgb(s.bg)
        glClearColor(bg[0], bg[1], bg[2], 1f); glClearStencil(0)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)
        val id = s.pose ?: return
        glUseProgram(prog)

        // pose et déformation
        val key = "$id/${s.k}"
        val J = b.build(id, s.k)
        if (key != lastKey) {
            val lift = if (b.isFree(id)) maxOf(0f, minOf(J["A1"]!!.y, J["A2"]!!.y) - 2f) else 0f
            b.skin(J, b.isFront(id), lift); lastKey = key
            b.groups.forEachIndexed { i, G ->
                val ids = gbuf[i]; val (pf, nf, _) = fbs[i]
                pf.position(0); pf.put(G.pos).position(0); glBindBuffer(GL_ARRAY_BUFFER, ids[0]); glBufferData(GL_ARRAY_BUFFER, G.pos.size * 4, pf, GL_DYNAMIC_DRAW)
                nf.position(0); nf.put(G.nrm).position(0); glBindBuffer(GL_ARRAY_BUFFER, ids[1]); glBufferData(GL_ARRAY_BUFFER, G.nrm.size * 4, nf, GL_DYNAMIC_DRAW)
            }
        }
        if (b.colorize(s.base, s.acc, if (s.colors != null) null else s.hl, s.colors)) b.groups.forEachIndexed { i, G ->
            val cf = fbs[i].third; cf.position(0); cf.put(G.col).position(0)
            glBindBuffer(GL_ARRAY_BUFFER, gbuf[i][2]); glBufferData(GL_ARRAY_BUFFER, G.col.size * 4, cf, GL_DYNAMIC_DRAW)
        }

        // articulations après miroir (pour le cadrage)
        val sx = if (s.mirror) -1f else 1f
        val pts = ArrayList<V3>()
        J.values.forEach { pts += V3(it.x * sx, it.y, it.z) }
        // la déformation a recalé le corps au sol : on recale les articulations de la même façon via les os
        b.bones.forEach { val e = b.boneEnd(it); pts += V3(e.x * sx, e.y, e.z) }
        val mn = V3(1e9f, 1e9f, 1e9f); val mx = V3(-1e9f, -1e9f, -1e9f)
        pts.forEach { mn.set(min(mn.x, it.x), min(mn.y, it.y), min(mn.z, it.z)); mx.set(max(mx.x, it.x), max(mx.y, it.y), max(mx.z, it.z)) }
        val want = V3((mn.x + mx.x) / 2, (mn.y + mx.y) / 2, (mn.z + mx.z) / 2)

        // caméra (comme la page web)
        val Nc = J["Nc"]!!; val Pc = J["Pc"]!!; val tl = Nc - Pc
        val lying = !s.map && abs(tl.y) < .55f * tl.len()
        if (id != lastId) { lastId = id; ta = if (s.thumb && lying) .7f else b.camOf(id) ?: if (b.isFront(id) || b.isFly(id)) .35f else if (lying) 1.4f else 1.05f; if (az == null) az = ta }
        val still = s.map || s.thumb
        if (s.az != null) { ta = s.az; if (az == null || snap) az = s.az }
        az = az!! + (ta - az!!) * .06f
        val f = if (snap || still) 1f else .08f
        tgt.set(tgt.lerp(want, f))
        // angle de vue choisi par exercice (Philippe, « Partons sur 2,3,5 et 7 », point 5) : hauteur de caméra propre à la pose si elle est donnée
        // (planche, pompes : presque à hauteur du sol, de profil, pour voir l'alignement du corps)
        val elT = if (s.thumb || s.map) null else b.camElOf(id)
        elx += ((elT?.let { it - .32f } ?: if (lying) .3f else 0f) - elx) * f
        val A = az!! + user + if (still) 0f else (sin((System.currentTimeMillis() - t0) / 9000.0) * .12).toFloat()
        s.onView?.let { cb -> val bk = cos(A) < 0f; if (bk != lastBack) { lastBack = bk; android.os.Handler(android.os.Looper.getMainLooper()).post { cb(bk) } } }
        val E = min(1.35f, (if (s.map) .12f else .32f) + uel + elx + (if (s.thumb && lying) .12f else 0f))
        val asp = W.toFloat() / H
        val dd = if (s.map) { val span = maxOf(mx.y - mn.y, mx.z - mn.z, mx.x - mn.x, 120f); span * 1.55f + 22 } else {
            val dv = V3(sin(A) * cos(E), sin(E), cos(A) * cos(E)); val rt = V3(0f, 1f, 0f).cross(dv).norm(); val up = dv.cross(rt).norm()
            var hx = 0f; var hy = 0f
            pts.forEach { val d = it - want; hx = max(hx, abs(d.dot(rt))); hy = max(hy, abs(d.dot(up))) }
            val tf = tan(16 * PI.toFloat() / 180)
            val mg = if (s.thumb) 9f else 16f
            maxOf(80f, (hy + mg) / tf, (hx + mg) / (tf * asp)) * (if (s.thumb) 1f else 1.1f)
        }
        dist = if (snap || still) dd else dist + (dd - dist) * .08f
        snap = false
        Matrix.perspectiveM(proj, 0, 32f, asp, 5f, 3000f)
        Matrix.setLookAtM(view, 0, tgt.x + dist * sin(A) * cos(E), tgt.y + dist * sin(E), tgt.z + dist * cos(A) * cos(E), tgt.x, tgt.y, tgt.z, 0f, 1f, 0f)
        glUseProgram(prog); glUniform3f(uEye, tgt.x + dist * sin(A) * cos(E), tgt.y + dist * sin(E), tgt.z + dist * cos(A) * cos(E))
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        val I = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        glDisable(GL_BLEND); glDepthMask(true); glDepthFunc(GL_LESS)
        // sol et tapis
        if (!s.map) {
            glEnable(GL_CULL_FACE); glFrontFace(GL_CCW); glCullFace(GL_BACK)
            val m = FloatArray(16); Matrix.setIdentityM(m, 0); Matrix.scaleM(m, 0, 170f, 1f, 170f); setM(m, rgb(s.ground), 0f, 1f); disc.draw()
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, 0f, .6f, 10f); Matrix.scaleM(m, 0, 64f, 1.2f, 190f); setM(m, rgb(s.mat), 0f, 1f); box.draw()
        }
        val bodyM = FloatArray(16).also { Matrix.setIdentityM(it, 0); if (s.mirror) Matrix.scaleM(it, 0, -1f, 1f, 1f) }
        // muscle touché (Philippe, « J'aime bien l'option A ») : sommet du personnage le plus proche de la caméra sous le doigt
        tapReq?.let { tq -> tapReq = null; val cb = s.onPick; if (cb != null) {
            val mvp = FloatArray(16); Matrix.multiplyMM(mvp, 0, vp, 0, bodyM, 0)
            var best = Float.MAX_VALUE; var lab: String? = null; val v = FloatArray(4); val o = FloatArray(4)
            for (G in b.groups) { val L = G.lab ?: continue; val P = G.pos; var i = 0; val n = P.size / 3
                while (i < n) {
                    v[0] = P[3 * i]; v[1] = P[3 * i + 1]; v[2] = P[3 * i + 2]; v[3] = 1f; Matrix.multiplyMV(o, 0, mvp, 0, v, 0)
                    if (o[3] > 0f) { val x = (o[0] / o[3] + 1f) / 2f * W; val y = (1f - o[1] / o[3]) / 2f * H; val z = o[2] / o[3]
                        val dx = x - tq[0]; val dy = y - tq[1]
                        if (dx * dx + dy * dy < tq[2] * tq[2] && z < best) { best = z; val w = (L[4 * i + 2].toInt() and 0xFF) / 255f
                            lab = b.labels.getOrNull(L[4 * i + (if (w >= .5f) 0 else 1)].toInt() and 0xFF) } }
                    i += 2 } }
            val name = lab?.takeIf { it in fr.pgragnic.force.Recovery.MUS }
            android.os.Handler(android.os.Looper.getMainLooper()).post { cb(name, tq[0], tq[1]) }
        } }

        // objets : haltères, kettlebell, élastiques, accessoires (maillage, matrice, couleur)
        val objs = ArrayList<Triple<Mesh, FloatArray, FloatArray>>()
        fun mat(p: V3, sxx: Float, syy: Float, szz: Float, rot: FloatArray? = null): FloatArray {
            var m = FloatArray(16); Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, p.x, p.y, p.z)
            if (rot != null) { val t = FloatArray(16); Matrix.multiplyMM(t, 0, m, 0, rot, 0); m = t }
            Matrix.scaleM(m, 0, sxx, syy, szz); return m
        }
        fun rotTo(d: V3): FloatArray { val q = Q4.fromUnit(V3(1f, 0f, 0f), d.copy().norm()).mat(); return floatArrayOf(q[0], q[1], q[2], 0f, q[3], q[4], q[5], 0f, q[6], q[7], q[8], 0f, 0f, 0f, 0f, 1f) }
        /** Segment cylindrique entre deux points (élastique, pieds de chaise…). */
        fun seg(a: V3, c: V3, r: Float, col: FloatArray) { val d = c - a; val L = d.len(); if (L < .5f) return; objs += Triple(cyl, mat(a.lerp(c, .5f), L, r, r, rotTo(d)), col) }
        val exo = s.ex?.let { Prog.EX[it] }
        val tool = exo?.tool ?: b.poseTool(id) ?: (if (s.nodb) "" else "db")
        fun inHand(w: String): V3 { val g = b.grip(if (w == "W1") "R" else "L"); g.x *= sx; return g }
        fun jt(n: String): V3 { val v = J[n]!!; return V3(v.x * sx, v.y, v.z) }
        val handle = rgb(0x2A2F35); val dbc = rgb(s.db)
        if (!s.map && (tool == "db" || tool == "kb") && !s.nodb) {
            val dbs = b.dbs(id)
            fun dumbbell(p: V3, rot: FloatArray?) {
                listOf(Triple(0f, 12f, 1.6f), Triple(8f, 4.5f, 6.5f), Triple(-8f, 4.5f, 6.5f)).forEach { (ox, L, r) ->
                    var m = FloatArray(16); Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, p.x, p.y, p.z)
                    if (rot != null) { val t = FloatArray(16); Matrix.multiplyMM(t, 0, m, 0, rot, 0); m = t }
                    Matrix.translateM(m, 0, ox, 0f, 0f); Matrix.scaleM(m, 0, L, r, r); objs += Triple(cyl, m, if (ox == 0f) handle else dbc)
                }
            }
            fun kettlebell(p: V3, fore: V3, hax: V3, palm: V3? = null) {
                // la cloche pend sous la main quand le bras pend ; bras plié ou levé (curl, rack, développé), une seule main :
                // posée sur le dos du poignet et de l'avant-bras (revue des positions du 15 novembre : elle recouvrait l'avant-bras et le visage)
                val down = V3(0f, -1f, 0f)
                val c = if (fore.y < -.3f) p + down * 9f
                    else if (palm != null) p - palm * 10.5f - fore * 2f
                    else p + (fore * -1f + down).norm() * 9f
                objs += Triple(ball, mat(c, 8f, 8f, 8f), dbc)
                seg(p - hax * 4.5f, p + hax * 4.5f, 1.1f, handle)
                seg(p - hax * 4.5f, c - hax * 4f + V3(0f, 3f, 0f), 1.1f, handle)
                seg(p + hax * 4.5f, c + hax * 4f + V3(0f, 3f, 0f), 1.1f, handle)
            }
            fun fore(w: String) = (jt(w) - jt(if (w == "W1") "E1" else "E2")).norm()
            fun axis(sd: String): V3 { val a = b.handAxis(sd); a.x *= sx; return a }
            if (b.twoHand(id) && dbs.isNotEmpty()) {
                val p = inHand("W1").lerp(inHand("W2"), .5f)
                if (tool == "kb") kettlebell(p, fore("W1").lerp(fore("W2"), .5f), axis("R"))
                else dumbbell(p, if (id == "squat" || id == "ohtri") FloatArray(16).also { Matrix.setRotateM(it, 0, 90f, 0f, 0f, 1f) } else null)
            } else dbs.forEach { w ->
                val sd = if (w == "W1") "R" else "L"
                if (tool == "kb") kettlebell(inHand(w), fore(w), axis(sd), b.palm(sd).also { it.x *= sx })
                else dumbbell(inHand(w), rotTo(axis(sd)))   // poignée dans l'axe des jointures : la main fermée tient le milieu
            }
        }
        // barre longue et roue abdominale (tenues à deux mains)
        if (!s.map && (tool == "bb" || tool == "wheel")) {
            val gr = inHand("W1"); val gl = inHand("W2"); val c = gr.lerp(gl, .5f)
            var ax = gr - gl; if (ax.len() < 2f) ax = V3(1f, 0f, 0f); ax.norm()
            if (tool == "bb") {
                seg(c - ax * 65f, c + ax * 65f, 1.4f, handle)
                listOf(1f, -1f).forEach { sg -> objs += Triple(cyl, mat(c + ax * (48f * sg), 4.5f, 14f, 14f, rotTo(ax)), dbc); objs += Triple(cyl, mat(c + ax * (43f * sg), 1.5f, 3f, 3f, rotTo(ax)), handle) }
            } else {
                objs += Triple(cyl, mat(c + V3(0f, 0f, 0f), 6f, 9f, 9f, rotTo(ax)), dbc)
                seg(c - ax * 14f, c + ax * 14f, 1.3f, handle)
            }
        }
        // medicine ball, bâton
        if (!s.map && (tool == "medball" || tool == "pvc")) {
            val gr = inHand("W1"); val gl = inHand("W2"); val c = gr.lerp(gl, .5f)
            if (tool == "medball") objs += Triple(ball, mat(c + V3(0f, 0f, 0f), 11f, 11f, 11f), rgb(0x8A5A3C))
            else { var ax = gr - gl; if (ax.len() < 2f) ax = V3(1f, 0f, 0f); ax.norm(); seg(c - ax * 75f, c + ax * 75f, 1.2f, rgb(0xC9B48A)) }
        }
        // corde à sauter (Philippe : « Pourquoi le personnage ne saute toujours pas à la corde à sauter ? ») : elle tourne autour du corps,
        // au-dessus de la tête quand les pieds sont au sol, sous les pieds en haut du saut
        if (!s.map && tool == "rope") {
            val gr = inHand("W1"); val gl = inHand("W2"); val c = gr.lerp(gl, .5f); val k = s.k.toFloat()
            if (k > ropeK + 1e-4f) ropeUp = true else if (k < ropeK - 1e-4f) ropeUp = false
            ropeK = k
            val ph = if (ropeUp) .5f * k else .5f + .5f * (1f - k)
            val a = 2f * PI.toFloat() * ph; val dir = V3(0f, cos(a), sin(a)); val R = c.y - 1.5f; val col = rgb(0xE3A33E)
            var prev = gr
            for (i in 1..16) {
                val u = i / 16f; val q = gr.lerp(gl, u) + dir * (R * sin(PI.toFloat() * u))
                seg(prev, q, .6f, col); prev = q
            }
        }
        // élastiques
        if (!s.map && exo != null && exo.band.isNotEmpty()) {
            val bc = if (exo.tool == "towel") rgb(0xF2EFE8) else rgb(s.band); val mini = exo.tool == "mini" || exo.tool == "towel"
            fun pt(n: String): V3 = when (n) {
                "W1", "W2" -> inHand(n)
                "A1", "A2" -> jt(n).also { it.y = 1.2f }
                "K1", "K2" -> jt(n).lerp(jt("Pc"), .18f)
                else -> jt(n)
            }
            exo.band.forEach { (a, c) -> seg(pt(a), pt(c), if (mini) 2.4f else .8f, bc) }
        }
        // accessoires de la pose
        if (!s.map) b.propOf(id)?.let { (t, x) ->
            val z = x - 100f; val pc = rgb(s.prop)
            when (t) {
                "chair" -> {
                    val dy = (b.propTop(id) ?: 45.5f) - 45.5f
                    objs += Triple(box, mat(V3(0f, 44f + dy, z), 42f, 3f, 40f), pc)
                    listOf(-18f, 18f).forEach { lx -> listOf(-17f, 17f).forEach { lz -> objs += Triple(box, mat(V3(lx, (43f + dy) / 2, z + lz), 2.5f, 43f + dy, 2.5f), pc) } }
                    val back = if (x < 100f) -19f else 19f
                    objs += Triple(box, mat(V3(0f, 66f + dy, z + back * 1.0f), 42f, 40f, 2.5f), pc)
                }
                "bench" -> {
                    val dy = (b.propTop(id) ?: 43f) - 43f
                    if (b.propNum(id, "r") != null) { // banc en travers, sous les omoplates (hip thrust)
                        objs += Triple(box, mat(V3(0f, 40f + dy, z), 115f, 6f, 28f), pc)
                        listOf(-45f, 45f).forEach { lx -> objs += Triple(box, mat(V3(lx, (37f + dy) / 2, z), 4f, 37f + dy, 22f), handle) }
                    } else {
                        objs += Triple(box, mat(V3(0f, 40f + dy, z), 28f, 6f, 115f), pc)
                        listOf(-45f, 45f).forEach { lz -> objs += Triple(box, mat(V3(0f, (37f + dy) / 2, z + lz), 22f, 37f + dy, 4f), handle) }
                    }
                }
                "pullbar" -> {
                    val gr = b.grip("R"); val gl = b.grip("L"); val y = (gr.y + gl.y) / 2 + 1.5f; val zz = (gr.z + gl.z) / 2
                    seg(V3(-60f, y, zz), V3(60f, y, zz), 1.6f, handle)
                    listOf(-60f, 60f).forEach { xx -> seg(V3(xx, 0f, zz), V3(xx, y, zz), 2.5f, pc) }
                }
                "dipbars" -> {
                    val gr = b.grip("R"); val gl = b.grip("L"); val y = (gr.y + gl.y) / 2 - 2f; val zz = (gr.z + gl.z) / 2
                    listOf(gr.x * sx, gl.x * sx).forEach { xx -> seg(V3(xx, y, zz - 30f), V3(xx, y, zz + 30f), 2f, handle); listOf(-26f, 26f).forEach { dz -> seg(V3(xx, 0f, zz + dz), V3(xx, y, zz + dz), 2.5f, pc) } }
                }
                "incbench" -> {
                    val dy = (b.propTop(id) ?: 43f) - 43f
                    val an = b.propNum(id, "a"); val f = if (b.propNum(id, "f") != null) -1f else 1f
                    objs += Triple(box, mat(V3(0f, 40f + dy, z + 20f * f), 28f, 6f, 45f), pc)
                    // dossier : 45° par défaut (développé incliné), sinon angle de la pose, articulé au bord de l'assise
                    val r = Math.toRadians((an ?: 44.6f).toDouble()); val dir = V3(0f, kotlin.math.sin(r).toFloat(), -kotlin.math.cos(r).toFloat() * f)
                    val back = Q4.fromUnit(V3(0f, 0f, 1f), dir).mat()
                    objs += Triple(box, mat(V3(0f, 41.5f + dy + dir.y * 35f, z + 2.9f * f + dir.z * 35f), 28f, 6f, 70f, floatArrayOf(back[0], back[1], back[2], 0f, back[3], back[4], back[5], 0f, back[6], back[7], back[8], 0f, 0f, 0f, 0f, 1f)), pc)
                    listOf(if (an != null) 0f else -10f, 40f).forEach { lz -> objs += Triple(box, mat(V3(0f, (37f + dy) / 2, z + lz * f), 22f, 37f + dy, 4f), handle) }
                }
                "door" -> {
                    objs += Triple(box, mat(V3(0f, 100f, z + 3f), 82f, 200f, 4f), pc)
                    val gr = b.grip("R"); val gl = b.grip("L"); val h = (gr.y + gl.y) / 2
                    objs += Triple(ball, mat(V3(-30f, h, z - 1f), 2.5f, 2.5f, 2.5f), handle)
                    seg(gr.lerp(gl, .5f).also { it.x *= sx }, V3(-30f, h, z - 1f), 1.8f, rgb(0xF2EFE8))
                }
                "swissball" -> { val a = jt("A1").lerp(jt("A2"), .5f); objs += Triple(ball, mat(V3(0f, maxOf(30f, a.y - 26f), a.z + 6f), 30f, 30f, 30f), rgb(0x5E93F2)) }
                "bosu" -> { val a = jt("A1").lerp(jt("A2"), .5f); objs += Triple(ball, mat(V3(0f, 0f, a.z), 32f, 13f, 32f), rgb(0x4B5563)) }
                // balle fixe au sol quand la pose donne sa place (z) : le pied roule dessus (revue des positions du 15 novembre)
                "rollball" -> { val a = jt("A1"); objs += Triple(ball, mat(V3(a.x, 3.5f, b.propZ(id) ?: (a.z + 4f)), 3.5f, 3.5f, 3.5f), rgb(0xE66AAE)) }
                "roller" -> { val n = jt("Nc"); objs += Triple(cyl, mat(V3(0f, 7.5f, n.z), 45f, 7.5f, 7.5f), rgb(0x3B82C4)) }
                "wall" -> objs += Triple(box, mat(V3(0f, 85f, z + (if (x < 100f) -2f else 2f)), 110f, 170f, 3f), pc)
            }
        }

        // ombre portée (une seule couche grâce au stencil)
        if (!s.map) {
            glDisable(GL_CULL_FACE)
            glEnable(GL_STENCIL_TEST); glStencilFunc(GL_EQUAL, 0, 0xFF); glStencilOp(GL_KEEP, GL_KEEP, GL_INCR)
            glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA); glDepthMask(false)
            val sm = FloatArray(16); Matrix.multiplyMM(sm, 0, shadowM(), 0, bodyM, 0)
            val a = if (s.ghost) .14f else .28f
            setM(sm, floatArrayOf(0f, 0f, 0f), 0f, a, true); drawBody(b)
            objs.forEach { (me, m, _) -> val t = FloatArray(16); Matrix.multiplyMM(t, 0, shadowM(), 0, m, 0); setM(t, floatArrayOf(0f, 0f, 0f), 0f, a, true); me.draw() }
            glDisable(GL_STENCIL_TEST); glDisable(GL_BLEND); glDepthMask(true)
        }

        // corps
        glEnable(GL_CULL_FACE); glCullFace(GL_BACK); glFrontFace(if (s.mirror) GL_CW else GL_CCW)
        val op = if (s.ghost) .55f else 1f
        if (s.ghost) { // pré-passe de profondeur pour un fantôme propre
            glColorMask(false, false, false, false); setM(bodyM, rgb(s.base), 1f, 1f); drawBody(b); glColorMask(true, true, true, true)
            glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA); glDepthFunc(GL_LEQUAL)
        }
        setM(bodyM, rgb(s.base), 1f, op); drawBody(b)
        glDepthFunc(GL_LESS); glFrontFace(GL_CCW)
        objs.forEach { (me, m, col) -> setM(m, col, 0f, op); me.draw() }
        glDisable(GL_BLEND)
    }
}

/** Choix d'une configuration EGL avec stencil et, si possible, anticrénelage. */
private class Chooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, d: EGLDisplay): EGLConfig {
        fun pick(samples: Int): EGLConfig? {
            val a = intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_STENCIL_SIZE, 8, EGL10.EGL_RENDERABLE_TYPE, 0x40 /* ES3 */,
                EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL10.EGL_SAMPLES, samples, EGL10.EGL_NONE)
            val n = IntArray(1); val c = arrayOfNulls<EGLConfig>(1)
            return if (egl.eglChooseConfig(d, a, c, 1, n) && n[0] > 0) c[0] else null
        }
        return pick(4) ?: pick(0) ?: run {
            val n = IntArray(1); val c = arrayOfNulls<EGLConfig>(1)
            egl.eglChooseConfig(d, intArrayOf(EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_STENCIL_SIZE, 8, EGL10.EGL_NONE), c, 1, n); c[0]!!
        }
    }
}

@SuppressLint("ViewConstructor")
class BodyGL(ctx: Context) : GLSurfaceView(ctx) {
    val r = BodyRenderer(ctx)
    private var lx = 0f; private var ly = 0f; private var u0 = 0f; private var v0 = 0f; private var lastTap = 0L
    init {
        setEGLContextClientVersion(3); setEGLConfigChooser(Chooser()); preserveEGLContextOnPause = true
        setRenderer(r); renderMode = RENDERMODE_CONTINUOUSLY
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val dp = resources.displayMetrics.density
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lx = e.x; ly = e.y; u0 = r.user; v0 = r.uel
                val now = System.currentTimeMillis(); if (now - lastTap < 300) { r.user = 0f; r.uel = 0f }; lastTap = now
            }
            MotionEvent.ACTION_MOVE -> { r.user = u0 + (e.x - lx) / dp * .012f; r.uel = (v0 + (e.y - ly) / dp * .006f).coerceIn(-.25f, .6f) }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                // toucher bref sans glisser : on cherche le muscle sous le doigt
                if (abs(e.x - lx) < 8 * dp && abs(e.y - ly) < 8 * dp && e.eventTime - e.downTime < 350) r.tapReq = floatArrayOf(e.x, e.y, 22 * dp)
            }
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }
}

/** Personnage 3D dans Compose. */
@Composable
fun Body3D(state: BodyState, modifier: Modifier = Modifier) {
    AndroidView(factory = { BodyGL(it) }, modifier = modifier, update = { v -> if (v.r.state.az != state.az || v.r.state.viewKey != state.viewKey) { v.r.user = 0f; v.r.uel = 0f }; v.r.state = state },   // Face / Dos : on repart de la vue demandée
        onRelease = { it.onPause() })
}
