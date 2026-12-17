package de.tonyapps.towerbloxx.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

class Program(vs: String, fs: String) {
    val id: Int
    private val uniforms = HashMap<String, Int>()

    init {
        val v = compile(GLES30.GL_VERTEX_SHADER, vs)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, v)
        GLES30.glAttachShader(id, f)
        GLES30.glLinkProgram(id)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("TowerGl", "Link: " + GLES30.glGetProgramInfoLog(id))
    }

    fun use() = GLES30.glUseProgram(id)

    fun u(name: String): Int = uniforms.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("TowerGl", "Shader: " + GLES30.glGetShaderInfoLog(s))
        return s
    }
}

fun floatBuffer(data: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(data)
        position(0)
    }

/** Dreiecke mit Position (3), Normale (3) und Texturkoordinate (2). */
class Mesh(data: FloatArray) {
    private val vbo: Int
    val count = data.size / 8

    init {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, floatBuffer(data), GLES30.GL_STATIC_DRAW)
    }

    fun draw() {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, count)
    }
}

/** Rechteck in der Textur: links oben (u0, v0), rechts unten (u1, v1). v = 0 ist die oberste Bildzeile. */
data class Uv(val u0: Float, val v0: Float, val u1: Float, val v1: Float) {
    companion object {
        val FULL = Uv(0f, 0f, 1f, 1f)

        /** Pixelbereich mit kleinem Rand gegen Ausbluten beim Mipmapping. */
        fun px(x0: Int, y0: Int, x1: Int, y1: Int, w: Int, h: Int, inset: Int = 4) = Uv(
            (x0 + inset).toFloat() / w, (y0 + inset).toFloat() / h,
            (x1 - inset).toFloat() / w, (y1 - inset).toFloat() / h,
        )
    }
}

class MeshBuilder {
    /** Kugel mit echten Kugelnormalen: rundum glatt, auch mit wenigen Ecken. */
    fun ball(x: Float, y: Float, z: Float, rad: Float, uv: Uv, squash: Float = 1f, seg: Int = 10, rings: Int = 6) {
        fun dir(i: Int, k: Int): FloatArray {
            val a = (Math.PI * i / rings - Math.PI / 2).toFloat()
            val b = (2 * Math.PI * k / seg).toFloat()
            val c = if (i == 0 || i == rings) 0f else kotlin.math.cos(a)
            return floatArrayOf(c * kotlin.math.sin(b), kotlin.math.sin(a), c * kotlin.math.cos(b))
        }
        fun put(i: Int, k: Int) {
            val d = dir(i, k)
            v(
                floatArrayOf(x + d[0] * rad, y + d[1] * rad * squash, z + d[2] * rad), d,
                uv.u0 + (uv.u1 - uv.u0) * k / seg, uv.v1 + (uv.v0 - uv.v1) * i / rings,
            )
        }
        for (i in 0 until rings) for (k in 0 until seg) {
            if (i > 0) { put(i, k); put(i, k + 1); put(i + 1, k + 1) }
            if (i < rings - 1) { put(i, k); put(i + 1, k + 1); put(i + 1, k) }
        }
    }

    fun flat(x0: Float, z0: Float, x1: Float, z1: Float, y: Float, uv: Uv) = quad(
        floatArrayOf(x0, y, z1), floatArrayOf(x1, y, z1), floatArrayOf(x1, y, z0), floatArrayOf(x0, y, z0), floatArrayOf(0f, 1f, 0f), uv,
    )

    /**
     * Drehkoerper um die senkrechte Achse durch (cx, cz). Profil von unten nach oben als (Radius, Hoehe);
     * [smooth] rundet die Normalen, sonst bleiben die Flaechen kantig.
     */
    fun lathe(profile: List<Pair<Float, Float>>, seg: Int, uv: Uv, cx: Float = 0f, cz: Float = 0f, smooth: Boolean = true, turn: Float = 0f) {
        val step = (2 * Math.PI / seg).toFloat()
        for (p in 0 until profile.size - 1) {
            val (r0, y0) = profile[p]
            val (r1, y1) = profile[p + 1]
            // Aussennormale des Profilabschnitts
            val len = kotlin.math.sqrt((y1 - y0) * (y1 - y0) + (r0 - r1) * (r0 - r1)).coerceAtLeast(1e-5f)
            val nr = (y1 - y0) / len
            val ny = (r0 - r1) / len
            for (k in 0 until seg) {
                val a0 = turn + k * step
                val a1 = a0 + step
                val mid = a0 + step / 2
                fun pos(r: Float, y: Float, a: Float) = floatArrayOf(cx + r * kotlin.math.sin(a), y, cz + r * kotlin.math.cos(a))
                fun nor(a: Float): FloatArray { val b = if (smooth) a else mid; return floatArrayOf(nr * kotlin.math.sin(b), ny, nr * kotlin.math.cos(b)) }
                val u0 = uv.u0 + (uv.u1 - uv.u0) * k / seg
                val u1 = uv.u0 + (uv.u1 - uv.u0) * (k + 1) / seg
                val bl = pos(r0, y0, a0); val br = pos(r0, y0, a1); val tr = pos(r1, y1, a1); val tl = pos(r1, y1, a0)
                if (r0 > 0f) { v(bl, nor(a0), u0, uv.v1); v(br, nor(a1), u1, uv.v1); v(tr, nor(a1), u1, uv.v0) }
                if (r1 > 0f) { v(bl, nor(a0), u0, uv.v1); v(tr, nor(a1), u1, uv.v0); v(tl, nor(a0), u0, uv.v0) }
            }
        }
    }

