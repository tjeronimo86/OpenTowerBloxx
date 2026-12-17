// Rendert die Figuren und Flugobjekte des Spiels als weiche 3D-Cartoon-Bilder (Distanzfelder).
// Aufruf: figures <zelle> <kantenlaenge> <ausgabe.rgba>
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <vector>
using namespace std;
struct V { float x, y, z; };
static V v(float x, float y, float z) { return {x, y, z}; }
static V operator+(V a, V b) { return {a.x + b.x, a.y + b.y, a.z + b.z}; }
static V operator-(V a, V b) { return {a.x - b.x, a.y - b.y, a.z - b.z}; }
static V operator*(V a, float k) { return {a.x * k, a.y * k, a.z * k}; }
static V operator*(V a, V b) { return {a.x * b.x, a.y * b.y, a.z * b.z}; }
static float dot(V a, V b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
static float len(V a) { return sqrtf(dot(a, a)); }
static V norm(V a) { return a * (1.f / max(len(a), 1e-9f)); }
static float cl(float x, float a = 0, float b = 1) { return x < a ? a : x > b ? b : x; }
static float ss(float a, float b, float x) { x = cl((x - a) / (b - a)); return x * x * (3 - 2 * x); }
static V mix(V a, V b, float t) { return a + (b - a) * t; }
static V hex(unsigned h) {
    auto f = [](unsigned c) { return powf(c / 255.f, 2.2f); };
    return {f(h >> 16 & 255), f(h >> 8 & 255), f(h & 255)};
}
static V rx(V p, float a) { float c = cosf(a), s = sinf(a); return {p.x, c * p.y - s * p.z, s * p.y + c * p.z}; }
static V ry(V p, float a) { float c = cosf(a), s = sinf(a); return {c * p.x + s * p.z, p.y, -s * p.x + c * p.z}; }
static V rz(V p, float a) { float c = cosf(a), s = sinf(a); return {c * p.x - s * p.y, s * p.x + c * p.y, p.z}; }

// --- Grundformen
static float ell(V p, V r) {
    float k0 = len(v(p.x / r.x, p.y / r.y, p.z / r.z)), k1 = len(v(p.x / (r.x * r.x), p.y / (r.y * r.y), p.z / (r.z * r.z)));
    return k1 < 1e-6f ? -min(r.x, min(r.y, r.z)) : k0 * (k0 - 1) / k1;
}
static float cap(V p, V a, V b, float r0, float r1 = -1) {
    if (r1 < 0) r1 = r0;
    V pa = p - a, ba = b - a;
    float h = cl(dot(pa, ba) / dot(ba, ba));
    return len(pa - ba * h) - (r0 + (r1 - r0) * h);
}
static float box(V p, V b, float r) {
    V q = v(fabsf(p.x) - b.x + r, fabsf(p.y) - b.y + r, fabsf(p.z) - b.z + r);
    return len(v(max(q.x, 0.f), max(q.y, 0.f), max(q.z, 0.f))) + min(max(q.x, max(q.y, q.z)), 0.f) - r;
}
static float cyl(V p, float r, float h, float e) { // Achse y
    float dx = hypotf(p.x, p.z) - r + e, dy = fabsf(p.y) - h + e;
    return min(max(dx, dy), 0.f) + hypotf(max(dx, 0.f), max(dy, 0.f)) - e;
}
static float tor(V p, float R, float r) { return hypotf(hypotf(p.x, p.z) - R, p.y) - r; }

// --- Szene: Abstand, Farbe, Glanz, Leuchten
struct H { float d = 1e9f; V c = {0, 0, 0}; float gloss = 0.12f, emit = 0; };
static void add(H& h, float d, V c, float k = 0, float gloss = 0.12f, float emit = 0) {
    if (k > 0) {
        float t = cl(0.5f + 0.5f * (h.d - d) / k);
        if (h.d > 1e8f) t = 1;
        float nd = t >= 1 ? d : h.d + (d - h.d) * t - k * t * (1 - t);
        h.c = mix(h.c, c, ss(0.35f, 0.65f, t)); h.gloss += (gloss - h.gloss) * t; h.emit += (emit - h.emit) * t; h.d = nd;
    } else if (d < h.d) { h.d = d; h.c = c; h.gloss = gloss; h.emit = emit; }
}
static float hsh(float x, float y, float z) { float f = sinf(x * 127.1f + y * 311.7f + z * 74.7f) * 43758.545f; return f - floorf(f); }
static float noise(V p) {
    V i = v(floorf(p.x), floorf(p.y), floorf(p.z)), f = p - i;
    f = v(f.x * f.x * (3 - 2 * f.x), f.y * f.y * (3 - 2 * f.y), f.z * f.z * (3 - 2 * f.z));
    float r = 0;
    for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) for (int c = 0; c < 2; c++)
        r += hsh(i.x + a, i.y + b, i.z + c) * (a ? f.x : 1 - f.x) * (b ? f.y : 1 - f.y) * (c ? f.z : 1 - f.z);
    return r;
}
static float fbm(V p) { float s = 0, a = .5f; for (int i = 0; i < 5; i++) { s += a * noise(p); p = p * 2.03f + v(3, 7, 1); a *= .5f; } return s; }

// --- Mensch, Fuesse bei y = 0, Scheitel bei etwa 1
// Bewegungsphase 0..2 pi und geschlossene Augen fuer die Animationsbilder
static float PH = 0;
static bool ANIM = false, BLINK = false;

