// Puts a frame together: hearth lit by this frame's flames + the flames themselves + sparks + Santa. Raw RGB to stdout.
//   ./compose hearth.bin fire.vol fire.spk FIRST COUNT FADE [santa-dir] [STEP]
// FADE > 0: seamless loop; the last frames melt into the FADE frames simulated after the loop's end.
#include "common.h"
#include <omp.h>
static int nx, ny, nz, tot; static float dx; static int fdv; 
#include <fcntl.h>
#include <unistd.h>
#define NS 14
#define UP 3
#define X0 -.66f
#define Y0 .030f
#define Z0 .030f
static int SW, SH; static float *slab; // NS * SH * SW * 3
static uint8_t *vol; static float *col[256]; static long *spo; static uint8_t *spd;
static inline float cub(float a, float b, float c, float d, float t) { return ((-a + 3 * b - 3 * c + d) * t * t * t + (3 * a - 6 * b + 3 * c) * t * t + (-3 * a + 3 * c) * t + a + 4 * b + c) * (1 / 6.f); }
static float lights[8];
static void slabs(int f, float gain, int clear, float *L) {
    size_t n = (size_t)nx * ny * nz; if (pread(fdv, vol, n, 20 + (off_t)n * f) != (ssize_t)n) { fprintf(stderr, "short volume\n"); exit(1); }
    if (clear) memset(slab, 0, (size_t)NS * SH * SW * 12);
    float l[6] = {0};
#pragma omp parallel for schedule(dynamic) reduction(+ : l[:6])
    for (int s = 0; s < NS; s++) {
        float *row = malloc(4 * nx * 4), *out = slab + (size_t)s * SH * SW * 3;
        for (int k = s * nz / NS; k < (s + 1) * nz / NS; k++) for (int y = 0; y < SH; y++) {
            float fy = (y + .5f) / UP - .5f; int j = floorf(fy); fy -= j; int any = 0;
            for (int i = 0; i < nx; i++) { float q[4]; for (int e = 0; e < 4; e++) { int jj = j - 1 + e; jj = jj < 0 ? 0 : jj >= ny ? ny - 1 : jj; q[e] = vol[((size_t)k * ny + jj) * nx + i]; any |= q[e] > 0; } row[i] = cub(q[0], q[1], q[2], q[3], fy) * (1 / 255.f); }
            if (!any) continue;
            for (int x = 0; x < SW; x++) {
                float fx = (x + .5f) / UP - .5f; int i = floorf(fx); fx -= i; int a = i < 1 ? 0 : i - 1, b = i < 0 ? 0 : i, c = i + 1 >= nx ? nx - 1 : i + 1, d = i + 2 >= nx ? nx - 1 : i + 2;
                float r = cub(row[a], row[b], row[c], row[d], fx); if (r < .06f) continue; float Y = r * r;
                // glowing soot sits in a skin around the fuel; it's redder as it burns out, bluish right at the wood
                float e = sstep(.012f, .20f, Y) * (1 - .96f * sstep(.36f, .88f, Y)), hot = sstep(.02f, .45f, Y); float *o = out + ((size_t)y * SW + x) * 3;
                float bl = sstep(.78f, 1.f, Y) * .014f; e *= gain * dx * (1.f + .9f * hot);
                o[0] += e; o[1] += e * mixf(.150f, .350f, hot) + bl * gain * dx * 1.2f; o[2] += e * mixf(.012f, .066f, hot) + bl * gain * dx * 5;
                float wx = X0 + (x + .5f) * dx / UP, wy = Y0 + (y + .5f) * dx / UP; int xi = wx < -.12f ? 0 : wx > .12f ? 2 : 1; l[xi + 3 * (wy > .50f)] += e;
            }
        }
        free(row);
    }
    for (int i = 0; i < 6; i++) L[i] = (clear ? 0 : L[i]) + l[i] * dx * dx / (UP * UP) * 64;
}
static void blur(float *a, int w, int h, int r, int it) { // box blur, repeated: close enough to a soft glow
    float *t = malloc((w > h ? w : h) * 12);
    for (int q = 0; q < it; q++) {
        for (int y = 0; y < h; y++) for (int c = 0; c < 3; c++) { float *p = a + (size_t)y * w * 3 + c, s = 0; for (int i = -r; i <= r; i++) s += p[3 * (i < 0 ? 0 : i >= w ? w - 1 : i)]; for (int x = 0; x < w; x++) { t[x] = s / (2 * r + 1); int A = x + r + 1, B = x - r; s += p[3 * (A >= w ? w - 1 : A)] - p[3 * (B < 0 ? 0 : B)]; } for (int x = 0; x < w; x++) p[3 * x] = t[x]; }
        for (int x = 0; x < w; x++) for (int c = 0; c < 3; c++) { float *p = a + x * 3 + c, s = 0; int S = w * 3; for (int i = -r; i <= r; i++) s += p[(size_t)S * (i < 0 ? 0 : i >= h ? h - 1 : i)]; for (int y = 0; y < h; y++) { t[y] = s / (2 * r + 1); int A = y + r + 1, B = y - r; s += p[(size_t)S * (A >= h ? h - 1 : A)] - p[(size_t)S * (B < 0 ? 0 : B)]; } for (int y = 0; y < h; y++) p[(size_t)S * y] = t[y]; }
    } free(t);
}
int main(int argc, char **argv) {
    FILE *fh = fopen(argv[1], "rb"); int hd[3]; fread(hd, 4, 3, fh); int W = hd[0], H = hd[1], ST = hd[2]; size_t np = (size_t)W * H; float *B = malloc(np * ST * 4); if (fread(B, 4, np * ST, fh) != np * ST) return 1; fclose(fh);
    fdv = open(argv[2], O_RDONLY); int vh[5]; if (read(fdv, vh, 20) != 20) return 1; nx = vh[0]; ny = vh[1]; nz = vh[2]; tot = vh[3]; memcpy(&dx, vh + 4, 4);
    vol = malloc((size_t)nx * ny * nz); SW = nx * UP; SH = ny * UP; slab = malloc((size_t)NS * SW * SH * 12);
    FILE *fs = fopen(argv[3], "rb"); fseek(fs, 0, SEEK_END); long sl = ftell(fs); rewind(fs); spd = malloc(sl); fread(spd, 1, sl, fs); spo = malloc((tot + 1) * sizeof(long)); long o = 0; for (int i = 0; i < tot; i++) { spo[i] = o; if (o + 4 <= sl) o += 4 + *(int *)(spd + o) * 32; }
    int first = atoi(argv[4]), count = atoi(argv[5]), fade = atoi(argv[6]); const char *sd = argc > 7 && argv[7][0] != '-' ? argv[7] : NULL; int step = argc > 8 ? atoi(argv[8]) : 1, start = argc > 9 ? atoi(argv[9]) : 0;
    float *img = malloc(np * 12); uint8_t *out = malloc(np * 3); int bw = W / 8, bh = H / 8; float *bl = malloc(bw * bh * 12), *bl2 = malloc(bw * bh * 12);
    float *sr = NULL; int SRW = W / 2, SRH = H / 2; if (sd) sr = malloc((size_t)SRW * SRH * 5 * 4);
    FILE *lf = getenv("LIGHTS") ? fopen(getenv("LIGHTS"), "w") : NULL;
    for (int fi = start; fi < count; fi += step) {
        int f = first + fi; float g2 = 0; float L[8], tl = fi / 30.f;
        if (fade && fi < fade) { g2 = 1 - (fi + .5f) / fade; g2 = g2 * g2 * (3 - 2 * g2); }
        slabs(f, 1 - g2, 1, L); if (g2 > 0) slabs(f + count, g2, 0, L);
        float all = L[0] + L[1] + L[2] + L[3] + L[4] + L[5], ph = 6.28318f * fi / (fade ? count : 900);
        float room = .085f, ember = .55f + .07f * sinf(ph * 5) + .05f * sinf(ph * 13 + 1) + .02f * minf(all, 8);
        if (sd) { float on = sstep(1.5f, 3.2f, tl) * sstep(18.6f, 17.4f, tl); room = mixf(room, .62f, on); }
        L[6] = ember; L[7] = room;
        if (lf) { for (int i = 0; i < 8; i++) fprintf(lf, "%.4f ", L[i]); fprintf(lf, "\n"); fflush(lf); if (getenv("LIGHTONLY")) continue; }
        float C[8][3]; for (int i = 0; i < 6; i++) { C[i][0] = L[i] * 1.0f; C[i][1] = L[i] * .385f; C[i][2] = L[i] * .105f; } C[6][0] = ember * .55f; C[6][1] = ember * .115f; C[6][2] = ember * .012f; C[7][0] = room; C[7][1] = room * .74f; C[7][2] = room * .52f;
        float E[3]; for (int i = 0; i < 3; i++) E[i] = (.75f + .35f * sinf(ph * (4 + i * 3) + i * 2.1f) + .18f * sinf(ph * (17 + i * 4) + i)) * (.8f + .03f * minf(all, 9));
        const float ex = 1.05f;
        if (sr) { char nm[512]; snprintf(nm, 512, "%s/%04d.f", sd, fi); FILE *q = fopen(nm, "rb"); if (q) { if (fread(sr, 4, (size_t)SRW * SRH * 5, q) != (size_t)SRW * SRH * 5) return 1; fclose(q); } else memset(sr, 0, (size_t)SRW * SRH * 20); }
#pragma omp parallel for schedule(dynamic, 8)
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            const float *b = B + ((size_t)y * W + x) * ST; float c[3] = {0, 0, 0}; 
            for (int k = 0; k < 8; k++) for (int q = 0; q < 3; q++) c[q] += b[k * 3 + q] * C[k][q];
            float em = b[24] * E[0] + b[25] * E[1] + b[26] * E[2]; c[0] += em * 1.35f; c[1] += em * (.10f + .20f * minf(em, 1.3f)); c[2] += em * em * .016f; float dep = b[27];
            float ndx = ((x + .5f) / W * 2 - 1) * W / H, ndy = 1 - (y + .5f) / H * 2; V d = camdir(ndx, ndy); float cz = d.z * cosf(CAM_PITCH) + d.y * sinf(CAM_PITCH);
            float sa = 0, sc[3], sdp = 0;
            if (sr) { float gx = (x + .5f) * .5f - .5f, gy = (y + .5f) * .5f - .5f; int X = gx < 0 ? 0 : gx, Y = gy < 0 ? 0 : gy; if (X > SRW - 2) X = SRW - 2; if (Y > SRH - 2) Y = SRH - 2; gx = clampf(gx - X, 0, 1); gy = clampf(gy - Y, 0, 1); const float *a = sr + ((size_t)Y * SRW + X) * 5, *aa = a + SRW * 5; float m[5]; for (int q = 0; q < 5; q++) m[q] = mixf(mixf(a[q], a[q + 5], gx), mixf(aa[q], aa[q + 5], gx), gy); sa = m[3]; if (sa > .003f) { for (int q = 0; q < 3; q++) sc[q] = m[q]; sdp = m[4] / sa; if (sdp > dep + .004f) sa = 0; } }
            float fl[3] = {0, 0, 0}, ff[3] = {0, 0, 0}; // flames behind / in front of Santa
            for (int s = 0; s < NS; s++) {
                float z = Z0 + (s + .5f) * nz * dx / NS, t = (z - CAM_Z) / d.z, px = (d.x * t - X0) / dx * UP - .5f, py = (CAM_Y + d.y * t - Y0) / dx * UP - .5f; float pd = t * cz;
                float vis = clampf((dep - pd) / .02f + .5f, 0, 1); if (vis <= 0) break; if (px < 0 || py < 0 || px >= SW - 1 || py >= SH - 1) continue;
                if (CAM_Y + d.y * t > OPEN_Y + .25f) continue; int X = px, Y = py; px -= X; py -= Y; const float *a = slab + (((size_t)s * SH + Y) * SW + X) * 3, *aa = a + SW * 3; float *T = sa > .003f && pd < sdp ? ff : fl;
                for (int q = 0; q < 3; q++) T[q] += vis * mixf(mixf(a[q], a[q + 3], px), mixf(aa[q], aa[q + 3], px), py);
            }
            float *o = img + ((size_t)y * W + x) * 3; const float FG = 11.5f; float op = expf(-fl[0] * FG * .45f);
            for (int q = 0; q < 3; q++) { float r = c[q] * op + fl[q] * FG; if (sa > .003f) r = r * (1 - sa) + sc[q]; o[q] = (r + ff[q] * FG) * ex; }
        }
        // sparks: short bright streaks
        for (int pass = 0; pass < (g2 > 0 ? 2 : 1); pass++) { uint8_t *q = spd + spo[pass ? f + count : f]; int cnt = *(int *)q; q += 4; float gg = g2 > 0 ? (pass ? g2 : 1 - g2) : 1;
            for (int a = 0; a < cnt; a++) { float *s = (float *)(q + a * 32); V p0 = v3(s[0], s[1], s[2]), p1 = v3(s[3], s[4], s[5]); float ax, ay, bx, by, dp; project(p0, &ax, &ay, &dp); project(p1, &bx, &by, &dp);
                ax = (ax * H / W + 1) * .5f * W; bx = (bx * H / W + 1) * .5f * W; ay = (1 - ay) * .5f * H; by = (1 - by) * .5f * H; bx = mixf(ax, bx, .6f); by = mixf(ay, by, .6f); float r = H / 2160.f * (.9f + 1.2f * h01((int)(s[7] * 0) + a, 3, 3)), R4 = r * 3.2f;
                int x0 = maxf(minf(ax, bx) - R4, 0), x1 = minf(maxf(ax, bx) + R4 + 1, W), y0 = maxf(minf(ay, by) - R4, 0), y1 = minf(maxf(ay, by) + R4 + 1, H); float ux = bx - ax, uy = by - ay, uu = ux * ux + uy * uy + 1e-3f;
                for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) { if (B[((size_t)y * W + x) * ST + 27] < dp) continue; if (sr) { const float *z = sr + ((size_t)(y / 2) * SRW + x / 2) * 5; if (z[3] > .5f && z[4] / z[3] < dp) continue; } float h = clampf(((x - ax) * ux + (y - ay) * uy) / uu, 0, 1), ex2 = x - ax - ux * h, ey = y - ay - uy * h, g = expf(-(ex2 * ex2 + ey * ey) / (r * r)) * s[6] * gg * 2.6f; float *o = img + ((size_t)y * W + x) * 3; o[0] += g; o[1] += g * .30f; o[2] += g * .045f; } } }
        // glow around bright things
