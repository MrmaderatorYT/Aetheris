package com.ccs.aetheris;

import java.util.Random;

/** Класичний 2D шум Перліна (improved noise) з фрактальним накладанням октав (fBm). */
public final class PerlinNoise {
    private final int[] perm = new int[512];

    public PerlinNoise(long seed) {
        int[] p = new int[256];
        for (int i = 0; i < 256; i++) p[i] = i;
        Random random = new Random(seed);
        for (int i = 255; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = p[i];
            p[i] = p[j];
            p[j] = t;
        }
        for (int i = 0; i < 512; i++) perm[i] = p[i & 255];
    }

    private static float fade(float t) {
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float grad(int hash, float x, float y) {
        switch (hash & 7) {
            case 0: return x + y;
            case 1: return -x + y;
            case 2: return x - y;
            case 3: return -x - y;
            case 4: return x;
            case 5: return -x;
            case 6: return y;
            default: return -y;
        }
    }

    /** Значення шуму приблизно в діапазоні [-1, 1]. */
    public float noise(float x, float y) {
        int xf = fastFloor(x);
        int yf = fastFloor(y);
        float rx = x - xf;
        float ry = y - yf;
        int xi = xf & 255;
        int yi = yf & 255;
        float u = fade(rx);
        float v = fade(ry);
        int aa = perm[perm[xi] + yi];
        int ab = perm[perm[xi] + yi + 1];
        int ba = perm[perm[xi + 1] + yi];
        int bb = perm[perm[xi + 1] + yi + 1];
        float x1 = lerp(grad(aa, rx, ry), grad(ba, rx - 1f, ry), u);
        float x2 = lerp(grad(ab, rx, ry - 1f), grad(bb, rx - 1f, ry - 1f), u);
        return lerp(x1, x2, v);
    }

    /** Фрактальний шум: сума октав, нормалізована приблизно до [-1, 1]. */
    public float fbm(float x, float y, int octaves) {
        float sum = 0f;
        float amp = 1f;
        float norm = 0f;
        float freq = 1f;
        for (int i = 0; i < octaves; i++) {
            sum += noise(x * freq, y * freq) * amp;
            norm += amp;
            amp *= 0.5f;
            freq *= 2.03f;
        }
        return sum / norm;
    }

    private static int fastFloor(float v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