struct Who { unsigned skin, hair, shirt, pants, shoe; int style; /*0 kurz,1 Zopf,2 Helm,3 lang,4 Glatze+Bart,5 Dutt*/ int pose; /*0 Schirm,1 winken,2/3 gehen,4 Klemmbrett*/ unsigned extra; };
static void person(H& h, V p, const Who& w) {
    if (len(p - v(0, .5f, 0)) > .95f) { add(h, len(p - v(0, .5f, 0)) - .85f, v(1, 1, 1)); return; }
    V skin = hex(w.skin), hair = hex(w.hair), shirt = hex(w.shirt), pants = hex(w.pants), shoe = hex(w.shoe);
    // Beine
    float l = w.pose == 2 ? .13f : w.pose == 3 ? -.13f : 0;
    for (int s = -1; s <= 1; s += 2) {
        V hip = v(s * .07f, .33f, 0), knee = v(s * .082f, .2f, .02f + s * l * .55f), foot = v(s * .085f, .06f, s * l);
        if (w.pose == 0) { knee = v(s * .1f, .2f, .07f); foot = v(s * .115f + .02f, .06f + (s > 0 ? .03f : 0), -.01f); }
        if (w.pose > 1 && w.pose < 4 && s * l < 0) foot.y += .03f;
        if (ANIM && w.pose == 2) { // Schritt: Fuss hebt beim Vorschwingen ab, Knie geht voraus
            float a = PH + (s > 0 ? 0 : 3.14159f), sw = sinf(a), up = max(0.f, cosf(a));
            foot = v(s * .085f, .06f + .085f * up, .15f * sw - .01f);
            knee = v(s * .082f, .2f + .035f * up, .075f * sw + .035f + .06f * up);
        }
        if (ANIM && w.pose == 0) { // Strampeln am Schirm
            float a = PH + (s > 0 ? 0 : 3.14159f);
            knee = v(s * .1f, .205f + .02f * sinf(a), .06f + .045f * sinf(a)); foot = v(s * .12f, .075f + .03f * sinf(a), -.02f + .085f * sinf(a - .7f));
        }
        H q; add(q, cap(p, hip, knee, .07f, .062f), pants); add(q, cap(p, knee, foot, .062f, .054f), pants, .03f);
        add(h, q.d, q.c, h.d > 1e8f ? 0 : .035f, .06f);
        V f = p - foot - v(0, -.022f, .035f);
        add(h, max(ell(f, v(.06f, .05f, .095f)), -f.y - .035f), shoe, 0, .25f);
        add(h, max(ell(f, v(.064f, .05f, .1f)), fabsf(f.y + .033f) - .012f), hex(0xF4EBDD));
    }
    // Rumpf
    add(h, ell(p - v(0, .345f, 0), v(.125f, .085f, .108f)), pants, .03f, .06f);
    { float b = cap(p, v(0, .42f, 0), v(0, .52f, 0), .13f, .106f); b = max(b, .335f - p.y); add(h, b, shirt, .008f, .06f); }
    if (w.extra == 1) add(h, max(fabsf(max(cap(p, v(0, .42f, 0), v(0, .52f, 0), .135f, .111f), .34f - p.y)) - .004f, min(fabsf(p.y - .42f) - .014f, fabsf(fabsf(p.x) - .062f) - .014f)), hex(0xFFE88A), 0, .2f, .15f);
    // Arme
    for (int s = -1; s <= 1; s += 2) {
        V sh = v(s * .115f, .55f, 0), el, ha;
        if (w.pose == 0) { el = v(s * .225f, .6f, .02f); ha = v(s * .235f, .775f, .03f); }
        else if (w.pose == 1 && s > 0) { el = v(.235f, .62f, .02f); ha = v(.275f, .79f, .06f); }
        else if (w.pose == 2 || w.pose == 3) { el = v(s * .17f, .43f, -s * l * .7f); ha = v(s * .165f, .34f, -s * l * 1.2f + .05f); }
        else if (w.pose == 4) { el = v(s * .18f, .43f, .06f); ha = v(s * .09f, .42f, .19f); }
        else { el = v(s * .18f, .43f, 0); ha = v(s * .185f, .32f, .04f); }
        if (ANIM && w.pose == 2) { float a = sinf(PH + (s > 0 ? 3.14159f : 0)); el = v(s * .165f, .43f, .085f * a - .01f); ha = v(s * .155f, .345f + .03f * fabsf(a), .16f * a + .05f); }
        if (ANIM && w.pose == 0) { el.x += .012f * s * sinf(PH); ha.y += .012f * sinf(PH + s); }
        if (ANIM && w.pose == 1 && s > 0) { float a = sinf(PH); el = v(.235f, .6f, .03f); ha = v(.30f + .075f * a, .775f - .02f * fabsf(a), .07f); }
        if (ANIM && w.pose == 4 && s > 0) ha = v(.05f + .03f * sinf(PH), .47f + .015f * cosf(PH * 2), .235f);
        V cuff = mix(el, ha, .25f);
        add(h, cap(p, sh, el, .052f, .047f), shirt, .025f, .06f);
        add(h, cap(p, el, cuff, .047f, .046f), shirt, .012f, .06f);
        add(h, cap(p, cuff, ha, .036f, .034f), skin, .006f);
        add(h, ell(p - ha, v(.047f, .05f, .045f)), skin, .015f);
        add(h, cap(p, ha, ha + v(-s * .04f, .03f, .015f), .017f), skin, .012f);
    }
    if (w.pose == 0) { // Rucksack mit Gurten
        add(h, box(p - v(0, .47f, -.135f), v(.105f, .125f, .06f), .045f), hex(w.extra), 0, .1f);
        for (int s = -1; s <= 1; s += 2)
            add(h, max(fabsf(max(cap(p, v(0, .42f, 0), v(0, .52f, 0), .137f, .115f), .34f - p.y)) - .008f, max(fabsf(p.x - s * .066f) - .015f, -p.z)), hex(w.extra) * .8f);
    }
    if (w.pose == 4) {
        V q = rx(p - v(0, .46f, .215f), .5f);
        add(h, box(q, v(.1f, .075f, .01f), .008f), hex(0x9A6236)); add(h, box(q - v(0, 0, .008f), v(.085f, .062f, .006f), .004f), hex(0xFFFBF0));
    }
    // Kopf
    V c = v(0, .775f, .005f), q = p - c;
    if (ANIM) { // Kopf wippt und neigt sich leicht mit
        float n = w.pose == 4 ? .09f * sinf(PH) : 0, t = w.pose == 1 ? .07f * sinf(PH) : w.pose == 0 ? .05f * sinf(PH) : .025f * sinf(PH);
        q = rz(rx(q + v(0, .1f, 0), n), t) - v(0, .1f, 0);
        if (w.pose == 2) q.y += .008f * cosf(PH * 2);
    }
    add(h, cap(p, v(0, .6f, 0), v(0, .66f, 0), .048f), skin, .02f);
    V sk = skin;
    float ck = min(hypotf(fabsf(q.x) - .105f, q.y + .05f), 1.f);
    if (q.z > 0) sk = mix(skin, skin * v(1.25f, .62f, .55f), .55f * ss(.055f, .015f, ck));
    add(h, ell(q, v(.185f, .18f, .172f)), sk, .02f, .1f);
    for (int s = -1; s <= 1; s += 2) {
        add(h, ell(q - v(s * .184f, -.015f, 0), v(.03f, .042f, .03f)), skin, .012f);
        V e = q - v(s * .066f, .0f, .16f);
        if (BLINK) add(h, cap(e, v(-.02f, 0, .008f), v(.02f, 0, .008f), .006f), hex(0x2A1B18));
        else {
            add(h, ell(e, v(.022f, .034f, .018f)), hex(0x2A1B18), 0, .8f);
            add(h, ell(e - v(-.007f, .013f, .015f), v(.008f, .01f, .006f)), v(1, 1, 1), 0, .3f, .6f);
        }
        if (w.style != 2) add(h, cap(q, v(s * .045f, .062f, .163f), v(s * .092f, .058f, .15f), .009f), hair * .8f, .004f);
    }
    add(h, ell(q - v(0, -.035f, .172f), v(.018f, .015f, .016f)), skin * v(1.05f, .9f, .85f), .012f);
    { // offenes Laecheln
        V m = q - v(0, -.072f, .15f);
        float a = max(ell(m, v(.045f, .038f, .03f)), m.y);
        add(h, a, hex(0x8C2F2A), 0, .1f);
        add(h, max(ell(m - v(0, 0, .002f), v(.038f, .016f, .03f)), m.y), v(.95f, .93f, .9f));
    }
    float front = q.z * .95f + (.055f - q.y); // Haaransatz
    float shell = ell(q - v(0, .02f, -.012f), v(.2f, .195f, .195f));
    if (w.style == 0 || w.style == 1 || w.style == 3 || w.style == 5) {
        float wave = .012f * sinf(q.x * 38) * ss(0, .1f, q.z);
        float cut = max(shell, front - .085f + wave);
        float side = max(shell, max(q.z - .03f, -.1f - q.y - (w.style == 3 ? .1f : 0)));
        add(h, min(max(cut, -.04f - q.y), side), hair, .008f, .22f);
        for (int i = 0; i < 4; i++) add(h, ell(rz(q - v(-.1f + i * .062f, .115f + .02f * (i % 2), .115f), -.5f), v(.055f, .036f, .045f)), hair, .03f, .22f);
    }
    if (w.style == 1) { add(h, cap(q, v(.0f, .08f, -.19f), v(.11f, -.03f, -.27f), .06f, .03f), hair, .02f, .22f); add(h, ell(q - v(0, .08f, -.19f), v(.045f, .045f, .03f)), hex(0xE85A4A)); }
    if (w.style == 3) for (int s = -1; s <= 1; s += 2) add(h, cap(q, v(s * .165f, .02f, -.03f), v(s * .165f, -.16f, -.02f), .052f, .042f), hair, .03f, .22f);
    if (w.style == 5) add(h, ell(q - v(0, .22f, -.04f), v(.075f, .07f, .07f)), hair, .01f, .22f);
    if (w.style == 4) {
        add(h, max(shell, max(q.z - .02f, q.y - .05f)), hair, .01f);
        add(h, max(ell(q - v(0, -.09f, .06f), v(.135f, .1f, .125f)), -(ell(q - v(0, -.065f, .17f), v(.065f, .045f, .1f)))), hair, .02f);
    }
    if (w.style == 2) {
        V y = hex(w.hair);
        V d = q - v(0, .045f, 0);
        add(h, max(ell(d, v(.215f, .2f, .215f)), -d.y), y, 0, .6f);
        add(h, max(ell(d, v(.04f, .222f, .235f)), -d.y), y, .012f, .6f);
        add(h, ell(d - v(0, .002f, .045f), v(.235f, .018f, .25f)), y, .01f, .6f);
    }
}

static V yellowW, dummy;
static const Who WHO[] = {
    {0xB9774A, 0x3A2218, 0xF2B233, 0x2F6AA8, 0x4A2F22, 0, 0, 0x2E9C93}, {0xC98A5C, 0x2E1C16, 0xD9463C, 0x3169A3, 0x4A2F22, 0, 0, 0x35597E},
    {0xF2C39C, 0xC4572E, 0x46A27C, 0x39558A, 0x7A3A2A, 1, 0, 0xF0A23C}, {0xF0BE96, 0xF2B233, 0xE4633E, 0x3B5F8F, 0x5A3A28, 2, 0, 0x6B7F95},
    {0x8C5536, 0x1F1714, 0x8A6BC4, 0xE7D6BA, 0xB0483A, 5, 0, 0xE85A6A}, {0xF6CBA8, 0xE3B65A, 0x4C93D0, 0x8A4F3A, 0x40342E, 3, 0, 0xD9523F},
    // Bauarbeiter
    {0xF0BE96, 0xF6B928, 0xEC7030, 0x35588C, 0x5A3A28, 2, 1, 1}, {0x9A5F3C, 0xF6B928, 0x3F87C8, 0x55504D, 0x5A3A28, 2, 4, 1},
    // Fussgaenger, je zwei Schritte
    {0xB9774A, 0x3A2218, 0x3F8FD0, 0x4A4A66, 0x3A2A22, 0, 2, 0}, {0xB9774A, 0x3A2218, 0x3F8FD0, 0x4A4A66, 0x3A2A22, 0, 3, 0},
    {0xF2C39C, 0x7A3A22, 0xE8739A, 0x5A6FB0, 0xF4EBDD, 3, 2, 0}, {0xF2C39C, 0x7A3A22, 0xE8739A, 0x5A6FB0, 0xF4EBDD, 3, 3, 0},
    {0xF0BE96, 0xD9D5CE, 0x6FA06A, 0x8A6A4A, 0x3A2A22, 4, 2, 0}, {0xF0BE96, 0xD9D5CE, 0x6FA06A, 0x8A6A4A, 0x3A2A22, 4, 3, 0},
};
static const unsigned CAN[6][4] = {
    {0xEE7A34, 0xFFF6E6, 0xEE7A34, 0xFFF6E6}, {0x35A7A8, 0xFFF6E6, 0xF6B93A, 0xDF4B46}, {0x3F87D0, 0xFFF6E6, 0x3F87D0, 0xFFF6E6},
    {0xDF4B46, 0xFFF6E6, 0xDF4B46, 0xFFF6E6}, {0x9A6BD0, 0xFFD9E6, 0xEE7AA0, 0xFFD9E6}, {0x58A958, 0xFFF1CE, 0x58A958, 0xFFF1CE},
};

