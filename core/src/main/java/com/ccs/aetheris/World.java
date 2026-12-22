package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;

import java.util.Random;

/**
 * Процедурний світ: п'ять великих країв із власним рельєфом, рослинністю, спорудами й атмосферою,
 * острови-перевали між ними, небесні острівці, кільця вітру, висхідні потоки, іскри та хмари.
 * Геометрія ріжеться на шматки (chunks) із трьома шарами деталізації: рельєф, об'єкти, дрібна трава.
 */
public final class World implements Disposable {
    public static final float SEA_Y = -130f;
    public static final float RING_RADIUS = 3.6f;
    /** Прапорці перешкод: на верхівці можна стояти / по боці можна лізти. */
    public static final int C_STAND = 1, C_CLIMB = 2;

    private static final int CHUNK = 12;
    private static final float GRID_CELL = 16f;

    public static final class Chunk {
        public Mesh terrain, props, detail;
        /** Шар цвіту, що виростає, коли край пробуджується; realm — номер краю або -1. */
        public Mesh bloom;
        public int realm = -1;
        public float x, y, z, radius;
    }

    public static final class Ring {
        public final Vector3 pos = new Vector3();
        public final Vector3 normal = new Vector3();
        public final Matrix4 transform = new Matrix4();
        public float cooldown;
        public float flash;
    }

    public static final class Updraft {
        public float x, z, y0, y1, radius;
    }

    public static final class Puff {
        public float bx, by, bz;
        public float x, y, z;
        public float rx, ry, rz;
        public float phase, alpha, dist;
        public boolean storm;
    }

    public static final class Spark {
        public final Vector3 pos = new Vector3();
        public final Vector3 home = new Vector3();
        public boolean taken;
        public float phase;
    }

    private static final class Palette {
        final Color grass, grassHi, patch, rock, rim, cliff, deep;

        Palette(Color grass, Color grassHi, Color patch, Color rock, Color rim, Color cliff, Color deep) {
            this.grass = grass;
            this.grassHi = grassHi;
            this.patch = patch;
            this.rock = rock;
            this.rim = rim;
            this.cliff = cliff;
            this.deep = deep;
        }
    }

    private static Color c(float r, float g, float b) {
        return new Color(r, g, b, 1f);
    }

    private static final Palette[] PALETTES = {
        // MEADOW
        new Palette(c(0.40f, 0.72f, 0.42f), c(0.66f, 0.82f, 0.42f), c(0.84f, 0.80f, 0.44f), c(0.60f, 0.56f, 0.60f), c(0.80f, 0.72f, 0.64f), c(0.58f, 0.45f, 0.50f), c(0.28f, 0.22f, 0.36f)),
        // SKYFIELD
        new Palette(c(0.36f, 0.70f, 0.42f), c(0.52f, 0.78f, 0.44f), c(0.66f, 0.82f, 0.50f), c(0.76f, 0.79f, 0.84f), c(0.82f, 0.83f, 0.82f), c(0.62f, 0.68f, 0.78f), c(0.30f, 0.36f, 0.52f)),
        // GROVE
        new Palette(c(0.16f, 0.40f, 0.36f), c(0.22f, 0.48f, 0.38f), c(0.24f, 0.30f, 0.26f), c(0.26f, 0.36f, 0.40f), c(0.30f, 0.42f, 0.44f), c(0.20f, 0.30f, 0.36f), c(0.08f, 0.14f, 0.20f)),
        // EMBER
        new Palette(c(0.92f, 0.72f, 0.46f), c(0.96f, 0.80f, 0.54f), c(0.86f, 0.60f, 0.40f), c(0.78f, 0.46f, 0.34f), c(0.90f, 0.70f, 0.50f), c(0.70f, 0.42f, 0.34f), c(0.36f, 0.20f, 0.26f)),
        // NIGHT
        new Palette(c(0.26f, 0.24f, 0.50f), c(0.36f, 0.30f, 0.62f), c(0.20f, 0.30f, 0.56f), c(0.22f, 0.20f, 0.40f), c(0.40f, 0.38f, 0.66f), c(0.24f, 0.20f, 0.42f), c(0.10f, 0.08f, 0.22f)),
    };

    private static final Color[][] LEAVES = {
        {c(0.34f, 0.64f, 0.38f), c(0.50f, 0.74f, 0.36f), c(0.78f, 0.78f, 0.34f)},
        {c(1.00f, 0.80f, 0.86f), c(1.00f, 0.94f, 0.95f), c(0.58f, 0.84f, 0.54f)},
        {c(0.16f, 0.46f, 0.46f), c(0.20f, 0.54f, 0.48f), c(0.13f, 0.40f, 0.44f)},
        {c(0.90f, 0.56f, 0.28f), c(0.80f, 0.42f, 0.26f), c(0.74f, 0.66f, 0.36f)},
        {c(0.46f, 0.40f, 0.72f), c(0.40f, 0.50f, 0.80f), c(0.60f, 0.44f, 0.80f)},
    };
    private static final Color[][] FLOWERS = {
        {c(1f, 0.92f, 0.50f), c(1f, 0.70f, 0.80f), c(1f, 1f, 0.94f)},
        {c(1f, 0.62f, 0.76f), c(1f, 0.90f, 0.40f), c(0.74f, 0.80f, 1f), c(1f, 1f, 1f)},
        {c(0.50f, 1f, 0.86f), c(0.70f, 0.90f, 1f), c(0.90f, 1f, 0.60f)},
        {c(1f, 0.56f, 0.30f), c(0.96f, 0.84f, 0.50f)},
        {c(0.50f, 0.90f, 1f), c(0.86f, 0.60f, 1f), c(0.60f, 0.70f, 1f)},
    };
    private static final Color[] SPIKES = {c(0.45f, 0.92f, 1f), c(0.86f, 0.56f, 1f), c(0.55f, 0.66f, 1f), c(1f, 0.62f, 0.86f)};
    private static final Color TRUNK = c(0.40f, 0.27f, 0.27f);
    private static final Color BARK = c(0.26f, 0.30f, 0.36f);
    private static final Color STONE = c(0.82f, 0.76f, 0.70f);
    private static final Color SANDSTONE = c(0.88f, 0.64f, 0.44f);
    private static final Color WHITE_STONE = c(0.82f, 0.84f, 0.88f);
    private static final Color STEM = c(0.80f, 0.84f, 0.78f);
    private static final Color VEIN = c(0.40f, 0.86f, 1f);

    // ------------------------------------------------------------------ дані світу
    /** Усі острови, по яких можна ходити; перші п'ять — великі краї. */
    public final Array<Island> islands = new Array<Island>();
    public final Array<Island> realms = new Array<Island>();
    public final Array<Chunk> chunks = new Array<Chunk>();
    public final Array<Vector3> crystalSites = new Array<Vector3>();
    public final Array<Spark> sparks = new Array<Spark>();
    public final Array<Ring> rings = new Array<Ring>();
    public final Array<Updraft> updrafts = new Array<Updraft>();
    public final Array<Puff> puffs = new Array<Puff>();
    /** Снопи світла в Імлистому лісі (x, y, z). */
    public final FloatArray shafts = new FloatArray();
    /** Ліхтарі країв (x, y, z, номер краю): загоряються, коли край пробуджено. */
    public final FloatArray lanterns = new FloatArray();
    /** Місця, де чекають загублені духи. */
    public final Array<Vector3> spirits = new Array<Vector3>();
    /** Вертикальні циліндри-перешкоди (x, z, радіус, низ, верх) та їхні прапорці. */
    public final FloatArray colliders = new FloatArray();
    public final IntArray colliderFlags = new IntArray();
    /** Просторова сітка перешкод без меж: Острів порталів лежить за кілька кілометрів від решти світу. */
    private final IntMap<IntArray> grid = new IntMap<IntArray>();
    public final Vector3 spawn = new Vector3();
    public final Vector3 portal = new Vector3();

    /** Острів порталів — стартове місце гри: арки з порталами режимів і плита з таблицею рекордів. */
    public static final int HUB_STORY = 0, HUB_SANDBOX = 1, HUB_EXIT = 2, HUB_LAND = 3;
    /** Велика земля — окрема величезна карта, що підвантажується довкола гравця. */
    public Land land;
    public Island hub;
    public final Vector3 hubSpawn = new Vector3();
    /** Центри дисків порталів та поворот арок (градуси довкола Y), індекси HUB_*. */
    public final Vector3[] hubPortal = {new Vector3(), new Vector3(), new Vector3(), new Vector3()};
    public final float[] hubPortalRot = new float[4];
    /** Основа плити рекордів і її поворот: лицьовий бік дивиться вздовж локальної осі +Z. */
    public final Vector3 hubBoard = new Vector3();
    public float hubBoardRot;
    /** Масштаб плити: її геометрія й текст задані в умовних одиницях і множаться на це число. */
    public static final float HUB_BOARD_SCALE = 1.35f;

    private final PerlinNoise noise;
    private final Random rng;
    private final Vector3 t1 = new Vector3(), t2 = new Vector3();
    private final Matrix4 mat = new Matrix4();
    private final Color col = new Color();
    private float px, py, pz;

    /** Робочий стан побудови одного острова: будівники шматків, затінення під об'єктами, зайняті місця. */
    private final class Build {
        final Island isl;
        final int side;
        final GeoBuilder[] terrain, props, detail, bloom;
        final float[] shade;
        final FloatArray reserved = new FloatArray();

        Build(Island isl) {
            this.isl = isl;
            side = (isl.n - 1 + CHUNK - 1) / CHUNK;
            terrain = new GeoBuilder[side * side];
            props = new GeoBuilder[side * side];
            detail = new GeoBuilder[side * side];
            bloom = new GeoBuilder[side * side];
            shade = new float[isl.n * isl.n];
            java.util.Arrays.fill(shade, 1f);
        }