    private var f = FloatArray(8192)
    private var n = 0

    private fun v(p: FloatArray, nor: FloatArray, u: Float, w: Float) {
        if (n + 8 > f.size) f = f.copyOf(f.size * 2)
        f[n++] = p[0]; f[n++] = p[1]; f[n++] = p[2]
        f[n++] = nor[0]; f[n++] = nor[1]; f[n++] = nor[2]
        f[n++] = u; f[n++] = w
    }

    /** Viereck gegen den Uhrzeigersinn von aussen gesehen: unten links, unten rechts, oben rechts, oben links. */
    fun quad(bl: FloatArray, br: FloatArray, tr: FloatArray, tl: FloatArray, n: FloatArray, uv: Uv) {
        v(bl, n, uv.u0, uv.v1); v(br, n, uv.u1, uv.v1); v(tr, n, uv.u1, uv.v0)
        v(bl, n, uv.u0, uv.v1); v(tr, n, uv.u1, uv.v0); v(tl, n, uv.u0, uv.v0)
    }

    fun tri(a: FloatArray, b: FloatArray, c: FloatArray, ua: FloatArray, ub: FloatArray, uc: FloatArray) {
        val e1 = floatArrayOf(b[0] - a[0], b[1] - a[1], b[2] - a[2])
        val e2 = floatArrayOf(c[0] - a[0], c[1] - a[1], c[2] - a[2])
        val n = floatArrayOf(e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0])
        val l = kotlin.math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        n[0] /= l; n[1] /= l; n[2] /= l
        v(a, n, ua[0], ua[1]); v(b, n, ub[0], ub[1]); v(c, n, uc[0], uc[1])
    }

    fun box(
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        side: Uv, top: Uv = side, bottom: Uv = side,
    ) {
        fun p(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)
        // vorne +z
        quad(p(x0, y0, z1), p(x1, y0, z1), p(x1, y1, z1), p(x0, y1, z1), floatArrayOf(0f, 0f, 1f), side)
        // hinten -z
        quad(p(x1, y0, z0), p(x0, y0, z0), p(x0, y1, z0), p(x1, y1, z0), floatArrayOf(0f, 0f, -1f), side)
        // rechts +x
        quad(p(x1, y0, z1), p(x1, y0, z0), p(x1, y1, z0), p(x1, y1, z1), floatArrayOf(1f, 0f, 0f), side)
        // links -x
        quad(p(x0, y0, z0), p(x0, y0, z1), p(x0, y1, z1), p(x0, y1, z0), floatArrayOf(-1f, 0f, 0f), side)
        // oben
        quad(p(x0, y1, z1), p(x1, y1, z1), p(x1, y1, z0), p(x0, y1, z0), floatArrayOf(0f, 1f, 0f), top)
        // unten
        quad(p(x0, y0, z0), p(x1, y0, z0), p(x1, y0, z1), p(x0, y0, z1), floatArrayOf(0f, -1f, 0f), bottom)
    }

    fun build() = Mesh(f.copyOf(n))
}

/** Tiefenbild aus Sicht der Sonne. */
class ShadowMap(val size: Int = 2048) {
    private val fbo: Int
    val tex: Int

    init {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, size, size, 0,
            GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_MODE, GLES30.GL_COMPARE_REF_TO_TEXTURE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_COMPARE_FUNC, GLES30.GL_LEQUAL)
        GLES30.glGenFramebuffers(1, ids, 0)
        fbo = ids[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, tex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        val state = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (state != GLES30.GL_FRAMEBUFFER_COMPLETE) Log.e("TowerGl", "Schattenkarte: $state")
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    fun begin() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
    }