static void canopy(H& h, V p, const unsigned* col) {
    V q = p - v(0, .3f, 0);
    float R = hypotf(q.x, q.z), a = atan2f(q.x, q.z) + .2f;
    const int n = 10;
    float f = a / 6.28319f * n; f -= floorf(f);
    float puff = sinf(f * 3.14159f); // Bahnen woelben sich
    float s = 1 + .045f * puff;
    float d = ell(v(q.x / s, q.y, q.z / s), v(.66f, .58f, .66f)) * .85f;
    d = fabsf(d) - .012f;
    d = max(d, .035f * puff + .0f - q.y);
    int i = ((int)floorf(a / 6.28319f * n) % 4 + 4) % 4;
    V c = hex(col[i]);
    if (ell(v(q.x / s, q.y, q.z / s), v(.66f, .58f, .66f)) < 0) c = c * .62f;
    c = mix(c * .72f, c, ss(0, .12f, min(f, 1 - f) * (R + .05f) * 1.6f));
    add(h, d * .8f, c, 0, .1f);
    add(h, ell(q - v(0, .585f, 0), v(.05f, .025f, .05f)), hex(col[0]));
    for (int k = 0; k < 8; k++) {
        float b = k * .7854f + .25f;
        float side = sinf(b) > 0 ? 1.f : -1.f;
        add(h, cap(p, v(.655f * sinf(b), .31f, .655f * cosf(b)), v(side * .27f, -.46f, .03f), .0065f), hex(0x5A4A42));
    }
}

static void balloon(H& h, V p, unsigned a, unsigned b, unsigned c, int zig) {
    V q = p - v(0, .27f, 0);
    float an = atan2f(q.x, q.z) + .13f; const int n = 12;
    float f = an / 6.28319f * n; int i = (int)floorf(f); f -= floorf(f);
    float puff = sinf(f * 3.14159f);
    float t = cl((q.y + .62f) / .75f);
    float s = 1 + .035f * puff;
    float env = ell(v(q.x / s, q.y, q.z / s), v(.64f, .66f, .64f));
    H e; add(e, env, v(0, 0, 0)); add(e, cap(v(q.x / s, q.y, q.z / s), v(0, -.2f, 0), v(0, -.72f, 0), .5f, .13f), v(0, 0, 0), .08f);
    float d = max(e.d, -.74f - q.y);
    V co = hex(((i % 2) + 2) % 2 ? a : b);
    float z = zig ? .1f * fabsf(f - .5f) * 2 : 0;
    if (fabsf(q.y - .02f - z) < .1f) co = hex(c);
    if (q.y < -.6f) co = hex(a) * .8f;
    co = mix(co * .75f, co, ss(0, .09f, min(f, 1 - f)));
    add(h, d * .85f, co, 0, .2f);
    (void)t;
    for (int x = -1; x <= 1; x += 2) for (int zz = -1; zz <= 1; zz += 2) add(h, cap(p, v(x * .11f, -.45f, zz * .11f), v(x * .105f, -.74f, zz * .105f), .009f), hex(0x6B4A34));
    add(h, ell(p - v(0, -.56f, 0), v(.035f, .07f, .035f)), hex(0xFFC04A), 0, 0, 1);
    V k = p - v(0, -.83f, 0);
    float weave = .006f * sinf(k.y * 110) * sinf((k.x + k.z) * 60);
    add(h, (box(k, v(.15f, .105f, .15f), .04f) + weave) * .8f, hex(0xB87C46), 0, .08f);
    add(h, box(k - v(0, .1f, 0), v(.162f, .022f, .162f), .02f), hex(0x8A5530));
    for (int s2 = -1; s2 <= 1; s2 += 2) { V m = k - v(s2 * .07f, .185f, .02f); add(h, len(m) - .058f, hex(s2 < 0 ? 0xF0BE96 : 0xB9774A)); add(h, max(len(m - v(0, .012f, -.008f)) - .065f, m.z - .03f - m.y), hex(s2 < 0 ? 0xC4572E : 0x2E1C16)); }
}

static void windows(H& h, V p, float x0, float x1, int n, float y, float r, V c) {
    for (int i = 0; i < n; i++) { float x = x0 + (x1 - x0) * i / (n - 1); add(h, max(h.d - .004f, hypotf(p.x - x, p.y - y) - r), c, 0, .9f); }
}

static float flame(V p, V a, V dir, float L, float r) { return cap(p, a, a + dir * L, r, r * .12f); }

