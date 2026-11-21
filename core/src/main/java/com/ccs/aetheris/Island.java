package com.ccs.aetheris;

import com.badlogic.gdx.math.MathUtils;

import java.util.Random;

/**
 * Ширяючий масив суші: від величезного "краю" (сотні метрів) до острівця-сходинки.
 * Рельєф рахується один раз у вузлах квадратної сітки; і меш ({@link World}), і фізика беруть висоту
 * з ТИХ САМИХ трикутників, тож персонаж стоїть рівно на видимій поверхні.
 * Вузли сітки, що випали за берегову лінію, "притягуються" на неї — берег виходить гладким, без сходинок.
 */
public final class Island {
    public static final int MEADOW = 0, SKYFIELD = 1, GROVE = 2, EMBER = 3, NIGHT = 4;
    public static final int REALM = 0, ISLE = 1, BACKDROP = 2;

    static final byte V_NONE = 0, V_INSIDE = 1, V_RIM = 2;

    public final float cx, cy, cz;
    public final float radius;
    public final float hillAmp;
    public final float depth;
    public final float seed;
    public final float cliff;
    public final int biome;
    public final int kind;

    /** Крок сітки, її початок і кількість вузлів на сторону. */
    public final float cell, originX, originZ;
    public final int n;
    final float[] vx, vz, top, bottom, coast;
    final byte[] vstate;
    /** Клітинка має трикутники / усі чотири її вузли на своїх місцях (швидкий шлях вибірки). */
    final boolean[] solid, regular;
    public float maxTop;

    private final PerlinNoise noise;
    private final float[] domes;
    /** Результат останнього вдалого {@link #sample}. */
    public float sTop, sBottom;

    public Island(PerlinNoise noise, float cx, float cy, float cz, float radius, float hillAmp, float depth,
                  float seed, int biome, int kind) {
        this.noise = noise;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.radius = radius;
        this.hillAmp = hillAmp;
        this.depth = depth;
        this.seed = seed;
        this.biome = biome;
        this.kind = kind;
        this.cliff = MathUtils.clamp(radius * 0.07f, 2.5f, 13f);

        // округлі пагорби-"валуни" Лазурових висот
        if (kind == REALM && biome == SKYFIELD) {
            Random random = new Random((long) (seed * 1000f));
            domes = new float[9 * 4];
            for (int i = 0; i < 9; i++) {
                float a = random.nextFloat() * MathUtils.PI2;
                float r = radius * (0.12f + random.nextFloat() * 0.55f);
                domes[i * 4] = cx + MathUtils.cos(a) * r;
                domes[i * 4 + 1] = cz + MathUtils.sin(a) * r;
                domes[i * 4 + 2] = 16f + random.nextFloat() * 20f;
                domes[i * 4 + 3] = 8f + random.nextFloat() * 12f;
            }
        } else {
            domes = new float[0];
        }

        cell = kind == REALM ? 4f : (kind == BACKDROP ? radius / 9f : MathUtils.clamp(radius / 9f, 1.6f, 3.2f));
        float half = radius * 1.1f + cell;
        originX = cx - half;
        originZ = cz - half;
        n = (int) Math.ceil(2f * half / cell) + 1;
        vx = new float[n * n];
        vz = new float[n * n];
        top = new float[n * n];
        bottom = new float[n * n];
        coast = new float[n * n];
        vstate = new byte[n * n];
        solid = new boolean[(n - 1) * (n - 1)];
        regular = new boolean[(n - 1) * (n - 1)];
        buildGrid();
    }

