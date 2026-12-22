package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Color;

/**
 * Атмосфера локації: кольори неба, туману, світла, моря хмар і самих хмар.
 * У кожного краю своя; під час подорожі вони плавно змішуються за відстанню до країв.
 */
public final class Atmosphere {
    public final Color horizon = new Color();     // колір горизонту = колір туману
    public final Color mid = new Color();
    public final Color zenith = new Color();
    public final Color fogSun = new Color();      // туман у бік сонця
    public final Color sun = new Color();         // колір і сила прямого світла
    public final Color skyAmb = new Color();
    public final Color groundAmb = new Color();
    public final Color seaLight = new Color();
    public final Color seaShadow = new Color();
    public final Color cloudLight = new Color();
    public final Color cloudShadow = new Color();
    public float fogDensity, stars, sunDisc, aurora, bloom;

    private static Atmosphere of(float[] c, float fogDensity, float stars, float sunDisc, float aurora, float bloom) {
        Atmosphere a = new Atmosphere();
        Color[] colors = a.colors();
        for (int i = 0; i < colors.length; i++) colors[i].set(c[i * 3], c[i * 3 + 1], c[i * 3 + 2], 1f);
        a.fogDensity = fogDensity;
        a.stars = stars;
        a.sunDisc = sunDisc;
        a.aurora = aurora;
        a.bloom = bloom;
        return a;
    }

    private Color[] colors() {
        return new Color[] {horizon, mid, zenith, fogSun, sun, skyAmb, groundAmb, seaLight, seaShadow, cloudLight, cloudShadow};
    }

    /** Світанкові луки: рожево-персиковий світанок. */
    public static final Atmosphere DAWN = of(new float[] {
        0.94f, 0.72f, 0.66f, 0.98f, 0.60f, 0.70f, 0.34f, 0.40f, 0.78f, 1.00f, 0.80f, 0.64f,
        1.05f, 0.80f, 0.62f, 0.50f, 0.50f, 0.72f, 0.40f, 0.30f, 0.36f,
        0.93f, 0.78f, 0.78f, 0.66f, 0.52f, 0.72f, 0.94f, 0.85f, 0.84f, 0.74f, 0.62f, 0.82f},
        0.0016f, 0f, 1f, 0f, 0.5f);

    /** Лазурові висоти: ясний день, синє небо, білі хмари. */
    public static final Atmosphere DAY = of(new float[] {
        0.74f, 0.88f, 0.97f, 0.45f, 0.72f, 0.96f, 0.16f, 0.42f, 0.86f, 0.95f, 0.96f, 0.92f,
        0.80f, 0.77f, 0.68f, 0.36f, 0.44f, 0.56f, 0.28f, 0.33f, 0.28f,
        0.94f, 0.96f, 0.98f, 0.62f, 0.74f, 0.90f, 0.93f, 0.94f, 0.95f, 0.66f, 0.76f, 0.92f},
        0.0011f, 0f, 1f, 0f, 0.3f);

    /** Імлистий ліс: темна бірюзова імла, тьмяне розсіяне світло. */
    public static final Atmosphere GROVE = of(new float[] {
        0.20f, 0.42f, 0.48f, 0.12f, 0.30f, 0.40f, 0.05f, 0.14f, 0.24f, 0.34f, 0.60f, 0.62f,
        0.58f, 0.84f, 0.86f, 0.30f, 0.48f, 0.56f, 0.16f, 0.27f, 0.29f,
        0.30f, 0.52f, 0.56f, 0.10f, 0.24f, 0.30f, 0.36f, 0.56f, 0.60f, 0.12f, 0.26f, 0.32f},
        0.0052f, 0f, 0.15f, 0f, 0.85f);

    /** Бурштинові руїни: спекотний захід сонця, золота імла. */
    public static final Atmosphere EMBER = of(new float[] {
        0.99f, 0.62f, 0.34f, 0.93f, 0.40f, 0.36f, 0.36f, 0.22f, 0.48f, 1.00f, 0.74f, 0.40f,
        1.15f, 0.66f, 0.38f, 0.52f, 0.38f, 0.48f, 0.42f, 0.26f, 0.22f,
        1.00f, 0.70f, 0.50f, 0.60f, 0.34f, 0.40f, 1.00f, 0.76f, 0.60f, 0.62f, 0.36f, 0.46f},
        0.0020f, 0f, 1.3f, 0f, 0.6f);