// Zellen siehe Art.FIG_*
static H scene(int id, V p) {
    H h;
    if (id >= 100 && id < 124) { person(h, p, WHO[(id - 100) / 4]); return h; }
    if (id >= 124 && id < 142) { person(h, p, WHO[8 + (id - 124) / 6 * 2]); return h; }
    if (id >= 142 && id < 150) { person(h, p, WHO[6 + (id - 142) / 4]); return h; }
    if (id >= 150) id = id < 154 ? 14 : 22;
    const V cream = hex(0xF7EFE2), glass = hex(0x4F86A8), dark = hex(0x4B525E), gold = hex(0xF2B33C), red = hex(0xDC5140), white = hex(0xF3F3F0), grey = hex(0xA9B2BE);
    if (id < 6) { canopy(h, (p - v(0, .2f, 0)) * (1 / .86f), CAN[id]); h.d *= .86f; return h; }
    if (id < 14) { person(h, (p - v(0, -.93f, 0)) * (1 / 1.82f), WHO[id]); h.d *= 1.82f; return h; }
    switch (id) {
    case 14: { // Hund
        V fur = hex(0xC98A4A), w = hex(0xF7EFE2);
        add(h, cap(p, v(-.35f, -.2f, 0), v(.25f, -.16f, 0), .25f, .27f), fur);
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) { float a = PH + (x * z > 0 ? 0 : 3.14159f), gx = ANIM ? .17f * sinf(a) : z * .05f, gy = ANIM ? .1f * max(0.f, cosf(a)) : 0; add(h, cap(p, v(x * .33f - .05f, -.3f, z * .14f), v(x * .36f - .05f + gx, -.75f + gy, z * .14f), .1f, .085f), fur, .05f); add(h, ell(p - v(x * .36f - .02f + gx, -.79f + gy, z * .14f), v(.12f, .075f, .1f)), w, .02f); }
        V q = p - v(.48f, .28f, .05f); add(h, ell(q, v(.32f, .3f, .3f)), fur, .08f);
        add(h, ell(q - v(.26f, -.09f, .06f), v(.18f, .13f, .16f)), w, .05f); add(h, ell(q - v(.42f, -.03f, .08f), v(.06f, .05f, .06f)), hex(0x2A1B18), 0, .7f);
        add(h, ell(q - v(.17f, .07f, .24f), v(.04f, .055f, .035f)), hex(0x2A1B18), 0, .8f);
        add(h, ell(rz(q - v(-.16f, .06f, .24f), .3f), v(.1f, .22f, .06f)), fur * .65f, .02f);
        add(h, cap(p, v(-.55f, -.1f, 0), v(-.78f, .25f, ANIM ? .2f * sinf(PH) : 0), .08f, .05f), fur, .04f); add(h, max(fabsf(len(p - v(.3f, .03f, 0)) - .27f) - .02f, fabsf((p.y - .0f) + (p.x - .3f) * .9f) - .05f), red);
        break; }
    case 15: balloon(h, p, 0xF08A4A, 0xF9D27A, 0xDF5A4A, 1); break;
    case 16: balloon(h, p, 0x3F8FC8, 0xFFF3DC, 0xF2B33C, 0); break;
    case 17: balloon(h, p, 0x8F6CC6, 0xF28CA6, 0xFFF3DC, 1); break;
    case 18: { // Verkehrsflugzeug nach rechts
        add(h, cap(p, v(-.5f, .0f, 0), v(.62f, -.02f, 0), .15f, .165f), cream, 0, .5f);
        add(h, cap(p, v(-.45f, 0, 0), v(-.9f, .07f, 0), .145f, .05f), cream, .05f, .5f);
        add(h, ell(p - v(.7f, -.03f, 0), v(.22f, .15f, .15f)), cream, .05f, .5f);
        if (h.d < .02f && p.y < -.055f) h.c = hex(0x3F87C8); else if (h.d < .02f && p.y < -.03f) h.c = gold;
        windows(h, p, -.42f, .52f, 10, .045f, .026f, glass);
        add(h, max(h.d - .006f, max(fabsf(p.x - .735f) - .07f, fabsf(p.y - .055f) - .032f)), hex(0x35506A), 0, 1);
        { V q = p - v(-.02f, -.07f, 0); float z = fabsf(q.z); float sw = q.x + z * .55f; add(h, (max(max(fabsf(sw) - .2f + z * .13f, fabsf(q.y - z * .12f) - .02f), z - .95f)) * .7f - .008f, hex(0xE8E6E2), 0, .4f); }
        { V q = p - v(-.82f, .1f, 0); float z = fabsf(q.z); add(h, max(max(fabsf(q.x + z * .5f) - .1f + z * .1f, fabsf(q.y) - .012f), z - .36f) * .7f - .008f, hex(0xE8E6E2)); }
        { V q = p - v(-.83f, .07f, 0); add(h, max(max(fabsf(q.x + q.y * .55f) - .15f + q.y * .16f, fabsf(p.z) - .015f), max(q.y - .42f, -q.y)) * .75f - .008f, q.y > .24f ? gold : hex(0x3F87C8)); }
        for (int s = -1; s <= 1; s += 2) { V q = p - v(.0f - .0f, -.14f, s * .42f); add(h, cap(q, v(-.1f, 0, 0), v(.12f, 0, 0), .07f, .085f), hex(0x3F87C8), 0, .5f); add(h, ell(q - v(.2f, 0, 0), v(.02f, .06f, .06f)), dark); }
        break; }
    case 19: { // Doppeldecker
        add(h, cap(p, v(.42f, -.05f, 0), v(-.75f, .02f, 0), .2f, .07f), red, 0, .5f); add(h, ell(p - v(.5f, -.05f, 0), v(.14f, .2f, .2f)), gold, .02f, .5f);
        add(h, ell(p - v(.66f, -.05f, 0), v(.07f, .07f, .07f)), dark);
        add(h, box(p - v(.69f, -.05f, 0), v(.012f, .4f, .035f), .01f), hex(0x9A6236));
        for (int k = 0; k < 2; k++) add(h, box(p - v(.17f + k * .07f, -.2f + k * .48f, 0), v(.17f, .025f, .82f), .025f), k ? red : cream, 0, .3f);
        for (int s = -1; s <= 1; s += 2) for (int x = 0; x < 2; x++) add(h, cap(p, v(.08f + x * .16f, -.2f, s * .5f), v(.15f + x * .16f, .28f, s * .5f), .014f), hex(0x9A6236));
        add(h, box(p - v(-.7f, .22f, 0), v(.1f, .17f, .018f), .015f), cream); add(h, box(p - v(-.68f, .05f, 0), v(.1f, .018f, .3f), .015f), cream);
        add(h, cap(p, v(.25f, -.25f, .17f), v(.3f, -.4f, .2f), .02f), dark); add(h, cyl(rx(p - v(.3f, -.42f, .22f), 1.5708f), .1f, .035f, .02f), dark);
        add(h, cyl(rx(p - v(.3f, -.42f, -.22f), 1.5708f), .1f, .035f, .02f), dark);
        { V q = p - v(-.13f, .24f, 0); add(h, len(q) - .12f, hex(0xF0BE96)); add(h, max(len(q) - .135f, .02f - q.y - (q.x < 0 ? .12f : 0)), hex(0x8A5530)); add(h, ell(q - v(.1f, .02f, .05f), v(.035f, .04f, .05f)), glass, 0, 1); add(h, cap(q, v(-.05f, -.1f, 0), v(-.42f, -.02f, .03f), .045f, .03f), cream); }
        break; }
    case 20: { // Hubschrauber
        add(h, ell(p - v(.22f, -.08f, 0), v(.42f, .3f, .28f)), hex(0xF2B33C), 0, .5f);
        if (p.x > .3f && p.y > -.14f && h.d < .02f) { h.c = glass; h.gloss = 1; }
        add(h, cap(p, v(0, 0, 0), v(-.82f, .1f, 0), .12f, .045f), hex(0xF2B33C), .08f, .4f);
        add(h, max(h.d - .005f, max(fabsf(p.x - .05f) - .1f, fabsf(p.y + .02f) - .09f)), glass, 0, 1); 
        add(h, box(p - v(-.84f, .2f, 0), v(.06f, .16f, .02f), .015f), red); add(h, cyl(rx(p - v(-.84f, .12f, .06f), 1.5708f), .15f, .006f, .004f), grey);
        add(h, cap(p, v(.15f, .15f, 0), v(.15f, .33f, 0), .04f), dark); add(h, ell(p - v(.15f, .34f, 0), v(.95f, .012f, .05f)) * .6f, dark); add(h, ell(ry(p - v(.15f, .34f, 0), 1.2f), v(.95f, .012f, .05f)) * .6f, dark);
        for (int s = -1; s <= 1; s += 2) { add(h, cap(p, v(-.1f, -.48f, s * .22f), v(.55f, -.48f, s * .22f), .022f), dark); for (int x = 0; x < 2; x++) add(h, cap(p, v(.06f + x * .3f, -.28f, s * .12f), v(.06f + x * .3f, -.48f, s * .22f), .017f), dark); }
        break; }
    case 21: { // Luftschiff
        V q = p - v(0, .1f, 0); add(h, ell(q, v(.95f, .34f, .34f)), cream, 0, .35f);
        if (h.d < .03f) { float a = atan2f(q.y, q.z); if (fabsf(a - .1f) < .28f || fabsf(fabsf(a) - 2.5f) < .25f) h.c = hex(0xDF5A4A); if (q.x > .72f || q.x < -.8f) h.c = hex(0x3F87C8); h.c = h.c * (.9f + .1f * ss(0, .2f, fabsf(sinf(q.x * 9)))); }
        for (int k = 0; k < 4; k++) { V t = rx(q, k * 1.5708f + .3f); add(h, max(max(fabsf(t.x + .78f + t.y * .3f) - .15f, fabsf(t.z) - .015f), max(t.y - .4f, -t.y)) * .8f - .01f, hex(0x3F87C8)); }
        V g = p - v(.08f, -.31f, 0); add(h, box(g, v(.26f, .09f, .1f), .06f), hex(0x9A6236), 0, .3f); add(h, max(h.d - .004f, max(fabsf(g.y - .015f) - .035f, max(fabsf(g.x) - .21f, .02f - fabsf(fmodf(g.x + 1, .1f) - .05f)))), hex(0xFFE3A0), 0, .5f, .5f);
        break; }
    case 22: { // Moewe
        V q = p; add(h, cap(q, v(-.35f, 0, 0), v(.3f, .05f, 0), .11f, .13f), white); add(h, len(q - v(.48f, .13f, 0)) - .13f, white, .08f); add(h, cap(q, v(.58f, .12f, 0), v(.74f, .08f, 0), .04f, .012f), gold);
        add(h, len(q - v(.54f, .17f, .1f)) - .022f, hex(0x2A1B18), 0, .8f);
        for (int s = -1; s <= 1; s += 2) { H w; float fl = ANIM ? sinf(PH) : 1, f2 = ANIM ? sinf(PH - .8f) : .2f; V a = v(.05f, .06f, s * .08f), b = v(-.05f, .1f + .3f * fl, s * .5f), c = v(-.3f, .1f + .3f * fl + .28f * f2, s * .93f); float t = cl((fabsf(p.z) - .5f) / .4f); add(w, ell(p - mix(a, b, .5f), v(.2f, .2f, .3f)), white); (void)t;
            add(h, cap(p, a, b, .09f, .075f), white, .05f); add(h, cap(p, b, c, .075f, .02f), mix(white, dark, ss(.7f, .85f, fabsf(p.z))), .04f); }
        add(h, ell(q - v(-.5f, .0f, 0), v(.17f, .025f, .1f)), white, .04f);
        break; }
    case 23: case 24: { // Satelliten
        bool b = id == 24; V body = b ? hex(0xE9E6E0) : gold;
        add(h, b ? cyl(p, .2f, .27f, .04f) : box(p, v(.2f, .25f, .2f), .04f), body, 0, .6f);
        if (!b && h.d < .01f) h.c = h.c * (.82f + .3f * noise(p * 22));
        add(h, box(p - v(0, .02f, 0), v(.215f, .03f, .215f), .02f), grey);
        for (int s = -1; s <= 1; s += 2) {
            add(h, cap(p, v(0, 0, 0), v(s * .36f, 0, 0), .025f), grey);
            V q = rx(p - v(s * .64f, 0, 0), .35f); float d = box(q, v(.3f, .22f, .016f), .012f);
            float gx = fabsf(fmodf(q.x + 3.f, .15f) - .075f), gy = fabsf(fmodf(q.y + 2.2f, .146f) - .073f);
            V c = mix(hex(0x2F62B0), hex(0x5A9BE0), cl(.5f + q.y * 1.5f + q.x * .8f)); if (gx > .067f || gy > .065f) c = hex(0xDDE6F0);
            add(h, d, c, 0, .8f);
        }
        { V q = rx(rz(p - v(0, b ? .4f : -.36f, .08f), b ? -.35f : 0), b ? -.7f : 2.2f); float d = max(fabsf(len(q - v(0, .3f, 0)) - .34f) - .012f, q.y - .08f); add(h, d, white, 0, .3f); add(h, cap(q, v(0, 0, 0), v(0, .24f, 0), .012f), dark); add(h, len(q - v(0, .25f, 0)) - .035f, red, 0, .4f, .3f); }
        if (!b) { add(h, cap(p, v(.1f, .25f, 0), v(.16f, .55f, 0), .01f), grey); add(h, len(p - v(.16f, .57f, 0)) - .03f, red, 0, .4f, .7f); }
        break; }
    case 25: { // Rakete nach oben
        add(h, ell(p - v(0, .12f, 0), v(.29f, .78f, .29f)), cream, 0, .5f); h.d = max(h.d, -.5f - p.y);
        if (h.d < .03f) { if (p.y > .5f) h.c = red; else if (p.y < -.36f) h.c = grey; }
        for (int k = 0; k < 3; k++) { V q = ry(p, k * 2.094f + .5f); add(h, max(max(fabsf(q.z) - .03f, fabsf(q.x - .25f) - .25f), max(q.y + .02f + q.x * .75f, -q.y - .42f - q.x * .65f)) * .7f - .02f, red, .02f, .4f); if (q.x < .1f) {} }
        add(h, max(tor(rx(p - v(0, .2f, .285f), 1.5708f), .115f, .032f), -1.f), gold, 0, .6f); add(h, ell(p - v(0, .2f, .25f), v(.11f, .11f, .05f)), glass, 0, 1);
        add(h, cyl(p - v(0, -.54f, 0), .15f, .06f, .02f), dark);
        add(h, flame(p, v(0, -.62f, 0), v(0, -1, 0), .3f, .115f), hex(0xFF9A2E), 0, 0, 1); add(h, flame(p, v(0, -.62f, .05f), v(0, -1, 0), .18f, .085f), hex(0xFFE98A), 0, 0, 1);
        break; }
    case 26: { // Raumfaehre nach rechts
        add(h, cap(p, v(-.5f, 0, 0), v(.45f, 0, 0), .19f, .18f), white, 0, .4f); add(h, ell(p - v(.55f, -.04f, 0), v(.36f, .14f, .16f)), white, .08f, .4f);
        if (h.d < .03f && p.y < -.07f) h.c = hex(0x45494F);
        add(h, max(h.d - .006f, max(fabsf(p.x - .52f) - .075f, fabsf(p.y - .09f) - .035f)), hex(0x35506A), 0, 1);
        { float z = fabsf(p.z); add(h, max(max(p.x + z * 1.0f - .25f, -.62f - p.x), max(fabsf(p.y + .13f) - .022f, z - .68f)) * .7f - .01f, p.y < -.13f ? hex(0x45494F) : white, 0, .3f); }
        { V q = p - v(-.55f, .12f, 0); add(h, max(max(fabsf(q.x + q.y * .5f) - .16f + q.y * .18f, fabsf(p.z) - .02f), max(q.y - .46f, -q.y)) * .75f - .01f, q.y > .3f ? red : white); }
        for (int k = 0; k < 3; k++) { float a = k * 2.094f + 1.57f; V q = p - v(-.7f, .03f + .1f * sinf(a), .1f * cosf(a)); add(h, cap(q, v(0, 0, 0), v(-.08f, 0, 0), .05f, .075f), dark); add(h, flame(q, v(-.11f, 0, 0), v(-1, 0, 0), .16f, .06f), hex(0xFFB04A), 0, 0, 1); }
        add(h, max(h.d - .005f, max(fabsf(p.x + .05f) - .3f, fabsf(p.y - .02f) - .014f)), hex(0x3F87C8));
        break; }
    case 27: case 28: { // UFOs
        bool b = id == 28; V c = b ? hex(0x9A6BD0) : hex(0xB9C6D2), l = b ? hex(0xFF8AC0) : hex(0x8CF08A);
        V q = p - v(0, -.2f, 0);
        add(h, ell(q, v(.88f, .2f, .88f)), c, 0, .7f); add(h, ell(q - v(0, -.12f, 0), v(.45f, .16f, .45f)), c * .7f, .05f, .5f); add(h, tor(q, .8f, .06f), c * 1.15f, .04f, .7f);
        add(h, ell(q - v(0, -.26f, 0), v(.22f, .05f, .22f)), l, 0, .2f, 1);
        for (int k = 0; k < 12; k++) { float a = k * .5236f + .1f; add(h, len(q - v(.68f * sinf(a), .1f, .68f * cosf(a))) - .055f, k % 2 ? hex(0xFFE07A) : l, 0, .4f, .9f); }
        add(h, tor(q - v(0, .14f, 0), .48f, .045f), c * .8f, .02f, .6f);
        // Ausserirdischer, die Kuppel kommt beim Mischen darueber
        V k = (q - v(0, .36f, 0)) * (1 / 1.45f); H body = h; h = H(); V g = b ? hex(0x7FD6C8) : hex(0x86D05A);
        add(h, ell(k, v(.2f, .18f, .18f)), g, 0, .3f); add(h, cap(k, v(0, -.2f, 0), v(0, -.1f, 0), .1f), g, .03f);
        for (int s = -1; s <= 1; s += 2) { add(h, ell(k - v(s * .075f, .0f, .155f), v(.048f, .062f, .035f)), hex(0x1E1A28), 0, 1); add(h, len(k - v(s * .075f - .015f, .025f, .19f)) - .013f, white, 0, 0, 1); add(h, cap(k, v(s * .07f, .14f, 0), v(s * .13f, .28f, 0), .012f), g); add(h, len(k - v(s * .13f, .29f, 0)) - .032f, g); }
        add(h, cap(k, v(-.04f, -.085f, .16f), v(.04f, -.085f, .16f), .009f), hex(0x2A4A2A));
        h.d *= 1.45f; if (body.d < h.d) h = body;
        break; }
    case 29: { // Astronaut
        V q = p;
        add(h, box(q - v(0, -.12f, -.24f), v(.27f, .3f, .13f), .08f), grey); add(h, cap(q, v(0, -.28f, 0), v(0, .02f, 0), .25f, .24f), white, .04f);
        V hd = q - v(0, .42f, .02f); add(h, ell(hd, v(.36f, .34f, .34f)), white, .03f, .4f);
        add(h, max(ell(hd - v(0, -.01f, .1f), v(.29f, .25f, .275f)), -hd.z), hex(0x2E4A78), 0, 1); add(h, max(fabsf(ell(hd - v(0, -.01f, .05f), v(.31f, .27f, .3f))) - .02f, fabsf(hd.z - .16f) - .05f), gold, .01f, .5f);
        for (int s = -1; s <= 1; s += 2) {
            V e = v(s * .46f, s > 0 ? .12f : -.16f, .06f), a = v(s * .56f, s > 0 ? .42f : -.36f, .12f);
            add(h, cap(q, v(s * .22f, 0, 0), e, .11f, .1f), white, .04f); add(h, cap(q, e, a, .1f, .09f), white, .02f); add(h, len(q - a - v(s * .02f, s > 0 ? .08f : -.08f, .01f)) - .105f, hex(0xE4633E), .02f);
            V kn = v(s * .2f, -.56f, .14f), f = v(s * .22f - .05f, -.82f, -.02f);
            add(h, cap(q, v(s * .13f, -.34f, 0), kn, .13f, .115f), white, .04f); add(h, cap(q, kn, f, .115f, .1f), white, .02f); add(h, ell(q - f - v(0, -.03f, .04f), v(.12f, .09f, .16f)), grey, .02f);
        }
        add(h, box(q - v(0, -.08f, .23f), v(.13f, .08f, .04f), .02f), grey); for (int k = 0; k < 3; k++) add(h, len(q - v(-.07f + k * .07f, -.08f, .275f)) - .022f, k == 0 ? red : k == 1 ? gold : hex(0x58B958), 0, .3f, .6f);
        break; }
    case 30: { // Raumstation
        add(h, cap(p, v(-.42f, 0, 0), v(.42f, 0, 0), .11f), white, 0, .4f); add(h, cap(p, v(0, -.4f, 0), v(0, .36f, 0), .1f), cream, .02f, .4f); add(h, cap(p, v(0, 0, -.3f), v(0, 0, .34f), .1f), grey, .02f, .4f);
        for (int k = -2; k <= 2; k++) if (k) add(h, max(h.d - .015f, fabsf(p.x - k * .16f) - .018f), gold); add(h, box(p - v(0, .5f, 0), v(.88f, .022f, .022f), .015f), grey);
        add(h, cap(p, v(0, .3f, 0), v(0, .5f, 0), .03f), grey);
        for (int s = -1; s <= 1; s += 2) for (int j = -1; j <= 1; j += 2) { V q = rx(p - v(s * .68f, .5f + j * .24f, 0), .3f); float gy = fabsf(fmodf(q.y + 2.f, .08f) - .04f); V c = mix(hex(0x2F5FA8), hex(0x6AA6E6), cl(.5f + q.y * 2)); if (gy > .035f || fabsf(q.x) < .008f) c = hex(0xE8D9A8); add(h, box(q, v(.15f, .19f, .012f), .01f), c, 0, .8f); }
        windows(h, p, -.34f, .34f, 5, .02f, .03f, hex(0xFFE3A0));
        break; }
    // 45..51 Sonnensystem: Mars, Jupiter, Saturn, Uranus, Neptun, Pluto, Mond steht bei 33
    case 45: { // Mars
        V q = p * (1 / .86f); float n = fbm(q * 2.4f + v(3, 8, 1)), m = fbm(q * 6 + v(1, 2, 7));
        V c = mix(hex(0xD9673A), hex(0xF0A468), ss(.35f, .62f, n)); c = mix(c, hex(0x9A4630), ss(.54f, .64f, fbm(q * 1.9f + v(7, 1, 4))) * .75f); c = c * (.88f + .24f * m);
        c = mix(c, v(.95f, .93f, .9f), ss(.83f, .88f, q.y + .07f * m)); c = mix(c, v(.95f, .93f, .9f), ss(.9f, .94f, -q.y + .06f * m));
        float can = fabsf(q.y + .02f - .42f * q.x + .05f * sinf(q.x * 11 + 1)) - .012f - .02f * noise(q * 9); c = mix(c, hex(0x8E3F2A), ss(.02f, 0, can) * ss(.42f, .25f, fabsf(q.x - .12f)) * .8f);
        float d = len(p) - .86f;
        static const float K[6][4] = {{-.2f, .45f, .8f, .1f}, {.62f, .35f, .65f, .12f}, {.1f, -.5f, .8f, .13f}, {-.45f, -.15f, .8f, .08f}, {.7f, -.25f, .6f, .07f}, {-.3f, .15f, .9f, .05f}};
        for (auto& k : K) { V a = norm(v(k[0], k[1], k[2])) * .89f; float w = len(p - a) - k[3], t = .035f, b = cl(.5f - .5f * (d + w) / t); d = d + (-w - d) * b + t * b * (1 - b); c = mix(c, hex(0xA94F34), ss(.025f, -.03f, w) * .6f); }
        add(h, d * .85f, c, 0, .05f); break; }
    case 46: { // Jupiter mit Rotem Fleck
        V q = rz(p * (1 / .87f), -.1f); V sp = norm(v(.5f, -.33f, .8f)); float ds = hypotf((q.x - sp.x) * 1.0f, (q.y - sp.y) * 1.75f);
        float swirl = .05f * sinf(q.x * 9 + q.y * 14) * (1 - ss(.1f, .6f, ds)) + .07f * (fbm(v(q.x * 2.5f, q.y * 9, q.z * 2.5f)) - .5f); float y = q.y + swirl;
        float b = sinf(y * 21) * .5f + .5f; V c = mix(hex(0xF7E2C0), hex(0xD08A58), ss(.35f, .75f, b) * .9f); c = mix(c, hex(0xB0603C), ss(.07f, .02f, fabsf(y - .2f)) * .8f); c = mix(c, hex(0xFFF3DE), ss(.07f, .02f, fabsf(y + .02f)) * .7f); c = mix(c, hex(0xA9785C), ss(.66f, .95f, fabsf(y)) * .6f);
        c = mix(c, hex(0xFFEBD0), ss(.31f, .25f, ds) * .9f); c = mix(c, hex(0xD0482E), ss(.235f, .19f, ds)); c = mix(c, hex(0xE97A52), ss(.14f, .06f, ds) * .8f);
        add(h, len(p) - .87f, c, 0, .12f); break; }
    case 47: { // Saturn
        V q = rz(p, -.3f) * (1 / .5f); float y = q.y + .05f * (fbm(v(q.x * 2, q.y * 8, q.z * 2)) - .5f); V c = mix(hex(0xF8E2AE), hex(0xDDAE6A), ss(.3f, .8f, .5f + .5f * sinf(y * 16))); c = mix(c, hex(0xC08A50), ss(.7f, .95f, fabsf(y)) * .6f); add(h, len(p) - .5f, c, 0, .12f);
        V t = rx(rz(p, -.3f), .42f); float R = hypotf(t.x, t.z); float g = noise(v(R * 46, 1, 1)); V k = mix(hex(0xFFF0CC), hex(0xBE9462), g); if (R < .68f) k = k * .62f;
        add(h, max(fabsf(t.y) - .007f, fabsf(R - .79f) - .18f) * .8f, k); if (fabsf(R - .855f) < .014f) h.d = max(h.d, .004f); break; }
    case 48: { // Uranus, Ringe fast senkrecht
        V q = p * (1 / .7f); V c = mix(hex(0x8FDDE2), hex(0xC6F3EE), ss(-.6f, .8f, q.x + .12f * fbm(q * 3))); c = c * (.96f + .08f * sinf(q.x * 12)); add(h, len(p) - .7f, c, 0, .22f);
        V t = rx(rz(p, 1.28f), -.06f); float R = hypotf(t.x, t.z); add(h, max(fabsf(t.y) - .005f, min(fabsf(R - .93f) - .014f, fabsf(R - .86f) - .006f)) * .8f, hex(0xE6F6FA)); break; }
    case 49: { // Neptun
        V q = rz(p * (1 / .86f), .2f); float y = q.y + .12f * (fbm(v(q.x * 2, q.y * 6, q.z * 2)) - .5f); V c = mix(hex(0x2E5FD0), hex(0x4F96F0), .5f + .5f * sinf(y * 9 + .6f)); c = mix(c, hex(0x1F3F9E), ss(.22f, .12f, hypotf(q.x - .12f, (q.y + .28f) * 1.9f)) * .85f);
        c = mix(c, v(.95f, .98f, 1), ss(.6f, .74f, fbm(v(q.x * 2.2f + 4, q.y * 13, q.z * 2.2f))) * .8f); add(h, len(p) - .86f, c, 0, .22f); break; }
    case 50: { // Pluto mit hellem Herz
        V q = p * (1 / .7f); float n = fbm(q * 3.2f + v(2, 6, 3)); V c = mix(hex(0xC9A284), hex(0x8A6450), ss(.42f, .62f, n));
        float hx = (q.x - .34f) / .42f, hy = (q.y + .12f) / .42f; float a = hx * hx + hy * hy - .62f; float heart = a * a * a - hx * hx * hy * hy * hy; if (q.z > 0) c = mix(c, hex(0xFBEEDD), ss(.03f, -.03f, heart)); c = c * (.9f + .2f * fbm(q * 8)); add(h, len(p) - .7f, c, 0, .08f); break; }
    case 31: { // Ringplanet
        V n = rx(rz(p, -.35f), -.0f); float b = sinf(n.y * 15 + fbm(n * 4) * 2.2f); V c = mix(hex(0xF0A04A), hex(0xFFD79A), .5f + .5f * b); c = mix(c, hex(0xD9693A), ss(.5f, 1, sinf(n.y * 6 + 1)) * .6f);
        add(h, len(p) - .52f, c, 0, .15f);
        V q = rx(rz(p, -.3f), .42f); float R = hypotf(q.x, q.z); if (R > .62f && R < .99f) c = mix(hex(0xFFE7B8), hex(0xC98A5A), .5f + .5f * sinf(R * 70)); else c = hex(0xFFE7B8);
        add(h, max(fabsf(q.y) - .008f, fabsf(R - .8f) - .17f) * .8f, c); if (fabsf(R - .83f) < .012f) h.d = max(h.d, .004f);
        break; }
    case 32: { float n = fbm(p * 3.2f + v(5, 1, 2)), w = fbm(p * 5 + v(1, 9, 4)); V c = mix(hex(0x3FA9B8), hex(0x9A6BD0), ss(.42f, .55f, n)); c = mix(c, hex(0xF6B7D8), ss(.56f, .68f, w) * .8f); add(h, len(p) - .86f, c, 0, .2f); break; }
    case 33: { // Mond mit Kratern
        float d = len(p) - .86f; V c = hex(0xEDE6D6) * (.82f + .3f * fbm(p * 5));
        static const float K[9][4] = {{-.35f, .35f, .7f, .2f}, {.3f, .1f, .8f, .15f}, {-.1f, -.35f, .78f, .24f}, {.5f, -.4f, .6f, .13f}, {.1f, .6f, .6f, .12f}, {-.6f, -.1f, .6f, .12f}, {.6f, .4f, .5f, .1f}, {-.45f, -.6f, .4f, .12f}, {.15f, -.72f, .45f, .09f}};
        for (auto& k : K) { V a = norm(v(k[0], k[1], k[2])) * .9f; float q = len(p - a) - k[3]; float t = .04f; float m = cl(.5f - .5f * (-q - d) / t); m = cl(.5f - .5f * (d + q) / t); d = d + (-q - d) * m + t * m * (1 - m); c = mix(c, hex(0xB9AF9E), ss(.03f, -.03f, q) * .6f); }
        add(h, d * .85f, c); break; }
    case 34: { float d = len(v(p.x, p.y * 1.15f, p.z)) - .62f + (fbm(p * 2.2f) - .5f) * .75f; V c = mix(hex(0x8C7A70), hex(0xC9B6A4), fbm(p * 6)); static const float K[5][4] = {{-.3f, .25f, .6f, .17f}, {.3f, -.1f, .6f, .14f}, {-.1f, -.35f, .55f, .12f}, {.4f, .35f, .4f, .1f}, {-.5f, -.1f, .4f, .1f}}; for (auto& k : K) { float q = len(p - v(k[0], k[1], k[2])) - k[3]; d = max(d, -q); if (q < .03f) c = c * .7f; } add(h, d * .6f, c); break; }
    case 35: { V q = p - v(0, -.85f, 0); add(h, box(q, v(.5f, .07f, .5f), .05f), hex(0xE4633E), 0, .3f); float r = .36f - (q.y) * .21f; float d = (hypotf(q.x, q.z) - r) * .9f; d = max(d, max(q.y - 1.45f, -q.y)); V c = (q.y > .45f && q.y < .72f) || (q.y > 1.f && q.y < 1.2f) ? white : hex(0xEC7030); add(h, d - .02f, c, .02f, .3f); break; }
    case 36: { // Komet
        add(h, len(p - v(.6f, -.35f, 0)) - .22f + fbm(p * 5) * .08f, hex(0xCFEFFF), 0, .3f, .5f); break; }
    case 37: { // Drachen
        V q = rz(p - v(.1f, .3f, 0), .5f); float d = max(max(fabsf(q.x) / .42f + fabsf(q.y - .0f) / .56f - 1, 0.f) * .3f, fabsf(q.z - .05f * fabsf(q.x)) - .015f); bool a = (q.x > 0) != (q.y > 0); add(h, max((fabsf(q.x) / .42f + fabsf(q.y) / .56f - 1) * .33f, fabsf(q.z) - .015f), a ? hex(0xDF4B46) : hex(0xF6B93A), 0, .1f); (void)d;
        add(h, max(min(fabsf(q.x), fabsf(q.y)) - .012f, max(fabsf(q.z) - .022f, (fabsf(q.x) / .42f + fabsf(q.y) / .56f - 1) * .33f)), hex(0x8A5530));
        V pr = v(-.17f, -.19f, 0); for (int k = 1; k <= 8; k++) { V n = v(-.17f - .06f * k + .08f * sinf(k * 1.3f), -.19f - k * .09f, 0); add(h, cap(p, pr, n, .009f), hex(0x5A4A42)); if (k % 2 == 0) for (int s = -1; s <= 1; s += 2) add(h, ell(p - n - v(s * .055f, 0, 0), v(.055f, .035f, .015f)), k % 4 ? hex(0x3F87D0) : hex(0x58A958)); pr = n; }
        break; }
    case 38: { // Ente aus Papier -> Wetterballon
        add(h, ell(p - v(0, .42f, 0), v(.46f, .5f, .46f)), hex(0xF6EFE4), 0, .7f); add(h, cap(p, v(0, -.05f, 0), v(0, -.12f, 0), .05f, .07f), hex(0xF6EFE4), .04f); add(h, cap(p, v(0, -.1f, 0), v(0, -.6f, 0), .009f), hex(0x5A4A42));
        add(h, ell(p - v(0, -.36f, 0), v(.15f, .1f, .15f)), hex(0xEC7030)); add(h, box(p - v(0, -.74f, 0), v(.15f, .14f, .13f), .03f), white, 0, .3f); add(h, box(p - v(0, -.74f, 0), v(.155f, .035f, .135f), .01f), red); add(h, cap(p, v(.13f, -.7f, 0), v(.24f, -.5f, 0), .012f), grey); break; }
    default: { // 39 Ueberschallflugzeug / Papierflieger fuer Stratosphaere
        add(h, cap(p, v(-.6f, 0, 0), v(.4f, 0, 0), .1f, .11f), hex(0x3F5F8A), 0, .5f); add(h, cap(p, v(.4f, 0, 0), v(.95f, -.02f, 0), .11f, .01f), hex(0x3F5F8A), .05f, .5f); float z = fabsf(p.z); add(h, max(max(p.x + z * 1.1f - .3f, -.62f - p.x), max(fabsf(p.y) - .015f, z - .68f)) * .65f - .008f, hex(0x5A84B8), .02f, .4f);
        { V q = p - v(-.5f, .08f, 0); add(h, max(max(fabsf(q.x + q.y * .7f) - .13f + q.y * .16f, fabsf(p.z) - .015f), max(q.y - .34f, -q.y)) * .7f - .008f, q.y > .2f ? red : hex(0x5A84B8)); } add(h, ell(p - v(.3f, .1f, 0), v(.17f, .07f, .07f)), hex(0xFFD98A), 0, 1); add(h, flame(p, v(-.68f, 0, 0), v(-1, 0, 0), .25f, .08f), hex(0xFFB04A), 0, 0, 1); add(h, flame(p, v(-.68f, 0, .03f), v(-1, 0, 0), .15f, .05f), hex(0xFFF0B0), 0, 0, 1); }
    }
    return h;
}