        private int chunkOf(float x, float z) {
            int i = MathUtils.clamp((int) ((x - isl.originX) / isl.cell) / CHUNK, 0, side - 1);
            int j = MathUtils.clamp((int) ((z - isl.originZ) / isl.cell) / CHUNK, 0, side - 1);
            return j * side + i;
        }

        GeoBuilder terrainAt(int ci, int cj) {
            int k = cj * side + ci;
            if (terrain[k] == null) terrain[k] = new GeoBuilder(1 << 13);
            return terrain[k];
        }

        GeoBuilder propsAt(float x, float z) {
            int k = chunkOf(x, z);
            if (props[k] == null) props[k] = new GeoBuilder(1 << 11);
            return props[k];
        }

        GeoBuilder detailAt(float x, float z) {
            int k = chunkOf(x, z);
            if (detail[k] == null) detail[k] = new GeoBuilder(1 << 11);
            return detail[k];
        }

        GeoBuilder bloomAt(float x, float z) {
            int k = chunkOf(x, z);
            if (bloom[k] == null) bloom[k] = new GeoBuilder(1 << 11);
            return bloom[k];
        }

        /** Затемнює вершини рельєфу довкола точки — дешева "тінь" під деревом чи каменем. */
        void stamp(float x, float z, float radius, float amount) {
            int i0 = Math.max(0, (int) ((x - radius - isl.originX) / isl.cell));
            int i1 = Math.min(isl.n - 1, (int) ((x + radius - isl.originX) / isl.cell) + 1);
            int j0 = Math.max(0, (int) ((z - radius - isl.originZ) / isl.cell));
            int j1 = Math.min(isl.n - 1, (int) ((z + radius - isl.originZ) / isl.cell) + 1);
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    int v = j * isl.n + i;
                    float dx = isl.vx[v] - x, dz = isl.vz[v] - z;
                    float d = (float) Math.sqrt(dx * dx + dz * dz);
                    if (d < radius) shade[v] = Math.min(shade[v], 1f - amount * (1f - d / radius));
                }
            }
        }

        void reserve(float x, float z, float radius) {
            reserved.add(x, z, radius);
        }

        boolean free(float x, float z, float clearance) {
            for (int i = 0; i < reserved.size; i += 3) {
                float dx = x - reserved.get(i), dz = z - reserved.get(i + 1);
                float r = reserved.get(i + 2) + clearance;
                if (dx * dx + dz * dz < r * r) return false;
            }
            return true;
        }
    }

    public World(PerlinNoise noise, long seed) {
        this.noise = noise;
        this.rng = new Random(seed);

        // ---------------- п'ять країв: домашній у центрі, чотири довкола на різних висотах
        float[][] realmDefs = {
            {0f, 0f, 0f, 190f, Island.MEADOW},
            {0.35f, 610f, 46f, 176f, Island.SKYFIELD},
            {1.92f, 620f, -22f, 182f, Island.GROVE},
            {3.49f, 640f, 18f, 186f, Island.EMBER},
            {5.06f, 650f, 72f, 166f, Island.NIGHT},
        };
        for (int i = 0; i < realmDefs.length; i++) {
            float[] d = realmDefs[i];
            Island realm = new Island(noise, MathUtils.cos(d[0]) * d[1], d[2], MathUtils.sin(d[0]) * d[1],
                d[3], 0f, 55f + d[3] * 0.2f, 11.3f + i * 37.7f, (int) d[4], Island.REALM);
            realms.add(realm);
            islands.add(realm);
        }
        Island home = realms.first();

        // ---------------- небесні острівці над краями (на першому з пари — кристал)
        Array<Island> skyIsles = new Array<Island>();
        for (int i = 0; i < realms.size; i++) {
            Island realm = realms.get(i);
            for (int k = 0; k < 2; k++) {
                float a = rng.nextFloat() * MathUtils.PI2;
                float d = realm.radius * (0.28f + rng.nextFloat() * 0.3f);
                float x = realm.cx + MathUtils.cos(a) * d, z = realm.cz + MathUtils.sin(a) * d;
                float ground = realm.groundAt(x, z);
                if (ground == Float.NEGATIVE_INFINITY) ground = realm.cy;
                float radius = 20f + rng.nextFloat() * 7f;
                Island isle = new Island(noise, x, ground + (realm.biome == Island.GROVE ? 118f : 56f) + rng.nextFloat() * 28f, z, radius, 2.5f,
                    radius * 0.9f, 300f + i * 21.3f + k * 7.1f, realm.biome, Island.ISLE);
                skyIsles.add(isle);
                islands.add(isle);
            }
        }

        // ---------------- острівці-сходинки між домом і краями
        Array<Island> gapIsles = new Array<Island>();
        for (int i = 1; i < realms.size; i++) {
            Island realm = realms.get(i);
            t1.set(realm.cx - home.cx, 0f, realm.cz - home.cz);
            float dist = t1.len();
            t1.scl(1f / dist);
            float gap = dist - home.radius - realm.radius;
            for (int k = 0; k < 2; k++) {
                float along = home.radius + gap * (0.34f + k * 0.32f);
                float side = (rng.nextFloat() - 0.5f) * 50f;
                float radius = 9f + rng.nextFloat() * 5f;
                Island isle = new Island(noise, home.cx + t1.x * along - t1.z * side,
                    MathUtils.lerp(home.cy, realm.cy, 0.34f + k * 0.32f) + rng.nextFloat() * 8f,
                    home.cz + t1.z * along + t1.x * side,
                    radius, 1.4f, radius * 1.3f, 700f + i * 9.1f + k * 3.3f, k == 0 ? home.biome : realm.biome, Island.ISLE);
                gapIsles.add(isle);
                islands.add(isle);
            }
        }

        // ---------------- острови-перевали між сусідніми зовнішніми краями
        Array<Island> wayIsles = new Array<Island>();
        for (int i = 1; i < realms.size; i++) {
            Island a = realms.get(i), b = realms.get(i == realms.size - 1 ? 1 : i + 1);
            float radius = 38f + rng.nextFloat() * 8f;
            Island isle = new Island(noise, (a.cx + b.cx) * 0.54f, (a.cy + b.cy) * 0.5f + 8f, (a.cz + b.cz) * 0.54f,
                radius, 5f, radius * 0.9f, 900f + i * 13.7f, a.biome, Island.ISLE);
            wayIsles.add(isle);
            islands.add(isle);
        }

        // ---------------- геометрія та наповнення
        for (int i = 0; i < realms.size; i++) {
            Build b = new Build(realms.get(i));
            if (i == 0) {
                // місце появи гравця: рівна точка неподалік центру домашнього краю
                Vector3 s = findSite(home, false, 0f, 0.14f);
                spawn.set(s);
                b.reserve(s.x, s.z, 12f);
            }
            populateRealm(b);
            finish(b);
        }
        for (int i = 0; i < skyIsles.size; i++) {
            Build b = new Build(skyIsles.get(i));
            populateIsle(b, i % 2 == 0);
            finish(b);
        }
        for (Island isle : gapIsles) {
            Build b = new Build(isle);
            populateIsle(b, false);
            finish(b);
        }
        for (Island isle : wayIsles) {
            Build b = new Build(isle);
            populateIsle(b, false);
            finish(b);
        }
        portal.set(spawn.x, spawn.y + 70f, spawn.z);

        // ---------------- загублені духи: на острівцях і в далеких куточках країв
        for (int i = 1; i < skyIsles.size; i += 2) addSpirit(skyIsles.get(i), 3f, 0.5f);
        for (Island isle : wayIsles) addSpirit(isle, 6f, 0.6f);
        for (int i = 0; i < gapIsles.size; i += 2) addSpirit(gapIsles.get(i), 1f, 0.5f);
        for (Island realm : realms) {
            addSpirit(realm, realm.radius * 0.55f, 0.85f);
            addSpirit(realm, realm.radius * 0.25f, 0.5f);
        }

        // ---------------- висхідні потоки
        for (int i = 1; i < realms.size; i++) {
            Island realm = realms.get(i);
            float toRealm = MathUtils.atan2(realm.cz - home.cz, realm.cx - home.cx);
            addUpdraftAtRim(home, toRealm + 0.35f, 60f);
            addUpdraftAtRim(realm, toRealm + MathUtils.PI + 0.35f, 60f);
        }
        for (Island isle : skyIsles) {
            float a = rng.nextFloat() * MathUtils.PI2;
            float r = isle.radius + 8f;
            addUpdraft(isle.cx + MathUtils.cos(a) * r, isle.cz + MathUtils.sin(a) * r, isle.cy - 75f, isle.cy + 26f, 7f);
        }
        for (Island isle : wayIsles) addUpdraftAtRim(isle, rng.nextFloat() * MathUtils.PI2, 50f);
        for (Island realm : realms) {
            for (int k = 0; k < 2; k++) {
                Vector3 s = findSite(realm, true, realm.radius * 0.2f, 0.6f);
                addUpdraft(s.x, s.z, s.y, s.y + 70f, 7f);
            }
        }

        // ---------------- кільця вітру: дім <-> краї, краї <-> перевали, прогулянкові траси над краями
        for (int i = 1; i < realms.size; i++) addChainBetween(home, realms.get(i));
        for (int i = 1; i < realms.size; i++) {
            Island a = realms.get(i), b = realms.get(i == realms.size - 1 ? 1 : i + 1);
            Island way = wayIsles.get(i - 1);
            addChainBetween(a, way);
            addChainBetween(way, b);
        }
        for (Island realm : realms) {
            for (int k = 0; k < 2; k++) {
                Vector3 from = new Vector3(findSite(realm, true, 20f, 0.7f));
                Vector3 to = new Vector3(findSite(realm, false, 20f, 0.7f));
                if (from.dst(to) < 70f) continue;
                from.y += 16f;
                to.y += 12f;
                addChain(from, to, 26f, 14f);
            }
        }

        // ---------------- хмари
        for (Island realm : realms) {
            for (int k = 0; k < 9; k++) {
                float a = rng.nextFloat() * MathUtils.PI2;
                float d = realm.radius * (0.2f + rng.nextFloat() * 1.1f);
                float x = realm.cx + MathUtils.cos(a) * d, z = realm.cz + MathUtils.sin(a) * d;
                float y = realm.cy + 55f + rng.nextFloat() * 70f;
                addCloud(x, y, z, 9f + rng.nextFloat() * 8f, false);
                if (k < 5) addSpark(x, y, z);
            }
            // вали хмар довкола краю — суша ніби підноситься з хмарного моря
            for (int k = 0; k < 5; k++) {
                float a = k / 5f * MathUtils.PI2 + rng.nextFloat() * 0.8f;
                float d = realm.radius * 1.05f + 50f + rng.nextFloat() * 70f;
                addCloud(realm.cx + MathUtils.cos(a) * d, realm.cy - 40f + rng.nextFloat() * 50f,
                    realm.cz + MathUtils.sin(a) * d, 34f + rng.nextFloat() * 22f, false);
            }
        }
        for (int i = 0; i < 16; i++) {
            float a = rng.nextFloat() * MathUtils.PI2;
            float d = 250f + rng.nextFloat() * 520f;
            addCloud(MathUtils.cos(a) * d, rng.nextFloat() * 110f, MathUtils.sin(a) * d, 10f + rng.nextFloat() * 9f, false);
        }
        for (int i = 0; i < 8; i++) {
            float a = realmDefs[1 + i % 4][0] + MathUtils.PI / 4f + (i < 4 ? -0.28f : 0.28f) + (rng.nextFloat() - 0.5f) * 0.1f;
            float d = 290f + rng.nextFloat() * 110f;
            addCloud(MathUtils.cos(a) * d, 10f + rng.nextFloat() * 60f, MathUtils.sin(a) * d, 15f, true);
        }
        for (int i = 0; i < 4; i++) {
            float a = i * 1.9f + 0.6f;
            addCloud(spawn.x + MathUtils.cos(a) * 20f, spawn.y + 18f + i * 13f, spawn.z + MathUtils.sin(a) * 20f, 7f, false);
        }

        // ---------------- далекі острови на горизонті (лише декорація)
        for (int i = 0; i < 9; i++) {
            float a = i / 9f * MathUtils.PI2 + rng.nextFloat() * 0.4f;
            float d = 1500f + rng.nextFloat() * 500f;
            float radius = 150f + rng.nextFloat() * 130f;
            Island far = new Island(noise, MathUtils.cos(a) * d, -60f + rng.nextFloat() * 220f, MathUtils.sin(a) * d,
                radius, 0f, radius * 0.9f, 500f + i * 31f, rng.nextInt(5), Island.BACKDROP);
            finish(new Build(far));
        }

        buildHub();
        buildLand();
        buildColliderGrid();
        // хвіст масивів перешкод — тимчасовий буфер Великої землі: її перешкоди обчислюються на льоту
        int scratchBase = colliderFlags.size;
        for (int i = 0; i < Land.SCRATCH; i++) addCollider(0f, 0f, 0f, 0f, 0f, 0);
        land.attachScratch(colliders, colliderFlags, scratchBase);
    }

    /** Велика земля лежить ще далі за Острів порталів; до світу додаються лише її потоки та хмари. */
    private void buildLand() {
        land = new Land(noise, 9000f, 0f, 9000f);
        for (int i = 0; i < land.updrafts.size; i += 4) {
            addUpdraft(land.updrafts.get(i), land.updrafts.get(i + 1), land.updrafts.get(i + 2), land.updrafts.get(i + 3), 9f);
        }
        Random random = new Random(555);
        for (int i = 0; i < 44; i++) {
            float x = land.cx + (random.nextFloat() - 0.5f) * 2f * (Land.HALF - 500f);
            float z = land.cz + (random.nextFloat() - 0.5f) * 2f * (Land.HALF - 500f);
            float y = land.heightRaw(x, z) + 160f + random.nextFloat() * 260f;
            addCloud(x, y, z, 16f + random.nextFloat() * 16f, false);
        }
    }

    /**
     * Острів порталів стоїть далеко за небокраєм. Він генерується останнім, тож не зсуває послідовність
     * випадкових чисел решти світу (номери іскор і духів у збереженнях лишаються тими самими).
     */
    private void buildHub() {
        // за небокраєм: майже дев'ять кілометрів від країв, утричі далі за межу видимості — звідси їх не видно зовсім
        hub = new Island(noise, -4200f, 150f, -7600f, 50f, 1.0f, 34f, 1234.5f, Island.MEADOW, Island.ISLE);
        islands.add(hub);
        Build b = new Build(hub);
        hubSpawn.set(hub.cx, hub.groundAt(hub.cx, hub.cz), hub.cz);
        b.reserve(hub.cx, hub.cz, 8f);

        // гравець з'являється обличчям до +Z: плита рекордів прямо, портали гри — обабіч неї в полі зору, вихід — позаду
        // (звичайна гра, пісочниця, вихід, Велика земля) — віялом перед гравцем
        float[] angles = {55f, 125f, 160f, 20f};
        for (int k = 0; k < angles.length; k++) {
            float a = angles[k] * MathUtils.degreesToRadians;
            float x = hub.cx + MathUtils.cos(a) * 21f, z = hub.cz + MathUtils.sin(a) * 21f;
            float ground = hub.groundAt(x, z);
            if (ground == Float.NEGATIVE_INFINITY) ground = hubSpawn.y;
            // арка розвернута отвором до центру острова
            float rot = MathUtils.atan2(hub.cx - x, hub.cz - z) * MathUtils.radiansToDegrees;
            arch(b, x, ground, z, rot, 1.5f, WHITE_STONE);
            hubPortal[k].set(x, ground + 3.3f, z);
            hubPortalRot[k] = rot;
            b.reserve(x, z, 7f);
            // стежка від центру до арки лишається вільною від дерев і каміння
            b.reserve(hub.cx + MathUtils.cos(a) * 12f, hub.cz + MathUtils.sin(a) * 12f, 5f);
        }

        float ba = 90f * MathUtils.degreesToRadians;
        float bx = hub.cx + MathUtils.cos(ba) * 29f, bz = hub.cz + MathUtils.sin(ba) * 29f;
        float by = hub.groundAt(bx, bz);
        if (by == Float.NEGATIVE_INFINITY) by = hubSpawn.y;
        hubBoard.set(bx, by - 0.3f, bz);
        hubBoardRot = MathUtils.atan2(hub.cx - bx, hub.cz - bz) * MathUtils.radiansToDegrees;
        GeoBuilder g = b.propsAt(bx, bz);
        Color slate = c(0.20f, 0.19f, 0.31f);
        float bs = HUB_BOARD_SCALE;
        g.setTransform(mat.setToTranslation(hubBoard).rotate(Vector3.Y, hubBoardRot).scale(bs, bs, bs));
        g.box(0f, 0.3f, 0f, 6.1f, 0.4f, 1.0f, STONE);
        g.box(0f, 3.7f, 0f, 5.6f, 3.0f, 0.32f, slate);
        g.box(0f, 6.9f, 0f, 5.9f, 0.22f, 0.5f, STONE);
        g.frustum(-5.9f, 0.6f, 0f, 0.45f, 0.38f, 6.4f, 6, STONE, true);
        g.frustum(5.9f, 0.6f, 0f, 0.45f, 0.38f, 6.4f, 6, STONE, true);
        g.clearTransform();
        float cos = MathUtils.cosDeg(hubBoardRot), sin = MathUtils.sinDeg(hubBoardRot);
        for (int k = -3; k <= 3; k++) {
            float off = k * 1.9f * bs;
            addCollider(bx + cos * off, bz - sin * off, 1.05f * bs, by - 0.3f, by - 0.3f + 7.1f * bs, C_STAND | C_CLIMB);
        }
        b.reserve(bx, bz, 11f);
        b.reserve(hub.cx, hub.cz + 12f, 6f);
        b.reserve(hub.cx, hub.cz + 21f, 7f);

        for (int i = 0; i < 9; i++) {
            if (!pick(b, 3f, 1.2f, 2.5f)) continue;
            tree(b, px, py, pz, 0.8f + rng.nextFloat() * 0.5f, LEAVES[Island.MEADOW], false);
        }
        for (int i = 0; i < 7; i++) {
            if (!pick(b, 2f, 2.5f, 1.5f)) continue;
            rock(b, px, py, pz, 0.5f + rng.nextFloat() * 0.9f, PALETTES[Island.MEADOW].rock);
        }
        Color tuftColor = new Color(PALETTES[Island.MEADOW].grassHi).lerp(Color.WHITE, 0.12f);
        Color[] flowers = FLOWERS[Island.MEADOW];
        for (int i = 0; i < 640; i++) {
            if (!pick(b, 1f, 1.5f, 0.3f)) continue;
            if (i % 3 == 0) flower(b, px, py, pz, flowers[rng.nextInt(flowers.length)], false);
            else tuft(b, px, py, pz, tuftColor, 1f);
        }
        finish(b);

        // щоб було де політати ще до вибору режиму: висхідний потік, коло кілець вітру і кілька хмар
        addUpdraft(hub.cx + 58f, hub.cz + 6f, hub.cy - 60f, hub.cy + 55f, 7.5f);
        Quaternion q = new Quaternion();
        for (int k = 0; k < 10; k++) {
            float a = k / 10f * MathUtils.PI2;
            Ring ring = new Ring();
            ring.pos.set(hub.cx + MathUtils.cos(a) * 74f, hub.cy + 20f + MathUtils.sin(a * 2f) * 7f, hub.cz + MathUtils.sin(a) * 74f);
            ring.normal.set(-MathUtils.sin(a), 0f, MathUtils.cos(a));
            q.setFromCross(Vector3.Z, ring.normal);
            float s = RING_RADIUS / 0.86f;
            ring.transform.set(ring.pos, q, t2.set(s, s, s));
            rings.add(ring);
        }
        for (int i = 0; i < 4; i++) {
            float a = i * 1.7f + 0.4f;
            addCloud(hub.cx + MathUtils.cos(a) * 92f, hub.cy + 12f + i * 9f, hub.cz + MathUtils.sin(a) * 92f, 9f, false);
        }
    }

    // ================================================================== ЗАПИТИ

    private static int cellKey(int i, int j) {
        return (i & 0xFFFF) | (j << 16);
    }

    /** Список перешкод у клітинці просторової сітки (або null). Перешкода записана в усі клітинки, які зачіпає. */
    public IntArray collidersNear(float x, float z) {
        if (land != null && land.contains(x, z)) return land.collidersNear(x, z);
        return grid.get(cellKey((int) Math.floor(x / GRID_CELL), (int) Math.floor(z / GRID_CELL)));
    }

    private void buildColliderGrid() {
        for (int k = 0; k < colliderFlags.size; k++) {
            float x = colliders.get(k * 5), z = colliders.get(k * 5 + 1), r = colliders.get(k * 5 + 2) + 1f;
            int i0 = (int) Math.floor((x - r) / GRID_CELL), i1 = (int) Math.floor((x + r) / GRID_CELL);
            int j0 = (int) Math.floor((z - r) / GRID_CELL), j1 = (int) Math.floor((z + r) / GRID_CELL);
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    int key = cellKey(i, j);
                    IntArray cell = grid.get(key);
                    if (cell == null) {
                        cell = new IntArray(8);
                        grid.put(key, cell);
                    }
                    cell.add(k);
                }
            }
        }
    }

    private void addCollider(float x, float z, float radius, float y0, float y1, int flags) {
        colliders.add(x, z, radius);
        colliders.add(y0, y1);
        colliderFlags.add(flags);
    }

    // ================================================================== РОЗМІЩЕННЯ

    /**
     * Пошук місця на острові: найвища (highest) або найрівніша точка на відстані від центру
     * в межах [minCenter, maxFrac * radius].
     */
    private Vector3 findSite(Island isl, boolean highest, float minCenter, float maxFrac) {
        Vector3 best = new Vector3(isl.cx, isl.groundAt(isl.cx, isl.cz), isl.cz);
        if (best.y == Float.NEGATIVE_INFINITY) best.y = isl.cy;
        float bestScore = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 140; i++) {
            float a = rng.nextFloat() * MathUtils.PI2;
            float r = minCenter + rng.nextFloat() * Math.max(1f, isl.radius * maxFrac - minCenter);
            float x = isl.cx + MathUtils.cos(a) * r;
            float z = isl.cz + MathUtils.sin(a) * r;
            if (isl.mask(x, z) * isl.radius < Math.min(12f, isl.radius * 0.25f)) continue;
            if (!isl.sample(x, z)) continue;
            float y = isl.sTop;
            float slope = isl.slopeAt(x, z);
            float score = (highest ? y : 0f) - slope * (highest ? 6f : 10f);
            if (score > bestScore) {
                bestScore = score;
                best.set(x, y, z);
            }
        }
        return best;
    }

    /** Випадкова придатна точка на острові; результат у px, py, pz. */
    private boolean pick(Build b, float minCoast, float maxSlope, float clearance) {
        Island isl = b.isl;
        for (int attempt = 0; attempt < 5; attempt++) {
            float a = rng.nextFloat() * MathUtils.PI2;
            float r = isl.radius * (float) Math.sqrt(rng.nextFloat());
            float x = isl.cx + MathUtils.cos(a) * r;
            float z = isl.cz + MathUtils.sin(a) * r;
            if (isl.mask(x, z) * isl.radius < minCoast) continue;
            if (!isl.sample(x, z)) continue;
            float y = isl.sTop;
            if (isl.slopeAt(x, z) > maxSlope) continue;
            if (!b.free(x, z, clearance)) continue;
            px = x;
            py = y;
            pz = z;
            return true;
        }
        return false;
    }

    private void addSpark(float x, float y, float z) {
        Spark spark = new Spark();
        spark.pos.set(x, y, z);
        spark.home.set(x, y, z);
        spark.phase = rng.nextFloat() * MathUtils.PI2;
        sparks.add(spark);
    }

    private void sparkCircle(Island isl, float x, float z, float radius, int count) {
        for (int k = 0; k < count; k++) {
            float a = k / (float) count * MathUtils.PI2;
            float sx = x + MathUtils.cos(a) * radius, sz = z + MathUtils.sin(a) * radius;
            float ground = isl.groundAt(sx, sz);
            if (ground != Float.NEGATIVE_INFINITY) addSpark(sx, ground + 1.5f, sz);
        }
    }

    private void addUpdraft(float x, float z, float y0, float y1, float radius) {
        Updraft u = new Updraft();
        u.x = x;
        u.z = z;
        u.y0 = Math.max(y0, SEA_Y + 4f);
        u.y1 = y1;
        u.radius = radius;
        updrafts.add(u);
    }

    private void addUpdraftAtRim(Island isl, float angle, float above) {
        float r = isl.radiusAt(angle) + 10f;
        addUpdraft(isl.cx + MathUtils.cos(angle) * r, isl.cz + MathUtils.sin(angle) * r, isl.cy - 90f, isl.cy + above, 7.5f);
    }

    private void addChainBetween(Island from, Island to) {
        t1.set(to.cx - from.cx, 0f, to.cz - from.cz).nor();
        float a = MathUtils.atan2(t1.z, t1.x);
        float startR = from.radiusAt(a) + 10f;
        float endR = to.radiusAt(a + MathUtils.PI) + 10f;
        Vector3 start = new Vector3(from.cx + t1.x * startR, from.cy + 10f, from.cz + t1.z * startR);
        Vector3 end = new Vector3(to.cx - t1.x * endR, to.cy + 12f, to.cz - t1.z * endR);
        addChain(start, end, 25f, 10f);
    }

    private void addChain(Vector3 start, Vector3 end, float spacing, float arc) {
        int count = Math.max(3, Math.round(start.dst(end) / spacing));
        Quaternion q = new Quaternion();
        for (int k = 0; k < count; k++) {
            float t = (k + 0.5f) / count;
            Ring ring = new Ring();
            ring.pos.set(start).lerp(end, t);
            ring.pos.y += MathUtils.sin(t * MathUtils.PI) * arc;
            float tn = t + 0.03f;
            t2.set(start).lerp(end, tn);
            t2.y += MathUtils.sin(tn * MathUtils.PI) * arc;
            ring.normal.set(t2).sub(ring.pos).nor();
            q.setFromCross(Vector3.Z, ring.normal);
            float s = RING_RADIUS / 0.86f;
            ring.transform.set(ring.pos, q, t2.set(s, s, s));
            rings.add(ring);
            if (k % 2 == 1) {
                Ring prev = rings.get(rings.size - 2);
                addSpark((prev.pos.x + ring.pos.x) * 0.5f, (prev.pos.y + ring.pos.y) * 0.5f, (prev.pos.z + ring.pos.z) * 0.5f);
            }
        }
    }

    private void addCloud(float cx, float cy, float cz, float size, boolean storm) {
        int count = 5 + rng.nextInt(3);
        float phase = rng.nextFloat() * MathUtils.PI2;
        for (int i = 0; i < count; i++) {
            Puff p = new Puff();
            p.bx = cx + (rng.nextFloat() - 0.5f) * size * 2.2f;
            p.by = Math.max(SEA_Y + 6f, cy + (rng.nextFloat() - 0.5f) * size * 0.45f);
            p.bz = cz + (rng.nextFloat() - 0.5f) * size * 1.4f;
            p.rx = size * (0.6f + rng.nextFloat() * 0.5f);
            p.ry = p.rx * (0.5f + rng.nextFloat() * 0.15f);
            p.rz = p.rx * (0.75f + rng.nextFloat() * 0.2f);
            p.phase = phase;
            p.alpha = storm ? 0.85f : 0.55f + rng.nextFloat() * 0.2f;
            p.storm = storm;
            p.x = p.bx;
            p.y = p.by;
            p.z = p.bz;
            puffs.add(p);
        }
    }

    // ================================================================== НАПОВНЕННЯ КРАЇВ

    private void populateRealm(Build b) {
        Island isl = b.isl;
        int biome = isl.biome;
        Color[] leaves = LEAVES[biome];
        Color[] flowers = FLOWERS[biome];
        Palette pal = PALETTES[biome];

        // ---- головна споруда краю з кристалом
        switch (biome) {
            case Island.SKYFIELD: {
                Vector3 s = findSite(isl, true, 30f, 0.6f);
                b.reserve(s.x, s.z, 12f);
                tower(b, s);
                break;
            }
            case Island.GROVE: {
                Vector3 s = findSite(isl, false, 20f, 0.4f);
                b.reserve(s.x, s.z, 14f);
                giantTree(b, s.x, s.y, s.z, 5.2f, 62f, true);
                break;
            }
            case Island.EMBER: {
                Vector3 s = new Vector3(isl.cx, isl.groundAt(isl.cx, isl.cz), isl.cz);
                b.reserve(s.x, s.z, 30f);
                ziggurat(b, s);
                break;
            }
            case Island.NIGHT: {
                Vector3 s = new Vector3(isl.cx, isl.groundAt(isl.cx, isl.cz), isl.cz);
                b.reserve(s.x, s.z, 26f);
                crater(b, s);
                break;
            }
            default: {
                Vector3 s = findSite(isl, true, 40f, 0.7f);
                b.reserve(s.x, s.z, 12f);
                stoneCircle(b, s);
                break;
            }
        }

        // ---- дерева: гаями, а між ними — відкриті поля
        int treeTries = biome == Island.MEADOW ? 900 : biome == Island.SKYFIELD ? 420 : biome == Island.GROVE ? 1100
            : biome == Island.EMBER ? 160 : 0;
        float threshold = biome == Island.GROVE ? -0.15f : biome == Island.EMBER ? -0.4f : 0.12f;
        for (int i = 0; i < treeTries; i++) {
            if (!pick(b, 8f, 1.0f, 2f)) continue;
            if (noise.noise(px * 0.012f + isl.seed * 3f, pz * 0.012f - isl.seed) < threshold) continue;
            tree(b, px, py, pz, 0.85f + rng.nextFloat() * 0.8f, leaves, biome == Island.GROVE);
        }
        if (biome == Island.GROVE) {
            for (int i = 0; i < 46; i++) {
                if (!pick(b, 22f, 1.4f, 9f)) continue;
                b.reserve(px, pz, 6f);
                giantTree(b, px, py, pz, 3.4f + rng.nextFloat() * 1.8f, 55f + rng.nextFloat() * 30f, false);
                if (i % 2 == 0) shafts.add(px + 9f, py, pz + 6f);
            }
            for (int i = 0; i < 44; i++) {
                if (!pick(b, 10f, 1.0f, 3f)) continue;
                mushroom(b, px, py, pz, 0.8f + rng.nextFloat() * 0.9f, flowers[rng.nextInt(flowers.length)]);
            }
        }

        // ---- каміння
        int rocks = biome == Island.EMBER ? 120 : biome == Island.NIGHT ? 100 : 70;
        for (int i = 0; i < rocks; i++) {
            if (!pick(b, 4f, 2.6f, 1.5f)) continue;
            rock(b, px, py, pz, 0.6f + rng.nextFloat() * 1.5f, biome == Island.SKYFIELD ? WHITE_STONE : pal.rock);
        }
        if (biome == Island.SKYFIELD) {
            for (int i = 0; i < 46; i++) {
                if (!pick(b, 12f, 1.6f, 6f)) continue;
                b.reserve(px, pz, 5f);
                rock(b, px, py, pz, 2.6f + rng.nextFloat() * 3.6f, WHITE_STONE);
            }
            for (int i = 0; i < 7; i++) {
                if (!pick(b, 16f, 0.7f, 6f)) continue;
                b.reserve(px, pz, 6f);
                arch(b, px, py, pz, rng.nextFloat() * 360f, 1.5f, WHITE_STONE);
            }
        }

        // ---- руїни
        if (biome == Island.EMBER) {
            for (int i = 0; i < 70; i++) {
                if (!pick(b, 10f, 0.9f, 3f)) continue;
                pillar(b, px, py, pz, SANDSTONE);
            }
            for (int i = 0; i < 16; i++) {
                if (!pick(b, 14f, 0.7f, 6f)) continue;
                b.reserve(px, pz, 5f);
                arch(b, px, py, pz, rng.nextFloat() * 360f, 1f + rng.nextFloat() * 0.6f, SANDSTONE);
            }
            for (int i = 0; i < 22; i++) {
                if (!pick(b, 12f, 0.7f, 5f)) continue;
                b.reserve(px, pz, 4f);
                ruinWall(b, px, py, pz, rng.nextFloat() * 360f);
            }
        }

        // ---- кристалічні шпилі Зоряних скель
        if (biome == Island.NIGHT) {
            for (int i = 0; i < 240; i++) {
                if (!pick(b, 6f, 2.2f, 1.5f)) continue;
                spike(b, px, py, pz, 0.6f + rng.nextFloat() * 1.5f);
            }
            for (int i = 0; i < 16; i++) {
                if (!pick(b, 20f, 2.2f, 8f)) continue;
                b.reserve(px, pz, 6f);
                spire(b, px, py, pz, 3f + rng.nextFloat() * 2.4f, 24f + rng.nextFloat() * 30f);
            }
            for (int i = 0; i < 40; i++) {
                if (!pick(b, 10f, 3f, 0f)) continue;
                GeoBuilder g = b.propsAt(px, pz);
                g.setGlow(0.5f);
                float s = 0.5f + rng.nextFloat() * 1.2f;
                g.blob(px, py + 3f + rng.nextFloat() * 9f, pz, s, s * 1.6f, s, 0.35f, SPIKES[rng.nextInt(SPIKES.length)], rng.nextFloat() * 100f);
                g.setGlow(0f);
            }
        }

        // ---- дрібна рослинність: квіти плямами, трава всюди
        int flowerCount = biome == Island.SKYFIELD ? 2200 : biome == Island.MEADOW ? 1900 : biome == Island.EMBER ? 260
            : biome == Island.GROVE ? 700 : 1200;
        boolean glowing = biome == Island.GROVE || biome == Island.NIGHT;
        for (int i = 0; i < flowerCount; i++) {
            if (!pick(b, 3f, 1.3f, 0.5f)) continue;
            if (biome <= Island.SKYFIELD && noise.noise(px * 0.02f - isl.seed, pz * 0.02f + isl.seed * 2f) < -0.05f) continue;
            flower(b, px, py, pz, flowers[rng.nextInt(flowers.length)], glowing);
        }
        int tufts = biome == Island.EMBER ? 1500 : biome == Island.NIGHT ? 1800 : 3000;
        Color tuftColor = new Color(pal.grassHi).lerp(Color.WHITE, 0.12f);
        for (int i = 0; i < tufts; i++) {
            if (!pick(b, 2f, 1.5f, 0.3f)) continue;
            tuft(b, px, py, pz, tuftColor, biome == Island.GROVE ? 1.5f : 1f);
        }

        // ---- ліхтарі: стоять темні, доки край не пробудиться
        int realmIndex = realms.indexOf(isl, true);
        for (int i = 0; i < 28; i++) {
            if (!pick(b, 8f, 1.0f, 2.5f)) continue;
            b.reserve(px, pz, 1.5f);
            lantern(b, px, py, pz, realmIndex);
        }
        // ---- цвіт пробудження: окремий шар, що виростає із землі, коли в краї знайдено кристали
        for (int i = 0; i < 2600; i++) {
            if (!pick(b, 3f, 1.4f, 0.4f)) continue;
            bloom(b, px, py, pz, flowers[rng.nextInt(flowers.length)]);
        }

        // ---- іскри: кола на галявинах
        for (int i = 0; i < 8; i++) {
            if (!pick(b, 14f, 1.2f, 4f)) continue;
            sparkCircle(isl, px, pz, 4.5f, 5);
        }
    }

    private void populateIsle(Build b, boolean crystal) {
        Island isl = b.isl;
        int biome = isl.biome;
        boolean glowing = biome == Island.GROVE || biome == Island.NIGHT;
        Vector3 site = findSite(isl, true, 0f, 0.4f);
        b.reserve(site.x, site.z, 5f);
        pedestal(b, site, biome == Island.EMBER ? SANDSTONE : biome == Island.SKYFIELD ? WHITE_STONE : STONE);
        if (crystal) {
            crystalSites.add(new Vector3(site.x, site.y + 3.1f, site.z));
        } else {
            sparkCircle(isl, site.x, site.z, 3.2f, 4);
        }
        int count = Math.round(isl.radius * 0.35f);
        for (int i = 0; i < count; i++) {
            if (!pick(b, 2.5f, 1.2f, 2f)) continue;
            switch (biome) {
                case Island.EMBER:
                    pillar(b, px, py, pz, SANDSTONE);
                    break;
                case Island.NIGHT:
                    spike(b, px, py, pz, 0.6f + rng.nextFloat() * 1.2f);
                    break;
                default:
                    tree(b, px, py, pz, 0.7f + rng.nextFloat() * 0.5f, LEAVES[biome], biome == Island.GROVE);
                    break;
            }
        }
        for (int i = 0; i < count; i++) {
            if (!pick(b, 1.5f, 2.5f, 1f)) continue;
            rock(b, px, py, pz, 0.5f + rng.nextFloat() * 0.9f, PALETTES[biome].rock);
        }
        Color tuftColor = new Color(PALETTES[biome].grassHi).lerp(Color.WHITE, 0.12f);
        int small = Math.round(isl.radius * isl.radius * 0.12f);
        for (int i = 0; i < small; i++) {
            if (!pick(b, 1f, 1.5f, 0.3f)) continue;
            if (i % 3 == 0) flower(b, px, py, pz, FLOWERS[biome][rng.nextInt(FLOWERS[biome].length)], glowing);
            else tuft(b, px, py, pz, tuftColor, 1f);
        }
        // уламки скель довкола острівця
        int chunksCount = 3 + rng.nextInt(4);
        for (int i = 0; i < chunksCount; i++) {
            float a = rng.nextFloat() * MathUtils.PI2;
            float r = isl.radius * (1.0f + rng.nextFloat() * 0.3f);
            float s = 1f + rng.nextFloat() * 2.2f;
            float x = isl.cx + MathUtils.cos(a) * r, z = isl.cz + MathUtils.sin(a) * r;
            b.propsAt(x, z).blob(x, isl.cy - 4f - rng.nextFloat() * isl.depth * 0.6f, z,
                s, s * (0.8f + rng.nextFloat() * 0.8f), s, 0.3f, PALETTES[biome].cliff, rng.nextFloat() * 100f);
        }
    }

    // ================================================================== ОБ'ЄКТИ

    private void tree(Build b, float x, float y, float z, float s, Color[] leaves, boolean pine) {
        GeoBuilder g = b.propsAt(x, z);
        float base = y - 0.3f;
        float seed = rng.nextFloat() * 100f;
        if (pine) {
            g.setSway(base + 1f, 0.14f);
            g.frustum(x, base, z, 0.26f * s, 0.2f * s, 1.6f * s, 5, TRUNK, false);
            for (int k = 0; k < 3; k++) {
                float cy = base + (1.2f + k * 1.35f) * s;
                float r = (1.55f - k * 0.38f) * s;
                Color leaf = leaves[rng.nextInt(leaves.length)];
                g.frustum(x, cy, z, r, 0f, 2.1f * s, 7, leaf, false);
                g.fan(x, cy, z, r, 7, leaf, true);
            }
            g.setSway(0f, 0f);
            addCollider(x, z, 0.36f * s, base, base + 1.4f * s, 0);
            addCollider(x, z, 1.05f * s, base + 1.3f * s, base + 5.2f * s, 0);
        } else {
            float th = 2.5f * s;
            float a = rng.nextFloat() * MathUtils.PI2;
            g.setSway(base + 1f, 0.2f);
            g.frustum(x, base, z, 0.32f * s, 0.18f * s, th + 0.4f, 5, TRUNK, false);
            g.blob(x, base + th + 1.2f * s, z, 1.9f * s, 1.6f * s, 1.9f * s, 0.22f, leaves[rng.nextInt(leaves.length)], seed);
            g.blob(x + MathUtils.cos(a) * s, base + th + 0.4f * s, z + MathUtils.sin(a) * s,
                1.25f * s, 1.05f * s, 1.25f * s, 0.22f, leaves[rng.nextInt(leaves.length)], seed + 1f);
            g.setSway(0f, 0f);
            addCollider(x, z, 0.42f * s, base, base + th + 0.4f, 0);
            // на кроні можна стояти: прилетів згори — сідай
            addCollider(x, z, 1.5f * s, base + th + 0.1f * s, base + th + 2.5f * s, C_STAND);
        }
        b.stamp(x, z, 3.2f * s, 0.3f);
    }

    private void rock(Build b, float x, float y, float z, float s, Color color) {
        b.propsAt(x, z).blob(x, y + 0.25f * s, z, 1.2f * s, 0.85f * s, 1.0f * s, 0.3f, color, rng.nextFloat() * 100f);
        addCollider(x, z, 0.95f * s, y - 0.6f, y + 0.95f * s, C_STAND | C_CLIMB);
        b.stamp(x, z, 1.9f * s, 0.25f);
    }

    private void pillar(Build b, float x, float y, float z, Color stone) {
        GeoBuilder g = b.propsAt(x, z);
        boolean broken = rng.nextFloat() < 0.45f;
        float h = broken ? 2f + rng.nextFloat() * 3f : 5.5f + rng.nextFloat() * 3.5f;
        g.box(x, y + 0.15f, z, 0.95f, 0.3f, 0.95f, stone);
        g.frustum(x, y + 0.45f, z, 0.62f, 0.54f, h, 6, stone, true);
        float topY = y + 0.45f + h;
        if (!broken) {
            g.box(x, topY + 0.2f, z, 0.85f, 0.2f, 0.85f, stone);
            topY += 0.4f;
        }
        addCollider(x, z, 0.82f, y - 0.3f, topY, C_STAND | C_CLIMB);
        b.stamp(x, z, 2.2f, 0.25f);
    }

    private void arch(Build b, float x, float y, float z, float rot, float s, Color stone) {
        GeoBuilder g = b.propsAt(x, z);
        g.setTransform(mat.setToTranslation(x, y - 0.3f, z).rotate(Vector3.Y, rot));
        g.frustum(-2.7f * s, 0f, 0f, 0.7f * s, 0.6f * s, 6.2f * s, 6, stone, true);
        g.frustum(2.7f * s, 0f, 0f, 0.7f * s, 0.6f * s, 6.2f * s, 6, stone, true);
        g.box(0f, 6.65f * s, 0f, 3.7f * s, 0.45f * s, 0.9f * s, stone);
        g.box(0f, 7.3f * s, 0f, 2.6f * s, 0.2f * s, 0.7f * s, stone);
        g.clearTransform();
        float ac = MathUtils.cosDeg(rot) * 2.7f * s, as = MathUtils.sinDeg(rot) * 2.7f * s;
        float lintelTop = y - 0.3f + 7.1f * s;
        addCollider(x + ac, z - as, 0.85f * s, y - 0.3f, lintelTop, C_STAND | C_CLIMB);
        addCollider(x - ac, z + as, 0.85f * s, y - 0.3f, lintelTop, C_STAND | C_CLIMB);
        // перемичка: ряд опор, щоб по арці можна було пройти зверху
        for (int k = -3; k <= 3; k++) {
            float f = k / 3f;
            addCollider(x + ac * f * 1.2f, z - as * f * 1.2f, 1.0f * s, y - 0.3f + 6.2f * s, lintelTop, C_STAND);
        }
    }

    private void ruinWall(Build b, float x, float y, float z, float rot) {
        GeoBuilder g = b.propsAt(x, z);
        float len = 3f + rng.nextFloat() * 3f;
        float cos = MathUtils.cosDeg(rot), sin = MathUtils.sinDeg(rot);
        g.setTransform(mat.setToTranslation(x, y - 0.4f, z).rotate(Vector3.Y, rot));
        int steps = 3 + rng.nextInt(3);
        for (int k = 0; k < steps; k++) {
            float h = 1.2f + rng.nextFloat() * 3.2f;
            float cx = (k - (steps - 1) * 0.5f) * (len / steps) * 2f;
            g.box(cx, h * 0.5f, 0f, len / steps, h * 0.5f, 0.45f, SANDSTONE);
            addCollider(x + cos * cx, z - sin * cx, len / steps * 0.95f, y - 0.4f, y - 0.4f + h, C_STAND | C_CLIMB);
        }
        g.clearTransform();
    }

    private void spike(Build b, float x, float y, float z, float s) {
        GeoBuilder g = b.propsAt(x, z);
        Color color = SPIKES[rng.nextInt(SPIKES.length)];
        g.setGlow(0.65f);
        int count = 1 + rng.nextInt(3);
        for (int k = 0; k < count; k++) {
            float axis = rng.nextFloat() * MathUtils.PI2;
            float scale = s * (k == 0 ? 1f : 0.45f + rng.nextFloat() * 0.3f);
            float off = k == 0 ? 0f : 0.7f * s;
            g.setTransform(mat.setToTranslation(x + MathUtils.cos(axis) * off, y - 0.4f, z + MathUtils.sin(axis) * off)
                .rotate(MathUtils.cos(axis), 0f, MathUtils.sin(axis), k == 0 ? rng.nextFloat() * 10f : 12f + rng.nextFloat() * 22f));
            g.frustum(0f, 0f, 0f, 0.5f * scale, 0f, (3f + rng.nextFloat() * 2.5f) * scale, 5, color, false);
        }
        g.clearTransform();
        g.setGlow(0f);
        addCollider(x, z, 0.42f * s, y - 0.4f, y + 2.4f * s, 0);
    }

    private void spire(Build b, float x, float y, float z, float r, float h) {
        GeoBuilder g = b.propsAt(x, z);
        Color color = SPIKES[rng.nextInt(SPIKES.length)];
        float axis = rng.nextFloat() * MathUtils.PI2;
        g.setGlow(0.45f);
        g.setTransform(mat.setToTranslation(x, y - 2f, z).rotate(MathUtils.cos(axis), 0f, MathUtils.sin(axis), rng.nextFloat() * 9f));
        g.frustum(0f, 0f, 0f, r, 0f, h, 6, color, false);
        g.frustum(r * 0.9f, 0f, r * 0.3f, r * 0.5f, 0f, h * 0.45f, 5, color, false);
        g.frustum(-r * 0.6f, 0f, -r * 0.8f, r * 0.45f, 0f, h * 0.3f, 5, color, false);
        g.clearTransform();
        g.setGlow(0f);
        addCollider(x, z, r * 0.7f, y - 2f, y + h * 0.5f, 0);
        b.stamp(x, z, r * 3f, 0.3f);
    }

    private void mushroom(Build b, float x, float y, float z, float s, Color color) {
        GeoBuilder g = b.propsAt(x, z);
        float capY = y + 2.4f * s;
        g.frustum(x, y - 0.3f, z, 0.45f * s, 0.32f * s, 2.7f * s, 6, STEM, false);
        g.setGlow(0.5f);
        g.frustum(x, capY, z, 2.1f * s, 1.2f * s, 0.75f * s, 8, color, true);
        g.fan(x, capY, z, 2.1f * s, 8, color, true);
        g.setGlow(0f);
        addCollider(x, z, 0.45f * s, y - 0.3f, capY, 0);
        addCollider(x, z, 1.6f * s, capY, capY + 0.75f * s, C_STAND);
        b.stamp(x, z, 2.6f * s, 0.25f);
    }

    /** Велетенське дерево Імлистого лісу; shelves — зі спіраллю грибів-полиць і кристалом нагорі. */
    private void giantTree(Build b, float x, float y, float z, float r, float h, boolean shelves) {
        GeoBuilder g = b.propsAt(x, z);
        g.frustum(x, y - 3f, z, r, r * 0.55f, h + 3f, 9, BARK, false);
        for (int k = 0; k < 5; k++) {
            float a = k * 1.2566f + rng.nextFloat() * 0.5f;
            g.blob(x + MathUtils.cos(a) * r * 1.05f, y + 0.5f, z + MathUtils.sin(a) * r * 1.05f,
                r * 0.7f, r * 1.0f, r * 0.7f, 0.25f, BARK, rng.nextFloat() * 100f);
        }
        Color[] leaves = LEAVES[Island.GROVE];
        for (int k = 0; k < 4; k++) {
            float cr = r * (3.2f + rng.nextFloat() * 1.4f);
            g.blob(x + (rng.nextFloat() - 0.5f) * r * 5f, y + h + (rng.nextFloat() - 0.3f) * r * 2.2f, z + (rng.nextFloat() - 0.5f) * r * 5f,
                cr, cr * 0.6f, cr, 0.25f, leaves[rng.nextInt(leaves.length)], rng.nextFloat() * 100f);
        }
        addCollider(x, z, r * 0.92f, y - 3f, y + h + r * 2.4f, C_STAND | C_CLIMB);
        b.stamp(x, z, r * 3.4f, 0.4f);
        if (!shelves) return;
        Color shelfColor = FLOWERS[Island.GROVE][0];
        float topY = y;
        for (int k = 0; k < 8; k++) {
            float a = k * 1.05f;
            float sy = y + 4.5f + k * 4.6f;
            float trunkR = r * (1f - 0.45f * (sy - y) / h);
            float sx = x + MathUtils.cos(a) * (trunkR + 2.2f), sz = z + MathUtils.sin(a) * (trunkR + 2.2f);
            g.setGlow(0.5f);
            g.frustum(sx, sy - 0.6f, sz, 1.6f, 3.2f, 0.6f, 8, shelfColor, true);
            g.setGlow(0f);
            addCollider(sx, sz, 3.0f, sy - 0.6f, sy, C_STAND);
            topY = sy;
            if (k == 7) crystalSites.add(new Vector3(sx, sy + 2.6f, sz));
        }
        shafts.add(x + 6f, topY, z);
    }

    /** Коло стоячих каменів на найвищому пагорбі Світанкових лук. */
    private void stoneCircle(Build b, Vector3 s) {
        pedestal(b, s, STONE);
        crystalSites.add(new Vector3(s.x, s.y + 3.1f, s.z));
        GeoBuilder g = b.propsAt(s.x, s.z);
        for (int k = 0; k < 9; k++) {
            float a = k / 9f * MathUtils.PI2;
            float x = s.x + MathUtils.cos(a) * 8.5f, z = s.z + MathUtils.sin(a) * 8.5f;
            float ground = b.isl.groundAt(x, z);
            if (ground == Float.NEGATIVE_INFINITY) continue;
            float h = 3f + rng.nextFloat() * 2.2f;
            g.setTransform(mat.setToTranslation(x, ground - 0.4f, z).rotate(Vector3.Y, -a * MathUtils.radiansToDegrees + 90f));
            g.box(0f, h * 0.5f, 0f, 0.85f, h * 0.5f, 0.42f, STONE);
            g.clearTransform();
            addCollider(x, z, 0.8f, ground - 0.4f, ground - 0.4f + h, C_STAND | C_CLIMB);
            b.stamp(x, z, 2.2f, 0.25f);
        }
    }

    /** Оглядова вежа Лазурових висот: на неї треба залізти або залетіти. */
    private void tower(Build b, Vector3 s) {
        GeoBuilder g = b.propsAt(s.x, s.z);
        float y = s.y - 0.6f;
        g.frustum(s.x, y, s.z, 5.2f, 4.6f, 5.6f, 10, WHITE_STONE, true);
        g.frustum(s.x, y + 5.6f, s.z, 4.2f, 3.9f, 5f, 10, WHITE_STONE, true);
        g.frustum(s.x, y + 10.6f, s.z, 3.5f, 3.2f, 4.6f, 10, WHITE_STONE, true);
        g.frustum(s.x, y + 15.2f, s.z, 4.0f, 4.0f, 0.6f, 10, WHITE_STONE, true);
        addCollider(s.x, s.z, 5.0f, y, y + 5.6f, C_STAND | C_CLIMB);
        addCollider(s.x, s.z, 4.1f, y + 5.6f, y + 10.6f, C_STAND | C_CLIMB);
        addCollider(s.x, s.z, 3.4f, y + 10.6f, y + 15.2f, C_STAND | C_CLIMB);
        addCollider(s.x, s.z, 4.0f, y + 15.2f, y + 15.8f, C_STAND | C_CLIMB);
        crystalSites.add(new Vector3(s.x, y + 15.8f + 2.4f, s.z));
        b.stamp(s.x, s.z, 11f, 0.35f);
    }

    /** Круглий уступчастий зикурат у серці Бурштинових руїн. */
    private void ziggurat(Build b, Vector3 s) {
        GeoBuilder g = b.propsAt(s.x, s.z);
        float[] radii = {25f, 20f, 15f, 10.5f, 6.5f};
        float y = s.y - 1.5f;
        for (int k = 0; k < radii.length; k++) {
            float h = k == 0 ? 6f : 4.6f;
            g.frustum(s.x, y, s.z, radii[k], radii[k] * 0.96f, h, 14, SANDSTONE, true);
            addCollider(s.x, s.z, radii[k] * 0.97f, y, y + h, C_STAND | C_CLIMB);
            y += h;
        }
        crystalSites.add(new Vector3(s.x, y + 2.6f, s.z));
        // колони на першому ярусі
        float tierY = s.y - 1.5f + 6f;
        for (int k = 0; k < 8; k++) {
            float a = k / 8f * MathUtils.PI2;
            float x = s.x + MathUtils.cos(a) * 22.4f, z = s.z + MathUtils.sin(a) * 22.4f;
            g.frustum(x, tierY, z, 0.6f, 0.5f, 5f, 6, SANDSTONE, true);
            addCollider(x, z, 0.75f, tierY, tierY + 5f, C_STAND | C_CLIMB);
        }
        b.stamp(s.x, s.z, 34f, 0.3f);
    }

    /** Кратер Зоряних скель: кристал висить у повітрі, до нього ведуть ширяючі уламки. */
    private void crater(Build b, Vector3 s) {
        GeoBuilder g = b.propsAt(s.x, s.z);
        crystalSites.add(new Vector3(s.x, s.y + 17f, s.z));
        for (int k = 0; k < 4; k++) {
            float a = k * 1.7f;
            float d = 13f - k * 3f;
            float x = s.x + MathUtils.cos(a) * d, z = s.z + MathUtils.sin(a) * d;
            float y = s.y + 3.2f + k * 3.6f;
            g.setGlow(0.35f);
            g.frustum(x, y - 1.4f, z, 0.4f, 2.4f, 1.4f, 7, SPIKES[k % SPIKES.length], true);
            g.setGlow(0f);
            addCollider(x, z, 2.3f, y - 1.4f, y, C_STAND);
        }
        for (int k = 0; k < 9; k++) {
            float a = k / 9f * MathUtils.PI2 + 0.2f;
            float x = s.x + MathUtils.cos(a) * 22f, z = s.z + MathUtils.sin(a) * 22f;
            float ground = b.isl.groundAt(x, z);
            if (ground != Float.NEGATIVE_INFINITY) spire(b, x, ground, z, 2.4f + rng.nextFloat(), 16f + rng.nextFloat() * 14f);
        }
    }

    private void pedestal(Build b, Vector3 s, Color stone) {
        GeoBuilder g = b.propsAt(s.x, s.z);
        g.frustum(s.x, s.y - 0.4f, s.z, 1.9f, 1.4f, 0.9f, 7, stone, true);
        g.frustum(s.x, s.y + 0.5f, s.z, 1.1f, 0.9f, 0.5f, 7, stone, true);
        b.stamp(s.x, s.z, 3.5f, 0.25f);
    }

    private void lantern(Build b, float x, float y, float z, int realmIndex) {
        GeoBuilder g = b.propsAt(x, z);
        g.frustum(x, y - 0.3f, z, 0.17f, 0.12f, 1.95f, 5, STONE, false);
        g.frustum(x, y + 1.62f, z, 0.24f, 0.30f, 0.40f, 5, STEM, true);
        g.frustum(x, y + 2.02f, z, 0.40f, 0f, 0.32f, 5, STONE, false);
        g.fan(x, y + 2.02f, z, 0.40f, 5, STONE, true);
        addCollider(x, z, 0.24f, y - 0.3f, y + 2.3f, 0);
        lanterns.add(x, y + 1.82f, z, realmIndex);
        b.stamp(x, z, 1.6f, 0.2f);
    }

    /**
     * Квітка шару пробудження. Гойдання задано як висота над основою (масштаб 1): шейдер світу
     * за цим значенням "вирощує" квітку з землі (u_grow), тож до пробудження її не видно.
     */
    private void bloom(Build b, float x, float y, float z, Color color) {
        GeoBuilder g = b.bloomAt(x, z);
        float a = rng.nextFloat() * MathUtils.PI;
        float h = 0.32f + rng.nextFloat() * 0.3f;
        float bits = GeoBuilder.bits(color, 0.95f + rng.nextFloat() * 0.1f);
        g.setSway(y - 0.05f, 1f);
        g.setGlow(0.7f);
        // широкі низькі пелюстки навхрест — схоже на бутон, а не на шип
        g.blade(x, y - 0.05f, z, MathUtils.cos(a), MathUtils.sin(a), 0.22f, h, 0f, 0f, bits);
        g.blade(x, y - 0.05f, z, -MathUtils.sin(a), MathUtils.cos(a), 0.22f, h, 0f, 0f, bits);
        g.setGlow(0f);
        g.setSway(0f, 0f);
    }

    private void addSpirit(Island isl, float minCenter, float maxFrac) {
        Vector3 s = findSite(isl, false, minCenter, maxFrac);
        spirits.add(new Vector3(s));
    }

    private void flower(Build b, float x, float y, float z, Color color, boolean glowing) {
        GeoBuilder g = b.detailAt(x, z);
        float a = rng.nextFloat() * MathUtils.PI;
        float h = 0.28f + rng.nextFloat() * 0.22f;
        float bits = GeoBuilder.bits(color, 0.95f + rng.nextFloat() * 0.1f);
        g.setSway(y, 1.1f);
        g.setGlow(glowing ? 0.6f : 0.22f);
        g.blade(x, y + h * 0.4f, z, MathUtils.cos(a), MathUtils.sin(a), 0.11f, h * 0.6f, 0f, 0f, bits);
        g.blade(x, y + h * 0.4f, z, -MathUtils.sin(a), MathUtils.cos(a), 0.11f, h * 0.6f, 0f, 0f, bits);
        g.setGlow(0f);
        g.setSway(0f, 0f);
    }

    private void tuft(Build b, float x, float y, float z, Color color, float scale) {
        GeoBuilder g = b.detailAt(x, z);
        g.setSway(y, 1.2f);
        g.setGlow(0.12f); // вертикальні травинки майже не ловлять світло неба — трохи підсвічуємо, щоб не чорніли
        for (int k = 0; k < 2; k++) {
            float a = rng.nextFloat() * MathUtils.PI2;
            float h = (0.35f + rng.nextFloat() * 0.45f) * scale;
            float ox = (rng.nextFloat() - 0.5f) * 0.3f, oz = (rng.nextFloat() - 0.5f) * 0.3f;
            g.blade(x + ox, y - 0.05f, z + oz, MathUtils.cos(a), MathUtils.sin(a), 0.07f * scale, h,
                (rng.nextFloat() - 0.5f) * 0.3f, (rng.nextFloat() - 0.5f) * 0.3f, GeoBuilder.bits(color, 0.8f + rng.nextFloat() * 0.3f));
        }
        g.setGlow(0f);
        g.setSway(0f, 0f);
    }

    // ================================================================== РЕЛЬЄФ

    /** Ріже острів на шматки: верх, низ і берегові стіни; потім перетворює будівники на меші. */
    private void finish(Build b) {
        Island isl = b.isl;
        int n = isl.n;
        for (int j = 0; j < n - 1; j++) {
            for (int i = 0; i < n - 1; i++) {
                if (!isl.solid[j * (n - 1) + i]) continue;
                GeoBuilder g = b.terrainAt(i / CHUNK, j / CHUNK);
                int a = j * n + i, bb = a + 1, c = a + n, d = c + 1;
                topTri(g, b, a, c, bb);
                topTri(g, b, bb, c, d);
                bottomTri(g, isl, a, bb, c);
                bottomTri(g, isl, bb, d, c);
                wall(g, isl, i, j - 1, a, bb);
                wall(g, isl, i, j + 1, c, d);
                wall(g, isl, i - 1, j, a, c);
                wall(g, isl, i + 1, j, bb, d);
            }
        }
        for (int k = 0; k < b.terrain.length; k++) {
            GeoBuilder t = b.terrain[k], p = b.props[k], d = b.detail[k], bl = b.bloom[k];
            boolean hasT = t != null && !t.isEmpty(), hasP = p != null && !p.isEmpty(), hasD = d != null && !d.isEmpty();
            boolean hasB = bl != null && !bl.isEmpty();
            if (!hasT && !hasP && !hasD && !hasB) continue;
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
            GeoBuilder[] layers = {hasT ? t : null, hasP ? p : null, hasD ? d : null, hasB ? bl : null};
            for (GeoBuilder layer : layers) {
                if (layer == null) continue;
                minX = Math.min(minX, layer.minX);
                minY = Math.min(minY, layer.minY);
                minZ = Math.min(minZ, layer.minZ);
                maxX = Math.max(maxX, layer.maxX);
                maxY = Math.max(maxY, layer.maxY);
                maxZ = Math.max(maxZ, layer.maxZ);
            }
            Chunk chunk = new Chunk();
            chunk.x = (minX + maxX) * 0.5f;
            chunk.y = (minY + maxY) * 0.5f;
            chunk.z = (minZ + maxZ) * 0.5f;
            float dx = maxX - minX, dy = maxY - minY, dz = maxZ - minZ;
            chunk.radius = 0.5f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 1f;
            if (hasT) chunk.terrain = t.build();
            if (hasP) chunk.props = p.build();
            if (hasD) chunk.detail = d.build();
            if (hasB) chunk.bloom = bl.build();
            chunk.realm = realms.indexOf(isl, true);
            chunks.add(chunk);
        }
    }

    private void topTri(GeoBuilder g, Build b, int p0, int p1, int p2) {
        Island isl = b.isl;
        float ax = isl.vx[p0], ay = isl.top[p0], az = isl.vz[p0];
        float bx = isl.vx[p1], by = isl.top[p1], bz = isl.vz[p1];
        float cx = isl.vx[p2], cy = isl.top[p2], cz = isl.vz[p2];
        float nx = (by - ay) * (cz - az) - (bz - az) * (cy - ay);
        float ny = (bz - az) * (cx - ax) - (bx - ax) * (cz - az);
        float nz = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) return;
        ny /= len;
        float x = (ax + bx + cx) / 3f, y = (ay + by + cy) / 3f, z = (az + bz + cz) / 3f;
        float h01 = MathUtils.clamp((y - isl.cy) / Math.max(1f, isl.maxTop - isl.cy), 0f, 1f);
        float coast = Math.min(isl.coast[p0], Math.min(isl.coast[p1], isl.coast[p2]));
        Palette pal = PALETTES[isl.biome];

        col.set(pal.grass).lerp(pal.grassHi, Island.smooth(0.15f, 0.75f, h01));
        float patch = noise.noise(x * 0.035f + isl.seed, z * 0.035f - isl.seed);
        col.lerp(pal.patch, Island.smooth(0.2f, 0.6f, patch) * 0.65f);
        col.lerp(pal.rock, 1f - Island.smooth(0.72f, 0.92f, ny));
        col.lerp(pal.rim, 1f - Island.smooth(1f, 7f, coast));

        float glow = 0f;
        float mul = (0.95f + rng.nextFloat() * 0.1f) * (b.shade[p0] + b.shade[p1] + b.shade[p2]) / 3f;
        if (isl.kind == Island.REALM) {
            if (isl.biome == Island.NIGHT) {
                // світні жили в породі
                float vein = Math.abs(noise.noise(x * 0.03f + isl.seed, z * 0.03f + isl.seed));
                if (vein < 0.03f) {
                    col.lerp(VEIN, 0.85f);
                    glow = 0.55f;
                }
            } else if (isl.biome == Island.EMBER) {
                mul *= 0.94f + 0.06f * MathUtils.sin(y * 0.9f);
            }
        }
        g.setGlow(glow);
        g.tri(ax, ay, az, bx, by, bz, cx, cy, cz, GeoBuilder.bits(col, mul));
        g.setGlow(0f);
    }

    private void bottomTri(GeoBuilder g, Island isl, int p0, int p1, int p2) {
        float y = (isl.bottom[p0] + isl.bottom[p1] + isl.bottom[p2]) / 3f;
        float t = MathUtils.clamp((isl.cy - y) / (isl.depth * 0.9f), 0f, 1f);
        Palette pal = PALETTES[isl.biome];
        col.set(pal.cliff).lerp(pal.deep, t);
        float mul = 0.9f + 0.1f * MathUtils.sin(y * 0.55f + isl.seed) + rng.nextFloat() * 0.08f;
        g.tri(isl.vx[p0], isl.bottom[p0], isl.vz[p0], isl.vx[p1], isl.bottom[p1], isl.vz[p1],
            isl.vx[p2], isl.bottom[p2], isl.vz[p2], GeoBuilder.bits(col, mul));
    }

    /** Прямовисна берегова стіна на ребрі, за яким суші вже немає. */
    private void wall(GeoBuilder g, Island isl, int ni, int nj, int p, int q) {
        int n = isl.n;
        if (ni >= 0 && nj >= 0 && ni < n - 1 && nj < n - 1 && isl.solid[nj * (n - 1) + ni]) return;
        float hp = isl.top[p] - isl.bottom[p], hq = isl.top[q] - isl.bottom[q];
        if (hp < 0.05f && hq < 0.05f) return;
        Palette pal = PALETTES[isl.biome];
        float midY = (isl.top[p] + isl.bottom[p]) * 0.5f;
        col.set(pal.rim).lerp(pal.cliff, 0.6f);
        float c1 = GeoBuilder.bits(col, 0.9f + rng.nextFloat() * 0.12f);
        float c2 = GeoBuilder.bits(col, 0.82f + rng.nextFloat() * 0.12f);
        g.triOut(isl.vx[p], isl.top[p], isl.vz[p], isl.vx[q], isl.top[q], isl.vz[q],
            isl.vx[q], isl.bottom[q], isl.vz[q], isl.cx, midY, isl.cz, c1);
        g.triOut(isl.vx[p], isl.top[p], isl.vz[p], isl.vx[q], isl.bottom[q], isl.vz[q],
            isl.vx[p], isl.bottom[p], isl.vz[p], isl.cx, midY, isl.cz, c2);
    }

    @Override
    public void dispose() {
        for (Chunk chunk : chunks) {
            if (chunk.terrain != null) chunk.terrain.dispose();
            if (chunk.props != null) chunk.props.dispose();
            if (chunk.detail != null) chunk.detail.dispose();
            if (chunk.bloom != null) chunk.bloom.dispose();
        }
        chunks.clear();
        if (land != null) land.dispose();
    }
}