    public static float smooth(float edge0, float edge1, float x) {
        float t = MathUtils.clamp((x - edge0) / (edge1 - edge0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Радіус берегової лінії у заданому напрямку (нерівний контур через шум по колу). */
    public float radiusAt(float angle) {
        float c = MathUtils.cos(angle);
        float s = MathUtils.sin(angle);
        if (kind == REALM) {
            float n1 = noise.noise(c * 1.3f + seed, s * 1.3f - seed);
            float n2 = noise.noise(c * 3.7f - seed, s * 3.7f + seed);
            return radius * (0.80f + 0.20f * n1 + 0.07f * n2);
        }
        float n1 = noise.noise(c * 1.7f + seed, s * 1.7f - seed);
        float n2 = noise.noise(c * 4.1f - seed, s * 4.1f + seed);
        return radius * (0.82f + 0.16f * n1 + 0.05f * n2);
    }

    /** Маска острова: 1 у центрі, 0 на березі, від'ємна — поза островом. */
    public float mask(float x, float z) {
        float dx = x - cx;
        float dz = z - cz;
        float r = (float) Math.sqrt(dx * dx + dz * dz);
        if (r < 0.001f) return 1f;
        if (r > radius * 1.1f) return -1f;
        return 1f - r / radiusAt(MathUtils.atan2(dz, dx));
    }

    private float f01(float x, float z, float freq, int octaves) {
        return MathUtils.clamp(0.5f + 0.675f * noise.fbm((x + seed) * freq, (z - seed) * freq, octaves), 0f, 1f);
    }

    private static float terrace(float h, float step, float riser, float amount) {
        float q = h / step;
        float fl = (float) Math.floor(q);
        float t = (fl + smooth(riser, 1f, q - fl)) * step;
        return h + (t - h) * amount;
    }

    /** Висота рельєфу над основою острова (без урахування берегового спаду). У кожного краю свій характер. */
    private float relief(float x, float z) {
        float dc = (float) Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz));
        if (kind == BACKDROP) {
            return (float) Math.pow(f01(x, z, 0.004f, 4), 1.3) * radius * 0.5f;
        }
        if (kind == ISLE) {
            float h = f01(x, z, 0.028f, 4) * hillAmp * 1.5f;
            return terrace(h, 2.4f, 0.6f, biome == EMBER || biome == NIGHT ? 0.85f : 0.45f);
        }
        switch (biome) {
            case SKYFIELD: {
                // уступчасті плато + округлі пагорби
                float h = terrace(f01(x, z, 0.0042f, 4) * 46f, 10f, 0.74f, 0.8f);
                for (int i = 0; i < domes.length; i += 4) {
                    float dx = x - domes[i], dz = z - domes[i + 1];
                    float q = 1f - (dx * dx + dz * dz) / (domes[i + 2] * domes[i + 2]);
                    if (q > 0f) h += domes[i + 3] * (float) Math.pow(q, 0.6);
                }
                return h + noise.noise(x * 0.03f, z * 0.03f) * 1.0f + 2f;
            }
            case GROVE: {
                // м'яке лісове дно з улоговиною посередині
                float h = f01(x, z, 0.006f, 3) * 16f + noise.noise(x * 0.045f, z * 0.045f) * 1.5f + 8f;
                return h - 6f * (float) Math.exp(-dc * dc / (2f * 50f * 50f));
            }
            case EMBER: {
                // бархани, столова гора, рівний майданчик під зикурат у центрі
                float ridge = 1f - Math.abs(noise.noise((x + seed) * 0.011f, (z - seed) * 0.011f));
                float mesa = smooth(0.18f, 0.26f, noise.noise((x - seed) * 0.0035f, (z + seed) * 0.0035f)) * 24f;
                float h = f01(x, z, 0.004f, 3) * 14f + ridge * ridge * 14f + mesa;
                float flat = 1f - smooth(30f, 52f, dc);
                return h + (12f - h) * flat;
            }
            case NIGHT: {
                // гострі гребені, тераси та кратер у центрі
                float ridge = 1f - Math.abs(noise.noise((x + seed) * 0.009f, (z - seed) * 0.009f));
                float h = ridge * ridge * ridge * 44f + f01(x, z, 0.02f, 2) * 6f + 4f;
                h = terrace(h, 6f, 0.6f, 0.5f);
                float crater = (float) Math.exp(-dc * dc / (2f * 34f * 34f));
                return h + (5f - h) * crater;
            }
            default: {
                // пологі пагорби й широкі долини
                float b = f01(x, z, 0.005f, 4);
                return (float) Math.pow(b, 1.5) * 44f + noise.noise(x * 0.03f, z * 0.03f) * 1.2f + 2f;
            }
        }
    }

    private void buildGrid() {
        float blend = Math.min(40f, radius * 0.45f);
        maxTop = Float.NEGATIVE_INFINITY;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int v = j * n + i;
                float x = originX + i * cell;
                float z = originZ + j * cell;
                vx[v] = x;
                vz[v] = z;
                float m = mask(x, z);
                if (m <= 0f) continue;
                vstate[v] = V_INSIDE;
                float dx = x - cx, dz = z - cz;
                float r = (float) Math.sqrt(dx * dx + dz * dz);
                float d = r < 0.001f ? radius : m * r / (1f - m + 1e-4f);  // метрів до берега вздовж радіуса
                coast[v] = d;
                float h = relief(x, z);
                top[v] = cy + smooth(0f, 3f, d) * 0.9f + smooth(1.5f, blend, d) * h;
                float nb = 0.5f + 0.5f * noise.noise((x - seed) * 0.03f, (z + seed) * 0.03f);
                float spikes = Math.abs(noise.noise((x + seed) * 0.11f, (z - seed) * 0.11f));
                bottom[v] = cy - cliff - depth * (float) Math.pow(m, 0.7) * (0.65f + 0.5f * nb)
                    - spikes * depth * 0.2f * smooth(0.05f, 0.4f, m);
                maxTop = Math.max(maxTop, top[v]);
            }
        }
        if (maxTop < cy + 1f) maxTop = cy + 1f;