// 40..43 Wolken
static float cloudD(int id, V p) {
    static const float B[4][9][4] = {
        {{0, .08f, 0, .4f}, {-.36f, -.1f, .06f, .29f}, {.38f, -.08f, .02f, .31f}, {-.64f, -.22f, 0, .2f}, {.68f, -.2f, .05f, .21f}, {.16f, -.16f, .25f, .27f}, {-.14f, -.2f, .28f, .23f}, {.24f, .2f, -.06f, .28f}, {-.84f, -.28f, 0, .12f}},
        {{-.22f, .1f, 0, .37f}, {.2f, -.03f, .08f, .34f}, {-.52f, -.14f, .05f, .27f}, {.54f, -.17f, 0, .25f}, {.0f, -.2f, .28f, .25f}, {-.3f, -.2f, .26f, .22f}, {.78f, -.26f, 0, .15f}, {-.78f, -.26f, 0, .16f}, {.36f, -.22f, .22f, .2f}},
        {{.18f, .05f, 0, .34f}, {-.16f, -.04f, .04f, .3f}, {-.46f, -.15f, 0, .23f}, {.5f, -.12f, .04f, .25f}, {.72f, -.22f, 0, .17f}, {-.7f, -.23f, 0, .15f}, {.02f, -.2f, .24f, .22f}, {.34f, -.2f, .22f, .2f}, {-.28f, -.22f, .2f, .18f}},
        {{-.05f, .16f, 0, .36f}, {-.34f, .0f, .05f, .31f}, {.3f, .02f, .05f, .33f}, {.58f, -.16f, 0, .25f}, {-.6f, -.16f, .02f, .25f}, {.1f, -.16f, .28f, .28f}, {-.22f, -.19f, .28f, .25f}, {.82f, -.25f, 0, .14f}, {-.82f, -.24f, 0, .15f}},
    };
    float d = 1e9f;
    for (auto& b : B[id - 40]) { float q = len(p - v(b[0], b[1], b[2])) - b[3]; float k = .05f, t = cl(.5f + .5f * (d - q) / k); d = d > 1e8f ? q : d + (q - d) * t - k * t * (1 - t); }
    float f = -.36f - p.y, k = .1f, t = cl(.5f - .5f * (f - d) / k); // flacher, weicher Boden
    d = f + (d - f) * t + k * t * (1 - t);
    return d + (noise(p * 4.2f + v(id, 0, 0)) - .5f) * .07f + (noise(p * 9.f) - .5f) * .018f;
}