    fun end() = GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
}

object Tex {
    fun upload(bmp: Bitmap, repeat: Boolean = false, mipmap: Boolean = true): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        if (mipmap) {
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        } else {
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        }
        bmp.recycle()
        return ids[0]
    }
}

object Shaders {
    const val LIT_VS = """#version 300 es
uniform mat4 uVp;
uniform mat4 uModel;
uniform mat4 uLightVp;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
out vec3 vNormal;
out vec2 vUv;
out vec3 vWorld;
out vec3 vShadow;
void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vWorld = w.xyz;
    vNormal = mat3(uModel) * aNormal;
    vUv = aUv;
    // Leicht entlang der Normale verschoben: verhindert Streifen im Schatten
    vec4 s = uLightVp * vec4(w.xyz + normalize(vNormal) * 0.035, 1.0);
    vShadow = s.xyz * 0.5 + 0.5;
    gl_Position = uVp * w;
}
"""

    const val LIT_FS = """#version 300 es
precision highp float;
precision highp sampler2DShadow;
uniform sampler2D uTex;
uniform sampler2DShadow uShadow;
uniform vec3 uLightDir;
uniform vec3 uLightColor;
uniform vec3 uAmbient;
uniform vec3 uFogColor;
uniform vec3 uEye;
uniform vec2 uFog;
uniform vec4 uTint;
uniform vec2 uUvScale;
uniform float uUnlit;
uniform float uGlow;
uniform float uShadowOn;
in vec3 vNormal;
in vec2 vUv;
in vec3 vWorld;
in vec3 vShadow;
out vec4 outColor;
float shade() {
    if (uShadowOn < 0.5) return 1.0;
    if (vShadow.x <= 0.0 || vShadow.x >= 1.0 || vShadow.y <= 0.0 || vShadow.y >= 1.0 || vShadow.z >= 1.0) return 1.0;
    float e = 1.4 / 2048.0;
    float sum = 0.0;
    for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++)
        sum += texture(uShadow, vec3(vShadow.xy + vec2(float(i), float(j)) * e, vShadow.z - 0.0012));
    // Zum Rand der Schattenkarte weich ausblenden
    vec2 b = min(vShadow.xy, 1.0 - vShadow.xy);
    return mix(1.0, sum / 9.0, smoothstep(0.0, 0.06, min(b.x, b.y)));
}
void main() {
    vec4 t = texture(uTex, vUv * uUvScale);
    // Alpha unter 1 markiert leuchtende Fenster
    float glow = clamp((1.0 - t.a) * 10.0, 0.0, 1.0);
    t.rgb /= max(t.a, 0.5);
    vec3 n = normalize(vNormal);
    float d = dot(n, uLightDir);
    float direct = max(d, 0.0) * shade();
    // Weiches Licht wie bei Knete: auch abgewandte Flaechen bekommen etwas ab
    float wrap = clamp(d * 0.5 + 0.5, 0.0, 1.0) * 0.35;
    float hemi = 0.5 + 0.5 * n.y;
    vec3 base = t.rgb * uTint.rgb;
    vec3 amb = mix(uAmbient * vec3(0.98, 0.9, 0.84), uAmbient * 1.12, hemi);
    vec3 lit = base * (amb + uLightColor * (direct * 0.85 + wrap));
    vec3 v = normalize(uEye - vWorld);
    vec3 h = normalize(uLightDir + v);
    lit += uLightColor * pow(max(dot(n, h), 0.0), 30.0) * 0.07 * direct;
    vec3 c = mix(lit, base, uUnlit);
    c = mix(c, t.rgb * 1.12, glow * uGlow);
    float f = clamp((distance(vWorld, uEye) - uFog.x) / (uFog.y - uFog.x), 0.0, 1.0);
    c = mix(c, uFogColor, (1.0 - (1.0 - f) * (1.0 - f)) * 0.9);
    outColor = vec4(c, 1.0);
}
"""

    const val DEPTH_VS = """#version 300 es
uniform mat4 uVp;
uniform mat4 uModel;
layout(location = 0) in vec3 aPos;
void main() { gl_Position = uVp * uModel * vec4(aPos, 1.0); }
"""

    const val DEPTH_FS = """#version 300 es
precision mediump float;
void main() { }
"""