        // клітинка тверда, якщо хоч один її вузол усередині; решту її вузлів притягуємо на берегову лінію
        for (int j = 0; j < n - 1; j++) {
            for (int i = 0; i < n - 1; i++) {
                int a = j * n + i, b = a + 1, c = a + n, d = c + 1;
                int inside = (vstate[a] == V_INSIDE ? 1 : 0) + (vstate[b] == V_INSIDE ? 1 : 0)
                    + (vstate[c] == V_INSIDE ? 1 : 0) + (vstate[d] == V_INSIDE ? 1 : 0);
                if (inside == 0) continue;
                int cellIndex = j * (n - 1) + i;
                solid[cellIndex] = true;
                regular[cellIndex] = inside == 4;
                if (inside < 4) {
                    snap(a);
                    snap(b);
                    snap(c);
                    snap(d);
                }
            }
        }
    }

    private void snap(int v) {
        if (vstate[v] != V_NONE) return;
        float dx = vx[v] - cx, dz = vz[v] - cz;
        float r = (float) Math.sqrt(dx * dx + dz * dz);
        float rim = radiusAt(MathUtils.atan2(dz, dx));
        vx[v] = cx + dx / r * rim;
        vz[v] = cz + dz / r * rim;
        top[v] = cy;
        bottom[v] = cy - cliff;
        coast[v] = 0f;
        vstate[v] = V_RIM;
    }

    /**
     * Висоти верхньої та нижньої поверхонь у точці (у полях sTop / sBottom).
     * @return false, якщо над/під точкою немає острова.
     */
    public boolean sample(float x, float z) {
        float fx = (x - originX) / cell;
        float fz = (z - originZ) / cell;
        int i = (int) Math.floor(fx);
        int j = (int) Math.floor(fz);
        if (i < 0 || j < 0 || i >= n - 1 || j >= n - 1) return false;
        int cellIndex = j * (n - 1) + i;
        if (regular[cellIndex]) {
            int a = j * n + i, b = a + 1, c = a + n, d = c + 1;
            float u = fx - i, v = fz - j;
            if (u + v <= 1f) {
                sTop = top[a] + (top[b] - top[a]) * u + (top[c] - top[a]) * v;
                sBottom = bottom[a] + (bottom[b] - bottom[a]) * u + (bottom[c] - bottom[a]) * v;
            } else {
                sTop = top[d] + (top[c] - top[d]) * (1f - u) + (top[b] - top[d]) * (1f - v);
                sBottom = bottom[d] + (bottom[c] - bottom[d]) * (1f - u) + (bottom[b] - bottom[d]) * (1f - v);
            }
            return true;
        }
        // берегова смуга: вузли зсунуті, тож шукаємо трикутник, що справді накриває точку
        int i0 = Math.max(i - 1, 0), i1 = Math.min(i + 1, n - 2);
        int j0 = Math.max(j - 1, 0), j1 = Math.min(j + 1, n - 2);
        for (int cj = j0; cj <= j1; cj++) {
            for (int ci = i0; ci <= i1; ci++) {
                int idx = cj * (n - 1) + ci;
                if (!solid[idx] || regular[idx]) continue;
                int a = cj * n + ci, b = a + 1, c = a + n, d = c + 1;
                if (inTriangle(x, z, a, c, b) || inTriangle(x, z, b, c, d)) return true;
            }
        }
        return false;
    }

    private boolean inTriangle(float x, float z, int p0, int p1, int p2) {
        float x0 = vx[p0], z0 = vz[p0], x1 = vx[p1], z1 = vz[p1], x2 = vx[p2], z2 = vz[p2];
        float det = (z1 - z2) * (x0 - x2) + (x2 - x1) * (z0 - z2);
        if (det > -1e-7f && det < 1e-7f) return false;
        float w0 = ((z1 - z2) * (x - x2) + (x2 - x1) * (z - z2)) / det;
        float w1 = ((z2 - z0) * (x - x2) + (x0 - x2) * (z - z2)) / det;
        float w2 = 1f - w0 - w1;
        if (w0 < -1e-4f || w1 < -1e-4f || w2 < -1e-4f) return false;
        sTop = top[p0] * w0 + top[p1] * w1 + top[p2] * w2;
        sBottom = bottom[p0] * w0 + bottom[p1] * w1 + bottom[p2] * w2;
        return true;
    }

    /** Швидке відсікання: чи може точка взагалі бути над цим островом. */
    public boolean near(float x, float z) {
        float dx = x - cx, dz = z - cz;
        float r = radius * 1.1f;
        return dx > -r && dx < r && dz > -r && dz < r;
    }

    /** Висота землі в точці або NEGATIVE_INFINITY, якщо під точкою немає острова. */
    public float groundAt(float x, float z) {
        if (!near(x, z) || !sample(x, z)) return Float.NEGATIVE_INFINITY;
        return sTop;
    }

    /** Нахил поверхні: сумарний перепад висот на метр по двох осях (0 — рівно). */
    public float slopeAt(float x, float z) {
        if (!sample(x, z)) return 99f;
        float h = sTop;
        float hx = sample(x + 1f, z) ? sTop : h - 99f;
        float hz = sample(x, z + 1f) ? sTop : h - 99f;
        return Math.abs(hx - h) + Math.abs(hz - h);
    }
}
