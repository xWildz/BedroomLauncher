// Renders the still hearth once per light: six patches of flame, the coals, and the dim room. compose.c then adds
// them up for every frame with the brightness the simulated fire has at that moment, so walls and logs flicker for real.
//   ./hearth W H SPP out.bin
#include "common.h"
#include <omp.h>
enum { M_BRICK, M_FIREBRICK, M_STONE, M_WOOD, M_IRON, M_LOG, M_BED };
typedef struct { float d; int m, i; float aux, aux2; } Hit;

// Bricks: returns how far the surface is pushed back at (u, v) and which brick it is.
static float bricks(float u, float v, float bw, float bh, float gap, int seed, float *id, float *mort) {
    float wob = (fbm(v3(u * 9, v * 9, seed), 2) - .5f) * .006f;
    u += wob; v += wob * .7f;
    float r = floorf(v / bh); if (seed != 21) u += fmodf(fabsf(r), 2) * bw * .5f + h01((int)r, seed, 3) * .012f;
    float c = floorf(u / bw), x = (u - (c + .5f) * bw), y = (v - (r + .5f) * bh);
    *id = h01((int)c, (int)r, seed);
    float tilt = (h01((int)c, (int)r, seed + 9) - .5f) * .05f; float x2 = x + y * tilt; y -= x * tilt * .35f; x = x2;
    float qx = fabsf(x) - (bw - gap) * .5f, qy = fabsf(y) - (bh - gap) * .5f, rr = .007f;
    qx += rr; qy += rr;
    float e = sqrtf(maxf(qx, 0) * maxf(qx, 0) + maxf(qy, 0) * maxf(qy, 0)) + minf(maxf(qx, qy), 0) - rr;
    e += (fbm(v3(u * 60, v * 60, seed), 2) - .5f) * .006f;            // chipped edges
    float m = sstep(-.0035f, .0030f, e); *mort = m;
    float face = (*id - .5f) * .005f + (fbm(v3(u * 45, v * 45, seed + 5), 3) - .5f) * .0045f;
    return m * (.0085f + (vnoise(v3(u * 160, v * 160, 1)) - .5f) * .002f) + (1 - m) * face;
}
static inline float logd(V p, int i, float *ax, float *crack, float *charr) {
    const Log *l = &LOGS[i]; float t; 
    V ba = sub(l->b, l->a); float L = len(ba); V ax_ = mul(ba, 1 / L);
    V up = norm(cross(ax_, v3(.3f, 1, .2f))), si = cross(ax_, up);
    float tt = dot(sub(p, l->a), ax_);
    V q = add(p, add(mul(up, sinf(tt * 7 + i * 2) * .007f), mul(si, sinf(tt * 9 + i * 5) * .006f))); // not perfectly straight
    float d = sdcyl(q, l->a, l->b, l->r, &t); *ax = t;
    if (d > .03f) { *crack = 1; *charr = 0; return d - .012f; }
    V r = sub(q, add(l->a, mul(ax_, t)));
    float a = dot(r, up), b = dot(r, si), rr = sqrtf(a * a + b * b) + 1e-6f;
    float ca = a / rr * l->r, sb = b / rr * l->r;
    float mid = 1 - fabsf(t / L - .5f) * 2;
    float ch = sstep(.36f, .60f, fbm(v3(t * 9 + i * 7, ca * 26, sb * 26), 3) + .30f * mid - .02f - .12f * (i >= 3));
    V bp = v3(t * 9 + i * 13.f, ca * 62, sb * 62);
    float ridge = 1 - fabsf(fbm(bp, 3) * 2 - 1);                           // long bark furrows
    float bark = powf(ridge, 3) * .012f - fbm(v3(t * 70, ca * 130, sb * 130), 2) * .0035f;
    float cr = cells(v3(t * 30 + i * 5 + ridge * .9f + fbm(bp, 2) * 1.2f, ca * 34 + ridge * .8f, sb * 34), NULL);                // charred wood cracks into blocks
    float cc = sstep(.0f, .22f, cr);
    float charD = (1 - cc) * .0075f - fbm(v3(t * 60, ca * 60, sb * 60), 2) * .003f;
    *crack = cr; *charr = ch;
    float end = sstep(L * .5f - .006f, L * .5f - .001f, fabsf(t - L * .5f));
    if (rr < l->r * .93f && end > .5f) { *crack = 1; *charr = ch * .8f; return d + .0015f * vnoise(v3(rr * 500, t, 0)); }
    return d + mixf(bark, charD, ch) * .9f;
}
static Hit map(V p) {
    Hit h = {9, 0, 0, 0, 0};
    // brick breast and firebox
    float cav = cavity(p), wall = maxf(-p.z, -cav);
    if (wall < .02f) {
        float id = 0, mort = 0, disp; int inside = cav < .012f && p.z > .004f;
        if (!inside) {
            int lintel = p.y > OPEN_Y - .004f && p.y < OPEN_Y + .222f && fabsf(p.x) < 1.015f;
            disp = lintel ? bricks(p.y - OPEN_Y, p.x, .222f, .0725f, .011f, 21, &id, &mort)
                          : bricks(p.x + .02f, p.y - OPEN_Y, .222f, .0735f, .011f, 11, &id, &mort);
            h.m = M_BRICK;
        } else {
            float side = (OPEN_X - SPLAY * p.z) - fabsf(p.x), back = BOX_Z - p.z;
            if (back < side) disp = bricks(p.x + .03f, p.y, .235f, .118f, .008f, 31, &id, &mort);
            else disp = bricks(p.z + (p.x > 0 ? .07f : .02f), p.y, .235f, .118f, .008f, p.x > 0 ? 41 : 51, &id, &mort);
            h.m = M_FIREBRICK;
        }
        h.d = wall + disp; h.aux = id; h.aux2 = mort;
    } else h.d = wall - .008f, h.m = M_BRICK;
    // hearth stone, and the bed of coals
    float fl = p.y;
    if (fl < .11f) {
        float bh = bedheight(p.x, p.z), id = 0, d; int m; float a2 = 0;
        if (p.z > .02f && bh > .002f) {
            V wp = add(p, mul(v3(fbm(mul(p, 22), 2), fbm(add(mul(p, 22), v3(9, 9, 9)), 2), fbm(add(mul(p, 22), v3(4, 2, 7)), 2)), .035f)); float c = cells(mul(wp, 30), &id), c2 = cells(v3(p.x * 80 + 3, p.y * 80, p.z * 80), NULL);
            float am = sstep(.004f, .03f, bh);
            d = p.y - bh - am * (sstep(0, .5f, c) * .022f + sstep(0, .5f, c2) * .005f - .012f); m = M_BED; a2 = c; id = mixf(0, id, 1);
            d *= .75f;
        } else {
            float gx = fabsf(fmodf(p.x + 5.33f, .71f) - .355f), gz = p.z < 0 ? fabsf(fabsf(p.z + .36f) - .36f) : 1;
            float j = minf(.355f - gx, gz);
            d = p.y + .004f * (1 - sstep(.002f, .007f, j)) - (fbm(v3(p.x * 11, 0, p.z * 11), 4) - .5f) * .006f - (vnoise(v3(p.x * 120, 0, p.z * 120)) - .5f) * .0009f; m = M_STONE;
            id = h01((int)floorf((p.x + 5.33f) / .71f), 5, 5); a2 = j;
        }
        if (d < h.d) { h.d = d; h.m = m; h.aux = id; h.aux2 = a2; }
    } else if (fl - .09f < h.d) h.d = fl - .09f, h.m = M_STONE;
    float mt = mantel(p);
    if (mt < .02f) {
        float g = fbm(v3(p.x * 3, p.y * 55 + fbm(v3(p.x * 2, p.y * 6, p.z * 6), 2) * 9, p.z * 55), 3);
        mt += (g - .5f) * .005f + (fbm(v3(p.x * 4, p.y * 9, p.z * 9), 2) - .5f) * .012f; if (mt < h.d) { h.d = mt; h.m = M_WOOD; h.aux = g; }
    } else if (mt - .01f < h.d) h.d = mt - .01f, h.m = M_WOOD;
    float lb = maxf(maxf(fabsf(p.x) - .55f, p.y - .54f), maxf(.05f - p.z, p.z - .53f));
    if (lb < h.d) {
        if (lb > .06f) { h.d = lb; return h; }
        for (int i = 0; i < NLOG; i++) {
            float ax, cr, ch, d = logd(p, i, &ax, &cr, &ch) * .8f;
            if (d < h.d) { h.d = d; h.m = M_LOG; h.i = i; h.aux = cr; h.aux2 = ch; }
        }
        float g = grate(p); if (g < .01f) g += (vnoise(mul(p, 180)) - .5f) * .0012f;
        if (g < h.d) { h.d = g; h.m = M_IRON; }
    }
    return h;
}
static float trace(V o, V d, float tmax) {
    float t = .0f; for (int i = 0; i < 96; i++) { float s = map_simple(add(o, mul(d, t))); if (s < .0008f + t * .0003f) return t; t += s; if (t > tmax) return tmax; } return t;
}
static int visible(V o, V to) {
    V d = sub(to, o); float L = len(d); d = mul(d, 1 / L); float t = .004f;
    for (int i = 0; i < 64; i++) { float s = map_simple(add(o, mul(d, t))); if (s < .0006f) return 0; t += maxf(s, .003f); if (t >= L - .01f) return 1; } return 1;
}
static V albedo_simple(V p) {
    if (p.y < .015f || (p.z < .1f && p.y < .02f)) return p.z > 0 ? v3(.12f, .11f, .10f) : v3(.20f, .18f, .16f);
    if (p.z < .002f) return v3(.26f, .13f, .09f);
    if (cavity(p) > -.02f) return mul(v3(.20f, .15f, .11f), 1 - .6f * sstep(.2f, .9f, p.y));
    return v3(.06f, .045f, .035f);
}
static V shade(V p, V n, const Hit *h, float *spec, float *rough, float em[3]) {
    em[0] = em[1] = em[2] = 0; *spec = .02f; *rough = .8f; V c;
    switch (h->m) {
    case M_BRICK: {
        float id = h->aux, f = fbm(mul(p, 38), 3), g = fbm(mul(p, 7), 3);
        c = mixv(v3(.27f, .085f, .045f), v3(.36f, .155f, .090f), id);
        if (id > .82f) c = mixv(c, v3(.13f, .070f, .055f), .7f);
        c = mul(c, .62f + .75f * f); c = mixv(c, v3(.30f, .24f, .20f), .25f * sstep(.55f, .8f, g));
        c = mixv(c, mul(v3(.27f, .245f, .215f), .7f + .5f * f), h->aux2);
        float s = expf(-maxf(p.y - OPEN_Y, 0) * 7) * sstep(OPEN_X + .05f, .2f, fabsf(p.x)); // smoke marks over the opening
        c = mul(c, 1 - .72f * s * (.6f + .6f * g)); break; }
    case M_FIREBRICK: {
        float f = fbm(mul(p, 30), 3), g = fbm(v3(p.x * 5, p.y * 3, p.z * 5), 4);
        c = mixv(v3(.29f, .19f, .125f), v3(.21f, .115f, .072f), h->aux); c = mul(c, .65f + .65f * f);
        c = mixv(c, mul(v3(.25f, .22f, .19f), .7f + .5f * f), h->aux2 * .85f);
        float s = sstep(.05f, .70f, p.y * .95f + (g - .5f) * 1.1f) * (.68f + .32f * expf(-p.x * p.x * 5));   // soot climbs the back
        c = mixv(c, v3(.020f, .017f, .015f), clampf(s * .97f + .16f, 0, .97f)); break; }
    case M_STONE: {
        float f = fbm(v3(p.x * 9, 0, p.z * 9), 5), k = fbm(v3(p.x * 60, 1, p.z * 60), 3);
        c = mixv(v3(.13f, .125f, .12f), v3(.23f, .205f, .18f), f); c = mul(c, .7f + .6f * k); c = mul(c, .9f + .25f * h->aux);
        if (h->aux2 < .006f) c = mul(c, .35f);
        float soot = expf(-maxf(-p.z, 0) * 9) * expf(-p.x * p.x * 1.2f); c = mul(c, 1 - .6f * soot);
        if (p.z > 0) c = mixv(c, v3(.21f, .20f, .19f), .35f * k);
        *spec = .10f; *rough = .33f + .25f * k; break; }
    case M_WOOD: {
        float g = h->aux; c = mixv(v3(.085f, .040f, .018f), v3(.23f, .115f, .052f), sstep(.25f, .75f, g)); c = mul(c, .7f + .6f * fbm(v3(p.x * 3, p.y * 20, p.z * 20), 3)); *spec = .05f; *rough = .45f; break; }
    case M_IRON: { c = mul(v3(.030f, .028f, .027f), .6f + vnoise(mul(p, 60))); *spec = .22f; *rough = .38f; break; }
    case M_LOG: {
        const Log *l = &LOGS[h->i]; float L = len(sub(l->b, l->a)), t = dot(sub(p, l->a), mul(sub(l->b, l->a), 1 / L));
        float f = fbm(v3(p.x * 40, p.y * 90, p.z * 90), 3), ch = h->aux2;
        V bark = mixv(v3(.085f, .056f, .038f), v3(.235f, .165f, .115f), f);
        V d = sub(l->b, l->a); d = mul(d, 1 / L);
        if (fabsf(dot(n, d)) > .75f && (t < .012f || t > L - .012f)) { // sawn end with rings
            float r = len(sub(p, add(l->a, mul(d, t)))); float ring = .5f + .5f * sinf((r + .004f * fbm(mul(p, 40), 2)) * 900);
            bark = mul(mixv(v3(.34f, .215f, .115f), v3(.215f, .125f, .062f), ring), .7f + .5f * f); }
        c = mixv(bark, mul(v3(.020f, .018f, .017f), .6f + f), ch);
        float ash = ch * sstep(.52f, .72f, fbm(mul(p, 26), 3)) * sstep(-.1f, .7f, n.y) + .5f * ch * sstep(.35f, .6f, h->aux) * sstep(.45f, .7f, f);
        c = mixv(c, v3(.34f, .33f, .32f), clampf(ash, 0, .85f));
        // a dull glow deep in a few cracks, and worn-through patches underneath
        float zone = sstep(.50f, .72f, fbm(add(mul(p, 8), v3(3, 1, 9)), 3)) * expf(-p.x * p.x * 8);
        float hot = ch * zone * (1 - sstep(.0f, .06f + .05f * f, h->aux)) * (.12f + .88f * sstep(.4f, -.7f, n.y)) * .55f * sstep(.3f, .6f, f);
        hot += .55f * ch * sstep(.50f, .78f, fbm(add(mul(p, 15), v3(9, 5, 2)), 4)) * sstep(.0f, -.8f, n.y) * expf(-p.x * p.x * 8) * (.4f + f);
        for (int k = 0; k < 3; k++) em[k] = hot * powf(clampf(1.7f * vnoise(add(mul(p, 13), v3(k * 17.f, 4, 1))) - .25f, 0, 1.3f), 1.5f) * 2.0f;
        break; }
    default: { // coals and ash
        float bh = bedheight(p.x, p.z), id = h->aux, f = fbm(mul(p, 70), 3);
        c = mixv(v3(.055f, .050f, .047f), v3(.36f, .345f, .33f), sstep(.35f, .72f, f * .7f + .35f * id)); c = mul(c, .5f + .5f * sstep(0, .3f, h->aux2));
        float patch = sstep(.42f, .70f, fbm(add(mul(p, 8), v3(2, 0, 5)), 4) + .10f * expf(-p.x * p.x * 9)), deep = 1 - sstep(.0f, .30f, h->aux2);
        float grain = sstep(.30f, .75f, fbm(mul(p, 95), 3));
        float hot = sstep(.008f, .035f, bh) * (patch * (.10f + .50f * id * grain + .9f * deep * (.3f + .7f * id)) + .10f * deep);
        for (int k = 0; k < 3; k++) em[k] = hot * powf(clampf(1.7f * vnoise(add(mul(p, 15), v3(k * 17.f, 4, 1))) - .2f, 0, 1.3f), 1.4f) * 2.3f;
    } }
    return c;
}
#define NL 8
static V lightpt(int k, Rng *r) {
    float a = rnd(r), b = rnd(r), c = rnd(r);
    if (k < 6) { int xi = k % 3, yi = k / 3; return yi ? v3((xi - 1) * .23f + (a - .5f) * .20f, .50f + b * .28f, .24f + c * .16f) : v3((xi - 1) * .28f + (a - .5f) * .26f, .31f + b * .20f, .17f + c * .30f); }
    if (k == 6) return v3((a - .5f) * .8f, .085f + .02f * b, .15f + c * .32f);
    return v3(-1.3f + a * 1.5f, 1.7f + b * .9f, -3.0f + c);
}
static inline void direct(V p, V n, V v, float spec, float rough, Rng *r, float out[NL], float sp[NL]) {
    V o = add(p, mul(n, .006f));
    for (int k = 0; k < NL; k++) {
        out[k] = sp[k] = 0; V l = lightpt(k, r), d = sub(l, o); float r2 = dot(d, d); d = mul(d, 1 / sqrtf(r2));
        float c = dot(n, d); if (c <= 0) continue; if (!visible(o, l)) continue;
        float e = (k == 7 ? 3.2f : .16f) / (r2 + .012f); out[k] = c * e / 1.0f;
        if (v.z != 0 && spec > 0) { V hh = norm(sub(d, v)); float a = rough * rough, nh = maxf(dot(n, hh), 0), dd = nh * nh * (a * a - 1) + 1; float F = spec + (1 - spec) * powf(1 - maxf(dot(hh, d), 0), 5); sp[k] = minf(a * a / (dd * dd) * F * .25f / (.2f + .8f * maxf(-dot(n, v), 0)) * c * e, e * 3); }
    }
}
int main(int argc, char **argv) {
    int W = atoi(argv[1]), H = atoi(argv[2]), S = atoi(argv[3]);
    // layers: NL lit + 3 glowing; then depth. float32 planes, RGB interleaved
    size_t n = (size_t)W * H; int LY = NL + 3;
    float *buf = calloc(n * (NL * 3 + 3 + 1), 4); int st = NL * 3 + 4; int done = 0;
#pragma omp parallel for schedule(dynamic, 4)
    for (int y = 0; y < H; y++) {
        for (int x = 0; x < W; x++) {
            Rng r = {(uint64_t)(y * 7919 + x) * 0x9E3779B97F4A7C15ull + 1}; rnd(&r); rnd(&r); float *o = buf + ((size_t)y * W + x) * st; float dmin = 0;
            for (int s = 0; s < S; s++) {
                float jx = (s % 2 + rnd(&r)) * .5f, jy = ((s / 2) % 2 + rnd(&r)) * .5f;
                V d = camdir(((x + jx) / W * 2 - 1) * W / H, 1 - (y + jy) / H * 2), p = CAM_POS; float t = 2.2f; Hit h;
                for (int i = 0; i < 220; i++) { h = map(add(p, mul(d, t))); if (h.d < .00025f || t > 12) break; t += h.d * .72f; }
                p = add(p, mul(d, t)); float e = .0007f;
                float c0 = map(add(p, v3(e, -e, -e))).d, c1 = map(add(p, v3(-e, -e, e))).d, c2 = map(add(p, v3(-e, e, -e))).d, c3 = map(add(p, v3(e, e, e))).d;
                V nn = norm(v3(c0 - c1 - c2 + c3, -c0 - c1 + c2 + c3, -c0 + c1 - c2 + c3));
                float spc, ro, em[3], dl[NL], sp[NL]; V al = shade(p, nn, &h, &spc, &ro, em);
                // small-scale shading the plain shadow geometry misses
                float ao = clampf(.35f + .65f * map(add(p, mul(nn, .012f))).d / .012f / (h.m == M_LOG ? .8f : 1), .2f, 1);
                direct(p, nn, d, spc, ro, &r, dl, sp);
                float a1 = rnd(&r) * 6.2832f, a2 = rnd(&r), a3 = sqrtf(a2);  // one bounce, cosine weighted
                V tx = norm(cross(fabsf(nn.y) < .9f ? v3(0, 1, 0) : v3(1, 0, 0), nn)), ty = cross(nn, tx);
                V bd = add(add(mul(tx, cosf(a1) * a3), mul(ty, sinf(a1) * a3)), mul(nn, sqrtf(1 - a2)));
                V bo = add(p, mul(nn, .006f)); float bt = trace(bo, bd, 6), bl[NL] = {0}, bs[NL]; V ba = v3(0, 0, 0);
                if (bt < 5.9f) { V q = add(bo, mul(bd, bt)); float E = .002f; float g = map_simple(q); V bn = norm(v3(map_simple(add(q, v3(E, 0, 0))) - g, map_simple(add(q, v3(0, E, 0))) - g, map_simple(add(q, v3(0, 0, E))) - g)); ba = albedo_simple(q); direct(q, bn, v3(0, 0, 0), 0, 1, &r, bl, bs); for (int k = 0; k < NL; k++) bl[k] = minf(bl[k], 6); }
                else bl[7] = .25f, ba = v3(1, 1, 1);
                float A[3] = {al.x, al.y, al.z}, B[3] = {ba.x, ba.y, ba.z};
                for (int k = 0; k < NL; k++) for (int c = 0; c < 3; c++) o[k * 3 + c] += A[c] * (dl[k] * (.4f + .6f * ao) + 1.25f * bl[k] * B[c] * ao) + sp[k] * ao;
                for (int k = 0; k < 3; k++) o[NL * 3 + k] += em[k]; dmin += t * (d.z * cosf(CAM_PITCH) + d.y * sinf(CAM_PITCH));
            }
            for (int k = 0; k < st - 1; k++) o[k] /= S; o[st - 1] = dmin / S;
        }
#pragma omp atomic
        done++;
        if (done % 200 == 0) fprintf(stderr, "%d/%d\n", done, H);
    }
    (void)LY; FILE *f = fopen(argv[4], "wb"); int hd[3] = {W, H, st}; fwrite(hd, 4, 3, f); fwrite(buf, 4, n * st, f); fclose(f); return 0;
}