#pragma omp parallel for
        for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) { float c[3] = {0}; for (int j = 0; j < 8; j++) for (int i = 0; i < 8; i++) { float *o = img + ((size_t)(y * 8 + j) * W + x * 8 + i) * 3; for (int q = 0; q < 3; q++) c[q] += minf(o[q], 6); } for (int q = 0; q < 3; q++) bl[(y * bw + x) * 3 + q] = c[q] / 64; }
        memcpy(bl2, bl, bw * bh * 12); blur(bl, bw, bh, maxf(1, H / 540), 3); blur(bl2, bw, bh, H / 90, 3);
#pragma omp parallel for
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            float *o = img + ((size_t)y * W + x) * 3; float gx = clampf((x + .5f) / 8 - .5f, 0, bw - 1.01f), gy = clampf((y + .5f) / 8 - .5f, 0, bh - 1.01f); int X = gx, Y = gy; gx -= X; gy -= Y; float *a = bl + (Y * bw + X) * 3, *b = bl2 + (Y * bw + X) * 3; int S = bw * 3;
            float vx = (x + .5f) / W * 2 - 1, vy = (y + .5f) / H * 2 - 1, vg = 1 - .28f * powf(vx * vx * .75f + vy * vy * .35f, 1.3f); float dn = (h01(x, y, fi & 1) + h01(x, y, 7 + (fi & 1)) - 1) * .6f;
            for (int q = 0; q < 3; q++) { float g = mixf(mixf(a[q], a[q + 3], gx), mixf(a[S + q], a[S + q + 3], gx), gy) * .085f + mixf(mixf(b[q], b[q + 3], gx), mixf(b[S + q], b[S + q + 3], gx), gy) * .055f;
                float c = (o[q] * .90f + g) * vg; c = c * (2.51f * c + .03f) / (c * (2.43f * c + .59f) + .14f); c = powf(clampf(c, 0, 1), 1 / 2.2f) * 255 + dn; out[((size_t)y * W + x) * 3 + q] = clampf(c + .5f, 0, 255); } }
        fwrite(out, 3, np, stdout); if (fi % 25 == 0) fprintf(stderr, "compose %d/%d light %.2f %.2f %.2f | %.2f %.2f %.2f\n", fi, count, L[0], L[1], L[2], L[3], L[4], L[5]);
    }
    return 0;
}