    /** Зоряні скелі: ніч, зорі, полярне сяйво, місячне світло. */
    public static final Atmosphere NIGHT = of(new float[] {
        0.20f, 0.20f, 0.46f, 0.09f, 0.09f, 0.30f, 0.02f, 0.02f, 0.10f, 0.34f, 0.34f, 0.66f,
        0.36f, 0.44f, 0.74f, 0.18f, 0.20f, 0.40f, 0.11f, 0.09f, 0.21f,
        0.34f, 0.36f, 0.66f, 0.08f, 0.08f, 0.24f, 0.40f, 0.42f, 0.72f, 0.12f, 0.12f, 0.32f},
        0.0024f, 1f, 0.5f, 1f, 0.9f);

    /** Велика земля: ясний ранок, прозоре повітря, далекий обрій. */
    public static final Atmosphere LAND = of(new float[] {
        0.80f, 0.87f, 0.93f, 0.52f, 0.74f, 0.95f, 0.20f, 0.44f, 0.86f, 1.00f, 0.93f, 0.80f,
        0.92f, 0.86f, 0.72f, 0.40f, 0.46f, 0.58f, 0.30f, 0.32f, 0.28f,
        0.93f, 0.95f, 0.98f, 0.62f, 0.72f, 0.88f, 0.94f, 0.95f, 0.96f, 0.66f, 0.74f, 0.90f},
        0.00085f, 0f, 1f, 0f, 0.35f);

    /** Відкрите небо між краями. */
    public static final Atmosphere OPEN = of(new float[] {
        0.90f, 0.76f, 0.74f, 0.80f, 0.62f, 0.80f, 0.28f, 0.40f, 0.80f, 1.00f, 0.84f, 0.70f,
        1.04f, 0.86f, 0.72f, 0.50f, 0.54f, 0.74f, 0.40f, 0.32f, 0.36f,
        0.93f, 0.82f, 0.82f, 0.64f, 0.56f, 0.76f, 0.95f, 0.88f, 0.88f, 0.72f, 0.64f, 0.84f},
        0.0013f, 0.05f, 1f, 0f, 0.5f);

    /** Пробуджений варіант атмосфери: нове небо, яскравіше світло, прозоріше повітря. */
    private static Atmosphere awake(Atmosphere base, float[] sky, float sunMul, float ambMul, float fogMul,
                                    float stars, float sunDisc, float aurora, float bloom) {
        Atmosphere a = new Atmosphere().set(base);
        a.horizon.set(sky[0], sky[1], sky[2], 1f);
        a.mid.set(sky[3], sky[4], sky[5], 1f);
        a.zenith.set(sky[6], sky[7], sky[8], 1f);
        a.sun.mul(sunMul, sunMul, sunMul, 1f);
        a.skyAmb.mul(ambMul, ambMul, ambMul, 1f);
        a.groundAmb.mul(ambMul, ambMul, ambMul, 1f);
        a.fogDensity *= fogMul;
        a.stars = stars;
        a.sunDisc = sunDisc;
        a.aurora = aurora;
        a.bloom = bloom;
        return a;
    }

    /** Луки: рожевий світанок стає золотим ранком із блакитним небом. */
    public static final Atmosphere DAWN_AWAKE = awake(DAWN,
        new float[] {1.00f, 0.86f, 0.66f, 0.66f, 0.80f, 0.96f, 0.22f, 0.46f, 0.90f}, 1.12f, 1.12f, 0.7f, 0f, 1.2f, 0f, 0.6f);
    /** Висоти: глибша синява й денне мерехтіння сяйва. */
    public static final Atmosphere DAY_AWAKE = awake(DAY,
        new float[] {0.80f, 0.93f, 1.00f, 0.40f, 0.70f, 1.00f, 0.10f, 0.34f, 0.86f}, 1.12f, 1.10f, 0.7f, 0f, 1.2f, 0.3f, 0.45f);
    /** Ліс: імла рідшає, крізь крони пробивається світло. */
    public static final Atmosphere GROVE_AWAKE = awake(GROVE,
        new float[] {0.36f, 0.64f, 0.58f, 0.20f, 0.46f, 0.50f, 0.08f, 0.22f, 0.32f}, 1.40f, 1.35f, 0.6f, 0.2f, 0.6f, 0.3f, 0.9f);
    /** Руїни: захід переходить у золоту годину з першими зорями. */
    public static final Atmosphere EMBER_AWAKE = awake(EMBER,
        new float[] {1.00f, 0.74f, 0.44f, 0.86f, 0.44f, 0.50f, 0.22f, 0.16f, 0.46f}, 1.05f, 1.15f, 0.7f, 0.45f, 1.4f, 0f, 0.7f);
    /** Скелі: небо спалахує зорями й потужним сяйвом. */
    public static final Atmosphere NIGHT_AWAKE = awake(NIGHT,
        new float[] {0.26f, 0.28f, 0.60f, 0.12f, 0.12f, 0.40f, 0.03f, 0.03f, 0.14f}, 1.50f, 1.40f, 0.7f, 1.7f, 0.8f, 2.2f, 1.0f);

