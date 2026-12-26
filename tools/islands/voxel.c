// Renders a dump of IslandDumpTest (novigen) in perspective, with sun, shadow, water and stand-in trees (the dump holds the ground only).
// gcc -O3 -march=native -fopenmp voxel.c -o voxel -lm
// voxel DUMP OUT.ppm camX camY camZ  lookX lookY lookZ  fov width height   (blocks from the middle of the island, y over the sea)
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
typedef unsigned char u8;
static int N, H, LOW, nb, nm;
static u8 *V, *B, *top;
static char names[256][80], bio[256][80];
static float col[256][3];
#define AT(x, z, y) V[((size_t)(z) * N + (x)) * H + (y)]
enum { LEAF = 230, LEAF2, LEAF3, LEAF4, TRUNK };
static struct { const char *n; int r, g, b; } C[] = {
    {"grass_block", 92, 132, 52}, {"dirt", 134, 96, 67}, {"coarse_dirt", 119, 85, 59}, {"moss_block", 89, 109, 45}, {"podzol", 91, 63, 24}, {"dune_sand", 226, 210, 164}, {"red_sand", 190, 102, 33},
    {"smooth_sandstone", 223, 214, 170}, {"sandstone", 216, 203, 155}, {"sand", 224, 212, 168}, {"gravel", 131, 127, 126}, {"calcite", 200, 195, 184}, {"diorite", 178, 172, 164}, {"andesite", 122, 122, 120},
    {"tuff", 100, 95, 92}, {"smooth_basalt", 72, 72, 78}, {"basalt", 62, 64, 68}, {"deepslate", 80, 80, 86}, {"cobblestone", 127, 127, 127}, {"granite", 149, 118, 105}, {"stone", 134, 129, 122}, {"packed_mud", 150, 90, 58},
    {"brown_terracotta", 98, 51, 35}, {"terracotta", 156, 80, 48}, {"snow", 246, 250, 252}, {"mud", 60, 57, 61}, {"clay", 160, 166, 179}, {"ice", 145, 183, 253}, {"kelp", 80, 110, 40}, {"water", 50, 100, 190}};
