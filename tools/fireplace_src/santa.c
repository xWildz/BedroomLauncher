// Santa, his soot, his sparkles and the presents he leaves. One raw float RGBA+depth picture per frame, half size.
//   ./santa hearth.bin lights.txt outdir FIRST LAST STEP
#include "common.h"
#include <omp.h>
enum { RED, FUR, LEATHER, SKIN, GOLD, GLOVE, HAIR, EYE, MOUTH, SACK, BOX1, BOX2, BOX3, RIB1, RIB2, RIB3 };
typedef struct { V pos, hl, hr, fl, fr, tip; float yaw, sy, scale, hy, hp, hr_, bl, br, mouth, belly, gift[3], finger; int on; } Pose;
static float ease(float a, float b, float t) { return sstep(a, b, t); }
static float pulse(float a, float b, float c, float d, float t) { return sstep(a, b, t) * sstep(d, c, t); }
static float pop(float t0, float t) { float x = (t - t0) / .55f; if (x <= 0) return 0; if (x >= 1) return 1; return 1 - expf(-5.5f * x) * cosf(x * 9.5f); }
static Pose pose(float t) {
    Pose q; memset(&q, 0, sizeof q); q.scale = .95f; q.sy = 1; q.on = t > 1.7f && t < 16.45f;
    const float GZ = -.30f, HZ = .32f; float bob = sinf(t * 2.1f) * .003f;
    q.fl = v3(-.075f, 0, 0); q.fr = v3(.075f, 0, 0); q.hl = v3(-.245f, .37f + bob, -.05f); q.hr = v3(.245f, .37f + bob, -.05f);
    q.hy = .10f * sinf(t * .9f); q.hp = 0; q.tip = v3(.085f, .155f, .02f);
    if (t < 3.72f) { // boots first, then stuck and kicking
        float y = mixf(1.32f, .74f, ease(1.75f, 2.5f, t)) + .045f * sinf((t - 2.5f) * 9) * pulse(2.5f, 2.7f, 3.3f, 3.6f, t) - .03f * ease(3.45f, 3.7f, t);
        q.pos = v3(.012f * sinf(t * 7), y, HZ); float k = pulse(2.45f, 2.7f, 3.4f, 3.65f, t);
        q.fl.z = -.10f * k * sinf(t * 15); q.fr.z = .10f * k * sinf(t * 15); q.fl.y = .05f * k * (1 + sinf(t * 15)); q.fr.y = .05f * k * (1 - sinf(t * 15));
        q.hl = v3(-.17f, .85f, -.02f); q.hr = v3(.17f, .85f, -.02f);
    } else if (t < 4.12f) { float a = (t - 3.72f) / .40f; q.pos = v3(0, .71f * (1 - a * a), mixf(HZ, .05f, powf(a, 1.4f))); q.hl = v3(-.27f, .74f, -.03f); q.hr = v3(.27f, .74f, -.03f); q.tip = v3(.05f, .27f, .02f); q.mouth = 1; }
    else if (t < 15.92f) {
        q.pos = v3(0, 0, mixf(mixf(.05f, GZ, sstep(4.08f, 4.42f, t)), .02f, sstep(15.45f, 15.88f, t))); q.pos.y = .035f * pulse(15.45f, 15.55f, 15.6f, 15.7f, t); float a = t - 4.12f; q.sy = 1 - .20f * expf(-a * 6) * cosf(a * 17); float up = expf(-a * 5); q.hl.y += .3f * up; q.hr.y += .3f * up; q.tip.y -= .1f * up * cosf(a * 14);
        // dusts himself off
        float d = pulse(4.7f, 4.9f, 5.7f, 6.0f, t); q.yaw = .16f * d * sinf(t * 19); q.hl = mixv(q.hl, v3(-.14f, .47f + .06f * sinf(t * 19), -.235f), d); q.hr = mixv(q.hr, v3(.14f, .47f - .06f * sinf(t * 19), -.235f), d); q.hp -= .28f * d; q.tip.x -= .03f * sinf(t * 19 - 1) * d;
        // ho, ho, ho (hands on his belly)
        float h = pulse(6.1f, 6.45f, 8.5f, 8.8f, t), b = 0; for (int i = 0; i < 3; i++) { float x = t - (6.55f + i * .62f); if (x > 0 && x < .55f) { b += sinf(x / .55f * 3.14159f); } }
        q.hl = mixv(q.hl, v3(-.150f, .43f + .012f * b, -.235f), h); q.hr = mixv(q.hr, v3(.150f, .43f + .012f * b, -.235f), h); q.mouth = b; q.belly = b * .012f + .006f * b * sinf(t * 34); q.hp += .13f * h + .07f * b; q.pos.y += .004f * b; q.tip.y += .015f * b; 
        // waves
        float w = pulse(8.9f, 9.35f, 11.2f, 11.6f, t); q.hr = mixv(q.hr, v3(.265f + .055f * sinf(t * 11), .80f, -.07f), w); q.hr_ = -.12f * w; q.tip.x += .012f * sinf(t * 11 - .8f) * w; q.yaw += -.05f * w;
        // presents
        float g = pulse(11.8f, 12.2f, 13.4f, 13.8f, t); q.hr = mixv(q.hr, v3(.30f, .56f + .03f * sinf(t * 8), -.17f), g); q.hy = mixf(q.hy, -.55f, g); q.hp = mixf(q.hp, -.20f, g); q.yaw -= .22f * g;
        // a wink, a finger beside his nose...
        q.br = pulse(14.05f, 14.15f, 14.4f, 14.52f, t); float n = ease(14.55f, 15.0f, t); q.hr = mixv(q.hr, v3(.040f, .748f, -.128f), n); q.finger = n; q.hy *= 1 - n; q.hp += .06f * n;
        float cr = pulse(15.35f, 15.7f, 15.80f, 15.92f, t); q.sy *= 1 - .16f * cr;
        float bl = 0; const float bt[] = {5.0f, 7.0f, 9.2f, 10.7f, 12.9f, 15.2f}; for (int i = 0; i < 6; i++) bl = maxf(bl, pulse(bt[i], bt[i] + .06f, bt[i] + .1f, bt[i] + .19f, t)); q.bl = bl; q.br = maxf(q.br, bl);
        q.mouth = maxf(q.mouth, .35f * pulse(9.3f, 9.5f, 10.9f, 11.2f, t));
    } else { float a = (t - 15.92f) / .5f; q.pos = v3(0, 1.45f * a * a, mixf(.02f, HZ, sstep(0, .42f, a))); q.sy = 1 + .16f * sstep(.45f, .8f, a); q.hr = v3(.13f, .80f, -.05f); q.hl = v3(-.18f, .30f, 0); q.tip = v3(.06f, .06f, .02f); }
    for (int i = 0; i < 3; i++) q.gift[i] = pop(12.2f + i * .33f, t);
    return q;
}
static inline float ell(V p, V r) { V a = v3(p.x / r.x, p.y / r.y, p.z / r.z), b = v3(a.x / r.x, a.y / r.y, a.z / r.z); float k = len(a); return k * (k - 1) / (len(b) + 1e-6f); }
static inline float cone(V p, V a, V b, float ra, float rb) { V pa = sub(p, a), ba = sub(b, a); float h = clampf(dot(pa, ba) / dot(ba, ba), 0, 1); return len(sub(pa, mul(ba, h))) - mixf(ra, rb, h); }
static inline float tor(V p, float R, float sz, float r) { float q = sqrtf(p.x * p.x + p.z * p.z / (sz * sz)) - R; return sqrtf(q * q + p.y * p.y) - r; }
static inline V rx(V p, float a) { float c = cosf(a), s = sinf(a); return v3(p.x, c * p.y - s * p.z, s * p.y + c * p.z); }
static inline V ry(V p, float a) { float c = cosf(a), s = sinf(a); return v3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z); }
static inline V rz(V p, float a) { float c = cosf(a), s = sinf(a); return v3(c * p.x - s * p.y, s * p.x + c * p.y, p.z); }
static inline float fur(V p) { return (fbm(mul(p, 42), 2) - .5f) * .010f + (vnoise(v3(p.x * 250, p.y * 170, p.z * 250)) - .5f) * .0085f; }
static inline float hair(V p) { float w = fbm(v3(p.x * 26, p.y * 15, p.z * 26), 2) * 5; float a = vnoise(v3(p.x * 95 + w, p.y * 11, p.z * 95)); return (fabsf(a * 2 - 1) - .5f) * .010f + (vnoise(v3(p.x * 330 + w * 3, p.y * 32, p.z * 330)) - .5f) * .0045f; }
#define PUT(dd, mm) do { float _d = (dd); if (_d < d) { d = _d; *m = (mm); } } while (0)
static V elbow(V s, V h, float side) { V mid = mul(add(s, h), .5f); float L = len(sub(h, s)), k = sqrtf(maxf(.0165f - L * L * .25f, 0)); return add(mid, mul(norm(v3(side * .8f, -.65f, .35f)), k)); }
static V HEAD = {0, .755f, -.012f};
static float person(V p, const Pose *q, int *m, V *lp) {
    float d = 9; *lp = p;
    // legs and boots
    for (int s = -1; s <= 1; s += 2) {
        V f = s < 0 ? q->fl : q->fr, hip = v3(s * .068f, .30f, 0), an = add(f, v3(0, .05f, 0)), kn = add(mul(add(hip, an), .5f), v3(0, 0, -.02f - .5f * fabsf(f.y)));
        float b = sdcaps(p, hip, f, .13f); if (b > d) continue; if (b > .05f) { PUT(b, RED); continue; }
        PUT(smin(cone(p, hip, kn, .078f, .066f), cone(p, kn, add(an, mul(norm(sub(kn, an)), .075f)), .066f, .054f), .03f) - .003f * vnoise(mul(p, 40)), RED);
        V up = norm(sub(kn, an)); V bt = add(an, mul(up, .082f));
        float boot = cone(p, add(an, v3(0, -.004f, 0)), bt, .046f, .058f); V fp = sub(p, add(f, v3(s * .008f, .028f, -.045f)));
        boot = smin(boot, ell(fp, v3(.045f, .036f, .088f)), .025f); boot = maxf(boot, f.y - .001f - p.y + 0); float wr = (fbm(mul(p, 45), 2) - .5f) * .005f;
        PUT(boot + wr, LEATHER); PUT(sdbox(sub(p, add(f, v3(s * .008f, .006f, -.042f))), v3(.040f, .006f, .080f), .006f), LEATHER);
        V c = sub(p, bt); float al = dot(c, up); float rr = len(sub(c, mul(up, al))); PUT(sqrtf((rr - .056f) * (rr - .056f) + al * al) - .021f + fur(p), FUR);
    }
    // coat
    float bb = ell(sub(p, v3(0, .47f, 0)), v3(.28f, .30f, .27f));
    if (bb < d) { if (bb > .05f) PUT(bb, RED); else {
        V bc = v3(0, .435f, -.018f - q->belly); float by = 1 + q->belly * 2;
        float c = ell(sub(p, bc), v3(.208f * by, .172f, .190f * by)); c = smin(c, ell(sub(p, v3(0, .585f, .004f)), v3(.146f, .112f, .118f)), .07f);
        float sk = maxf(maxf(sqrtf(p.x * p.x + p.z * p.z * 1.15f) - (.196f + (.40f - p.y) * .16f), p.y - .42f), .275f - p.y); c = smin(c, sk, .035f);
        float fold = (fbm(v3(p.x * 13, p.y * 7, p.z * 13), 3) - .5f) * .012f, nearbelt = expf(-fabsf(p.y - .415f) * 40); float an = atan2f(p.x, -p.z);
        fold += nearbelt * sinf(an * 23 + 3 * vnoise(mul(p, 20))) * .0028f; float cc = c + fold; PUT(cc, RED);
        V h = sub(p, v3(0, .278f, 0)); PUT(tor(h, .218f, .935f, .024f) + fur(p), FUR);
        if (p.z < 0) { float st = maxf(fabsf(p.x) - .021f, c - .012f); if (p.y < .63f && p.y > .28f) PUT(smin(st, 9, .01f) * .8f + fur(p) * .8f, FUR); }
        float belt = maxf(c - .0085f, fabsf(p.y - .415f + .008f * cosf(an)) - .0215f); PUT(belt, LEATHER);
        V bk = sub(p, v3(0, .407f, bc.z - .200f * by)); if (p.z < 0) { float o = sdbox(bk, v3(.036f, .030f, .008f), .005f), in = sdbox(bk, v3(.023f, .018f, .03f), .003f); PUT(maxf(o, -in), GOLD); PUT(sdcaps(bk, v3(-.03f, 0, -.004f), v3(.012f, 0, -.006f), .0035f), GOLD); }
        PUT(tor(sub(p, v3(0, .665f, 0)), .075f, .95f, .026f) + fur(p), FUR); } }
    // arms
    for (int s = -1; s <= 1; s += 2) {
        V h = s < 0 ? q->hl : q->hr, sh = v3(s * .125f, .625f, .0f); V dv = sub(h, sh); float L = len(dv); if (L > .262f) h = add(sh, mul(dv, .262f / L)); V e = elbow(sh, h, s); float b = minf(sdcaps(p, sh, e, .06f), sdcaps(p, e, h, .075f)); if (b > d) continue; if (b > .04f) { PUT(b, RED); continue; }
        V ax = norm(sub(h, e)), wr = sub(h, mul(ax, .028f)); float fo = (fbm(v3(p.x * 17, p.y * 17, p.z * 17), 3) - .5f) * .013f;
        PUT(smin(cone(p, sh, e, .060f, .053f), cone(p, e, wr, .053f, .046f), .02f) + fo, RED);
        V c = sub(p, wr); float al = dot(c, ax), rr = len(sub(c, mul(ax, al))); PUT(sqrtf((rr - .038f) * (rr - .038f) + al * al) - .020f + fur(p), FUR);
        V pc = add(h, mul(ax, .018f)); float gl = ell(sub(p, pc), v3(.034f, .036f, .032f)); V side = norm(cross(ax, v3(0, .2f, 1))); gl = smin(gl, sdcaps(p, pc, add(pc, add(mul(ax, .030f), mul(side, -s * .032f))), .0125f), .012f);
        float fi = s > 0 ? q->finger : 0; for (int f = 0; f < 3; f++) { V r = add(pc, mul(side, (f - 1) * .019f)); V e2 = add(r, mul(ax, (f == 1 && fi > .5f ? .056f : .043f) - (f != 1 ? .020f * fi : 0))); gl = smin(gl, sdcaps(p, r, e2, .0135f), .006f); }
        PUT(gl + (vnoise(mul(p, 260)) - .5f) * .0015f, GLOVE);
    }
    // head
    V o = sub(p, HEAD); float hb = len(sub(o, v3(.02f, .03f, 0))) - .25f; if (hb < d) { if (hb > .03f) { PUT(hb, RED); return d; }
        V h = rz(rx(ry(o, q->hy), q->hp), q->hr_); *lp = h; float sx = fabsf(h.x);
        float sk = ell(h, v3(.078f, .089f, .081f)); V a = v3(sx, h.y, h.z);
        sk = smin(sk, len(sub(a, v3(.040f, -.014f, -.058f))) - .0262f, .016f); sk = smin(sk, ell(sub(a, v3(.025f, .040f, -.068f)), v3(.026f, .010f, .013f)), .012f);
        V ec = v3(.0285f, .0150f, -.0680f); float ed = len(sub(a, ec)); sk = -smin(-sk, ed - .0130f, .006f);
        sk = smin(sk, len(sub(h, v3(0, -.010f, -.089f))) - .0170f, .007f); sk = smin(sk, len(sub(a, v3(.0125f, -.014f, -.082f))) - .0090f, .006f);
        PUT(sk, SKIN); PUT(ed - .0132f, EYE);
        float bl = h.x > 0 ? q->br : q->bl; V er = sub(a, ec); float lid = maxf(ed - .0147f, -(er.y - mixf(.0098f - .10f * fabsf(er.x), -.013f, bl)) + 0 * er.z); PUT(lid, SKIN); PUT(maxf(ed - .0145f, er.y + mixf(.0078f, .002f, bl)), SKIN);
        PUT(cone(a, v3(.013f, .0420f + .004f * q->mouth, -.0835f), v3(.047f, .0370f + .004f * q->mouth, -.0700f), .0080f, .0055f) + hair(v3(h.y * .5f, h.x, h.z)) * .55f, HAIR);
        float mo = q->mouth; PUT(ell(sub(h, v3(0, -.050f - .004f * mo, -.079f)), v3(.019f, .004f + .013f * mo, .013f)), MOUTH);
        float bd = ell(sub(h, v3(0, -.094f - .006f * mo, -.040f)), v3(.083f, .082f, .055f)); bd = smin(bd, ell(sub(h, v3(0, -.165f - .006f * mo, -.052f)), v3(.055f, .080f, .040f)), .04f); bd = smin(bd, ell(sub(a, v3(.074f, -.025f, -.012f)), v3(.022f, .062f, .036f)), .03f);
        float cut = ell(sub(h, v3(0, -.050f - .004f * mo, -.095f)), v3(.024f, .009f + .013f * mo, .035f)); bd = maxf(bd, -cut); PUT(bd * .9f + hair(h), HAIR);
        V mu = a; float ms = smin(cone(mu, v3(.010f, -.0315f, -.094f), v3(.040f, -.043f, -.081f), .0150f, .0125f), cone(mu, v3(.040f, -.043f, -.081f), v3(.071f, -.024f, -.060f), .0125f, .0035f), .008f); PUT(ms + hair(v3(h.y, h.x * 1.0f, h.z)) * .8f, HAIR);
        V br = rx(sub(h, v3(0, .070f, .002f)), .16f); PUT(tor(br, .074f, 1.03f, .0225f) + fur(p), FUR);
        V T = q->tip, c0 = v3(0, .070f, .006f), c1 = v3(.012f + T.x * .1f, .058f + T.y * .62f, .014f), c2 = v3(T.x, .055f + T.y * .62f, .022f), c3 = v3(T.x + .035f, T.y * .45f + .03f, .010f);
        float ht = smin(smin(cone(h, c0, c1, .078f, .050f), cone(h, c1, c2, .050f, .032f), .03f), cone(h, c2, c3, .032f, .016f), .02f); PUT(ht + (fbm(v3(p.x * 20, p.y * 20, p.z * 20), 3) - .5f) * .013f, RED);
        PUT(len(sub(h, c3)) - .027f + fur(p) * 1.4f, FUR); }
    return d;
}
static const V GP[3] = {{.47f, 0, -.33f}, {.70f, 0, -.20f}, {.655f, 0, -.47f}}; static const V GS[3] = {{.095f, .085f, .095f}, {.105f, .140f, .085f}, {.075f, .052f, .075f}}; static const float GA[3] = {.35f, -.25f, .7f};
static float gifts(V p, const Pose *q, int *m) {
    float d = 9; for (int i = 0; i < 3; i++) { float s = q->gift[i]; if (s <= .02f) continue; V o = mul(ry(sub(p, GP[i]), GA[i]), 1 / s); V b = GS[i]; o.y -= b.y; float bd = sdbox(o, v3(b.x + .06f, b.y + .06f, b.z + .06f), .01f); if (bd * s > d) continue; if (bd > .03f) { PUT(bd * s, BOX1 + i); continue; }
        PUT(minf(sdbox(o, b, .004f), sdbox(sub(o, v3(0, b.y - .016f, 0)), v3(b.x + .004f, .016f, b.z + .004f), .003f)) * s, BOX1 + i); float w = .013f; PUT(minf(sdbox(o, v3(w, b.y + .0035f, b.z + .0068f), .002f), sdbox(o, v3(b.x + .0068f, b.y + .0035f, w), .002f)) * s, RIB1 + i);
        V k = sub(o, v3(0, b.y + .012f, 0)); float bow = len(had(k, v3(1, 1.3f, 1))) - .013f; for (int e = 0; e < 4; e++) { V r = ry(k, e * 1.5708f + .6f); V c = sub(r, v3(.034f, .014f, 0)); V z = v3(c.x * .8f + c.y * .25f, c.y - c.x * .3f, c.z); float ring = sqrtf(powf(sqrtf(z.x * z.x * .55f + z.y * z.y) - .017f, 2)) ; bow = minf(bow, maxf(ring - .0022f, fabsf(z.z) - .0115f)); } PUT(bow * s * .7f, RIB1 + i); }
    return d;
}
static float world(V p, const Pose *q, int *m, V *lp) {
    float d = 9; if (q->on) { V c = sub(p, add(q->pos, v3(0, .47f, 0))); float b = ell(c, v3(.36f, .62f, .36f)); if (b > .08f) { d = b; *m = RED; } else { V l = ry(sub(p, q->pos), q->yaw); float sx = 1 / sqrtf(q->sy); l = v3(l.x / (q->scale * sx), l.y / (q->scale * q->sy), l.z / (q->scale * sx)); d = person(l, q, m, lp) * q->scale * minf(q->sy, sx); } }
    if (q->gift[0] > .02f && p.x > .25f) { int m2 = 0; float g = gifts(p, q, &m2); if (g < d) { d = g; *m = m2; *lp = p; } } else if (q->gift[0] > .02f) d = minf(d, maxf(.30f - p.x, .02f)); return d;
}
static float shadow(V p, V l, const Pose *q, float k) { V d = sub(l, p); float L = len(d); d = mul(d, 1 / L); float r = 1, t = .012f; int m; V lp; for (int i = 0; i < 26 && t < minf(L, 1.6f); i++) { float s = world(add(p, mul(d, t)), q, &m, &lp); r = minf(r, k * s / t); if (r < .01f) return 0; t += clampf(s, .010f, .12f); } return r * r * (3 - 2 * r); }
static V LP[8] = {{-.28f, .4f, .32f}, {0, .4f, .32f}, {.28f, .4f, .32f}, {-.23f, .64f, .32f}, {0, .64f, .32f}, {.23f, .64f, .32f}, {0, .12f, .27f}, {-1.1f, 2.0f, -2.9f}};
static void lightcol(const float *L, int k, float c[3]) { if (k < 6) { c[0] = L[k]; c[1] = L[k] * .385f; c[2] = L[k] * .105f; } else if (k == 6) { c[0] = L[6] * .8f; c[1] = L[6] * .2f; c[2] = L[6] * .03f; } else { float r = maxf(L[7] * 2.3f, .50f); c[0] = r; c[1] = r * .80f; c[2] = r * .62f; } }
static V albedo(int m, V p, V lp, V n, const Pose *q, float *spec, float *rough, float *sheen) {
    *spec = .02f; *rough = .8f; *sheen = 0; float f = fbm(mul(lp, 60), 2);
    switch (m) {
    case RED: *sheen = .55f; return mul(v3(.44f, .018f, .022f), .75f + .5f * f);
    case FUR: *sheen = .25f; return mul(v3(.80f, .77f, .71f), .72f + .45f * f);
    case HAIR: *sheen = .15f; *spec = .04f; *rough = .5f; return mul(v3(.80f, .78f, .74f), .66f + .5f * vnoise(v3(lp.x * 210, lp.y * 26, lp.z * 210)));
    case LEATHER: *spec = .06f; *rough = .32f + .2f * f; return v3(.040f, .033f, .029f);
    case GOLD: *spec = .75f; *rough = .28f; return v3(.42f, .25f, .06f);
    case GLOVE: *sheen = .3f; return mul(v3(.55f, .52f, .47f), .8f + .4f * f);
    case MOUTH: *spec = .04f; *rough = .3f; return v3(.10f, .018f, .016f);
    case SKIN: { *spec = .032f; *rough = .42f; V c = mul(v3(.62f, .36f, .255f), .92f + .16f * f); float ch = expf(-(powf(fabsf(lp.x) - .040f, 2) + powf(lp.y + .016f, 2)) * 1900), no = expf(-(lp.x * lp.x + powf(lp.y + .010f, 2)) * 5200) * (lp.z < -.085f); return mixv(c, v3(.60f, .185f, .145f), clampf(.65f * ch + .75f * no, 0, .8f)); }
    case EYE: { *spec = .05f; *rough = .12f; V c = v3((lp.x > 0 ? .0285f : -.0285f), .0150f, -.0680f); V e = norm(sub(lp, c)); V look = norm(v3(-q->hy * .6f * 0, .02f, -1)); float a = dot(e, look); if (a > .93f) return v3(.006f, .006f, .008f); if (a > .80f) return mul(v3(.09f, .19f, .30f), .7f + .8f * sstep(.80f, .93f, a)); return v3(.72f, .68f, .64f); }
    case BOX1: { *spec = .05f; *rough = .3f; V o = ry(sub(p, GP[0]), GA[0]); float s = fmodf(fabsf(o.x + o.y + o.z) + 5, .036f) < .012f; return s ? v3(.70f, .66f, .58f) : v3(.42f, .02f, .025f); }
    case BOX2: { *spec = .05f; *rough = .3f; V o = ry(sub(p, GP[1]), GA[1]); float c = cells(v3(o.x * 26, o.y * 26, o.z * 26), NULL); (void)c; float dx_ = fmodf(o.x + 5, .05f) - .025f, dy_ = fmodf(o.y + 5 + .025f * (((int)floorf((o.x + 5) / .05f)) & 1), .05f) - .025f, dz_ = fmodf(o.z + 5, .05f) - .025f; float r = fabsf(n.y) > .7f ? dx_ * dx_ + dz_ * dz_ : fabsf(ry(n, GA[1]).x) > .7f ? dz_ * dz_ + dy_ * dy_ : dx_ * dx_ + dy_ * dy_; return r < .00006f ? v3(.72f, .60f, .30f) : v3(.018f, .15f, .065f); }
    case BOX3: *spec = .05f; *rough = .3f; return v3(.07f, .11f, .27f);
    case RIB1: *spec = .10f; *rough = .28f; return v3(.05f, .24f, .09f);
    case RIB2: *spec = .10f; *rough = .28f; return v3(.50f, .035f, .035f);
    default: *spec = .12f; *rough = .28f; return v3(.62f, .56f, .42f); }
}
static int W, H; 
static void over(float *o, float r, float g, float b, float a, float dep) { o[0] = o[0] * (1 - a) + r; o[1] = o[1] * (1 - a) + g; o[2] = o[2] * (1 - a) + b; float na = o[3] * (1 - a) + a; o[4] = o[4] * (1 - a) + dep * a; o[3] = na; }
static void puff(float *im, V c, float rad, float alpha, int seed, const float *L) {
    float sx, sy, dp; project(c, &sx, &sy, &dp); float cx = (sx * H / W + 1) * .5f * W, cy = (1 - sy) * .5f * H, R = rad / (dp * CAM_HALF) * H * .5f; if (alpha < .004f) return; int x0 = maxf(cx - R, 0), x1 = minf(cx + R + 1, W), y0 = maxf(cy - R, 0), y1 = minf(cy + R + 1, H);
    float room = L[7] * .42f, fi = .25f * L[6] + .35f * (L[1] + L[0] + L[2]);
#pragma omp parallel for
    for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) { float u = (x - cx) / R, v = (y - cy) / R, r = u * u + v * v; if (r >= 1) continue; float n = fbm(v3(u * 1.8f + seed * 7.3f, v * 1.8f, seed + rad * 2), 5); float a = alpha * powf(1 - r, 1.3f) * sstep(.30f, .72f, n); if (a < .003f) continue; float s = .55f + .7f * (n - .3f) - .25f * v; over(im + ((size_t)y * W + x) * 5, a * s * (room * .20f + fi * .16f), a * s * (room * .165f + fi * .055f), a * s * (room * .135f + fi * .015f), a, dp); }
}
static void dot2(float *im, const float *bg, int st, V c, float rpx, float add_, float r, float g, float b, float al) {
    float sx, sy, dp; project(c, &sx, &sy, &dp); float cx = (sx * H / W + 1) * .5f * W, cy = (1 - sy) * .5f * H, R = rpx * H / 1080.f; int x0 = maxf(cx - R * 3, 0), x1 = minf(cx + R * 3 + 1, W), y0 = maxf(cy - R * 3, 0), y1 = minf(cy + R * 3 + 1, H); (void)bg; (void)st;
    for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) { float q = ((x - cx) * (x - cx) + (y - cy) * (y - cy)) / (R * R), e = expf(-q) + (add_ > 0 ? .10f / (1 + q * 3) * maxf(1 - q / 9, 0) : 0); float *o = im + ((size_t)y * W + x) * 5; if (add_ > 0) { if (o[3] > .5f && o[4] / o[3] < dp) continue; if (o[3] < .006f) { o[3] = .006f; o[4] = .006f * dp; } o[0] += e * add_ * r; o[1] += e * add_ * g; o[2] += e * add_ * b; } else over(o, 0, 0, 0, al * minf(e * 1.4f, 1), dp); }
}
static void render(float *im, const float *bg, int st, int BW, int BH, float t, const float *L, float wgt, float jx, float jy, const uint8_t *mask) {
    Pose q = pose(t); int any = q.on || q.gift[0] > .02f; if (!any) return;
#pragma omp parallel for schedule(dynamic, 4)
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
        if (mask && !mask[(size_t)y * W + x]) continue;
        float sx = ((x + .5f + jx) / W * 2 - 1) * W / H, sy = 1 - (y + .5f + jy) / H * 2; V d = camdir(sx, sy), o = CAM_POS; float cz = d.z * cosf(CAM_PITCH) + d.y * sinf(CAM_PITCH);
        const float *b = bg + ((size_t)((y * 2 + 1) * BH / (2 * H)) * BW + (x * 2 + 1) * BW / (2 * W)) * st; float bz = b[27], tb = bz / cz; V bp = add(o, mul(d, tb));
        float *out = im + ((size_t)y * W + x) * 5; float px = 2 * CAM_HALF / H;
        // quick reject: neither near Santa, the presents nor their shadows
        float tz = (-.30f - CAM_Z) / d.z; V mp = add(o, mul(d, tz)); int ns = q.on && fabsf(mp.x - q.pos.x) < .62f && mp.y < q.pos.y + 1.12f && mp.y > q.pos.y - .42f, ng = q.gift[0] > .02f && mp.x > .20f && mp.y < .42f; if (!ns && !ng) continue;
        float tt = 2.35f, near = 9, tn = 0, s = 0; int m = 0, hit = 0; V lp; for (int i = 0; i < 90; i++) { s = world(add(o, mul(d, tt)), &q, &m, &lp); float e = s / (px * tt); if (e < near) near = e, tn = tt; if (s < .0006f) { hit = 1; break; } tt += s * .80f; if (tt > tb + .02f) break; }
        float cov = hit ? 1 : clampf(.75f - near, 0, 1); if (!hit) tt = tn;
        float dep = tt * cz; if (cov > 0 && dep > bz) cov = 0;
        float C[3] = {0};
        if (cov > 0) {
            V p = add(o, mul(d, tt)); int m2; V l2; float e = m == FUR ? .0042f : m == HAIR ? .0019f : m == RED ? .0016f : .0009f; float c0 = world(add(p, v3(e, -e, -e)), &q, &m2, &l2), c1 = world(add(p, v3(-e, -e, e)), &q, &m2, &l2), c2 = world(add(p, v3(-e, e, -e)), &q, &m2, &l2), c3 = world(add(p, v3(e, e, e)), &q, &m2, &l2); V n = norm(v3(c0 - c1 - c2 + c3, -c0 - c1 + c2 + c3, -c0 + c1 - c2 + c3)); world(p, &q, &m, &lp);
            float sp, ro, sh; V al = albedo(m, p, lp, n, &q, &sp, &ro, &sh); float ao = clampf(world(add(p, mul(n, .03f)), &q, &m2, &l2) / .03f, 0, 1) * .5f + clampf(world(add(p, mul(n, .09f)), &q, &m2, &l2) / .09f, 0, 1) * .5f; ao = .25f + .75f * ao; float nv = maxf(-dot(n, d), 0), wrap = m == SKIN ? .35f : m == FUR || m == HAIR ? .45f : m == RED || m == GLOVE ? .15f : 0;
            float grime = q.on && m < BOX1 ? .30f * sstep(.45f, .75f, fbm(mul(lp, 9), 3)) * sstep(3.f, 4.f, t) : 0; al = mul(al, 1 - grime); float A[3] = {al.x, al.y, al.z};
            for (int k = 0; k < 9; k++) { float lc[3]; V l; float e2; if (k < 8) { lightcol(L, k, lc); l = sub(LP[k], p); float r2 = dot(l, l); l = mul(l, 1 / sqrtf(r2)); e2 = (k == 7 ? 3.2f : .16f) / (r2 + .03f); } else { lightcol(L, 7, lc); lc[0] *= .55f; lc[1] *= .72f; lc[2] *= 1.0f; l = norm(v3(.75f, .35f, -.9f)); e2 = .085f; } // a cooler fill from the other side
                float nl = dot(n, l), df = maxf((nl + wrap) / (1 + wrap), 0); if (df <= 0 && k != 7) continue; float sw = k == 7 ? shadow(add(p, mul(n, .008f)), LP[7], &q, 9) : k == 6 || k == 1 || k == 4 ? shadow(add(p, mul(n, .008f)), LP[k], &q, 6) : k < 6 ? .5f : ao; V h = norm(sub(l, d)); float nh = maxf(dot(n, h), 0), a2 = ro * ro, dd = nh * nh * (a2 * a2 - 1) + 1, F = sp + (1 - sp) * powf(1 - maxf(dot(h, l), 0), 5), S = minf(a2 * a2 / (dd * dd) * F * .25f / (.15f + .85f * nv), 8) * maxf(nl, 0);
                float sheen = sh * powf(1 - nv, 3) * maxf(nl * .6f + .4f, 0); for (int c = 0; c < 3; c++) C[c] += lc[c] * e2 * sw * (A[c] * df * (.35f + .65f * ao) + (m == GOLD ? S * A[c] * 2.2f : S) + sheen * mixf(A[c], .5f, .15f)); if (m == SKIN) C[0] += lc[0] * e2 * .05f * (1 - sw) * ao; }
            float amb = L[7] * .10f; C[0] += A[0] * amb * ao; C[1] += A[1] * amb * .85f * ao; C[2] += A[2] * amb * .75f * ao;
        }
        // what they do to the hearth behind them: a soft shadow and contact darkening
        float sha = 0; if (cov < 1) { float k = shadow(add(bp, v3(0, .006f, -.006f)), LP[7], &q, 5); float g = 9; int m2; V l2; g = world(add(bp, v3(0, .015f, -.01f)), &q, &m2, &l2); sha = .55f * (1 - k) * L[7] / (L[7] + .06f + .5f * (L[0] + L[1] + L[2])) ; if (bp.y < .06f || bp.z < .02f) sha = 1 - (1 - sha) * (1 - .55f * expf(-maxf(g, 0) / .035f)); }
        float a = cov + (1 - cov) * sha, zd = dep * cov + (1 - cov) * sha * (bz - .015f); out[0] += wgt * C[0] * cov; out[1] += wgt * C[1] * cov; out[2] += wgt * C[2] * cov; out[3] += wgt * a; out[4] += wgt * zd;
    }
}
int main(int argc, char **argv) {
    FILE *f = fopen(argv[1], "rb"); int hd[3]; if (fread(hd, 4, 3, f) != 3) return 1; int BW = hd[0], BH = hd[1], st = hd[2]; size_t n = (size_t)BW * BH * st; float *bg = malloc(n * 4); if (fread(bg, 4, n, f) != n) return 1; fclose(f); W = 1920; H = 1080; if (getenv("SMALL")) W = 960, H = 540; if (getenv("HALF")) W = BW / 2, H = BH / 2;
    static float L[4000][8]; int nl = 0; f = fopen(argv[2], "r"); while (nl < 4000 && fscanf(f, "%f%f%f%f%f%f%f%f", L[nl], L[nl] + 1, L[nl] + 2, L[nl] + 3, L[nl] + 4, L[nl] + 5, L[nl] + 6, L[nl] + 7) == 8) nl++; fclose(f);
    int a = atoi(argv[4]), b = atoi(argv[5]), s = atoi(argv[6]); float *im = malloc((size_t)W * H * 20); double t0 = omp_get_wtime();
    for (int fr = a; fr < b; fr += s) {
        float t = fr / 30.f; const float *l = L[fr < nl ? fr : nl - 1]; memset(im, 0, (size_t)W * H * 20);
        int fast = (t > 3.70f && t < 4.16f) || (t > 15.9f && t < 16.5f), ns = fast ? 5 : 1; for (int i = 0; i < ns; i++) render(im, bg, st, BW, BH, fast ? t + (i - 2) / 5.f * .6f / 30 : t, l, 1.f / ns, 0, 0, NULL);
        if (!fast) { // three more samples along edges and in the fur
            static uint8_t *mk; if (!mk) mk = malloc((size_t)W * H); int any = 0;
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { uint8_t e = 0; if (x && y && x < W - 1 && y < H - 1) { const float *p = im + ((size_t)y * W + x) * 5; const int o[4] = {-5, 5, -W * 5, W * 5}; for (int q = 0; q < 4; q++) { const float *z = p + o[q]; e |= fabsf(z[3] - p[3]) > .12f || (p[3] > .9f && fabsf(sqrtf(z[1]) - sqrtf(p[1])) + fabsf(sqrtf(z[0]) - sqrtf(p[0])) > .05f); } } mk[(size_t)y * W + x] = e; any |= e; }
            if (any) { for (size_t i = 0; i < (size_t)W * H; i++) if (mk[i]) for (int q = 0; q < 5; q++) im[i * 5 + q] *= .25f; const float J[3][2] = {{-.33f, .12f}, {.33f, -.12f}, {.10f, .36f}}; for (int q = 0; q < 3; q++) render(im, bg, st, BW, BH, t, l, .25f, J[q][0], J[q][1], mk); } }
        // soot tumbling down the chimney, then clouds of it
        for (int i = 0; i < 46; i++) { float r1 = h01(i, 1, 1), r2 = h01(i, 2, 1), r3 = h01(i, 3, 1); float t1 = (i < 24 ? .45f + r1 * 2.6f : 15.95f + r1 * 1.5f), g = t - t1; if (g < 0 || g > 1.7f) continue; float y = 1.22f - .95f * g * (.55f + .3f * r2) - .1f * g * g; if (y < .1f) y = .1f; puff(im, v3((r2 - .5f) * .95f, y, .03f + .16f * r3), .13f + .20f * g, .50f * sstep(0, .2f, g) * sstep(1.7f, .7f, g), i, l); }
        for (int i = 0; i < 20; i++) { float r1 = h01(i, 4, 1), an = i / 20.f * 6.283f + r1, g = t - 4.08f - .06f * r1; if (g < 0 || g > 2.2f) continue; float e = 1 - expf(-g * 3.4f); puff(im, v3(cosf(an) * (.10f + .50f * e), .05f + (.08f + .16f * r1) * e + .05f * g, -.36f + sinf(an) * .20f * e), .10f + .19f * e, .62f * sstep(0, .06f, g) * powf(maxf(1 - g / 2.2f, 0), 1.5f), 50 + i, l); }
        for (int i = 0; i < 14; i++) { float r1 = h01(i, 5, 1), r2 = h01(i, 6, 1), g = t - 4.75f - r1 * 1.0f; if (g < 0 || g > 1.1f) continue; puff(im, v3((i & 1 ? 1 : -1) * (.13f + .22f * g), .36f + .3f * r2 - .12f * g, -.48f), .055f + .10f * g, .36f * sstep(0, .1f, g) * (1 - g / 1.1f), 80 + i, l); }
        for (int i = 0; i < 260; i++) { float r1 = h01(i, 7, 1), r2 = h01(i, 8, 1), r3 = h01(i, 9, 1), g = t - (i < 150 ? .35f + r1 * 3.2f : 15.9f + r1 * 1.4f); if (g < 0) continue; float y = 1.15f - .3f * g - 3.4f * g * g; if (y < .02f) continue; dot2(im, bg, st, v3((r2 - .5f) * 1.0f, y, r3 * .15f), .8f + 1.6f * r3 * r3 * r3, 0, 0, 0, 0, .8f); }
        // Christmas magic
        for (int i = 0; i < 420; i++) { float r1 = h01(i, 10, 1), r2 = h01(i, 11, 1), r3 = h01(i, 12, 1), r4 = h01(i, 13, 1), g, life = .5f + .9f * r4; V c;
            if (i < 150) { int k = i % 3; g = t - (12.2f + k * .33f) - .10f * r1; float an = r2 * 6.283f, sp = .25f + .5f * r3; float e = (1 - expf(-g * 3)) / 3 * sp * 2; c = add(GP[k], v3(cosf(an) * e, .10f + .55f * r1 * e + .12f - .22f * g * g, sinf(an) * e * .5f)); }
            else { float u = r1 * .5f; g = t - 15.92f - u; Pose q = pose(15.92f + u); c = add(q.pos, v3((r2 - .5f) * .34f + .06f * sinf(g * 4 + i), .15f + .6f * r3 - .16f * g - .12f * g * g, -.05f + (r4 - .5f) * .2f)); life += .8f; if (c.y > 1.06f && c.z > -.05f) continue; }
            if (g < 0 || g > life) continue; float tw = .45f + .55f * sinf(t * (14 + 18 * r2) + i); dot2(im, bg, st, c, 1.0f + 1.0f * r3, 1.7f * (1 - g / life) * maxf(tw, .08f), 1, .66f, .26f, 0); }
        char nm[512]; snprintf(nm, 512, "%s/%04d.f", argv[3], fr); f = fopen(nm, "wb"); fwrite(im, 20, (size_t)W * H, f); fclose(f); if (fr % 20 == 0) fprintf(stderr, "santa %d %.0fs\n", fr, omp_get_wtime() - t0);
    }
    return 0;
}
