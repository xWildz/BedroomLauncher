// Shared by the fireplace renderer: vectors, noise, camera and the hearth's geometry (metres, y up, z into the wall).
#pragma once
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
typedef struct { float x, y, z; } V;
static inline V v3(float x, float y, float z) { V r = {x, y, z}; return r; }
static inline V add(V a, V b) { return v3(a.x + b.x, a.y + b.y, a.z + b.z); }
static inline V sub(V a, V b) { return v3(a.x - b.x, a.y - b.y, a.z - b.z); }
static inline V mul(V a, float s) { return v3(a.x * s, a.y * s, a.z * s); }
static inline V had(V a, V b) { return v3(a.x * b.x, a.y * b.y, a.z * b.z); }
static inline float dot(V a, V b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
static inline V cross(V a, V b) { return v3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x); }
static inline float len(V a) { return sqrtf(dot(a, a)); }
static inline V norm(V a) { return mul(a, 1.f / (len(a) + 1e-12f)); }
static inline float mixf(float a, float b, float t) { return a + (b - a) * t; }
static inline V mixv(V a, V b, float t) { return add(mul(a, 1 - t), mul(b, t)); }
static inline float clampf(float x, float a, float b) { return x < a ? a : x > b ? b : x; }
static inline float sstep(float a, float b, float x) { float t = clampf((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); }
static inline float minf(float a, float b) { return a < b ? a : b; }
static inline float maxf(float a, float b) { return a > b ? a : b; }
static inline float smin(float a, float b, float k) { float h = maxf(k - fabsf(a - b), 0) / k; return minf(a, b) - h * h * k * .25f; }

static inline uint32_t hash3(int x, int y, int z) {
    uint32_t h = (uint32_t)x * 0x8da6b343u ^ (uint32_t)y * 0xd8163841u ^ (uint32_t)z * 0xcb1ab31fu;
    h ^= h >> 13; h *= 0x5bd1e995u; h ^= h >> 15; h *= 0x27d4eb2du; return h ^ (h >> 14);
}
static inline float h01(int x, int y, int z) { return (hash3(x, y, z) >> 8) * (1.f / 16777216.f); }
static inline float vnoise(V p) { // value noise 0..1
    float fx = floorf(p.x), fy = floorf(p.y), fz = floorf(p.z);
    int X = (int)fx, Y = (int)fy, Z = (int)fz;
    float u = p.x - fx, v = p.y - fy, w = p.z - fz;
    u = u * u * u * (u * (u * 6 - 15) + 10); v = v * v * v * (v * (v * 6 - 15) + 10); w = w * w * w * (w * (w * 6 - 15) + 10);
    float a = mixf(mixf(h01(X, Y, Z), h01(X + 1, Y, Z), u), mixf(h01(X, Y + 1, Z), h01(X + 1, Y + 1, Z), u), v);
    float b = mixf(mixf(h01(X, Y, Z + 1), h01(X + 1, Y, Z + 1), u), mixf(h01(X, Y + 1, Z + 1), h01(X + 1, Y + 1, Z + 1), u), v);
    return mixf(a, b, w);
}
static inline float fbm(V p, int o) {
    float s = 0, a = .5f, n = 0;
    for (int i = 0; i < o; i++) { s += a * vnoise(p); n += a; a *= .5f; p = v3(p.y * 2.03f + 7.1f, p.z * 2.01f + 3.7f, p.x * 2.02f + 1.3f); }
    return s / n;
}
// cell noise: returns F2-F1 (0 on the cracks between cells), id of the nearest cell in *id
static inline float cells(V p, float *id) {
    int X = (int)floorf(p.x), Y = (int)floorf(p.y), Z = (int)floorf(p.z);
    float f1 = 9, f2 = 9;
    for (int k = -1; k <= 1; k++) for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
        uint32_t h = hash3(X + i, Y + j, Z + k);
        float dx = X + i + (h & 1023) / 1023.f - p.x, dy = Y + j + ((h >> 10) & 1023) / 1023.f - p.y, dz = Z + k + ((h >> 20) & 1023) / 1023.f - p.z;
        float d = dx * dx + dy * dy + dz * dz;
        if (d < f1) { f2 = f1; f1 = d; if (id) *id = (h % 997) / 997.f; } else if (d < f2) f2 = d;
    }
    return sqrtf(f2) - sqrtf(f1);
}
typedef struct { uint64_t s; } Rng;
static inline float rnd(Rng *r) { r->s = r->s * 6364136223846793005ull + 1442695040888963407ull; uint32_t x = (uint32_t)((r->s >> 18 ^ r->s) >> 27); uint32_t o = r->s >> 59; x = x >> o | x << (-o & 31); return (x >> 8) * (1.f / 16777216.f); }

// ---- camera
#define CAM_Y .82f
#define CAM_Z -3.4f
#define CAM_PITCH (-.052f)
#define CAM_HALF .2370f  // tan(half the vertical field of view)
static inline V camdir(float sx, float sy) { // sx: -16/9..16/9, sy: -1..1 (up)
    float x = sx * CAM_HALF, y = sy * CAM_HALF, c = cosf(CAM_PITCH), s = sinf(CAM_PITCH);
    return norm(v3(x, y * c + s, c - y * s));
}
#define CAM_POS v3(0, CAM_Y, CAM_Z)
static inline void project(V p, float *sx, float *sy, float *depth) {
    float y = p.y - CAM_Y, z = p.z - CAM_Z, c = cosf(CAM_PITCH), s = sinf(CAM_PITCH);
    float zz = z * c + y * s, yy = y * c - z * s;
    *sx = p.x / (zz * CAM_HALF); *sy = yy / (zz * CAM_HALF); *depth = zz;
}