// Ansicht je Zelle: Drehung, Neigung, Ausschnitt
static void viewOf(int id, float& yaw, float& pitch, float& zoom, V& c) {
    yaw = .35f; pitch = .16f; zoom = 1.02f; c = v(0, 0, 0);
    if (id >= 100 && id < 150) { zoom = .6f; c = v(0, .5f, 0); bool o = (id - 100) / 4 % 2; if (id < 124) { yaw = o ? -.4f : .4f; pitch = -.02f; } else if (id < 142) { yaw = -1.05f; pitch = .1f; } else { yaw = id < 146 ? -.3f : .35f; pitch = .1f; } return; }
    if (id >= 150) id = id < 154 ? 14 : 22;
    if (id < 6) { yaw = id % 2 ? -.4f : .4f; pitch = -.02f; zoom = 1.02f; c = v(0, -.04f, 0); }
    else if (id < 8) { yaw = id == 6 ? -.3f : .35f; pitch = .12f; zoom = 1.0f; }
    else if (id < 14) { yaw = -1.05f; pitch = .12f; }
    else if (id == 14) yaw = .3f;
    else if (id < 18) { pitch = -.1f; zoom = 1.0f; c = v(0, -.0f, 0); }
    else if (id == 18) { yaw = .35f; pitch = -.22f; zoom = 1.1f; c = v(-.04f, 0, 0); } else if (id == 19) { yaw = .45f; pitch = .12f; } else if (id == 20) { yaw = .4f; zoom = 1.1f; }
    else if (id == 21) { yaw = .35f; zoom = 1.12f; c = v(-.05f, 0, 0); }
    else if (id == 22) { yaw = .5f; pitch = .1f; }
    else if (id == 23 || id == 24) { yaw = .4f; pitch = .25f; } else if (id == 25) { yaw = -.35f; pitch = .1f; } else if (id == 26) { yaw = .45f; pitch = .25f; }
    else if (id == 27 || id == 28) { yaw = 0; pitch = .22f; c = v(0, .02f, 0); } else if (id == 29) { yaw = .3f; pitch = .05f; } else if (id == 30) { yaw = .45f; pitch = .2f; c = v(0, .1f, 0); }
    else if (id >= 40 && id < 44) { yaw = .1f; pitch = -.05f; }
    else if (id == 39) { yaw = .4f; pitch = -.25f; } else if (id == 37) { yaw = .15f; }
}

