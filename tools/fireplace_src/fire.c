// The fire itself: a 3D gas simulation around the logs (buoyancy, swirl, burning fuel), not a filmed or painted fire.
// Writes, per frame, the fuel volume (8 bit) and the sparks. Everything after LOOP frames is Santa's clip: the fire
// ducks down while he visits and comes back afterwards.
//   ./fire LOOP TOTAL out.vol out.spk [CELL]
#include "common.h"
#include <omp.h>
static int nx, ny, nz; static float dx;
#define X0 -.66f
#define Y0 .030f
#define Z0 .030f
#define I(i, j, k) (((size_t)(k) * ny + (j)) * nx + (i))
#define FOR _Pragma("omp parallel for schedule(static)") for (int k = 0; k < nz; k++) for (int j = 0; j < ny; j++) for (int i = 0; i < nx; i++)
static float *u, *v, *w, *u1, *v1, *w1, *Y, *T, *Y1, *T1, *p, *dv, *src, *cx, *cy, *cz, *cm; static uint8_t *sol;
static inline float smp(const float *f, float x, float y, float z) {
    x = clampf(x, 0, nx - 1.001f); y = clampf(y, 0, ny - 1.001f); z = clampf(z, 0, nz - 1.001f);
    int i = x, j = y, k = z; x -= i; y -= j; z -= k; const float *a = f + I(i, j, k), *b = a + (size_t)nx * ny;
    return mixf(mixf(mixf(a[0], a[1], x), mixf(a[nx], a[nx + 1], x), y), mixf(mixf(b[0], b[1], x), mixf(b[nx], b[nx + 1], x), y), z);
}
// velocities live on the cells' faces: u[i] is the face between i-1 and i
static inline V vel(float x, float y, float z) { return v3(smp(u, x + .5f, y, z), smp(v, x, y + .5f, z), smp(w, x, y, z + .5f)); }
typedef float F4 __attribute__((vector_size(16)));
static F4 *cv, *yt, *yt1; // velocity at cell centres; fuel and heat together
static inline F4 smp4(const F4 *f, float x, float y, float z) {
    x = clampf(x, 0, nx - 1.001f); y = clampf(y, 0, ny - 1.001f); z = clampf(z, 0, nz - 1.001f);
    int i = x, j = y, k = z; x -= i; y -= j; z -= k; const F4 *a = f + I(i, j, k), *b = a + (size_t)nx * ny; float X = 1 - x, YY = 1 - y;
    return (1 - z) * (YY * (X * a[0] + x * a[1]) + y * (X * a[nx] + x * a[nx + 1])) + z * (YY * (X * b[0] + x * b[1]) + y * (X * b[nx] + x * b[nx + 1]));
}
typedef struct { V p, q; float heat, life; } Spark;
int main(int argc, char **argv) {
    int LOOP = atoi(argv[1]), TOTAL = atoi(argv[2]); dx = argc > 5 ? atof(argv[5]) : .0075f;
    nx = roundf(1.32f / dx); ny = roundf(1.32f / dx); nz = roundf(.54f / dx); nx = (nx + 7) & ~7; size_t n = (size_t)nx * ny * nz;
    float **all[] = {&u, &v, &w, &u1, &v1, &w1, &Y, &T, &Y1, &T1, &p, &dv, &src, &cx, &cy, &cz, &cm};
    for (int i = 0; i < 17; i++) *all[i] = aligned_alloc(64, (n * 4 + 63) & ~63ul), memset(*all[i], 0, n * 4);
    cv = aligned_alloc(64, n * 16); yt = aligned_alloc(64, n * 16); yt1 = aligned_alloc(64, n * 16); sol = calloc(n, 1); uint8_t *o8 = malloc(n);
#define PX (X0 + (i + .5f) * dx)
#define PY (Y0 + (j + .5f) * dx)
#define PZ (Z0 + (k + .5f) * dx)
    FOR { V q = v3(PX, PY, PZ); float d = map_simple(q); size_t c = I(i, j, k); sol[c] = d < 0;
        if (d >= 0 && d < 1.8f * dx && q.y < .50f && fabsf(q.x) < .46f && q.z > .1f && q.z < .52f) {
            float cen = expf(-(q.x * q.x) / (.33f * .33f)) * expf(-(q.z - .32f) * (q.z - .32f) / (.15f * .15f));
            int g = grate(q) < d + dx; src[c] = g ? 0 : cen * (q.y < .10f ? .75f : 1.f);
        } }
    FILE *fv = fopen(argv[3], "wb"), *fs = fopen(argv[4], "wb"); int hd[4] = {nx, ny, nz, TOTAL}; fwrite(hd, 4, 4, fv); fwrite(&dx, 4, 1, fv);
    static Spark sp[400]; memset(sp, 0, sizeof sp); Rng R = {12345}; rnd(&R);
    const int SUB = 3, WARM = 75; const float dt = 1.f / 30 / SUB, s = dt / dx; double t0 = omp_get_wtime();
    for (int f = -WARM; f < TOTAL; f++) {
        // Santa's visit: something falls down the chimney, the fire ducks, then comes roaring back.
        float t = f / 30.f, st = (f - LOOP) / 30.f, power = 1, wind = 0;
        if (st > 0) { power = 1 - .90f * sstep(.5f, 1.7f, st) + .90f * sstep(17.6f, 18.8f, st) + .25f * sstep(17.8f, 18.4f, st) * sstep(21.f, 19.f, st); wind = 9.f * sstep(.35f, .8f, st) * sstep(1.9f, 1.2f, st) + 7.f * sstep(16.4f, 16.8f, st) * sstep(17.9f, 17.4f, st) ; }
        float gust = .82f + .36f * vnoise(v3(t * .8f, 3, 3));
        for (int ss = 0; ss < SUB; ss++) {
            float tt = t + ss * dt;
            FOR { size_t c = I(i, j, k); if (src[c] <= 0) continue;
                float g = fbm(v3(PX * 11, PY * 9 - tt * .9f, PZ * 11 + tt * .55f), 2), a = src[c] * power * gust; float q = sstep(.62f - .50f * a, .80f - .42f * a, g) * sstep(.02f, .16f, a);
                Y[c] = maxf(Y[c], q); T[c] = maxf(T[c], q * .8f); }
            FOR { size_t c = I(i, j, k), YY = nx, Z = (size_t)nx * ny; cv[c] = (F4){.5f * (u[c] + (i < nx - 1 ? u[c + 1] : u[c])), .5f * (v[c] + (j < ny - 1 ? v[c + YY] : v[c])), .5f * (w[c] + (k < nz - 1 ? w[c + Z] : w[c])), 0}; yt[c] = (F4){Y[c], T[c], 0, 0}; }
            // where each cell's gas came from (cx, cy, cz: offsets in cells)
            FOR { size_t c = I(i, j, k); F4 a = cv[c] * (s * .5f), m = smp4(cv, i - a[0], j - a[1], k - a[2]) * s; cx[c] = m[0]; cy[c] = m[1]; cz[c] = m[2]; yt1[c] = smp4(yt, i - m[0], j - m[1], k - m[2]); }
            FOR { size_t c = I(i, j, k); float bx = clampf(i - cx[c], 0, nx - 1.001f), by = clampf(j - cy[c], 0, ny - 1.001f), bz = clampf(k - cz[c], 0, nz - 1.001f); // MacCormack: keeps the flame edges crisp
                const F4 *g = yt + I((int)bx, (int)by, (int)bz); size_t o[8] = {0, 1, nx, nx + 1, (size_t)nx * ny, (size_t)nx * ny + 1, (size_t)nx * ny + nx, (size_t)nx * ny + nx + 1}; float l0 = 9, h0 = -9, l1 = 9, h1 = -9;
                for (int e = 0; e < 8; e++) { F4 q = g[o[e]]; l0 = minf(l0, q[0]); h0 = maxf(h0, q[0]); l1 = minf(l1, q[1]); h1 = maxf(h1, q[1]); }
                if (h0 <= 0 && h1 <= 0) { Y[c] = T[c] = 0; continue; }
                F4 r = yt1[c] + .5f * (yt[c] - smp4(yt1, i + cx[c], j + cy[c], k + cz[c])); Y[c] = clampf(r[0], l0, h0); T[c] = clampf(r[1], l1, h1); }
            FOR { size_t c = I(i, j, k), a = i ? c - 1 : c, b = j ? c - nx : c, d = k ? c - (size_t)nx * ny : c;
                u1[c] = smp(u, i - .5f * (cx[c] + cx[a]), j - .5f * (cy[c] + cy[a]), k - .5f * (cz[c] + cz[a]));
                v1[c] = smp(v, i - .5f * (cx[c] + cx[b]), j - .5f * (cy[c] + cy[b]), k - .5f * (cz[c] + cz[b]));
                w1[c] = smp(w, i - .5f * (cx[c] + cx[d]), j - .5f * (cy[c] + cy[d]), k - .5f * (cz[c] + cz[d])); }
            float *q; q = u; u = u1; u1 = q; q = v; v = v1; v1 = q; q = w; w = w1; w1 = q;
            FOR { size_t c = I(i, j, k); float y = Y[c]; 
                y = maxf(y - dt * (1.75f + 1.7f * (1 - y)), 0); T[c] += (y > .02f ? 7.f * dt * (1 - T[c]) : 0); T[c] = maxf(T[c] - dt * (.5f + 2.2f * T[c] * T[c] * T[c]) * (y > .02f ? .3f : 1.f), 0); Y[c] = y; }
            // swirl (vorticity confinement) and turbulence
            FOR { size_t c = I(i, j, k); if (!i || !j || !k || i == nx - 1 || j == ny - 1 || k == nz - 1) { cx[c] = cy[c] = cz[c] = cm[c] = 0; continue; }
                size_t X = 1, YY = nx, Z = (size_t)nx * ny;
                cx[c] = .5f * ((w[c + YY] - w[c - YY]) - (v[c + Z] - v[c - Z])); cy[c] = .5f * ((u[c + Z] - u[c - Z]) - (w[c + X] - w[c - X])); cz[c] = .5f * ((v[c + X] - v[c - X]) - (u[c + YY] - u[c - YY])); cm[c] = sqrtf(cx[c] * cx[c] + cy[c] * cy[c] + cz[c] * cz[c]); }
            FOR { size_t c = I(i, j, k); if (i < 2 || j < 2 || k < 2 || i > nx - 3 || j > ny - 3 || k > nz - 3 || sol[c]) continue;
                size_t YY = nx, Z = (size_t)nx * ny; V N = v3(cm[c + 1] - cm[c - 1], cm[c + YY] - cm[c - YY], cm[c + Z] - cm[c - Z]); float L = len(N) + 1e-4f; N = mul(N, 1 / L);
                float eps = 11.f * dt * (T[c] > .05f ? 1 : .3f); V F = cross(N, v3(cx[c], cy[c], cz[c]));
                float h = T[c]; F = mul(F, eps); float tq = h * 5.f * dt; 
                if (h > .05f) { V np = v3(PX * 16, PY * 16 - tt * 4.f, PZ * 16 + tt * 2); F.x += (vnoise(np) - .5f) * tq * 2.2f; F.z += (vnoise(add(np, v3(31, 7, 3))) - .5f) * tq * 2.2f; }
                u[c] += F.x; w[c] += F.z; v[c] += F.y + dt * (12.5f * .5f * (h + T[c - YY]) - wind * sstep(.2f, 1.0f, PY)); 
                float damp = 1 - dt * .5f; u[c] *= damp; v[c] *= damp; w[c] *= damp; }
            // pressure: open at the top and at the front of the firebox
            FOR { size_t c = I(i, j, k), YY = nx, Z = (size_t)nx * ny; if (sol[c]) { u[c] = v[c] = w[c] = 0; continue; }
                if (!i || sol[c - 1]) u[c] = 0; if (!j || sol[c - YY]) v[c] = 0; if (k && sol[c - Z]) w[c] = 0; if (!k && PY > OPEN_Y) w[c] = 0; }
            FOR { size_t c = I(i, j, k), YY = nx, Z = (size_t)nx * ny; if (sol[c]) { dv[c] = 0; continue; }
                float a = (i < nx - 1 ? u[c + 1] : 0) - u[c] + (j < ny - 1 ? v[c + YY] : v[c]) - v[c] + (k < nz - 1 ? w[c + Z] : 0) - w[c];
                dv[c] = a - dx * 5.f * sstep(.1f, .9f, Y[c]); }   // hot gas expands
            for (int it = 0; it < 26; it++) for (int rb = 0; rb < 2; rb++) {
#pragma omp parallel for schedule(static)
                for (int k = 0; k < nz; k++) for (int j = 0; j < ny; j++) for (int i = (j + k + rb) & 1; i < nx; i += 2) {
                    size_t c = I(i, j, k), YY = nx, Z = (size_t)nx * ny; if (sol[c]) continue; float sum = 0; int m = 0;
                    if (i && !sol[c - 1]) sum += p[c - 1], m++; if (i < nx - 1 && !sol[c + 1]) sum += p[c + 1], m++;
                    if (j && !sol[c - YY]) sum += p[c - YY], m++; if (j == ny - 1) m++; else if (!sol[c + YY]) sum += p[c + YY], m++;
                    if (k == 0) m += PY < OPEN_Y; else if (!sol[c - Z]) sum += p[c - Z], m++; if (k < nz - 1 && !sol[c + Z]) sum += p[c + Z], m++;
                    if (m) p[c] += 1.75f * ((sum - dv[c]) / m - p[c]); }
            }
            FOR { size_t c = I(i, j, k), YY = nx, Z = (size_t)nx * ny; if (sol[c]) continue;
                if (i && !sol[c - 1]) u[c] -= p[c] - p[c - 1]; if (j && !sol[c - YY]) v[c] -= p[c] - p[c - YY]; if (k && !sol[c - Z]) w[c] -= p[c] - p[c - Z]; if (!k && PY < OPEN_Y) w[c] -= p[c]; }
        }
        // sparks ride the gas
        float rate = (.35f + 2.2f * powf(vnoise(v3(t * 1.7f, 8, 8)), 4)) * power; if (st > .5f && st < .9f) rate = 4; if (st > 16.6f && st < 18.2f) rate = 5;
        for (int a = 0; a < 400; a++) {
            Spark *q = &sp[a];
            if (q->life <= 0) { if (rate > 0 && rnd(&R) < rate) { q->p = v3((rnd(&R) + rnd(&R) - 1) * .32f, .30f + .16f * rnd(&R), .2f + .25f * rnd(&R)); q->life = .5f + 1.6f * rnd(&R) * rnd(&R); q->heat = 1; } rate -= 1; if (q->life <= 0) continue; }
            q->q = q->p; V g = v3((q->p.x - X0) / dx - .5f, (q->p.y - Y0) / dx - .5f, (q->p.z - Z0) / dx - .5f); V e = vel(g.x, g.y, g.z);
            e.x += (rnd(&R) - .5f) * .35f; e.y += .25f + (rnd(&R) - .5f) * .35f; e.z += (rnd(&R) - .5f) * .3f; q->p = add(q->p, mul(e, 1.f / 30)); q->life -= 1.f / 30; q->heat = minf(1, q->life * 2.2f);
            if (q->p.y > 1.5f || map_simple(q->p) < 0) q->life = 0;
        }
        if (f < 0) continue;
        FOR o8[I(i, j, k)] = (uint8_t)(sqrtf(clampf(Y[I(i, j, k)], 0, 1)) * 255 + .5f);
        fwrite(o8, 1, n, fv); int cnt = 0; for (int a = 0; a < 400; a++) cnt += sp[a].life > 0; fwrite(&cnt, 4, 1, fs); for (int a = 0; a < 400; a++) if (sp[a].life > 0) fwrite(&sp[a], sizeof(Spark), 1, fs);
        if (f % 20 == 0) { float m = 0; for (size_t c = 0; c < n; c++) m = maxf(m, fabsf(v[c])); fprintf(stderr, "frame %d  %.1fs  vmax %.2f\n", f, omp_get_wtime() - t0, m); fflush(fv); }
    }
    fclose(fv); fclose(fs); return 0;
}