    const val SPRITE_VS = """#version 300 es
uniform mat4 uVp;
uniform vec3 uCenter;
uniform vec2 uSize;
uniform vec3 uRight;
uniform vec3 uUp;
uniform float uRot;
uniform vec4 uRect;
layout(location = 0) in vec2 aCorner;
out vec2 vUv;
out vec3 vWorld;
void main() {
    float c = cos(uRot);
    float s = sin(uRot);
    vec2 p = vec2(aCorner.x * c - aCorner.y * s, aCorner.x * s + aCorner.y * c);
    vec3 w = uCenter + uRight * p.x * uSize.x + uUp * p.y * uSize.y;
    vWorld = w;
    vec2 t = vec2(aCorner.x + 0.5, 0.5 - aCorner.y);
    vUv = mix(uRect.xy, uRect.zw, t);
    gl_Position = uVp * vec4(w, 1.0);
}
"""

    const val SPRITE_FS = """#version 300 es
precision mediump float;
uniform sampler2D uTex;
uniform vec4 uTint;
uniform vec3 uFogColor;
uniform vec3 uEye;
uniform vec2 uFog;
in vec2 vUv;
in vec3 vWorld;
out vec4 outColor;
void main() {
    vec4 t = texture(uTex, vUv);
    t.rgb *= uTint.rgb;
    t *= uTint.a;
    if (t.a < 0.004) discard;
    float f = clamp((distance(vWorld, uEye) - uFog.x) / (uFog.y - uFog.x), 0.0, 1.0);
    t.rgb = mix(t.rgb, uFogColor * t.a, f * f * 0.8);
    outColor = t;
}
"""

    const val SKY_VS = """#version 300 es
layout(location = 0) in vec2 aCorner;
out vec2 vPos;
void main() {
    vPos = aCorner * 2.0;
    gl_Position = vec4(aCorner * 2.0, 0.999, 1.0);
}
"""

    const val SKY_FS = """#version 300 es
precision highp float;
uniform vec3 uTop;
uniform vec3 uBottom;
uniform float uStars;
uniform float uScroll;
uniform float uSpace;
uniform float uTime;
uniform vec2 uAspect;
in vec2 vPos;
out vec4 outColor;
float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}
float fbm(vec2 p) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) { s += a * noise(p); p = p * 2.07 + vec2(3.1, 1.7); a *= 0.5; }
    return s;
}
void main() {
    float k = clamp(vPos.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 c = mix(uBottom, uTop, smoothstep(0.0, 1.0, k));
    if (uStars > 0.0) {
        vec2 p = vec2(vPos.x * uAspect.x, vPos.y * uAspect.y + uScroll) * 60.0;
        vec2 cell = floor(p);
        float h = hash(cell);
        vec2 f = fract(p) - vec2(hash(cell + 1.3), hash(cell + 7.1));
        float star = step(0.93, h) * smoothstep(0.08, 0.0, length(f));
        c += vec3(star) * uStars * (0.5 + 0.5 * k);
    }
    if (uSpace > 0.0) {
        // Bunte Nebel, Milchstrasse und grosse funkelnde Sterne
        vec2 q = vec2(vPos.x * uAspect.x, vPos.y * uAspect.y + uScroll * 0.7);
        float n1 = fbm(q * 2.1 + vec2(1.0, 5.0));
        float n2 = fbm(q * 2.6 + vec2(n1 * 1.5, 11.0));
        float n3 = fbm(q * 1.4 + vec2(21.0, n2));
        vec3 neb = vec3(0.55, 0.2, 0.62) * smoothstep(0.42, 0.78, n1) + vec3(0.12, 0.42, 0.68) * smoothstep(0.45, 0.8, n2)
            + vec3(0.85, 0.38, 0.4) * smoothstep(0.55, 0.85, n3) * 0.5;
        c += neb * uSpace * 0.55;
        vec2 p2 = q * 11.0;
        vec2 cell2 = floor(p2);
        float h2 = hash(cell2 + 3.7);
        if (h2 > 0.8) {
            vec2 d = fract(p2) - vec2(0.25 + 0.5 * hash(cell2 + 1.1), 0.25 + 0.5 * hash(cell2 + 9.2));
            float tw = 0.65 + 0.35 * sin(uTime * (1.0 + h2 * 2.0) + h2 * 60.0);
            float core = smoothstep(0.055, 0.015, length(d));
            float rays = max(0.0, 1.0 - abs(d.x * d.y) * 1400.0) * smoothstep(0.2, 0.0, length(d)) * 0.7;
            vec3 tint = mix(vec3(1.0, 0.86, 0.66), vec3(0.72, 0.88, 1.0), hash(cell2 + 4.4));
            c += tint * (core + rays) * tw * uSpace;
        }
    }
    outColor = vec4(c, 1.0);
}
"""
}