static float shape(int id, V p) { return id >= 40 && id < 44 ? cloudD(id, p) : id == 44 ? len(p) - .9f : scene(id, p).d; }

static V earth(V p, float& gl) {
    V q = norm(p); float n = fbm(q * 2.1f + v(4.2f, 1.7f, 8.3f)) + .25f * (fbm(q * 7) - .5f); float land = ss(.515f, .53f, n);
    V sea = mix(hex(0x2F86CF), hex(0x56B7E0), ss(.42f, .515f, n)); V gr = mix(hex(0x7FBF5A), hex(0xD9C07A), ss(.55f, .68f, fbm(q * 4 + v(9, 2, 3)))); gr = mix(gr, hex(0x4F9A4C), ss(.6f, .7f, n));
    V c = mix(sea, gr, land); c = mix(c, v(.95f, .97f, 1), ss(.8f, .87f, fabsf(q.y) + .08f * fbm(q * 9))); gl = .5f * (1 - land);
    float w = ss(.55f, .68f, fbm(v(q.x * 2.4f, q.y * 5.5f, q.z * 2.4f) + v(fbm(q * 3) * 2, 3, 1))); return mix(c, v(1, 1, 1), w * .85f);
}

int main(int n, char** a) {
    int id = atoi(a[1]), N = atoi(a[2]), S = 3;
    // 100..123 Springer (6 x 4), 124..141 Passanten (3 x 6), 142..149 Arbeiter (2 x 4, viertes Bild blinzelt), 150..153 Hund, 154..157 Moewe
    if (id >= 100) {
        ANIM = true;
        if (id < 124) PH = (id % 4) * 1.5708f;
        else if (id < 142) PH = ((id - 124) % 6) * 1.0472f;
        else if (id < 150) { int f = (id - 142) % 4; PH = f == 0 ? -1.5708f : f == 2 ? 1.5708f : 0; BLINK = f == 3; }
        else PH = ((id - 150) % 4) * 1.5708f;
    }
    vector<unsigned char> out(N * N * 4);
    float yaw, pitch, zoom; V ctr; viewOf(id, yaw, pitch, zoom, ctr);
    auto toObj = [&](V p) { return ry(rx(p, pitch), yaw); }; // Kamera -> Objekt
    V L = norm(v(-.55f, .72f, .62f)), Lo = toObj(L), Uo = toObj(v(0, 1, 0)), Fo = toObj(v(0, 0, 1)), Bo = toObj(norm(v(.8f, .25f, -.45f)));
    for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
        V sum = v(0, 0, 0); float al = 0;
        for (int s = 0; s < S * S; s++) {
            float u = ((x + (s % S + .5f) / S) / N * 2 - 1) * zoom, w = (1 - (y + (s / S + .5f) / S) / N * 2) * zoom;
            V o = toObj(v(u, w, 2.2f)) + ctr, d = toObj(v(0, 0, -1));
            float t = 0; bool hit = false; float e = .0012f;
            for (int i = 0; i < 160 && t < 4.6f; i++) { float q = shape(id, o + d * t); if (q < e) { hit = true; break; } t += max(q * .9f, .0008f); }
            V col = v(0, 0, 0); float A = 0;
            if (hit) {
                V p = o + d * t; H h; if (id >= 40 && id < 44) { h.c = v(.98f, .93f, .88f); h.gloss = 0; } else if (id == 44) { h.c = earth(p, h.gloss); } else h = scene(id, p);
                float k = .003f;
                V nn = norm(v(shape(id, p + v(k, 0, 0)) - shape(id, p - v(k, 0, 0)), shape(id, p + v(0, k, 0)) - shape(id, p - v(0, k, 0)), shape(id, p + v(0, 0, k)) - shape(id, p - v(0, 0, k))));
                float ao = 0, sc = 1; for (int i = 1; i <= 5; i++) { float r = .035f * i; ao += (r - shape(id, p + nn * r)) * sc; sc *= .72f; } ao = cl(1 - 1.7f * ao, .25f);
                float sh = 1; { float q = .03f; for (int i = 0; i < 28 && q < 1.8f; i++) { float r = shape(id, p + nn * .01f + Lo * q); sh = min(sh, 9 * r / q); if (sh < .01f) break; q += cl(r, .015f, .15f); } sh = ss(0, 1, cl(sh)); }
                float nl = dot(nn, Lo), dif = cl(nl) * sh, wrap = cl(nl * .5f + .5f), up = .5f + .5f * dot(nn, Uo), rim = powf(1 - cl(dot(nn, Fo)), 3.f), back = cl(dot(nn, Bo));
                V amb = mix(v(.36f, .30f, .32f), v(.52f, .60f, .74f), up);
                V li = amb * ao + v(1.08f, .93f, .74f) * (dif * .95f) + v(.30f, .20f, .13f) * (wrap * .5f * ao);
                col = h.c * li;
                col = col + h.c * v(.9f, .75f, .6f) * (back * .22f * ao) + mix(h.c, v(1, .95f, .88f), .5f) * (rim * .28f * ao);
                V hv = norm(Lo + Fo); col = col + v(1, .96f, .88f) * (powf(cl(dot(nn, hv)), 12 + 50 * h.gloss) * h.gloss * .75f * sh);
                col = mix(col, h.c * 1.25f, h.emit); A = 1;
                if (id >= 40 && id < 44) { // Wolken: cremeweiss im Licht, zartes Rosa-Lavendel im Schatten
                    float lt = cl(wrap * .62f + dif * .5f) * (.55f + .45f * ao);
                    lt = cl(lt * .86f + .2f * (up - .5f) - .02f);
                    col = mix(hex(0xC9AFC0), hex(0xF3D9CC), ss(.15f, .55f, lt)); col = mix(col, hex(0xFFF6E8), ss(.45f, .95f, lt));
                    col = mix(col, hex(0xFFF3E6), .4f * rim);
                }
            }
            // Glaskuppel der UFOs
            if (id == 27 || id == 28) {
                V c0 = v(0, .22f, 0); V oc = o - c0; float R = .5f, b = dot(oc, d), c = dot(oc, oc) - R * R, D = b * b - c;
                if (D > 0) { float tt = -b - sqrtf(D); V p = oc + d * tt; if (p.y > -.26f && (!hit || tt < t)) { V nn = norm(p); float f = powf(1 - cl(dot(nn, Fo)), 2.2f); float sp = powf(cl(dot(nn, norm(Lo + Fo))), 60.f); float g = cl(.13f + .6f * f + sp); V gc = v(.75f, .95f, 1) + v(1, 1, 1) * sp; col = col * A * (1 - g) + gc * g; A = A + (1 - A) * g; if (A > 0) col = col * (1 / A); } }
            }
            // Kometenschweif und Atmosphaere
            if (id == 36 && !hit) { float px = u - .6f, py = w + .35f; float al2 = (-px * .86f + py * .5f), ac = fabsf(px * .5f + py * .86f); float g = al2 > 0 ? expf(-ac * ac / (.012f + al2 * .02f)) * cl(1 - al2 / 1.45f) * .85f : 0; g = max(g, expf(-(px * px + py * py) * 16) * .9f); col = mix(v(.35f, .7f, 1), v(.95f, 1, 1), g); A = g; }
            if (id == 44) { float r = hypotf(u, w); if (!hit) { A = expf(-(r - .9f) * 26) * .8f * ss(1.f, .95f, r); col = v(.45f, .75f, 1); } else col = mix(col, v(.5f, .8f, 1), ss(.72f, .9f, r) * .6f); }
            if (id >= 45 && id <= 50 && !hit) {
                static const float R[6] = {.86f, .87f, .5f, .7f, .86f, .7f}; static const V G[6] = {{1, .5f, .3f}, {1, .8f, .55f}, {1, .85f, .5f}, {.6f, .95f, 1}, {.35f, .6f, 1}, {.9f, .8f, .75f}};
                float q = hypotf(u, w) - R[id - 45]; if (q > 0) { A = expf(-q * 24) * .5f * ss(1.f, .96f, hypotf(u, w)); col = G[id - 45]; }
            }
            if ((id == 31 || id == 32) && !hit) { float r = hypotf(u, w) - (id == 31 ? .52f : .86f); if (r > 0) { A = expf(-r * 22) * .55f; col = id == 31 ? v(1, .75f, .4f) : v(.65f, .7f, 1); } }
            sum = sum + col * A; al += A;
        }
        float inv = al > 0 ? 1 / al : 0; unsigned char* q = &out[(y * N + x) * 4];
        auto enc = [](float c) { c = c * 1.02f; c = c > .75f ? .75f + .25f * (1 - expf(-(c - .75f) / .25f)) : c; return (unsigned char)(powf(cl(c), 1 / 2.2f) * 255 + .5f); };
        q[0] = enc(sum.x * inv); q[1] = enc(sum.y * inv); q[2] = enc(sum.z * inv); q[3] = (unsigned char)(al / (S * S) * 255 + .5f);
    }
    FILE* f = fopen(a[3], "wb"); fwrite(out.data(), 1, out.size(), f); fclose(f);
    (void)n;
}