    public static Atmosphere awakeFor(int biome) {
        switch (biome) {
            case Island.SKYFIELD: return DAY_AWAKE;
            case Island.GROVE: return GROVE_AWAKE;
            case Island.EMBER: return EMBER_AWAKE;
            case Island.NIGHT: return NIGHT_AWAKE;
            default: return DAWN_AWAKE;
        }
    }

    public static Atmosphere forBiome(int biome) {
        switch (biome) {
            case Island.SKYFIELD: return DAY;
            case Island.GROVE: return GROVE;
            case Island.EMBER: return EMBER;
            case Island.NIGHT: return NIGHT;
            default: return DAWN;
        }
    }

    public Atmosphere set(Atmosphere o) {
        Color[] mine = colors(), theirs = o.colors();
        for (int i = 0; i < mine.length; i++) mine[i].set(theirs[i]);
        fogDensity = o.fogDensity;
        stars = o.stars;
        sunDisc = o.sunDisc;
        aurora = o.aurora;
        bloom = o.bloom;
        return this;
    }

    public void setZero() {
        horizon.set(0f, 0f, 0f, 1f);
        mid.set(0f, 0f, 0f, 1f);
        zenith.set(0f, 0f, 0f, 1f);
        fogSun.set(0f, 0f, 0f, 1f);
        sun.set(0f, 0f, 0f, 1f);
        skyAmb.set(0f, 0f, 0f, 1f);
        groundAmb.set(0f, 0f, 0f, 1f);
        seaLight.set(0f, 0f, 0f, 1f);
        seaShadow.set(0f, 0f, 0f, 1f);
        cloudLight.set(0f, 0f, 0f, 1f);
        cloudShadow.set(0f, 0f, 0f, 1f);
        fogDensity = stars = sunDisc = aurora = bloom = 0f;
    }

    private static void acc(Color target, Color source, float w) {
        target.r += source.r * w;
        target.g += source.g * w;
        target.b += source.b * w;
    }

    /** this += o * w (без обмеження до 1 — сила сонця може бути більшою за одиницю). */
    public void addScaled(Atmosphere o, float w) {
        acc(horizon, o.horizon, w);
        acc(mid, o.mid, w);
        acc(zenith, o.zenith, w);
        acc(fogSun, o.fogSun, w);
        acc(sun, o.sun, w);
        acc(skyAmb, o.skyAmb, w);
        acc(groundAmb, o.groundAmb, w);
        acc(seaLight, o.seaLight, w);
        acc(seaShadow, o.seaShadow, w);
        acc(cloudLight, o.cloudLight, w);
        acc(cloudShadow, o.cloudShadow, w);
        fogDensity += o.fogDensity * w;
        stars += o.stars * w;
        sunDisc += o.sunDisc * w;
        aurora += o.aurora * w;
        bloom += o.bloom * w;
    }

    private static void mix(Color target, Color goal, float t) {
        target.r += (goal.r - target.r) * t;
        target.g += (goal.g - target.g) * t;
        target.b += (goal.b - target.b) * t;
    }

    /** Плавний перехід до цільової атмосфери. */
    public void lerp(Atmosphere o, float t) {
        mix(horizon, o.horizon, t);
        mix(mid, o.mid, t);
        mix(zenith, o.zenith, t);
        mix(fogSun, o.fogSun, t);
        mix(sun, o.sun, t);
        mix(skyAmb, o.skyAmb, t);
        mix(groundAmb, o.groundAmb, t);
        mix(seaLight, o.seaLight, t);
        mix(seaShadow, o.seaShadow, t);
        mix(cloudLight, o.cloudLight, t);
        mix(cloudShadow, o.cloudShadow, t);
        fogDensity += (o.fogDensity - fogDensity) * t;
        stars += (o.stars - stars) * t;
        sunDisc += (o.sunDisc - sunDisc) * t;
        aurora += (o.aurora - aurora) * t;
        bloom += (o.bloom - bloom) * t;
    }
}