// ---- the hearth
#define OPEN_X .80f
#define OPEN_Y 1.10f
#define BOX_Z .56f
#define SPLAY .36f
typedef struct { V a, b; float r; } Log;
static const Log LOGS[] = {
    {{-.47f, .150f, .235f}, {.45f, .158f, .215f}, .070f},   // front bottom
    {{-.44f, .160f, .425f}, {.47f, .150f, .410f}, .076f},   // back bottom
    {{-.36f, .278f, .330f}, {.38f, .292f, .300f}, .064f},   // on top of both
    {{-.30f, .120f, .150f}, {-.07f, .430f, .400f}, .042f},  // leaning, left
    {{.345f, .125f, .140f}, {.120f, .455f, .385f}, .046f},  // leaning, right
};
#define NLOG 5
static inline float cavity(V p) { // <0 inside the firebox
    float side = (fabsf(p.x) - (OPEN_X - SPLAY * p.z)) * .941f;
    float low = maxf(maxf(side, p.y - OPEN_Y), p.z - BOX_Z);
    float flue = maxf(maxf(side, p.z - BOX_Z), maxf(.13f - p.z, p.y - 3.2f));
    return minf(low, flue);
}
static inline float sdbox(V p, V b, float r) {
    V q = v3(fabsf(p.x) - b.x + r, fabsf(p.y) - b.y + r, fabsf(p.z) - b.z + r);
    V m = v3(maxf(q.x, 0), maxf(q.y, 0), maxf(q.z, 0));
    return len(m) + minf(maxf(q.x, maxf(q.y, q.z)), 0) - r;
}
static inline float sdcaps(V p, V a, V b, float r) {
    V pa = sub(p, a), ba = sub(b, a); float h = clampf(dot(pa, ba) / dot(ba, ba), 0, 1);
    return len(sub(pa, mul(ba, h))) - r;
}
static inline float sdcyl(V p, V a, V b, float r, float *axial) { // flat ends
    V ba = sub(b, a); float L = len(ba); V d = mul(ba, 1 / L); V pa = sub(p, a); float t = dot(pa, d);
    float q = len(sub(pa, mul(d, t))) - r, e = fabsf(t - L * .5f) - L * .5f; *axial = t;
    return minf(maxf(q, e), 0) + sqrtf(maxf(q, 0) * maxf(q, 0) + maxf(e, 0) * maxf(e, 0));
}
static inline float grate(V p) {
    float d = 9;
    if (p.y > .45f || p.z > .62f || fabsf(p.x) > .6f) return maxf(maxf(p.y - .40f, p.z - .57f), maxf(fabsf(p.x) - .55f, .02f));
    for (int i = 0; i < 6; i++) { // bars run front to back and curl up at the front
        float x = -.40f + .16f * i;
        if (fabsf(p.x - x) > d) continue;
        d = minf(d, sdcaps(p, v3(x, .073f, .13f), v3(x, .073f, .50f), .0085f));
        d = minf(d, sdcaps(p, v3(x, .073f, .13f), v3(x, .150f, .095f), .0085f));
    }
    d = minf(d, sdcaps(p, v3(-.46f, .062f, .17f), v3(.46f, .062f, .17f), .009f));
    d = minf(d, sdcaps(p, v3(-.46f, .062f, .46f), v3(.46f, .062f, .46f), .009f));
    V q = v3(fabsf(p.x) - .485f, p.y, p.z); // andirons
    d = minf(d, sdcaps(q, v3(0, .02f, .085f), v3(0, .300f, .085f), .0125f));
    d = minf(d, sdcaps(q, v3(0, .062f, .085f), v3(0, .062f, .48f), .0105f));
    d = minf(d, len(sub(q, v3(0, .335f, .085f))) - .030f);
    d = minf(d, len(had(sub(q, v3(0, .300f, .085f)), v3(1, 2, 1))) * .5f - .010f);
    d = minf(d, sdcaps(q, v3(-.055f, .008f, .060f), v3(0, .062f, .085f), .010f));
    d = minf(d, sdcaps(q, v3(.055f, .008f, .060f), v3(0, .062f, .085f), .010f));
    return d;
}
static inline float mantel(V p) { return sdbox(sub(p, v3(0, 1.500f, -.05f)), v3(1.42f, .105f, .20f), .012f); }
static inline float bedheight(float x, float z) { // ash and coals under the logs
    float q = (x * x) / (.56f * .56f) + (z - .31f) * (z - .31f) / (.27f * .27f);
    return .052f * expf(-q * q * 1.1f);
}
// Plain version (no bricks or bark): shadows, bounced light, and what the fire flows around.
static inline float map_simple(V p) {
    float d = minf(maxf(-p.z, -cavity(p)), p.y - bedheight(p.x, p.z));
    d = minf(d, mantel(p));
    float lb = maxf(maxf(fabsf(p.x) - .55f, p.y - .54f), maxf(.05f - p.z, p.z - .53f));
    if (lb < d) {
        if (lb > .05f) d = minf(d, lb + .01f);
        else {
            for (int i = 0; i < NLOG; i++) { float t; d = minf(d, sdcyl(p, LOGS[i].a, LOGS[i].b, LOGS[i].r - .004f, &t)); }
            d = minf(d, grate(p));
        }
    }
    return d;
}