static unsigned rnd(unsigned x, unsigned z, unsigned s) { unsigned h = x * 73856093u ^ z * 19349663u ^ s * 83492791u; h ^= h >> 13; h *= 0x5bd1e995; h ^= h >> 15; return h; }
static void put(int x, int y, int z, int c) { if (x < 0 || z < 0 || x >= N || z >= N || y < 0 || y >= H) return; if (!AT(x, z, y)) { AT(x, z, y) = c; if (top[z * N + x] < y) top[z * N + x] = y; } }
static void ball(int x, int y, int z, float r, float ry, int c) {
    int k = (int)r + 1;
    for (int a = -k; a <= k; a++) for (int b = -k; b <= k; b++) for (int d = -k; d <= k; d++)
        if ((a * a + b * b) / (r * r) + d * d / (ry * ry) < 1.0 - (rnd(x + a, z + b, d) % 100) * 0.004) put(x + a, y + d, z + b, c);
}
int main(int argc, char **v) {
    char p[300]; sprintf(p, "%s.txt", v[1]); FILE *f = fopen(p, "r");
    if (fscanf(f, "%d %d %d %d %d", &N, &H, &LOW, &nb, &nm) != 5) return 1;
    for (int i = 0; i < nb; i++) if (fscanf(f, "%79s", names[i]) != 1) return 1;
    for (int i = 0; i < nm; i++) if (fscanf(f, "%79s", bio[i]) != 1) return 1;
    fclose(f);
    V = malloc((size_t)N * N * H); B = malloc(N * N); top = calloc(N * N, 1);
    sprintf(p, "%s.vox", v[1]); f = fopen(p, "rb"); if (fread(V, 1, (size_t)N * N * H, f) == 0 || fread(B, 1, N * N, f) == 0) return 1; fclose(f);
    int water = -1, grass = -1;
    for (int i = 0; i < nb; i++) {
        col[i][0] = 255; col[i][1] = 0; col[i][2] = 255;
        for (unsigned k = 0; k < sizeof C / sizeof *C; k++) if (strstr(names[i], C[k].n)) { col[i][0] = C[k].r; col[i][1] = C[k].g; col[i][2] = C[k].b; break; }
        if (!strcmp(names[i], "minecraft:water")) water = i;
        if (!strcmp(names[i], "minecraft:grass_block")) grass = i;
    }
    float leaf[5][3] = {{52, 96, 26}, {44, 82, 24}, {66, 108, 34}, {46, 76, 46}, {92, 72, 48}}; memcpy(col[LEAF], leaf, sizeof leaf);
    // the kinds of trees: 0 none, 1 jungle, 2 broad forest, 3 spruce, 4 acacia, 5 few
    int kind[256] = {0};
    for (int i = 0; i < nm; i++) {
        char *b = bio[i];
        kind[i] = strstr(b, "jungle") || strstr(b, "rainforest") ? 1 : strstr(b, "taiga") || strstr(b, "fir") || strstr(b, "conifer") || strstr(b, "spruce") || strstr(b, "redwood") || strstr(b, "grove") ? 3 : strstr(b, "savanna") || strstr(b, "shrub") || strstr(b, "scrub") ? 4
            : strstr(b, "forest") || strstr(b, "wood") || strstr(b, "swamp") || strstr(b, "tropic") ? 2 : strstr(b, "plains") || strstr(b, "field") || strstr(b, "meadow") || strstr(b, "grass") || strstr(b, "beach") ? 5 : 2;
        fprintf(stderr, "%s:%d ", b, kind[i]);
    }
    for (int i = 0; i < N * N; i++) { int y = H - 1; while (y > 0 && (!V[(size_t)i * H + y] || V[(size_t)i * H + y] == water)) y--; top[i] = y; }
    u8 *g0 = malloc(N * N); memcpy(g0, top, N * N);
    int sea = 63 - LOW;
    for (int z = 3; z < N - 3; z++) for (int x = 3; x < N - 3; x++) {
        int i = z * N + x, g = g0[i]; if (AT(x, z, g) != grass || g < sea + 1) continue;
        int k = kind[B[i]]; unsigned r = rnd(x, z, 1);
        int every = k == 1 ? 24 : k == 2 ? 34 : k == 3 ? 30 : k == 4 ? 190 : 420;
        if (r % every) continue;
        int t = rnd(x, z, 2) % 6;
        if (k == 1) { int h = 6 + t * (r % 7 == 0 ? 3 : 1); for (int y = 1; y < h; y++) put(x, g + y, z, TRUNK); ball(x, g + h, z, 2.6 + t * 0.35, 2.2, LEAF + (r >> 8) % 3); }
        else if (k == 3) { int h = 8 + t; for (int y = 1; y < h; y++) put(x, g + y, z, TRUNK); for (int y = 2; y <= h; y++) ball(x, g + y, z, 0.6 + (h - y) * 0.32, 0.7, LEAF + 3); }
        else if (k == 4) { int h = 4 + t / 2; for (int y = 1; y < h; y++) put(x, g + y, z, TRUNK); ball(x, g + h, z, 3.4, 1.2, LEAF + 2); }
        else { int h = 4 + t / 2; for (int y = 1; y < h; y++) put(x, g + y, z, TRUNK); ball(x, g + h, z, 2.5 + t * 0.15, 2.2, LEAF + (r >> 8) % 3); }
    }
    double c[3] = {atof(v[3]) + N / 2, atof(v[4]) + sea, atof(v[5]) + N / 2}, l[3] = {atof(v[6]) + N / 2, atof(v[7]) + sea, atof(v[8]) + N / 2}, fov = atof(v[9]);
    int W = atoi(v[10]), HH = atoi(v[11]);
    double d[3] = {l[0] - c[0], l[1] - c[1], l[2] - c[2]}, q = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]); for (int i = 0; i < 3; i++) d[i] /= q;
    double rr = sqrt(d[0] * d[0] + d[2] * d[2]), R[3] = {-d[2] / rr, 0, d[0] / rr}, U[3] = {R[1] * d[2] - R[2] * d[1], R[2] * d[0] - R[0] * d[2], R[0] * d[1] - R[1] * d[0]};
    double sun[3] = {-0.52, 0.62, 0.42 }; double sl = sqrt(sun[0]*sun[0]+sun[1]*sun[1]+sun[2]*sun[2]); for (int i = 0; i < 3; i++) sun[i] /= sl;
    if (argc > 12) { sun[0] = atof(v[12]); sun[2] = atof(v[13]); }
    float *img = calloc(W * HH * 3, 4); double tn = tan(fov * M_PI / 360);
    #pragma omp parallel for schedule(dynamic, 4)
    for (int py = 0; py < HH; py++) for (int px = 0; px < W; px++) for (int ss = 0; ss < 2; ss++) {
        double a = (px + 0.25 + ss * 0.5 - W / 2.0) / (W / 2.0) * tn, b = -(py + 0.25 + ss * 0.5 - HH / 2.0) / (W / 2.0) * tn, D[3], P[3] = {c[0], c[1], c[2]};
        for (int i = 0; i < 3; i++) D[i] = d[i] + R[i] * a + U[i] * b;
        double n = sqrt(D[0] * D[0] + D[1] * D[1] + D[2] * D[2]); for (int i = 0; i < 3; i++) D[i] /= n;
        float out[3] = {150 + 40 * (float)(1 - D[1]), 185 + 25 * (float)(1 - D[1]), 235}; if (D[1] > 0) { out[0] = 175 - 70 * D[1]; out[1] = 205 - 50 * D[1]; }
        double t = 0; float tint = 1, wet = 0; int hit = 0, inWater = 0; double wt = 0;
        double surf = sea + 0.88;
        // jump to the box
        double t0 = 0, t1 = 1e9; double lo[3] = {0, 0, 0}, hi[3] = {N, H, N};
        for (int i = 0; i < 3; i++) { if (fabs(D[i]) < 1e-9) { if (P[i] < lo[i] || P[i] > hi[i]) t1 = -1; continue; } double e = (lo[i] - P[i]) / D[i], g = (hi[i] - P[i]) / D[i]; if (e > g) { double s = e; e = g; g = s; } if (e > t0) t0 = e; if (g < t1) t1 = g; }
        double ts = D[1] < 0 ? (surf - P[1]) / D[1] : -1;
        if (t0 < t1) {
            t = t0 + 1e-4; int X[3], S[3]; double M[3], T[3]; int face = 1;
            for (int i = 0; i < 3; i++) { double q0 = P[i] + D[i] * t; X[i] = (int)floor(q0); S[i] = D[i] > 0 ? 1 : -1; T[i] = fabs(1 / D[i]); M[i] = t + (S[i] > 0 ? X[i] + 1 - q0 : q0 - X[i]) * T[i]; }
            while (X[0] >= 0 && X[1] >= 0 && X[2] >= 0 && X[0] < N && X[1] < H && X[2] < N) {
                if (X[1] <= top[X[2] * N + X[0]]) {
                    int m = AT(X[0], X[2], X[1]);
                    if (m && m != water && !(strstr(names[m], "_layer") || strstr(names[m], "slab"))) {
                        hit = 1; float light = face == 1 ? 1.0 : 0.0; double nn[3] = {0, 0, 0}; nn[face] = -S[face];
                        double dot = nn[0] * sun[0] + nn[1] * sun[1] + nn[2] * sun[2]; light = 0.50 + (face == 1 ? 0.10 : 0);
                        // shadow
                        double Q[3] = {P[0] + D[0] * t + nn[0] * 0.02, P[1] + D[1] * t + nn[1] * 0.02, P[2] + D[2] * t + nn[2] * 0.02}; int sh = 0;
                        if (dot > 0) { for (double w = 0.3; w < 170; w += 0.45) { int A = Q[0] + sun[0] * w, E = Q[1] + sun[1] * w, G = Q[2] + sun[2] * w; if (A < 0 || G < 0 || A >= N || G >= N || E >= H) break; if (E <= top[G * N + A]) { int k = AT(A, G, E); if (k && k != water) { sh = 1; break; } } } if (!sh) light += 0.62 * dot; }
                        // hollows are darker
                        int occ = 0; for (int e = -2; e <= 2; e += 2) for (int g = -2; g <= 2; g += 2) { int A = X[0] + e, G = X[2] + g, E = X[1] + 2; if (A >= 0 && G >= 0 && A < N && G < N && E < H && AT(A, G, E) && AT(A, G, E) != water) occ++; }
                        light *= 1 - 0.028 * occ; float jit = 0.94 + (rnd(X[0], X[2], X[1]) % 100) * 0.0012;
                        for (int i = 0; i < 3; i++) out[i] = col[m][i] * light * jit;
                        break;
                    }
                }
                int i = M[0] < M[1] ? (M[0] < M[2] ? 0 : 2) : (M[1] < M[2] ? 1 : 2); t = M[i]; M[i] += T[i]; X[i] += S[i]; face = i;
            }
        }
        if (ts > 0 && (!hit || ts < t)) {
            double under = hit ? t - ts : 400, up = hit ? (surf - (P[1] + D[1] * t)) : 60; double k = exp(-(up * 0.85 + under * 0.15) / 5.2);
            float wc[3] = {26, 84 , 148}, sh[3] = {120, 214, 214};
            double k2 = exp(-up / 3.0);
            for (int i = 0; i < 3; i++) { float deep = wc[i] + (sh[i] * 0.72 - wc[i]) * k; out[i] = hit ? out[i] * k2 * 0.62 + deep * (1 - k2 * 0.62) : wc[i]; }
            double fr = pow(1 + D[1], 4) * 0.7; out[0] += (170 - out[0]) * fr; out[1] += (200 - out[1]) * fr; out[2] += (230 - out[2]) * fr; t = ts; hit = 1;
        }
        if (hit) { double h = 1 - exp(-t / 5200.0); out[0] += (185 - out[0]) * h; out[1] += (210 - out[1]) * h; out[2] += (238 - out[2]) * h; }
        for (int i = 0; i < 3; i++) img[(py * W + px) * 3 + i] += out[i] * 0.5;
    }
    f = fopen(v[2], "wb"); fprintf(f, "P6\n%d %d\n255\n", W, HH);
    for (int i = 0; i < W * HH * 3; i++) { float x = img[i] < 0 ? 0 : img[i] > 255 ? 255 : img[i]; fputc((int)x, f); } fclose(f); return 0;
}
