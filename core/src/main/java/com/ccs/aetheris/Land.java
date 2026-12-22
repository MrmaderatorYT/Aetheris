package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.LongArray;
import com.badlogic.gdx.utils.LongMap;

import java.util.PriorityQueue;
import java.util.Random;

/**
 * Велика земля — окрема карта-"країна" 10 x 10 км: рівнини, низовини, яри та гірські пасма.
 * Вона завелика, щоб тримати її в пам'яті цілком, тому рельєф заданий формулою (шум Перліна),
 * а геометрія підвантажується шматками довкола гравця: детальними (клітинка 8 м) поблизу
 * й грубими (32 м) до самого обрію. Дерева й каміння теж виникають "на льоту" з хешу координат,
 * тож і меш, і колізії завжди отримують той самий результат без жодного збереження.
 * Земля заселена: на рівнинах стоять містечка (вулиці, площа з колодязем, млин, поля довкола), між ними
 * тягнуться ґрунтові дороги з ліхтарями, а під землею ховаються печери — провалля з кристалами на дні.
 * З височин до озер течуть річки (русло вирізане в рельєфі, через дороги перекинуто мости), а біля озер,
 * у лісах і на схилах стоять самотні хатинки.
 */
public final class Land implements Disposable {
    public static final float HALF = 5000f;

    private static final float CELL = 8f, CHUNK = 128f, SUPER = 512f, FAR_CELL = 32f, PROP_CELL = 16f;
    private static final int CHUNK_CELLS = 16, FAR_CELLS = 16, CHUNKS_PER_SUPER = 4;
    private static final int MAX_SUPER = 10;                     // індекси супершматків -10..9 покривають +-5120 м
    private static final int P_NONE = 0, P_ROUND = 1, P_DARK = 2, P_PINE = 3, P_ROCK = 4;
    public static final int SCRATCH = 44;
    public static final int MAX_TOWNS = 12, MAX_HOUSES = 32;
    /** Печера: радіус зали, радіус провалля, висота склепіння, глибина підлоги під поверхнею, радіус кам'яного краю. */
    public static final float CAVE_R = 26f, CAVE_HOLE = 11f, CAVE_H = 20f, CAVE_DEPTH = 27f, CAVE_RIM = 28f;
    private static final float FLAT_BLEND = 70f, CAVE_FLAT = 44f, CAVE_CUT = 21f, RIM_IN = 0.35f, RIM_OUT = 0.12f;
    public static final int MAX_LAKES = 7;
    /** Річка в розрізі: пласке дно до RIVER_BED від осі, далі берег піднімається до гребеня на RIVER_BANK. */
    private static final float RIVER_BED = 5f, RIVER_BANK = 16f, RIVER_DEPTH = 2.2f, RIVER_CREST = 0.8f, RIVER_REACH = 62f;
    private static final float RIVER_CELL = 128f, RIVER_HALF = 5120f;
    private static final int RIVER_N = 80, RIVER_STRIDE = 12, DECK_STRIDE = 10, HUT_STRIDE = 7;
    /** На скільки нижче від поверхні води тримається той, хто пливе. */
    public static final float SWIM = 0.85f;

    private static final Color GRASS = c(0.48f, 0.74f, 0.40f), STEPPE = c(0.78f, 0.74f, 0.42f), LUSH = c(0.26f, 0.56f, 0.38f);
    private static final Color MARSH = c(0.30f, 0.50f, 0.46f), FOREST_FLOOR = c(0.30f, 0.56f, 0.34f);
    private static final Color CLAY = c(0.74f, 0.54f, 0.38f), CLAY_DARK = c(0.56f, 0.38f, 0.30f), GREY = c(0.56f, 0.56f, 0.62f);
    private static final Color ALPINE = c(0.56f, 0.64f, 0.52f), SNOW = c(0.95f, 0.96f, 1f), SAND = c(0.86f, 0.80f, 0.66f);
    private static final Color TRUNK = c(0.40f, 0.27f, 0.27f), STONE = c(0.80f, 0.76f, 0.72f), BEACON = c(1f, 0.90f, 0.62f);
    private static final Color[] LEAF_ROUND = {c(0.36f, 0.64f, 0.36f), c(0.52f, 0.72f, 0.34f), c(0.76f, 0.74f, 0.34f)};
    private static final Color[] LEAF_DARK = {c(0.18f, 0.44f, 0.34f), c(0.22f, 0.50f, 0.36f), c(0.14f, 0.38f, 0.32f)};
    private static final Color[] LEAF_PINE = {c(0.16f, 0.40f, 0.36f), c(0.20f, 0.46f, 0.38f), c(0.13f, 0.34f, 0.34f)};
    private static final Color[] FLOWERS = {c(1f, 0.92f, 0.50f), c(1f, 0.70f, 0.80f), c(1f, 1f, 0.94f), c(0.74f, 0.80f, 1f)};

    private static final Color STREET = c(0.74f, 0.64f, 0.50f), COBBLE = c(0.80f, 0.76f, 0.70f), YARD = c(0.58f, 0.78f, 0.44f), ROAD = c(0.72f, 0.60f, 0.44f);
    private static final Color[] WALLS = {c(0.96f, 0.90f, 0.78f), c(0.98f, 0.94f, 0.88f), c(0.90f, 0.80f, 0.66f), c(0.84f, 0.88f, 0.92f), c(0.96f, 0.84f, 0.74f)};
    private static final Color[] ROOFS = {c(0.78f, 0.36f, 0.26f), c(0.36f, 0.42f, 0.62f), c(0.62f, 0.26f, 0.28f), c(0.34f, 0.52f, 0.44f), c(0.86f, 0.58f, 0.28f)};
    private static final Color[] CROPS = {c(0.92f, 0.80f, 0.38f), c(0.52f, 0.72f, 0.30f), c(0.56f, 0.42f, 0.30f), c(0.70f, 0.60f, 0.88f)};
    private static final Color[] AWNINGS = {c(0.90f, 0.36f, 0.32f), c(0.30f, 0.66f, 0.70f), c(0.96f, 0.78f, 0.34f)};
    private static final Color WOOD = c(0.42f, 0.28f, 0.22f), WINDOW = c(1f, 0.86f, 0.52f), HAY = c(0.92f, 0.78f, 0.40f), WATER = c(0.50f, 0.80f, 1f);
    private static final Color CAVE_ROCK = c(0.30f, 0.27f, 0.36f), CAVE_FLOOR = c(0.36f, 0.33f, 0.40f);
    public static final Color[] CAVE_GEMS = {c(0.55f, 0.95f, 1f), c(0.80f, 0.66f, 1f), c(0.60f, 1f, 0.80f)};
    private static final Color SHORE = c(0.84f, 0.78f, 0.60f), BED = c(0.22f, 0.42f, 0.48f), RIVER_PAINT = c(0.34f, 0.62f, 0.78f);
    private static final Color RIVER_WATER = c(0.30f, 0.62f, 0.78f), LAKE_WATER = c(0.22f, 0.54f, 0.74f), REED = c(0.36f, 0.52f, 0.26f);
    private static final Color LOG = c(0.52f, 0.37f, 0.27f), THATCH = c(0.78f, 0.66f, 0.38f), EMBER = c(1f, 0.62f, 0.26f);
    private static final String[] LAKE_EN = {"Mirror", "Still", "Swan", "Blue", "Deep", "Silver", "Morning", "Crane"};
    private static final String[] LAKE_UK = {"Дзеркальне", "Тихе", "Лебедине", "Синє", "Глибоке", "Срібне", "Ранкове", "Журавлине"};
    private static final String[] NAME_A_EN = {"Dawn", "Still", "White", "Bright", "Wind", "Clear", "Calm", "Fair", "Silver", "Wonder", "Sun", "Maple"};
    private static final String[] NAME_B_EN = {"field", "grove", "ford", "pond", "dale", "brook", "hill", "mead"};
    private static final String[] NAME_A_UK = {"Зоре", "Тихо", "Біло", "Світло", "Вітро", "Ясно", "Мирно", "Красно", "Срібно", "Дивно", "Сонце", "Яворо"};
    private static final String[] NAME_B_UK = {"пілля", "гай", "броди", "став", "діл", "брід", "гірка", "луки"};

    /** Містечко: площа з колодязем, головна й поперечна вулиці з будинками, млин на околиці, копиці в полях. */
    public static final class Town {
        public int index, name0, name1, houses;
        public float x, y, z, rel, radius, dirX, dirZ;
        /** Будинки: центр, напрямок фасаду (до вулиці), півширина вздовж вулиці, півглибина, висота стін і даху. */
        public final float[] hx = new float[MAX_HOUSES], hz = new float[MAX_HOUSES], hfx = new float[MAX_HOUSES], hfz = new float[MAX_HOUSES];
        public final float[] hw = new float[MAX_HOUSES], hd = new float[MAX_HOUSES], hh = new float[MAX_HOUSES], hroof = new float[MAX_HOUSES];
        public final int[] hstyle = new int[MAX_HOUSES], hcolor = new int[MAX_HOUSES];
        /** Млин і напрямок, куди дивляться його крила. */
        public float millX, millZ, millDirX, millDirZ;
        /** Ліхтарі на площі (x, y, z) і копиці сіна (x, y, z). */
        public final float[] lamps = new float[12], hay = new float[15];
    }

    /** Озеро: улоговина з нерівним берегом посеред вирівняної місцевості; level — рівень берега, water — поверхня води. */
    public static final class Lake {
        public int index;
        public float x, z, radius, level, water, seed;
    }

    /** Печера: кругле провалля в рівнині, під ним — зала зі склепінням, світними кристалами й маяком на дні. */
    public static final class Cave {
        public float x, z, rel, surfaceY, floorY;
        /** Грона кристалів: x, y, z, номер кольору. */
        public final FloatArray gems = new FloatArray();
    }

    private static Color c(float r, float g, float b) {
        return new Color(r, g, b, 1f);
    }

    private static final class Piece {
        Mesh terrain, props, detail, water;
        float x, y, z, radius;

        void dispose() {
            if (water != null) water.dispose();
            if (terrain != null) terrain.dispose();
            if (props != null) props.dispose();
            if (detail != null) detail.dispose();
        }
    }

    public final float cx, cy, cz;
    public final Vector3 spawn = new Vector3();
    /** Маяки — визначні місця, які варто відшукати: вершини, дно низовин, яри, далека рівнина. */
    public final Array<Vector3> beacons = new Array<Vector3>();
    /** Висхідні потоки (x, z, низ, верх) — світ додає їх до свого списку. */
    public final FloatArray updrafts = new FloatArray();
    public final Array<Town> towns = new Array<Town>();
    public final Array<Cave> caves = new Array<Cave>();
    /** Дороги між містечками: відрізки (x0, z0, x1, z1). */
    public final FloatArray roads = new FloatArray();
    public final Array<Lake> lakes = new Array<Lake>();
    /**
     * Річки: відрізки (x0, z0, x1, z1, рівень води на початку й у кінці, нормалі берега в обох кінцях, прозорість кінців).
     * Прозорість спадає до нуля там, де річка впадає в озеро чи іншу річку: дві поверхні води не накладаються плямою.
     */
    public final FloatArray rivers = new FloatArray();
    /** Настили — мости через річки й причали на озерах: центр, напрямок, півдовжина, півширина, висоти кінців, вигин, тип. */
    public final FloatArray decks = new FloatArray();
    /** Самотні хатинки: x, y, z, напрямок фасаду (fx, fz), тип (0 — у глушині, 1 — рибальська біля озера), зерно. */
    public final FloatArray huts = new FloatArray();
    private IntArray[] riverCells;
    private final IntArray areaRivers = new IntArray();
    /** Вода в точці останнього виклику heightRaw: pWet — на скільки вона вища за дно (від'ємне — берег, -1000 — води поблизу немає). */
    private float pWet, pWater;
    private float lastWater;
    /** Куди дивиться гравець, уперше з'явившись на землі: на найближче містечко. */
    public float spawnYaw;

    // вирівняні майданчики (містечка й входи до печер): x, z, радіус, рівень
    private final float[] flatX = new float[MAX_TOWNS + MAX_LAKES + 4], flatZ = new float[MAX_TOWNS + MAX_LAKES + 4];
    private final float[] flatR = new float[MAX_TOWNS + MAX_LAKES + 4], flatRel = new float[MAX_TOWNS + MAX_LAKES + 4];
    private int flatCount;
    // що з поселень зачіпає шматок, який саме будується
    private final IntArray areaRoads = new IntArray();
    private Town areaTown;
    private Cave areaCave;
    private float caveDist;
    private final Color col2 = new Color();

    private final PerlinNoise noise;
    private final LongMap<Piece> near = new LongMap<Piece>();
    private final LongMap<Piece> far = new LongMap<Piece>();
    private final LongArray removeKeys = new LongArray();
    private final boolean[] ready = new boolean[9];
    private int focusSi = Integer.MIN_VALUE, focusSj;

    /** Параметри місцевості в точці останнього виклику heightRaw. */
    private float pRel, pMount, pLow, pCut, pEdge;
    /** Результат останнього виклику prop(). */
    private float prX, prY, prZ, prSize, prSeed;
    private int prType;

    // кеш висот двох останніх клітинок (гравець і камера зазвичай питають ті самі)
    private final int[] cacheI = {Integer.MIN_VALUE, Integer.MIN_VALUE}, cacheJ = new int[2];
    private final float[][] cacheH = new float[2][4];
    private final float[] cacheWater = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
    private int cacheNext;

    // тимчасовий "буфер перешкод" у спільних масивах світу
    private FloatArray colliders;
    private IntArray colliderFlags;
    private int scratchBase;
    private final IntArray scratchList = new IntArray(SCRATCH);
    private int scratchIx = Integer.MIN_VALUE, scratchIz;

    private final Vector3 tmp = new Vector3();
    private final Color col = new Color();

    public Land(PerlinNoise noise, float cx, float cy, float cz) {
        this.noise = noise;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        survey();
    }

    // ================================================================== РЕЛЬЄФ

    public boolean contains(float x, float z) {
        return Math.abs(x - cx) < HALF && Math.abs(z - cz) < HALF;
    }

    /**
     * Висота рельєфу за формулою. Великі області задає повільний шум ("материковість"): де він низький —
     * низовини, де високий — плато, порізане ярами; окремий шум вирощує гірські пасма (гребеневий фрактал).
     * До країв земля плавно спадає під море хмар.
     */
    public float heightRaw(float x, float z) {
        float u = x - cx, v = z - cz;
        float edge = Math.min(HALF - Math.abs(u), HALF - Math.abs(v));
        float coast = Island.smooth(0f, 800f, edge);
        float cont = noise.fbm(u * 0.00016f + 11f, v * 0.00016f - 7f, 3) * 1.6f;
        float mount = Island.smooth(0.10f, 0.42f, noise.fbm(u * 0.00021f - 31f, v * 0.00021f + 19f, 2) * 1.5f);
        float low = 1f - Island.smooth(-0.55f, -0.12f, cont);
        float base = 16f + cont * 26f - low * 74f;
        float hillAmp = 5f + 24f * Island.smooth(-0.3f, 0.5f, noise.noise(u * 0.0006f + 3f, v * 0.0006f - 9f));
        float hills = noise.fbm(u * 0.0035f, v * 0.0035f, 3) * hillAmp * (1f - 0.6f * low);
        float ridge = 0f, amp = 1f, f = 0.0011f;
        for (int k = 0; k < 4; k++) {
            float n = 1f - Math.abs(noise.noise(u * f + k * 17f, v * f - k * 9f));
            ridge += n * n * amp;
            amp *= 0.5f;
            f *= 2.1f;
        }
        ridge /= 1.875f;
        float mountains = mount * ((float) Math.pow(ridge, 1.7) * 640f + 50f);
        // яри: вузькі смуги довкола нульової лінії шуму, вирізані в плато; дно пласке, стіни круті
        float rv = Math.abs(noise.noise(u * 0.0011f + 40f, v * 0.0011f - 40f));
        float plateau = Island.smooth(0f, 0.3f, cont) * (1f - mount);
        float cut = (1f - Island.smooth(0.012f, 0.07f, rv)) * plateau;
        float detail = noise.noise(u * 0.02f, v * 0.02f) * 1.3f;
        float rel = base + hills + mountains - cut * 72f + detail;
        // містечка й входи до печер стоять на рівних майданчиках, що плавно переходять у навколишній рельєф
        for (int i = 0; i < flatCount; i++) {
            float dx = x - flatX[i], dz = z - flatZ[i], reach = flatR[i] + FLAT_BLEND;
            if (dx > reach || dx < -reach || dz > reach || dz < -reach) continue;
            float w = 1f - Island.smooth(flatR[i], reach, (float) Math.sqrt(dx * dx + dz * dz));
            if (w <= 0f) continue;
            rel += (flatRel[i] - rel) * w;
            cut *= 1f - w;
        }
        pMount = mount;
        pLow = low;
        pCut = cut;
        pEdge = edge;
        float h = cy + rel * coast - (1f - coast) * 210f;
        pWet = -1000f;
        pWater = Float.NEGATIVE_INFINITY;
        if (riverCells != null || lakes.size > 0) h = carveWater(x, z, h);
        pRel = h - cy;
        return h;
    }

    /** Відстань від точки до осі найближчої річки (рівень води там — у pWater) або MAX_VALUE, якщо річок поблизу немає. */
    private float riverDistance(float x, float z) {
        if (riverCells == null) return Float.MAX_VALUE;
        int gi = (int) ((x - cx + RIVER_HALF) / RIVER_CELL), gj = (int) ((z - cz + RIVER_HALF) / RIVER_CELL);
        if (gi < 0 || gi >= RIVER_N || gj < 0 || gj >= RIVER_N) return Float.MAX_VALUE;
        IntArray list = riverCells[gj * RIVER_N + gi];
        if (list == null) return Float.MAX_VALUE;
        float[] r = rivers.items;
        float best = Float.MAX_VALUE;
        for (int n = 0; n < list.size; n++) {
            int o = list.items[n];
            float ex = r[o + 2] - r[o], ez = r[o + 3] - r[o + 1];
            float t = MathUtils.clamp(((x - r[o]) * ex + (z - r[o + 1]) * ez) / (ex * ex + ez * ez), 0f, 1f);
            float dx = x - r[o] - ex * t, dz = z - r[o + 1] - ez * t, d2 = dx * dx + dz * dz;
            if (d2 < best) {
                best = d2;
                pWater = r[o + 4] + (r[o + 5] - r[o + 4]) * t;
            }
        }
        return best == Float.MAX_VALUE ? best : (float) Math.sqrt(best);
    }

    private float lakeShape(Lake l, float dx, float dz, float d) {
        return d < 0.01f ? 1f : 0.84f + 0.16f * noise.noise(dx / d * 1.6f + l.seed, dz / d * 1.6f - l.seed);
    }

    /**
     * Вода в рельєфі. Річка: в межах RIVER_BANK від осі земля повністю задана профілем русла (дно, берег, гребінь
     * трохи вище води), далі плавно повертається до природної висоти. Озеро: улоговина до 4.5 м завглибшки.
     */
    private float carveWater(float x, float z, float h) {
        float d = riverDistance(x, z);
        if (d < RIVER_REACH) {
            float water = pWater;
            if (d <= RIVER_BANK) {
                h = d <= RIVER_BED ? water - RIVER_DEPTH
                    : water - RIVER_DEPTH + (RIVER_DEPTH + RIVER_CREST) * (d - RIVER_BED) / (RIVER_BANK - RIVER_BED);
                pWet = water - h;
            } else {
                float crest = water + RIVER_CREST;
                float reach = RIVER_BANK + MathUtils.clamp((h - water) * 1.6f, 10f, RIVER_REACH - RIVER_BANK - 2f);
                if (d < reach) {
                    h = crest + (h - crest) * Island.smooth(RIVER_BANK, reach, d);
                    pWet = water - h;
                } else {
                    pWater = Float.NEGATIVE_INFINITY;
                }
            }
        } else {
            pWater = Float.NEGATIVE_INFINITY;
        }
        for (int i = 0; i < lakes.size; i++) {
            Lake l = lakes.get(i);
            float dx = x - l.x, dz = z - l.z, reach = l.radius + 14f;
            if (dx > reach || dx < -reach || dz > reach || dz < -reach) continue;
            float dist = (float) Math.sqrt(dx * dx + dz * dz);
            if (dist >= reach) continue;
            float s = dist / (l.radius * lakeShape(l, dx, dz, dist));
            if (s < 1f) {
                float bottom = l.level - 4.5f * (1f - Island.smooth(0.5f, 1f, s));
                if (bottom < h) h = bottom;
            }
            // за лінією берега "вологість" швидко спадає: пісок лише смужкою біля води
            float shoreWet = l.water - h - Math.max(0f, s - 1f) * 9f;
            if (shoreWet > pWet) {
                pWet = shoreWet;
                pWater = l.water;
            }
        }
        return h;
    }

    /**
     * Висота вузла детальної сітки (індекси — у клітинках 8 м від центру землі).
     * На межах супершматків (кожні 512 м) детальна сітка стикається з грубою (32 м), тому там проміжні вузли
     * беруться лінійно між вузлами грубої сітки: край збігається точно, і шва на обрії не видно.
     */
    private float vertexHeight(int gi, int gj) {
        final int border = (int) (SUPER / CELL), coarse = (int) (FAR_CELL / CELL);
        float x = cx + gi * CELL, z = cz + gj * CELL;
        if (Math.floorMod(gi, border) == 0 && Math.floorMod(gj, coarse) != 0) {
            int j0 = Math.floorDiv(gj, coarse) * coarse;
            float a = heightRaw(x, cz + j0 * CELL), b = heightRaw(x, cz + (j0 + coarse) * CELL);
            return stitched(x, z, a + (b - a) * (gj - j0) / (float) coarse);
        }
        if (Math.floorMod(gj, border) == 0 && Math.floorMod(gi, coarse) != 0) {
            int i0 = Math.floorDiv(gi, coarse) * coarse;
            float a = heightRaw(cx + i0 * CELL, z), b = heightRaw(cx + (i0 + coarse) * CELL, z);
            return stitched(x, z, a + (b - a) * (gi - i0) / (float) coarse);
        }
        return heightRaw(x, z);
    }

    /**
     * Висота вузла на шві з грубою сіткою. Груба сітка не "бачить" вузького русла, тож підігнаний під неї вузол
     * став би греблею впоперек річки; біля води лишаємо справжню (нижчу) висоту — щілину закриває "спідниця" грубого шматка.
     */
    private float stitched(float x, float z, float coarseHeight) {
        float exact = heightRaw(x, z);
        return pWet > -1.2f ? Math.min(exact, coarseHeight) : coarseHeight;
    }

    /** Висота поверхні в точці — з тих самих трикутників (сітка 8 м), що й детальний меш. */
    public float height(float x, float z) {
        float fu = (x - cx) / CELL, fv = (z - cz) / CELL;
        int i = (int) Math.floor(fu), j = (int) Math.floor(fv);
        float[] h = null;
        for (int k = 0; k < 2; k++) {
            if (cacheI[k] == i && cacheJ[k] == j) h = cacheH[k];
        }
        if (h == null) {
            int k = cacheNext;
            cacheNext = 1 - cacheNext;
            h = cacheH[k];
            float water = Float.NEGATIVE_INFINITY;
            h[0] = vertexHeight(i, j);
            if (pWet > -3f) water = Math.max(water, pWater);
            h[1] = vertexHeight(i + 1, j);
            if (pWet > -3f) water = Math.max(water, pWater);
            h[2] = vertexHeight(i, j + 1);
            if (pWet > -3f) water = Math.max(water, pWater);
            h[3] = vertexHeight(i + 1, j + 1);
            if (pWet > -3f) water = Math.max(water, pWater);
            cacheWater[k] = water;
            cacheI[k] = i;
            cacheJ[k] = j;
            lastWater = water;
        } else {
            lastWater = cacheWater[cacheI[0] == i && cacheJ[0] == j ? 0 : 1];
        }
        float s = fu - i, t = fv - j;
        if (s + t <= 1f) return h[0] + (h[1] - h[0]) * s + (h[2] - h[0]) * t;
        return h[3] + (h[2] - h[3]) * (1f - s) + (h[1] - h[3]) * (1f - t);
    }

    /** Розвідка землі при створенні: місце появи гравця, маяки, висхідні потоки. */
    private void survey() {
        final int step = 250, count = 37;
        float[] rel = new float[count * count], mount = new float[count * count], low = new float[count * count];
        float[] cut = new float[count * count], edge = new float[count * count];
        for (int j = 0; j < count; j++) {
            for (int i = 0; i < count; i++) {
                int k = j * count + i;
                heightRaw(cx - 4500f + i * step, cz - 4500f + j * step);
                rel[k] = pRel;
                mount[k] = pMount;
                low[k] = pLow;
                cut[k] = pCut;
                edge[k] = pEdge;
            }
        }
        pickTowns(rel, mount, cut, edge, count, step);
        if (towns.size > 0) {
            // гравець з'являється на дорозі перед найближчим до центру містечком, обличчям до нього
            Town t = towns.first();
            float sx = t.x - t.dirX * (t.radius + 34f), sz = t.z - t.dirZ * (t.radius + 34f);
            spawn.set(sx, heightRaw(sx, sz), sz);
            spawnYaw = MathUtils.atan2(t.dirX, t.dirZ);
        } else {
            int spawnIndex = (count / 2) * count + count / 2;
            float best = Float.MAX_VALUE;
            for (int k = 0; k < rel.length; k++) {
                if (mount[k] > 0.04f || low[k] > 0.1f || cut[k] > 0.04f || rel[k] < 4f || rel[k] > 50f) continue;
                float dx = -4500f + (k % count) * step, dz = -4500f + (k / count) * step;
                float d = dx * dx + dz * dz;
                if (d < best) {
                    best = d;
                    spawnIndex = k;
                }
            }
            float sx = cx - 4500f + (spawnIndex % count) * step, sz = cz - 4500f + (spawnIndex / count) * step;
            spawn.set(sx, heightRaw(sx, sz), sz);
        }
        buildRoads();
        pickCaves(rel, mount, low, cut, edge, count, step);
        pickLakes(rel, mount, cut, edge, count, step);
        buildRivers();
        buildBridges();
        placeHuts();

        boolean[] used = new boolean[rel.length];
        pickBeacons(rel, edge, used, count, step, 4, 0, cut, mount, low);   // найвищі вершини
        pickBeacons(rel, edge, used, count, step, 2, 1, cut, mount, low);   // найглибші низовини
        pickBeacons(rel, edge, used, count, step, 2, 2, cut, mount, low);   // яри
        pickBeacons(rel, edge, used, count, step, 1, 3, cut, mount, low);   // найдальша рівнина
        // і по маяку на дні кожної печери: його промінь б'є крізь провалля в небо
        for (Cave c : caves) beacons.add(new Vector3(c.x, c.floorY, c.z));

        // висхідні потоки: по одному на клітинку 520 м (не в кожній), вищі біля гір — ними піднімаються на хребти
        Random random = new Random(977);
        for (float gz = -4700f; gz < 4700f; gz += 520f) {
            for (float gx = -4700f; gx < 4700f; gx += 520f) {
                if (random.nextFloat() > 0.5f) continue;
                float x = cx + gx + random.nextFloat() * 400f, z = cz + gz + random.nextFloat() * 400f;
                float ground = heightRaw(x, z);
                if (pEdge < 500f || pWet > -2f || townAt(x, z, 30f) >= 0 || caveNear(x, z, 80f) != null) continue;
                updrafts.add(x, z, ground, ground + 230f + 330f * pMount);
            }
        }
    }

    /** Середній рівень місцевості довкола точки, якщо вона спокійна (без ярів, гір і перепадів), інакше NaN. */
    private float calm(float x, float z, float radius, float maxDelta) {
        heightRaw(x, z);
        float min = pRel, max = pRel, sum = pRel;
        for (int a = 0; a < 8; a++) {
            heightRaw(x + MathUtils.cosDeg(a * 45f) * radius, z + MathUtils.sinDeg(a * 45f) * radius);
            if (pCut > 0.04f || pMount > 0.1f) return Float.NaN;
            min = Math.min(min, pRel);
            max = Math.max(max, pRel);
            sum += pRel;
        }
        return max - min > maxDelta ? Float.NaN : sum / 9f;
    }

    private void flatten(float x, float z, float radius, float level) {
        flatX[flatCount] = x;
        flatZ[flatCount] = z;
        flatR[flatCount] = radius;
        flatRel[flatCount] = level;
        flatCount++;
    }

    /**
     * Містечка стають на спокійних рівнинах і в низовинах: перше — якнайближче до центру землі, кожне наступне —
     * якнайдалі від уже поставлених (але не ближче 1.3 км), тож вони розходяться по всій країні.
     */
    private void pickTowns(float[] rel, float[] mount, float[] cut, float[] edge, int count, int step) {
        float[] level = new float[rel.length];
        for (int k = 0; k < rel.length; k++) {
            level[k] = Float.NaN;
            if (mount[k] > 0.04f || cut[k] > 0.04f || rel[k] < -66f || rel[k] > 70f || edge[k] < 1000f) continue;
            level[k] = calm(cx - 4500f + (k % count) * step, cz - 4500f + (k / count) * step, 95f, 13f);
        }
        Random random = new Random(4242);
        while (towns.size < MAX_TOWNS) {
            int best = -1;
            float bestScore = Float.NEGATIVE_INFINITY;
            for (int k = 0; k < rel.length; k++) {
                if (Float.isNaN(level[k])) continue;
                float x = cx - 4500f + (k % count) * step, z = cz - 4500f + (k / count) * step;
                float score;
                if (towns.size == 0) {
                    score = -((x - cx) * (x - cx) + (z - cz) * (z - cz));
                } else {
                    score = Float.MAX_VALUE;
                    for (Town t : towns) score = Math.min(score, (t.x - x) * (t.x - x) + (t.z - z) * (t.z - z));
                    if (score < 1300f * 1300f) continue;
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = k;
                }
            }
            if (best < 0) break;
            Town t = new Town();
            t.index = towns.size;
            t.x = cx - 4500f + (best % count) * step;
            t.z = cz - 4500f + (best / count) * step;
            t.rel = level[best];
            t.y = cy + t.rel;
            t.radius = 70f + random.nextFloat() * 25f;
            float angle = random.nextFloat() * MathUtils.PI2;
            t.dirX = MathUtils.cos(angle);
            t.dirZ = MathUtils.sin(angle);
            t.name0 = t.index % NAME_A_EN.length;
            t.name1 = random.nextInt(NAME_B_EN.length);
            level[best] = Float.NaN;
            layout(t, random);
            towns.add(t);
            flatten(t.x, t.z, t.radius, t.rel);
            // копиці стоять уже за межею рівного майданчика — їхню висоту беремо з готового рельєфу
            for (int k = 0; k < 5; k++) {
                float a = random.nextFloat() * MathUtils.PI2, r = t.radius + 18f + random.nextFloat() * 42f;
                t.hay[k * 3] = t.x + MathUtils.cos(a) * r;
                t.hay[k * 3 + 2] = t.z + MathUtils.sin(a) * r;
                t.hay[k * 3 + 1] = heightRaw(t.hay[k * 3], t.hay[k * 3 + 2]);
            }
        }
    }

    /** Розставляє будинки вздовж головної та поперечної вулиць, млин — на околиці, ліхтарі — довкола площі. */
    private void layout(Town t, Random random) {
        float px = -t.dirZ, pz = t.dirX;
        int n = 0;
        for (int street = 0; street < 2; street++) {
            float ax = street == 0 ? t.dirX : px, az = street == 0 ? t.dirZ : pz;      // вісь вулиці
            float bx = -az, bz = ax;                                                     // упоперек вулиці
            float reach = street == 0 ? t.radius - 12f : t.radius * 0.72f - 6f;
            for (int end = -1; end <= 1; end += 2) {
                for (int side = -1; side <= 1; side += 2) {
                    float along = 21f + random.nextFloat() * 3f;
                    while (n < MAX_HOUSES) {
                        float roll = random.nextFloat();
                        int style = roll < 0.22f ? 1 : roll < 0.36f ? 2 : 0;           // 1 — двоповерховий, 2 — довга комора
                        float hw = style == 2 ? 4.6f + random.nextFloat() * 1.2f : 3.1f + random.nextFloat();
                        float hd = 2.6f + random.nextFloat() * 0.8f;
                        if (along + hw * 2f > reach) break;
                        along += hw;
                        if (random.nextFloat() < 0.14f) {                               // порожня ділянка — садок
                            along += hw + 4f;
                            continue;
                        }
                        float lateral = 6.2f + hd + random.nextFloat() * 1.5f;
                        t.hx[n] = t.x + ax * along * end + bx * lateral * side;
                        t.hz[n] = t.z + az * along * end + bz * lateral * side;
                        t.hfx[n] = -bx * side;
                        t.hfz[n] = -bz * side;
                        t.hw[n] = hw;
                        t.hd[n] = hd;
                        t.hh[n] = style == 1 ? 5.4f + random.nextFloat() * 0.8f : 3.1f + random.nextFloat() * 0.7f;
                        t.hroof[n] = 2f + random.nextFloat();
                        t.hstyle[n] = style;
                        t.hcolor[n] = random.nextInt(1000);
                        n++;
                        along += hw + 2.2f + random.nextFloat() * 2.5f;
                    }
                }
            }
        }
        t.houses = n;
        float mx = (t.dirX + px) * 0.7071f, mz = (t.dirZ + pz) * 0.7071f;
        t.millX = t.x + mx * (t.radius - 7f);
        t.millZ = t.z + mz * (t.radius - 7f);
        t.millDirX = -mx;
        t.millDirZ = -mz;
        for (int k = 0; k < 4; k++) {
            float a = (33f + k * 90f) * MathUtils.degreesToRadians;
            float c = MathUtils.cos(a) * 12.5f, sn = MathUtils.sin(a) * 12.5f;
            t.lamps[k * 3] = t.x + t.dirX * c + px * sn;
            t.lamps[k * 3 + 1] = t.y + 3.55f;
            t.lamps[k * 3 + 2] = t.z + t.dirZ * c + pz * sn;
        }
    }

    /** Дороги: кожне містечко з'єднується з одним-двома найближчими, якщо між ними немає гір. Дорога злегка петляє. */
    private void buildRoads() {
        int[] degree = new int[towns.size];
        IntArray pairs = new IntArray();
        for (int i = 0; i < towns.size; i++) {
            Town a = towns.get(i);
            while (degree[i] < 2) {
                int best = -1;
                float bestDist = 3800f * 3800f;
                for (int j = 0; j < towns.size; j++) {
                    if (j == i || degree[j] >= 3 || pairs.contains(Math.min(i, j) * 64 + Math.max(i, j))) continue;
                    Town b = towns.get(j);
                    float d = (a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z);
                    if (d >= bestDist) continue;
                    boolean open = true;
                    for (int k = 1; k < 14 && open; k++) {
                        heightRaw(a.x + (b.x - a.x) * k / 14f, a.z + (b.z - a.z) * k / 14f);
                        if (pMount > 0.3f) open = false;
                    }
                    if (!open) continue;
                    bestDist = d;
                    best = j;
                }
                if (best < 0) break;
                pairs.add(Math.min(i, best) * 64 + Math.max(i, best));
                degree[i]++;
                degree[best]++;
                Town b = towns.get(best);
                float length = (float) Math.sqrt(bestDist), nx = -(b.z - a.z) / length, nz = (b.x - a.x) / length;
                int parts = Math.max(2, Math.round(length / 240f));
                float lastX = a.x, lastZ = a.z;
                for (int k = 1; k <= parts; k++) {
                    float tt = k / (float) parts;
                    float bend = noise.noise(k * 0.83f + i * 7.1f, best * 3.7f) * 110f * MathUtils.sin(tt * MathUtils.PI);
                    float x = a.x + (b.x - a.x) * tt + nx * bend, z = a.z + (b.z - a.z) * tt + nz * bend;
                    roads.add(lastX, lastZ, x, z);
                    lastX = x;
                    lastZ = z;
                }
            }
        }
    }

    /** Три печери на рівнинах: перша неподалік від місця появи гравця, решта — якнайдалі одна від одної. */
    private void pickCaves(float[] rel, float[] mount, float[] low, float[] cut, float[] edge, int count, int step) {
        Random random = new Random(808);
        for (int n = 0; n < 3; n++) {
            int best = -1;
            float bestScore = Float.NEGATIVE_INFINITY, bestLevel = 0f;
            for (int k = 0; k < rel.length; k++) {
                if (mount[k] > 0.04f || cut[k] > 0.04f || low[k] > 0.3f || rel[k] < 6f || rel[k] > 80f || edge[k] < 900f) continue;
                // зсуваємо з вузла сітки, щоб печера не стала точно на місці містечка чи маяка
                float x = cx - 4500f + (k % count) * step + 90f, z = cz - 4500f + (k / count) * step + 70f;
                if (townAt(x, z, 330f) >= 0) continue;
                float score;
                if (n == 0) {
                    float d = spawn.dst(x, spawn.y, z);
                    if (d < 260f) continue;
                    score = -d;
                } else {
                    score = Float.MAX_VALUE;
                    for (Cave c : caves) score = Math.min(score, (c.x - x) * (c.x - x) + (c.z - z) * (c.z - z));
                    if (score < 1800f * 1800f) continue;
                }
                if (score <= bestScore) continue;
                float level = calm(x, z, 60f, 9f);
                if (Float.isNaN(level)) continue;
                bestScore = score;
                bestLevel = level;
                best = k;
            }
            if (best < 0) return;
            Cave c = new Cave();
            c.x = cx - 4500f + (best % count) * step + 90f;
            c.z = cz - 4500f + (best / count) * step + 70f;
            c.rel = bestLevel;
            c.surfaceY = cy + c.rel;
            c.floorY = c.surfaceY - CAVE_DEPTH;
            for (int k = 0; k < 7; k++) {
                float a = k * MathUtils.PI2 / 7f + random.nextFloat() * 0.5f, r = 15f + random.nextFloat() * 7f;
                c.gems.add(c.x + MathUtils.cos(a) * r, c.floorY, c.z + MathUtils.sin(a) * r, random.nextInt(CAVE_GEMS.length));
            }
            caves.add(c);
            flatten(c.x, c.z, CAVE_FLAT, c.rel);
        }
    }

    /** Найменша відстань від точки до доріг. */
    private float roadDistance(float x, float z) {
        float[] r = roads.items;
        float best = Float.MAX_VALUE;
        for (int o = 0; o < roads.size; o += 4) {
            float ex = r[o + 2] - r[o], ez = r[o + 3] - r[o + 1];
            float t = MathUtils.clamp(((x - r[o]) * ex + (z - r[o + 1]) * ez) / (ex * ex + ez * ez), 0f, 1f);
            float dx = x - r[o] - ex * t, dz = z - r[o + 1] - ez * t;
            best = Math.min(best, dx * dx + dz * dz);
        }
        return (float) Math.sqrt(best);
    }

    /** Номер озера, до якого (з запасом від берега) належить точка, або -1. */
    public int lakeAt(float x, float z, float margin) {
        for (int i = 0; i < lakes.size; i++) {
            Lake l = lakes.get(i);
            float dx = x - l.x, dz = z - l.z, r = l.radius + margin;
            if (dx * dx + dz * dz < r * r) return i;
        }
        return -1;
    }

    public String lakeName(int index, boolean uk) {
        return uk ? LAKE_UK[index % LAKE_UK.length] + " озеро" : LAKE_EN[index % LAKE_EN.length] + " Lake";
    }

    /**
     * Озера лежать на спокійних рівнинах і в низовинах, подалі від містечок, доріг і печер:
     * перше — неподалік від місця появи гравця, решта — якнайдалі одне від одного.
     */
    private void pickLakes(float[] rel, float[] mount, float[] cut, float[] edge, int count, int step) {
        Random random = new Random(3131);
        while (lakes.size < MAX_LAKES) {
            float radius = 70f + random.nextFloat() * 55f;
            int best = -1;
            float bestScore = Float.NEGATIVE_INFINITY, bestLevel = 0f;
            for (int k = 0; k < rel.length; k++) {
                if (mount[k] > 0.04f || cut[k] > 0.04f || rel[k] < -64f || rel[k] > 60f || edge[k] < 1100f) continue;
                float x = cx - 4500f + (k % count) * step + 130f, z = cz - 4500f + (k / count) * step + 40f;
                float score;
                if (lakes.size == 0) {
                    float d = spawn.dst(x, spawn.y, z);
                    if (d < 330f) continue;
                    score = -d;
                } else {
                    score = Float.MAX_VALUE;
                    for (Lake l : lakes) score = Math.min(score, (l.x - x) * (l.x - x) + (l.z - z) * (l.z - z));
                    if (score < 1500f * 1500f) continue;
                }
                if (score <= bestScore) continue;
                if (townAt(x, z, radius + 150f) >= 0 || caveNear(x, z, radius + 140f) != null) continue;
                if (roadDistance(x, z) < radius + 40f) continue;
                float level = calm(x, z, radius + 20f, 14f);
                if (Float.isNaN(level)) continue;
                bestScore = score;
                bestLevel = level;
                best = k;
            }
            if (best < 0) return;
            Lake l = new Lake();
            l.index = lakes.size;
            l.x = cx - 4500f + (best % count) * step + 130f;
            l.z = cz - 4500f + (best / count) * step + 40f;
            l.radius = radius;
            l.level = cy + bestLevel - 1.2f;
            l.water = l.level - 0.5f;
            l.seed = 13.7f + l.index * 9.3f;
            flatten(l.x, l.z, radius + 22f, bestLevel - 1.2f);
            lakes.add(l);
        }
    }

    /**
     * Річки. Землю накрито сіткою вузлів (100 м); від витоку на височині шукаємо найдешевший шлях до озера
     * або до вже прокладеної річки (алгоритм Дейкстри: підйом коштує дорого, тож шлях сам знаходить долини
     * й обходить гори, яри, містечка та печери). Потім шлях згладжується, злегка петляє, а рівень води
     * вздовж нього лише спадає — там, де земля вища, річка прорізає собі русло.
     */
    private void buildRivers() {
        final int n = 91;
        final float step = 100f, origin = -4500f;
        float[] nh = new float[n * n], nMount = new float[n * n];
        boolean[] blocked = new boolean[n * n];
        int[] sinkLake = new int[n * n];
        float[] sinkX = new float[n * n], sinkZ = new float[n * n], sinkLevel = new float[n * n];
        boolean[] sink = new boolean[n * n];
        IntArray sources = new IntArray();
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                float x = cx + origin + i * step, z = cz + origin + j * step;
                float ravine = 0f;
                for (int a = 0; a < 8; a++) {
                    heightRaw(x + MathUtils.cosDeg(a * 45f) * 55f, z + MathUtils.sinDeg(a * 45f) * 55f);
                    ravine = Math.max(ravine, pCut);
                }
                nh[k] = heightRaw(x, z);
                nMount[k] = pMount;
                sinkLake[k] = -1;
                blocked[k] = Math.max(ravine, pCut) > 0.08f || pEdge < 700f || townAt(x, z, 150f) >= 0 || caveNear(x, z, 160f) != null;
                for (Lake l : lakes) {
                    float d2 = (l.x - x) * (l.x - x) + (l.z - z) * (l.z - z), reach = Math.max(l.radius * 0.8f, 75f);
                    if (d2 < reach * reach) {
                        sink[k] = true;
                        sinkX[k] = l.x;
                        sinkZ[k] = l.z;
                        sinkLevel[k] = l.water;
                        blocked[k] = false;
                    } else if (d2 < (l.radius + 60f) * (l.radius + 60f)) {
                        blocked[k] = false;
                    }
                }
                if (!blocked[k] && !sink[k] && nh[k] - cy > 45f && nh[k] - cy < 260f && pMount < 0.6f && pEdge > 1300f) sources.add(k);
            }
        }
        Random random = new Random(7171);
        FloatArray starts = new FloatArray();
        float[] dist = new float[n * n];
        int[] from = new int[n * n];
        FloatArray path = new FloatArray(), smooth = new FloatArray(), level = new FloatArray();
        int built = 0;
        for (int attempt = 0; attempt < 30 && built < 6 && sources.size > 0; attempt++) {
            // черговий витік — якнайдалі від попередніх
            int source = -1;
            float bestScore = -1f;
            for (int q = 0; q < 60; q++) {
                int k = sources.get(random.nextInt(sources.size));
                float x = cx + origin + (k % n) * step, z = cz + origin + (k / n) * step;
                float score = 4000f * 4000f;
                for (int e = 0; e < starts.size; e += 2) {
                    score = Math.min(score, (starts.get(e) - x) * (starts.get(e) - x) + (starts.get(e + 1) - z) * (starts.get(e + 1) - z));
                }
                if (score > bestScore) {
                    bestScore = score;
                    source = k;
                }
            }
            starts.add(cx + origin + (source % n) * step, cz + origin + (source / n) * step);

            // Дейкстра від витоку до найближчого стоку
            java.util.Arrays.fill(dist, Float.MAX_VALUE);
            PriorityQueue<long[]> queue = new PriorityQueue<long[]>(256, new java.util.Comparator<long[]>() {
                @Override
                public int compare(long[] a, long[] b) {
                    return Long.compare(a[0], b[0]);
                }
            });
            dist[source] = 0f;
            from[source] = -1;
            queue.add(new long[] {0L, source});
            int end = -1;
            while (!queue.isEmpty()) {
                long[] top = queue.poll();
                int k = (int) top[1];
                if (top[0] > (long) (dist[k] * 16f) + 1L) continue;
                if (sink[k]) {
                    end = k;
                    break;
                }
                int i = k % n, j = k / n;
                for (int b = -1; b <= 1; b++) {
                    for (int a = -1; a <= 1; a++) {
                        if ((a == 0 && b == 0) || i + a < 0 || i + a >= n || j + b < 0 || j + b >= n) continue;
                        int m = (j + b) * n + i + a;
                        if (blocked[m]) continue;
                        float cost = (a != 0 && b != 0 ? 141f : 100f) * (1f + 2f * nMount[m])
                            + 45f * Math.max(0f, nh[m] - nh[k]) + 30f * hash(i + a, j + b, 71);
                        if (dist[k] + cost < dist[m]) {
                            dist[m] = dist[k] + cost;
                            from[m] = k;
                            queue.add(new long[] {(long) (dist[m] * 16f), m});
                        }
                    }
                }
            }
            if (end < 0) continue;
            path.clear();
            path.add(sinkX[end], sinkZ[end]);
            int nodes = 0;
            for (int k = end; k >= 0; k = from[k], nodes++) {
                if (k != end || sinkLake[k] != -2) path.add(cx + origin + (k % n) * step, cz + origin + (k / n) * step);
            }
            if (nodes < 7 || nodes > 60) continue;
            // шлях іде від стоку до витоку — перевертаємо
            for (int a = 0, b = path.size - 2; a < b; a += 2, b -= 2) {
                float tx = path.get(a), tz = path.get(a + 1);
                path.set(a, path.get(b));
                path.set(a + 1, path.get(b + 1));
                path.set(b, tx);
                path.set(b + 1, tz);
            }
            // згладжування зрізанням кутів (двічі), кінці лишаються на місці
            for (int pass = 0; pass < 2; pass++) {
                smooth.clear();
                smooth.add(path.get(0), path.get(1));
                for (int p = 0; p + 3 < path.size; p += 2) {
                    float ax = path.get(p), az = path.get(p + 1), bx = path.get(p + 2), bz = path.get(p + 3);
                    smooth.add(ax * 0.75f + bx * 0.25f, az * 0.75f + bz * 0.25f);
                    smooth.add(ax * 0.25f + bx * 0.75f, az * 0.25f + bz * 0.75f);
                }
                smooth.add(path.get(path.size - 2), path.get(path.size - 1));
                path.clear();
                path.addAll(smooth);
            }
            // рівномірні точки через ~24 м і легке петляння
            smooth.clear();
            float total = 0f;
            for (int p = 0; p + 3 < path.size; p += 2) total += Vector3.dst(path.get(p), 0f, path.get(p + 1), path.get(p + 2), 0f, path.get(p + 3));
            int points = Math.max(8, (int) (total / 24f));
            float phase = random.nextFloat() * MathUtils.PI2, wave = 150f + random.nextFloat() * 60f;
            int seg = 0;
            float segStart = 0f;
            for (int q = 0; q <= points; q++) {
                float target = total * q / points;
                float segLen = Vector3.dst(path.get(seg), 0f, path.get(seg + 1), path.get(seg + 2), 0f, path.get(seg + 3));
                while (seg + 5 < path.size && segStart + segLen < target) {
                    segStart += segLen;
                    seg += 2;
                    segLen = Vector3.dst(path.get(seg), 0f, path.get(seg + 1), path.get(seg + 2), 0f, path.get(seg + 3));
                }
                float t = segLen < 0.01f ? 0f : MathUtils.clamp((target - segStart) / segLen, 0f, 1f);
                float ax = path.get(seg), az = path.get(seg + 1), bx = path.get(seg + 2), bz = path.get(seg + 3);
                float taper = Island.smooth(0f, 110f, Math.min(target, total - target));
                float bend = MathUtils.sin(target / wave * MathUtils.PI2 + phase) * 11f * taper;
                float len = Math.max(0.01f, segLen);
                smooth.add(ax + (bx - ax) * t - (bz - az) / len * bend, az + (bz - az) * t + (bx - ax) / len * bend);
            }
            // рівень води: від витоку лише вниз; під кінець плавно підходить до рівня озера чи річки, куди впадає.
            // Де шлях перетинає яр, надто високий горб чи місце, нижче за гирло, річка "починається заново" нижче за течією:
            // лишається тільки придатний хвіст шляху.
            level.clear();
            int first = 0;
            float current = 0f, endLevel = sinkLevel[end];
            for (int p = 0; p < smooth.size; p += 2) {
                float ground = heightRaw(smooth.get(p), smooth.get(p + 1));
                boolean fresh = p / 2 == first;
                if (pCut > 0.2f || (p < smooth.size - 8 && townAt(smooth.get(p), smooth.get(p + 1), 70f) >= 0)
                    || (smooth.size - p > 24 && ground < endLevel - 3f)) {
                    first = p / 2 + 1;
                    level.add(0f);
                    continue;
                }
                ground = Math.max(ground, endLevel + 0.6f);                     // дно озера чи іншої річки не тягне рівень униз
                if (!fresh && ground - Math.min(current - 0.03f, ground - 0.6f) > 20f) {
                    first = p / 2;                                              // надто глибокий каньйон — витік переноситься сюди
                    fresh = true;
                }
                current = fresh ? ground - 0.8f : Math.min(current - 0.03f, ground - 0.6f);
                level.add(current);
            }
            int count = smooth.size / 2;
            if (count - first < 26) continue;
            for (int p = count - 1, back = 0; p >= first; p--, back++) {
                level.set(p, Math.max(endLevel, Math.min(level.get(p), endLevel + 0.05f * back * total / points)));
            }
            // записуємо відрізки з нормалями берегів (усереднені у вузлах, щоб стрічка води не рвалася на вигинах)
            for (int p = first; p + 1 < count; p++) {
                float ax = smooth.get(p * 2), az = smooth.get(p * 2 + 1), bx = smooth.get(p * 2 + 2), bz = smooth.get(p * 2 + 3);
                rivers.add(ax, az, bx, bz);
                rivers.add(level.get(p), level.get(p + 1));
                for (int e = 0; e < 2; e++) {
                    int c0 = Math.max(first, p + e - 1), c1 = Math.min(count - 1, p + e + 1);
                    float tx = smooth.get(c1 * 2) - smooth.get(c0 * 2), tz = smooth.get(c1 * 2 + 1) - smooth.get(c0 * 2 + 1);
                    float tl = Math.max(0.01f, (float) Math.sqrt(tx * tx + tz * tz));
                    rivers.add(-tz / tl, tx / tl);
                }
                for (int e = 0; e < 2; e++) {
                    float x = smooth.get((p + e) * 2), z = smooth.get((p + e) * 2 + 1), alpha = 1f;
                    if (p + e == count - 1 && sinkLake[end] == -2) alpha = 0f;
                    for (Lake l : lakes) {
                        float dx = x - l.x, dz = z - l.z, dl = (float) Math.sqrt(dx * dx + dz * dz);
                        if (dl < l.radius + 10f) alpha = Math.min(alpha, Island.smooth(0.7f, 1.05f, dl / (l.radius * lakeShape(l, dx, dz, dl))));
                    }
                    rivers.add(alpha);
                }
            }
            indexRivers();
            built++;
            // у цю річку можуть впадати наступні
            for (int p = first + 2; p < count - 2; p++) {
                float x = smooth.get(p * 2), z = smooth.get(p * 2 + 1);
                int i = Math.round((x - cx - origin) / step), j = Math.round((z - cz - origin) / step);
                if (i < 0 || i >= n || j < 0 || j >= n) continue;
                int k = j * n + i;
                if (sink[k]) continue;
                sink[k] = true;
                sinkLake[k] = -2;
                sinkX[k] = x;
                sinkZ[k] = z;
                sinkLevel[k] = level.get(p);
                blocked[k] = false;
            }
        }
    }

    /** Розкладає відрізки річок по клітинках 128 м, щоб heightRaw перевіряв лише найближчі. */
    private void indexRivers() {
        riverCells = new IntArray[RIVER_N * RIVER_N];
        float[] r = rivers.items;
        for (int o = 0; o < rivers.size; o += RIVER_STRIDE) {
            int i0 = (int) ((Math.min(r[o], r[o + 2]) - RIVER_REACH - cx + RIVER_HALF) / RIVER_CELL);
            int i1 = (int) ((Math.max(r[o], r[o + 2]) + RIVER_REACH - cx + RIVER_HALF) / RIVER_CELL);
            int j0 = (int) ((Math.min(r[o + 1], r[o + 3]) - RIVER_REACH - cz + RIVER_HALF) / RIVER_CELL);
            int j1 = (int) ((Math.max(r[o + 1], r[o + 3]) + RIVER_REACH - cz + RIVER_HALF) / RIVER_CELL);
            for (int j = Math.max(0, j0); j <= Math.min(RIVER_N - 1, j1); j++) {
                for (int i = Math.max(0, i0); i <= Math.min(RIVER_N - 1, i1); i++) {
                    if (riverCells[j * RIVER_N + i] == null) riverCells[j * RIVER_N + i] = new IntArray(8);
                    riverCells[j * RIVER_N + i].add(o);
                }
            }
        }
    }

    /** Мости: там, де дорога перетинає річку (не надто навскоси), через русло перекидається кам'яний місток. */
    private void buildBridges() {
        float[] rd = roads.items, rv = rivers.items;
        for (int a = 0; a < roads.size; a += 4) {
            float ax = rd[a], az = rd[a + 1], adx = rd[a + 2] - ax, adz = rd[a + 3] - az;
            float alen = (float) Math.sqrt(adx * adx + adz * adz);
            for (int b = 0; b < rivers.size; b += RIVER_STRIDE) {
                float bx = rv[b], bz = rv[b + 1], bdx = rv[b + 2] - bx, bdz = rv[b + 3] - bz;
                float cross = adx * bdz - adz * bdx;
                if (Math.abs(cross) < 1e-4f) continue;
                float t = ((bx - ax) * bdz - (bz - az) * bdx) / cross, u = ((bx - ax) * adz - (bz - az) * adx) / cross;
                if (t < 0f || t > 1f || u < 0f || u >= 1f) continue;
                float blen = (float) Math.sqrt(bdx * bdx + bdz * bdz), sin = Math.abs(cross) / (alen * blen);
                if (sin < 0.45f) continue;
                float px = ax + adx * t, pz = az + adz * t, dirX = adx / alen, dirZ = adz / alen;
                boolean close = false;
                for (int k = 0; k < decks.size; k += DECK_STRIDE) {
                    if (Vector3.dst2(decks.get(k), 0f, decks.get(k + 1), px, 0f, pz) < 70f * 70f) close = true;
                }
                if (close) continue;
                float half = Math.min(44f, (RIVER_BANK + 5f) / sin + 2f), water = rv[b + 4] + (rv[b + 5] - rv[b + 4]) * u;
                float yA = heightRaw(px - dirX * half, pz - dirZ * half), yB = heightRaw(px + dirX * half, pz + dirZ * half);
                float arch = Math.max(0.9f, water + 2.7f - (yA + yB) * 0.5f);
                decks.add(px, pz, dirX, dirZ);
                decks.add(half, 3.2f, yA, yB);
                decks.add(arch, 0f);
            }
        }
    }

    /** Висота настилу (моста чи причалу) над точкою або -нескінченність, якщо настилу тут немає. */
    private float deckAt(float x, float z) {
        float[] d = decks.items;
        float best = Float.NEGATIVE_INFINITY;
        for (int o = 0; o < decks.size; o += DECK_STRIDE) {
            float dx = x - d[o], dz = z - d[o + 1], half = d[o + 4];
            if (dx > half || dx < -half || dz > half || dz < -half) continue;
            float along = dx * d[o + 2] + dz * d[o + 3], side = -dx * d[o + 3] + dz * d[o + 2];
            if (along > half || along < -half || side > d[o + 5] || side < -d[o + 5]) continue;
            best = Math.max(best, deckY(o, along / half));
        }
        return best;
    }

    private float deckY(int o, float u) {
        float[] d = decks.items;
        return d[o + 6] + (d[o + 7] - d[o + 6]) * (u + 1f) * 0.5f + d[o + 8] * (1f - u * u);
    }

    /**
     * Хатинки. Біля кожного озера — рибальська, з причалом; ще зо два десятки розкидано по лісах, луках
     * і гірських схилах: зруб на кам'яній підмурівці, дровітня, ліхтар, подекуди вогнище.
     */
    private void placeHuts() {
        Random random = new Random(606);
        for (Lake l : lakes) {
            for (int tries = 0, placed = 0; tries < 8 && placed < (l.radius > 95f ? 2 : 1); tries++) {
                float a = random.nextFloat() * MathUtils.PI2, dx = MathUtils.cos(a), dz = MathUtils.sin(a);
                float shore = l.radius * lakeShape(l, dx, dz, 1f);
                float x = l.x + dx * (shore + 10f), z = l.z + dz * (shore + 10f);
                if (riverDistance(x, z) < 60f || hutNear(x, z, 60f)) continue;
                huts.add(x, l.level, z, -dx);
                huts.add(-dz, 1f, random.nextFloat());
                // причал — трохи збоку від хатинки, від берега в озеро
                float sx = l.x + dx * (shore + 3f) - dz * 5.5f, sz = l.z + dz * (shore + 3f) + dx * 5.5f;
                decks.add(sx - dx * 8f, sz - dz * 8f, -dx, -dz);
                decks.add(10f, 1.3f, l.level + 0.25f, l.level + 0.25f);
                decks.add(0f, 1f);
                placed++;
            }
        }
        for (int tries = 0, placed = 0; tries < 900 && placed < 26; tries++) {
            float x = cx + (random.nextFloat() - 0.5f) * 8600f, z = cz + (random.nextFloat() - 0.5f) * 8600f;
            float y = heightRaw(x, z);
            if (pEdge < 600f || pCut > 0.04f || pWet > -2.5f || pRel < -66f || pRel > 320f) continue;
            if (townAt(x, z, 170f) >= 0 || caveNear(x, z, 90f) != null || lakeAt(x, z, 40f) >= 0 || hutNear(x, z, 380f)) continue;
            if (roadDistance(x, z) < 14f || riverDistance(x, z) < 50f) continue;
            float min = y, max = y;
            for (int k = 0; k < 4; k++) {
                float h = heightRaw(x + MathUtils.cosDeg(k * 90f + 45f) * 5f, z + MathUtils.sinDeg(k * 90f + 45f) * 5f);
                min = Math.min(min, h);
                max = Math.max(max, h);
            }
            if (max - min > 2.4f) continue;
            float a = random.nextFloat() * MathUtils.PI2;
            huts.add(x, max, z, MathUtils.cos(a));
            huts.add(MathUtils.sin(a), 0f, random.nextFloat());
            placed++;
        }
    }

    private boolean hutNear(float x, float z, float radius) {
        for (int o = 0; o < huts.size; o += HUT_STRIDE) {
            if (Vector3.dst2(huts.get(o), 0f, huts.get(o + 2), x, 0f, z) < radius * radius) return true;
        }
        return false;
    }

    public int hutCount() {
        return huts.size / HUT_STRIDE;
    }

    /** Верхівка димаря хатинки. */
    public Vector3 hutChimney(int index, Vector3 out) {
        int o = index * HUT_STRIDE;
        float fx = huts.get(o + 3), fz = huts.get(o + 4);
        return out.set(huts.get(o) - fz * 1.3f - fx * 0.9f, huts.get(o + 1) + 5.2f, huts.get(o + 2) + fx * 1.3f - fz * 0.9f);
    }

    /** Ліхтар біля дверей хатинки. */
    public Vector3 hutLamp(int index, Vector3 out) {
        int o = index * HUT_STRIDE;
        float fx = huts.get(o + 3), fz = huts.get(o + 4);
        return out.set(huts.get(o) + fx * 3.4f - fz * 1.9f, huts.get(o + 1) + 2.85f, huts.get(o + 2) + fz * 3.4f + fx * 1.9f);
    }

    /** Вогнище перед хатинкою (є не в кожної); false, якщо його немає. */
    public boolean hutFire(int index, Vector3 out) {
        int o = index * HUT_STRIDE;
        if (huts.get(o + 5) != 0f || huts.get(o + 6) < 0.45f) return false;
        float fx = huts.get(o + 3), fz = huts.get(o + 4);
        float x = huts.get(o) + fx * 6.5f + fz * 1.5f, z = huts.get(o + 2) + fz * 6.5f - fx * 1.5f;
        out.set(x, height(x, z) + 0.5f, z);
        return true;
    }

    /** Номер містечка, в межах якого (плюс запас) лежить точка, або -1. */
    public int townAt(float x, float z, float margin) {
        for (int i = 0; i < towns.size; i++) {
            Town t = towns.get(i);
            float dx = x - t.x, dz = z - t.z, r = t.radius + margin;
            if (dx * dx + dz * dz < r * r) return i;
        }
        return -1;
    }

    /** Печера, вісь якої ближче ніж radius до точки (відстань лишається в caveDist), або null. */
    private Cave caveNear(float x, float z, float radius) {
        for (int i = 0; i < caves.size; i++) {
            Cave c = caves.get(i);
            float dx = x - c.x, dz = z - c.z;
            if (dx > radius || dx < -radius || dz > radius || dz < -radius) continue;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d < radius) {
                caveDist = d;
                return c;
            }
        }
        return null;
    }

    /**
     * Печера, у порожнині якої перебуває точка (або просто над проваллям, до 14 м над землею), інакше null.
     * Там "дихає" сама печера: розкритий плащ підхоплює вітер і виносить гравця крізь провалля.
     * Відстань до осі печери лишається в {@link #caveDistance()}.
     */
    public Cave caveAround(float x, float y, float z) {
        Cave c = caveNear(x, z, CAVE_R);
        if (c == null || y < c.floorY - 1f || y > c.surfaceY + 14f) return null;
        if (y > c.surfaceY - 2f && caveDist > CAVE_HOLE + 1f) return null;
        return c;
    }

    public float caveDistance() {
        return caveDist;
    }

    public String townName(int index, boolean uk) {
        Town t = towns.get(index);
        return uk ? NAME_A_UK[t.name0] + NAME_B_UK[t.name1] : NAME_A_EN[t.name0] + NAME_B_EN[t.name1];
    }

    /** Верхівка димаря будинку — звідти йде дим. */
    public Vector3 chimney(Town t, int h, Vector3 out) {
        float ax = -t.hfz[h], az = t.hfx[h];
        return out.set(t.hx[h] + ax * t.hw[h] * 0.5f - t.hfx[h] * t.hd[h] * 0.45f, t.y + t.hh[h] + t.hroof[h] * 0.6f + 1.1f,
            t.hz[h] + az * t.hw[h] * 0.5f - t.hfz[h] * t.hd[h] * 0.45f);
    }

    /** Чи годиться місце для пасовиська: відкрита полога рівнина без лісу, не в містечку й не над печерою. */
    public boolean pasture(float x, float z) {
        heightRaw(x, z);
        if (pMount > 0.08f || pCut > 0.04f || pEdge < 500f || pRel < -66f || pRel > 170f) return false;
        if (pWet > -2.5f || townAt(x, z, 40f) >= 0 || caveNear(x, z, 60f) != null || lakeAt(x, z, 30f) >= 0) return false;
        if (riverDistance(x, z) < 55f) return false;
        return noise.fbm((x - cx) * 0.0018f + 70f, (z - cz) * 0.0018f - 13f, 2) < 0.1f;
    }

    // ================================================================== ФІЗИКА ПОВЕРХНІ (з печерами)

    /**
     * Найвища поверхня під точкою, на яку можна стати з висоти fromY. Над печерою поверхонь дві: земля згори
     * та підлога зали; у самому проваллі землі немає — лише підлога далеко внизу.
     */
    public float groundAt(float x, float z, float fromY, float step) {
        float h = height(x, z);
        // у воді гравець не тоне, а пливе: "дно" для нього — трохи нижче від поверхні
        if (lastWater - SWIM > h) h = lastWater - SWIM;
        if (decks.size > 0) {
            // міст чи причал — друга поверхня над землею: на неї стають, якщо вона не вище за крок
            float deck = deckAt(x, z);
            if (deck > h && deck <= fromY + step) return deck;
        }
        Cave c = caveNear(x, z, CAVE_RIM);
        if (c == null) return h <= fromY + step ? h : Float.NEGATIVE_INFINITY;
        if (caveDist >= CAVE_HOLE) {
            // кам'яний край провалля трохи піднятий над землею
            h += RIM_IN + (RIM_OUT - RIM_IN) * (caveDist - CAVE_HOLE) / (CAVE_RIM - CAVE_HOLE);
            if (h <= fromY + step) return h;
        }
        if (caveDist >= CAVE_R) return Float.NEGATIVE_INFINITY;
        return c.floorY <= fromY + step ? c.floorY : Float.NEGATIVE_INFINITY;
    }

    /** Рівень води над точкою (за останнім викликом height/groundAt у тій самій клітинці) або -нескінченність. */
    public float waterLevel(float x, float z) {
        height(x, z);
        return lastWater;
    }

    /** Чи тіло заввишки body, що стоїть ногами в точці, опинилося в товщі землі (з урахуванням порожнини печери). */
    public boolean solidAt(float x, float y, float z, float body, float step) {
        float h = height(x, z);
        Cave c = caveNear(x, z, CAVE_R);
        if (c == null) return y < h - step;
        if (y < c.floorY - step) return true;
        if (caveDist < CAVE_HOLE) return false;
        float k = caveDist / CAVE_R;
        float ceiling = c.floorY + CAVE_H * (float) Math.sqrt(Math.max(0f, 1f - k * k));
        return y + body > ceiling && y < h - step;
    }

    /** kind: 0 — найвище, 1 — найнижче, 2 — яр, 3 — рівнина якнайдалі від місця появи. */
    private void pickBeacons(float[] rel, float[] edge, boolean[] used, int count, int step, int want, int kind,
                             float[] cut, float[] mount, float[] low) {
        for (int n = 0; n < want; n++) {
            int bestIndex = -1;
            float bestScore = Float.NEGATIVE_INFINITY;
            for (int k = 0; k < rel.length; k++) {
                if (used[k] || edge[k] < 900f) continue;
                float x = cx - 4500f + (k % count) * step, z = cz - 4500f + (k / count) * step;
                float score;
                if (kind == 0) score = rel[k];
                else if (kind == 1) score = -rel[k] - cut[k] * 200f;
                else if (kind == 2) score = cut[k] * 100f - Math.abs(rel[k]) * 0.01f;
                else score = mount[k] > 0.04f || low[k] > 0.1f || cut[k] > 0.04f ? Float.NEGATIVE_INFINITY : spawn.dst(x, spawn.y, z);
                if (kind == 2 && cut[k] < 0.9f) continue;
                // не ближче ніж 1.6 км до вже вибраних маяків
                boolean crowded = false;
                for (Vector3 b : beacons) if (Vector3.dst2(b.x, 0f, b.z, x, 0f, z) < 1600f * 1600f) crowded = true;
                if (townAt(x, z, 320f) >= 0 || caveNear(x, z, 320f) != null) crowded = true;
                if (lakeAt(x, z, 90f) >= 0 || riverDistance(x, z) < 80f) crowded = true;
                if (crowded) continue;
                if (score > bestScore) {
                    bestScore = score;
                    bestIndex = k;
                }
            }
            if (bestIndex < 0) return;
            used[bestIndex] = true;
            float x = cx - 4500f + (bestIndex % count) * step, z = cz - 4500f + (bestIndex / count) * step;
            if (kind == 0) {
                // дотягуємо точку до справжньої вершини: кілька кроків угору по схилу
                float h = heightRaw(x, z);
                for (int it = 0; it < 40; it++) {
                    float bx = x, bz = z;
                    for (int a = 0; a < 8; a++) {
                        float nx = x + MathUtils.cosDeg(a * 45f) * 30f, nz = z + MathUtils.sinDeg(a * 45f) * 30f;
                        float nh = heightRaw(nx, nz);
                        if (nh > h) {
                            h = nh;
                            bx = nx;
                            bz = nz;
                        }
                    }
                    if (bx == x && bz == z) break;
                    x = bx;
                    z = bz;
                }
            }
            beacons.add(new Vector3(x, heightRaw(x, z), z));
        }
    }

    // ================================================================== ДЕРЕВА, КАМІННЯ, ПЕРЕШКОДИ

    private static float hash(int x, int z, int salt) {
        int h = x * 374761393 + z * 668265263 + salt * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    /**
     * Що росте (чи лежить) у клітинці 16 x 16 м: щонайбільше один об'єкт, цілком визначений хешем координат.
     * Ліси — там, де "лісовий" шум високий; вище 300 м дерев немає, зате більшає каміння.
     * @return false, якщо клітинка порожня; інакше результат у полях pr*.
     */
    private boolean prop(int ix, int iz) {
        float x = cx + (ix + 0.15f + 0.7f * hash(ix, iz, 2)) * PROP_CELL;
        float z = cz + (iz + 0.15f + 0.7f * hash(ix, iz, 3)) * PROP_CELL;
        float y = heightRaw(x, z);
        if (pEdge < 260f || (pCut > 0.06f && pCut < 0.94f)) return false;   // ні на узбережжі, ні на стінах ярів
        if (pWet > -0.6f || townAt(x, z, 12f) >= 0 || caveNear(x, z, CAVE_RIM + 5f) != null || hutNear(x, z, 9f)) return false;
        float chance = hash(ix, iz, 1);
        float forest = noise.fbm((x - cx) * 0.0018f + 70f, (z - cz) * 0.0018f - 13f, 2);
        float treeChance = (forest > 0.12f ? 0.62f : forest > -0.08f ? 0.09f : 0.02f) + 0.1f * pLow;
        prType = P_NONE;
        if (pRel < 300f && pRel > -64f && chance < treeChance) {
            prType = pRel > 150f || pMount > 0.5f ? P_PINE : (pLow > 0.5f ? P_DARK : P_ROUND);
            prSize = 1.1f + 1.3f * hash(ix, iz, 5);
        } else if (hash(ix, iz, 4) < (pRel > 220f ? 0.2f : 0.045f)) {
            prType = P_ROCK;
            prSize = 0.8f + (pRel > 220f ? 2.6f : 1.5f) * hash(ix, iz, 5);
        }
        if (prType == P_NONE) return false;
        prX = x;
        prY = y - 0.35f;
        prZ = z;
        prSeed = hash(ix, iz, 6) * 100f;
        return true;
    }

    /** Світ дає землі шматок своїх масивів перешкод: туди вона щоразу записує перешкоди довкола точки запиту. */
    public void attachScratch(FloatArray colliders, IntArray colliderFlags, int scratchBase) {
        this.colliders = colliders;
        this.colliderFlags = colliderFlags;
        this.scratchBase = scratchBase;
    }

    /** Перешкоди довкола точки: об'єкти з дев'яти сусідніх клітинок плюс обеліски маяків. */
    public IntArray collidersNear(float x, float z) {
        int ix = (int) Math.floor((x - cx) / PROP_CELL), iz = (int) Math.floor((z - cz) / PROP_CELL);
        if (ix == scratchIx && iz == scratchIz) return scratchList;
        scratchIx = ix;
        scratchIz = iz;
        scratchList.clear();
        // будинки, млин, колодязь і копиці найближчого містечка (на дахи й копиці можна вилізти)
        float ccx = cx + (ix + 0.5f) * PROP_CELL, ccz = cz + (iz + 0.5f) * PROP_CELL;
        for (int n = 0; n < towns.size; n++) {
            Town t = towns.get(n);
            float reach = t.radius + 90f;
            if (Math.abs(t.x - ccx) > reach || Math.abs(t.z - ccz) > reach) continue;
            for (int h = 0; h < t.houses; h++) {
                if (Math.abs(t.hx[h] - ccx) > 32f || Math.abs(t.hz[h] - ccz) > 32f) continue;
                float hw = t.hw[h], hd = t.hd[h];
                boolean wide = hw >= hd;
                float lx = wide ? -t.hfz[h] : t.hfx[h], lz = wide ? t.hfx[h] : t.hfz[h];
                float r = Math.min(hw, hd) * 1.08f, off = Math.max(0f, Math.max(hw, hd) - r * 0.85f);
                float top = t.y + t.hh[h] + t.hroof[h] * 0.5f;
                put(t.hx[h] + lx * off, t.hz[h] + lz * off, r, t.y - 1f, top, World.C_STAND | World.C_CLIMB);
                put(t.hx[h] - lx * off, t.hz[h] - lz * off, r, t.y - 1f, top, World.C_STAND | World.C_CLIMB);
            }
            if (Math.abs(t.x - ccx) < 30f && Math.abs(t.z - ccz) < 30f) put(t.x, t.z, 1.7f, t.y - 1f, t.y + 1.0f, World.C_STAND);
            if (Math.abs(t.millX - ccx) < 30f && Math.abs(t.millZ - ccz) < 30f) put(t.millX, t.millZ, 3.1f, t.y - 1f, t.y + 13f, 0);
            for (int k = 0; k < 15; k += 3) {
                if (Math.abs(t.hay[k] - ccx) < 28f && Math.abs(t.hay[k + 2] - ccz) < 28f) {
                    put(t.hay[k], t.hay[k + 2], 1.5f, t.hay[k + 1] - 1f, t.hay[k + 1] + 2.0f, World.C_STAND | World.C_CLIMB);
                }
            }
        }
        for (int o = 0; o < huts.size; o += HUT_STRIDE) {
            float hx = huts.items[o], hy = huts.items[o + 1], hz = huts.items[o + 2];
            if (Math.abs(hx - ccx) > 30f || Math.abs(hz - ccz) > 30f) continue;
            float ax = -huts.items[o + 4], az = huts.items[o + 3];
            put(hx + ax * 0.7f, hz + az * 0.7f, 2.3f, hy - 2f, hy + 3.5f, World.C_STAND | World.C_CLIMB);
            put(hx - ax * 0.7f, hz - az * 0.7f, 2.3f, hy - 2f, hy + 3.5f, World.C_STAND | World.C_CLIMB);
        }
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (!prop(ix + dx, iz + dz)) continue;
                float s = prSize;
                if (prType == P_ROCK) {
                    put(prX, prZ, 0.95f * s, prY - 0.4f, prY + 1.2f * s, World.C_STAND | World.C_CLIMB);
                } else if (prType == P_PINE) {
                    put(prX, prZ, 0.36f * s, prY, prY + 1.5f * s, 0);
                    put(prX, prZ, 1.05f * s, prY + 1.4f * s, prY + 5.3f * s, 0);
                } else {
                    put(prX, prZ, 0.42f * s, prY, prY + 3.0f * s, 0);
                    put(prX, prZ, 1.5f * s, prY + 2.7f * s, prY + 5.1f * s, World.C_STAND);
                }
            }
        }
        for (Vector3 b : beacons) {
            if (Math.abs(b.x - x) < 40f && Math.abs(b.z - z) < 40f) put(b.x, b.z, 1.5f, b.y - 1f, b.y + 10.6f, World.C_STAND | World.C_CLIMB);
        }
        return scratchList;
    }

    private void put(float x, float z, float radius, float y0, float y1, int flags) {
        if (scratchList.size >= SCRATCH) return;
        int index = scratchBase + scratchList.size;
        float[] c = colliders.items;
        c[index * 5] = x;
        c[index * 5 + 1] = z;
        c[index * 5 + 2] = radius;
        c[index * 5 + 3] = y0;
        c[index * 5 + 4] = y1;
        colliderFlags.items[index] = flags;
        scratchList.add(index);
    }

    // ================================================================== ПІДВАНТАЖЕННЯ ШМАТКІВ

    private static long key(int i, int j) {
        return ((long) i << 32) ^ (j & 0xffffffffL);
    }

    private static int floorDiv(float value, float size) {
        return (int) Math.floor(value / size);
    }

    /**
     * Тримає геометрію довкола точки: детальні шматки в супершматку гравця та восьми сусідніх,
     * грубі — в усіх супершматках у межах видимості. За кадр будує не більше budget шматків, найближчі першими.
     * @return true, якщо все потрібне вже збудовано.
     */
    public boolean update(Vector3 focus, float visible, int budget) {
        int si = MathUtils.clamp(floorDiv(focus.x - cx, SUPER), -MAX_SUPER, MAX_SUPER - 1);
        int sj = MathUtils.clamp(floorDiv(focus.z - cz, SUPER), -MAX_SUPER, MAX_SUPER - 1);
        if (si != focusSi || sj != focusSj) {
            focusSi = si;
            focusSj = sj;
            // прибираємо детальні шматки, що лишилися позаду
            removeKeys.clear();
            for (LongMap.Entry<Piece> e : near) {
                int ci = (int) (e.key >> 32), cj = (int) e.key;
                int csi = Math.floorDiv(ci, CHUNKS_PER_SUPER), csj = Math.floorDiv(cj, CHUNKS_PER_SUPER);
                if (Math.abs(csi - si) > 1 || Math.abs(csj - sj) > 1) removeKeys.add(e.key);
            }
            for (int k = 0; k < removeKeys.size; k++) near.remove(removeKeys.get(k)).dispose();
            // і далекі грубі — поза межею видимості із запасом
            removeKeys.clear();
            float keep = visible + SUPER * 2f;
            for (LongMap.Entry<Piece> e : far) {
                Piece p = e.value;
                if (Vector3.dst2(p.x, 0f, p.z, focus.x, 0f, focus.z) > keep * keep) removeKeys.add(e.key);
            }
            for (int k = 0; k < removeKeys.size; k++) far.remove(removeKeys.get(k)).dispose();
        }

        boolean complete = true;
        // детальні: від найближчого до гравця
        while (budget > 0) {
            int bestI = 0, bestJ = 0;
            float bestDist = Float.MAX_VALUE;
            for (int a = (si - 1) * CHUNKS_PER_SUPER; a < (si + 2) * CHUNKS_PER_SUPER; a++) {
                for (int b = (sj - 1) * CHUNKS_PER_SUPER; b < (sj + 2) * CHUNKS_PER_SUPER; b++) {
                    if (near.containsKey(key(a, b))) continue;
                    float dx = cx + (a + 0.5f) * CHUNK - focus.x, dz = cz + (b + 0.5f) * CHUNK - focus.z;
                    float d = dx * dx + dz * dz;
                    if (d < bestDist) {
                        bestDist = d;
                        bestI = a;
                        bestJ = b;
                    }
                }
            }
            if (bestDist == Float.MAX_VALUE) break;
            near.put(key(bestI, bestJ), buildNear(bestI, bestJ));
            budget--;
            complete = false;
        }
        // грубі: теж найближчі першими
        int reach = (int) Math.ceil(visible / SUPER) + 1;
        while (budget > 0) {
            int bestI = 0, bestJ = 0;
            float bestDist = Float.MAX_VALUE;
            for (int a = Math.max(si - reach, -MAX_SUPER); a <= Math.min(si + reach, MAX_SUPER - 1); a++) {
                for (int b = Math.max(sj - reach, -MAX_SUPER); b <= Math.min(sj + reach, MAX_SUPER - 1); b++) {
                    if (far.containsKey(key(a, b))) continue;
                    float dx = cx + (a + 0.5f) * SUPER - focus.x, dz = cz + (b + 0.5f) * SUPER - focus.z;
                    float d = dx * dx + dz * dz;
                    if (d > (visible + SUPER) * (visible + SUPER)) continue;
                    if (d < bestDist) {
                        bestDist = d;
                        bestI = a;
                        bestJ = b;
                    }
                }
            }
            if (bestDist == Float.MAX_VALUE) break;
            far.put(key(bestI, bestJ), buildFar(bestI, bestJ));
            budget--;
            complete = false;
        }
        return complete;
    }

    /** Будує все довкола точки одразу (під час переходу крізь портал, коли екран залитий світлом). */
    public void buildAround(Vector3 focus, float visible) {
        focusSi = Integer.MIN_VALUE;
        for (int guard = 0; guard < 400 && !update(focus, visible, 8); guard++) {
            // цикл крутиться, доки update не повідомить, що добудовувати нічого
        }
    }

    /** Малює землю шейдером світу. Супершматок показує детальну геометрію лише коли вона готова вся, інакше — грубу. */
    public void draw(ShaderProgram shader, Camera camera, float visible) {
        if (focusSi == Integer.MIN_VALUE) return;
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                boolean all = true;
                for (int i = 0; i < CHUNKS_PER_SUPER && all; i++) {
                    for (int j = 0; j < CHUNKS_PER_SUPER; j++) {
                        if (!near.containsKey(key((focusSi + a) * CHUNKS_PER_SUPER + i, (focusSj + b) * CHUNKS_PER_SUPER + j))) {
                            all = false;
                            break;
                        }
                    }
                }
                ready[(a + 1) * 3 + b + 1] = all;
            }
        }
        for (LongMap.Entry<Piece> e : near) {
            int csi = Math.floorDiv((int) (e.key >> 32), CHUNKS_PER_SUPER) - focusSi;
            int csj = Math.floorDiv((int) e.key, CHUNKS_PER_SUPER) - focusSj;
            if (Math.abs(csi) > 1 || Math.abs(csj) > 1 || !ready[(csi + 1) * 3 + csj + 1]) continue;
            Piece p = e.value;
            float dist = camera.position.dst(p.x, p.y, p.z) - p.radius;
            if (dist > visible) continue;
            tmp.set(p.x, p.y, p.z);
            if (!camera.frustum.sphereInFrustum(tmp, p.radius)) continue;
            if (p.terrain != null) p.terrain.render(shader, GL20.GL_TRIANGLES);
            if (p.props != null) p.props.render(shader, GL20.GL_TRIANGLES);
            if (p.detail != null && dist < 150f) p.detail.render(shader, GL20.GL_TRIANGLES);
        }
        for (LongMap.Entry<Piece> e : far) {
            int a = (int) (e.key >> 32) - focusSi, b = (int) e.key - focusSj;
            if (Math.abs(a) <= 1 && Math.abs(b) <= 1 && ready[(a + 1) * 3 + b + 1]) continue;
            Piece p = e.value;
            if (camera.position.dst(p.x, p.y, p.z) - p.radius > visible) continue;
            tmp.set(p.x, p.y, p.z);
            if (!camera.frustum.sphereInFrustum(tmp, p.radius)) continue;
            p.terrain.render(shader, GL20.GL_TRIANGLES);
            if (p.props != null) p.props.render(shader, GL20.GL_TRIANGLES);
        }
    }

    /** Малює воду (озера й річки) своїм шейдером — після непрозорого світу, з прозорістю. Викликати після draw(). */
    public void drawWater(ShaderProgram shader, Camera camera, float visible) {
        if (focusSi == Integer.MIN_VALUE) return;
        for (LongMap.Entry<Piece> e : near) {
            Piece p = e.value;
            if (p.water == null) continue;
            int csi = Math.floorDiv((int) (e.key >> 32), CHUNKS_PER_SUPER) - focusSi;
            int csj = Math.floorDiv((int) e.key, CHUNKS_PER_SUPER) - focusSj;
            if (Math.abs(csi) > 1 || Math.abs(csj) > 1 || !ready[(csi + 1) * 3 + csj + 1]) continue;
            if (camera.position.dst(p.x, p.y, p.z) - p.radius > visible) continue;
            tmp.set(p.x, p.y, p.z);
            if (camera.frustum.sphereInFrustum(tmp, p.radius)) p.water.render(shader, GL20.GL_TRIANGLES);
        }
        for (LongMap.Entry<Piece> e : far) {
            Piece p = e.value;
            if (p.water == null) continue;
            int a = (int) (e.key >> 32) - focusSi, b = (int) e.key - focusSj;
            if (Math.abs(a) <= 1 && Math.abs(b) <= 1 && ready[(a + 1) * 3 + b + 1]) continue;
            if (camera.position.dst(p.x, p.y, p.z) - p.radius > visible) continue;
            tmp.set(p.x, p.y, p.z);
            if (camera.frustum.sphereInFrustum(tmp, p.radius)) p.water.render(shader, GL20.GL_TRIANGLES);
        }
    }

    // ================================================================== ПОБУДОВА ШМАТКІВ

    private final float[] gWet = new float[17 * 17];

    private final float[] gh = new float[17 * 17], gRel = new float[17 * 17], gMount = new float[17 * 17];
    private final float[] gLow = new float[17 * 17], gCut = new float[17 * 17], gEdge = new float[17 * 17];

    /** stitch = true для детальної сітки: вузли на межах супершматків підганяються під грубу сітку. */
    private void sampleGrid(float ox, float oz, float cell, boolean stitch) {
        int baseI = Math.round((ox - cx) / CELL), baseJ = Math.round((oz - cz) / CELL);
        for (int j = 0; j <= 16; j++) {
            for (int i = 0; i <= 16; i++) {
                int k = j * 17 + i;
                gh[k] = heightRaw(ox + i * cell, oz + j * cell);
                gRel[k] = pRel;
                gMount[k] = pMount;
                gLow[k] = pLow;
                gCut[k] = pCut;
                gEdge[k] = pEdge;
                gWet[k] = pWet;
                if (stitch && (i == 0 || i == 16 || j == 0 || j == 16)) gh[k] = vertexHeight(baseI + i, baseJ + j);
            }
        }
    }

    /** Що з поселень зачіпає квадрат шматка: відрізки доріг, містечко (з полями), печера. */
    private void prepareArea(float ox, float oz, float size) {
        areaRoads.clear();
        float[] r = roads.items;
        final float pad = 30f;
        for (int o = 0; o < roads.size; o += 4) {
            if (Math.max(r[o], r[o + 2]) < ox - pad || Math.min(r[o], r[o + 2]) > ox + size + pad) continue;
            if (Math.max(r[o + 1], r[o + 3]) < oz - pad || Math.min(r[o + 1], r[o + 3]) > oz + size + pad) continue;
            areaRoads.add(o);
        }
        float mx = ox + size * 0.5f, mz = oz + size * 0.5f;
        areaTown = null;
        for (Town t : towns) {
            float reach = t.radius + 135f + size * 0.5f;
            if (Math.abs(t.x - mx) < reach && Math.abs(t.z - mz) < reach) areaTown = t;
        }
        areaRivers.clear();
        float[] rv = rivers.items;
        for (int o = 0; o < rivers.size; o += RIVER_STRIDE) {
            if (Math.max(rv[o], rv[o + 2]) < ox - pad || Math.min(rv[o], rv[o + 2]) > ox + size + pad) continue;
            if (Math.max(rv[o + 1], rv[o + 3]) < oz - pad || Math.min(rv[o + 1], rv[o + 3]) > oz + size + pad) continue;
            areaRivers.add(o);
        }
        areaCave = null;
        for (Cave c : caves) {
            float reach = CAVE_RIM + 8f + size * 0.5f;
            if (Math.abs(c.x - mx) < reach && Math.abs(c.z - mz) < reach) areaCave = c;
        }
    }

    private static boolean inside(float x, float z, float ox, float oz, float size) {
        return x >= ox && x < ox + size && z >= oz && z < oz + size;
    }

    private void terrain(GeoBuilder g, float ox, float oz, float cell, Random random) {
        boolean fine = cell == CELL;
        Cave hole = fine ? areaCave : null;
        for (int j = 0; j < 16; j++) {
            for (int i = 0; i < 16; i++) {
                int a = j * 17 + i, b = a + 1, c = a + 17, d = c + 1;
                float x0 = ox + i * cell, z0 = oz + j * cell, x1 = x0 + cell, z1 = z0 + cell;
                // над печерою землю вирізаємо: там провалля з кам'яним краєм (його будує caveGeometry)
                if (hole == null || Vector3.dst2(x0 + cell / 3f, 0f, z0 + cell / 3f, hole.x, 0f, hole.z) > CAVE_CUT * CAVE_CUT) {
                    face(g, random, x0, gh[a], z0, x0, gh[c], z1, x1, gh[b], z0, a, c, b, fine);
                }
                if (hole == null || Vector3.dst2(x0 + cell / 1.5f, 0f, z0 + cell / 1.5f, hole.x, 0f, hole.z) > CAVE_CUT * CAVE_CUT) {
                    face(g, random, x1, gh[b], z0, x0, gh[c], z1, x1, gh[d], z1, b, c, d, fine);
                }
            }
        }
    }

    /** Сліди людей на землі: ґрунтові дороги, двори містечка, смугасті поля довкола нього. Змінює колір col. */
    private void settle(float x, float z, float ny, boolean fine) {
        float roadWeight = 0f;
        if (areaRoads.size > 0) {
            float[] r = roads.items;
            float best = Float.MAX_VALUE;
            for (int n = 0; n < areaRoads.size; n++) {
                int o = areaRoads.items[n];
                float ex = r[o + 2] - r[o], ez = r[o + 3] - r[o + 1];
                float t = MathUtils.clamp(((x - r[o]) * ex + (z - r[o + 1]) * ez) / (ex * ex + ez * ez), 0f, 1f);
                float dx = x - r[o] - ex * t, dz = z - r[o + 1] - ez * t;
                best = Math.min(best, dx * dx + dz * dz);
            }
            if (best < 900f) {
                float d = (float) Math.sqrt(best);
                roadWeight = fine ? 1f - Island.smooth(2.4f, 6.5f, d) : 0.7f * (1f - Island.smooth(5f, 24f, d));
            }
        }
        Town t = areaTown;
        if (t != null) {
            float dx = x - t.x, dz = z - t.z, d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d < t.radius + 130f) {
                roadWeight *= Island.smooth(t.radius - 12f, t.radius + 4f, d);
                if (d < t.radius - 2f) {
                    // зблизька — світлий моріжок дворів (вулиці лежать поверх окремою геометрією), здалеку — пляма бруківки
                    if (fine) col.lerp(YARD, 0.55f);
                    else col.lerp(STREET, 0.5f);
                } else if (d > t.radius + 8f && ny > 0.9f) {
                    float u = dx * t.dirX + dz * t.dirZ, v = -dx * t.dirZ + dz * t.dirX;
                    int pu = (int) Math.floor(u / 56f), pv = (int) Math.floor(v / 40f);
                    float h = hash(pu, pv, 40 + t.index);
                    if (h < 0.62f && u / 56f - pu > 0.07f && v / 40f - pv > 0.09f) {
                        float stripe = ((int) Math.floor(v / 8f) & 1) == 0 ? 1f : 0.9f;
                        col2.set(CROPS[(int) (h / 0.62f * CROPS.length) % CROPS.length]).mul(stripe, stripe, stripe, 1f);
                        col.lerp(col2, 0.85f * (1f - Island.smooth(t.radius + 105f, t.radius + 130f, d)));
                    }
                }
            }
        }
        col.lerp(ROAD, roadWeight);
    }

    private void face(GeoBuilder g, Random random, float ax, float ay, float az, float bx, float by, float bz,
                      float cx2, float cy2, float cz2, int p0, int p1, int p2, boolean fine) {
        float nx = (by - ay) * (cz2 - az) - (bz - az) * (cy2 - ay);
        float ny = (bz - az) * (cx2 - ax) - (bx - ax) * (cz2 - az);
        float nz = (bx - ax) * (cy2 - ay) - (by - ay) * (cx2 - ax);
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-6f) return;
        ny /= len;
        float rel = (gRel[p0] + gRel[p1] + gRel[p2]) / 3f, mount = (gMount[p0] + gMount[p1] + gMount[p2]) / 3f;
        float low = (gLow[p0] + gLow[p1] + gLow[p2]) / 3f, cut = (gCut[p0] + gCut[p1] + gCut[p2]) / 3f;
        float edge = Math.min(gEdge[p0], Math.min(gEdge[p1], gEdge[p2]));
        float x = (ax + bx + cx2) / 3f, z = (az + bz + cz2) / 3f;

        // трава: степові плями на рівнинах, соковита зелень і болітця в низовинах, темніше під лісом
        float patch = noise.noise((x - cx) * 0.004f + 5f, (z - cz) * 0.004f - 5f);
        col.set(GRASS).lerp(STEPPE, Island.smooth(0.1f, 0.55f, patch) * (1f - low));
        col.lerp(LUSH, low);
        col.lerp(MARSH, low * Island.smooth(0.2f, 0.6f, -patch));
        float forest = noise.fbm((x - cx) * 0.0018f + 70f, (z - cz) * 0.0018f - 13f, 2);
        col.lerp(FOREST_FLOOR, Island.smooth(0.05f, 0.2f, forest) * 0.6f);
        // дно яру — темна глина; круті схили — глина на плато, сірий камінь у горах
        col.lerp(CLAY_DARK, Island.smooth(0.9f, 1f, cut) * 0.5f);
        float steep = 1f - Island.smooth(0.70f, 0.90f, ny);
        col.lerp(mount > 0.3f ? GREY : CLAY, steep);
        // висота: альпійські луки, далі сніг (на пологому) і голий камінь (на крутому)
        col.lerp(ALPINE, Island.smooth(230f, 340f, rel) * (1f - steep));
        col.lerp(SNOW, Island.smooth(390f, 470f, rel) * Island.smooth(0.55f, 0.8f, ny));
        col.lerp(SAND, 1f - Island.smooth(120f, 420f, edge));
        if (areaTown != null || areaRoads.size > 0) settle(x, z, ny, fine);
        // береги — світлий пісок, під водою — темне дно; здалеку вузьку річку позначаємо просто кольором води
        float wet = (gWet[p0] + gWet[p1] + gWet[p2]) / 3f;
        if (wet > -2f) {
            col.lerp(SHORE, Island.smooth(-1.7f, -0.3f, wet) * 0.85f);
            col.lerp(BED, Island.smooth(0f, 1.3f, wet));
        }
        if (!fine && areaRivers.size > 0) {
            float d = riverDistance(x, z);
            if (d < 34f) col.lerp(RIVER_PAINT, 1f - Island.smooth(12f, 34f, d));
        }
        g.tri(ax, ay, az, bx, by, bz, cx2, cy2, cz2, GeoBuilder.bits(col, 0.95f + random.nextFloat() * 0.1f));
    }

    /** "Спідниця" вздовж краю шматка: стіна вниз, що закриває щілини між детальною і грубою сіткою. */
    private void skirt(GeoBuilder g, float ox, float oz, float cell, float depth, boolean west, boolean east, boolean south, boolean north) {
        float mx = ox + 8f * cell, mz = oz + 8f * cell;
        col.set(GRASS).lerp(CLAY_DARK, 0.5f);
        float bits = GeoBuilder.bits(col, 0.7f);
        for (int k = 0; k < 16; k++) {
            if (south) wall(g, ox + k * cell, gh[k], oz, ox + (k + 1) * cell, gh[k + 1], oz, depth, mx, mz, bits);
            if (north) wall(g, ox + k * cell, gh[16 * 17 + k], oz + 16f * cell, ox + (k + 1) * cell, gh[16 * 17 + k + 1], oz + 16f * cell, depth, mx, mz, bits);
            if (west) wall(g, ox, gh[k * 17], oz + k * cell, ox, gh[(k + 1) * 17], oz + (k + 1) * cell, depth, mx, mz, bits);
            if (east) wall(g, ox + 16f * cell, gh[k * 17 + 16], oz + k * cell, ox + 16f * cell, gh[(k + 1) * 17 + 16], oz + (k + 1) * cell, depth, mx, mz, bits);
        }
    }

    private void wall(GeoBuilder g, float ax, float ay, float az, float bx, float by, float bz, float depth, float mx, float mz, float bits) {
        float my = (ay + by) * 0.5f - depth * 0.5f;
        g.triOut(ax, ay, az, bx, by, bz, bx, by - depth, bz, mx, my, mz, bits);
        g.triOut(ax, ay, az, bx, by - depth, bz, ax, ay - depth, az, mx, my, mz, bits);
    }

    private Piece buildFar(int si, int sj) {
        float ox = cx + si * SUPER, oz = cz + sj * SUPER;
        prepareArea(ox, oz, SUPER);
        sampleGrid(ox, oz, FAR_CELL, false);
        GeoBuilder g = new GeoBuilder(1 << 14);
        terrain(g, ox, oz, FAR_CELL, new Random(key(si, sj)));
        skirt(g, ox, oz, FAR_CELL, 46f, true, true, true, true);
        // містечко видно здалеку: спрощені будинки й млин (без вікон, дверей і дрібниць)
        GeoBuilder p = new GeoBuilder(1 << 10);
        if (areaTown != null) townGeometry(p, areaTown, ox, oz, SUPER, false);
        for (int o = 0; o < huts.size; o += HUT_STRIDE) {
            if (inside(huts.items[o], huts.items[o + 2], ox, oz, SUPER)) hut(p, o, false);
        }
        return finish(g, p, null, waterGeometry(ox, oz, SUPER, false));
    }

    private Piece buildNear(int ci, int cj) {
        float ox = cx + ci * CHUNK, oz = cz + cj * CHUNK;
        Random random = new Random(key(ci, cj) * 31L + 7L);
        prepareArea(ox, oz, CHUNK);
        sampleGrid(ox, oz, CELL, true);
        GeoBuilder t = new GeoBuilder(1 << 14);
        terrain(t, ox, oz, CELL, random);

        // трава й квіти — на пологих місцях нижче альпійського поясу (поки сітка шматка ще в буферах)
        GeoBuilder d = new GeoBuilder(1 << 11);
        for (int n = 0; n < 70; n++) {
            float fx = random.nextFloat() * 15.98f, fz = random.nextFloat() * 15.98f;
            int i = (int) fx, j = (int) fz;
            int a = j * 17 + i;
            if (gRel[a] > 280f || gEdge[a] < 150f || (gCut[a] > 0.05f && gCut[a] < 0.95f)) continue;
            if (Math.abs(gh[a + 1] - gh[a]) + Math.abs(gh[a + 17] - gh[a]) > 6f) continue;
            float s = fx - i, tt = fz - j;
            float y = s + tt <= 1f ? gh[a] + (gh[a + 1] - gh[a]) * s + (gh[a + 17] - gh[a]) * tt
                : gh[a + 18] + (gh[a + 17] - gh[a + 18]) * (1f - s) + (gh[a + 1] - gh[a + 18]) * (1f - tt);
            float x = ox + fx * CELL, z = oz + fz * CELL;
            float angle = random.nextFloat() * MathUtils.PI;
            if (paved(x, z)) continue;
            if (gWet[a] > -0.7f) {
                // на мілині й при самому березі замість трави росте очерет
                if (gWet[a] > 0.9f) continue;
                d.setSway(Math.max(y, y + gWet[a]), 0.5f);
                for (int k = 0; k < 3; k++) {
                    float ba = angle + k * 2.1f;
                    d.blade(x + MathUtils.cos(ba) * 0.35f, y - 0.1f, z + MathUtils.sin(ba) * 0.35f, MathUtils.cos(ba), MathUtils.sin(ba), 0.07f,
                        1.5f + Math.max(0f, gWet[a]) + random.nextFloat() * 0.9f, (random.nextFloat() - 0.5f) * 0.4f, (random.nextFloat() - 0.5f) * 0.4f,
                        GeoBuilder.bits(REED, 0.85f + random.nextFloat() * 0.3f));
                }
                continue;
            }
            d.setSway(y, 1.2f);
            if (n % 4 == 0 && gLow[a] < 0.5f) {
                float bits = GeoBuilder.bits(FLOWERS[random.nextInt(FLOWERS.length)], 1f);
                d.setGlow(0.22f);
                d.blade(x, y + 0.12f, z, MathUtils.cos(angle), MathUtils.sin(angle), 0.13f, 0.3f, 0f, 0f, bits);
                d.blade(x, y + 0.12f, z, -MathUtils.sin(angle), MathUtils.cos(angle), 0.13f, 0.3f, 0f, 0f, bits);
            } else {
                col.set(gLow[a] > 0.5f ? LUSH : GRASS).lerp(Color.WHITE, 0.16f);
                d.setGlow(0.12f);
                for (int k = 0; k < 2; k++) {
                    float ba = angle + k * 1.3f;
                    d.blade(x + k * 0.2f, y - 0.05f, z - k * 0.15f, MathUtils.cos(ba), MathUtils.sin(ba), 0.09f,
                        0.45f + random.nextFloat() * 0.5f, (random.nextFloat() - 0.5f) * 0.3f, (random.nextFloat() - 0.5f) * 0.3f,
                        GeoBuilder.bits(col, 0.8f + random.nextFloat() * 0.3f));
                }
            }
            d.setGlow(0f);
        }
        d.setSway(0f, 0f);

        // дерева й каміння з хешу клітинок 16 м (heightRaw усередині prop перезаписує параметри точки — сітка вже не потрібна)
        GeoBuilder p = new GeoBuilder(1 << 12);
        int ix0 = ci * (int) (CHUNK / PROP_CELL), iz0 = cj * (int) (CHUNK / PROP_CELL);
        for (int iz = iz0; iz < iz0 + 8; iz++) {
            for (int ix = ix0; ix < ix0 + 8; ix++) {
                if (!prop(ix, iz)) continue;
                float s = prSize;
                if (prType == P_ROCK) {
                    p.blob(prX, prY + 0.5f * s, prZ, 1.2f * s, 0.9f * s, 1.0f * s, 0.3f, GREY, prSeed);
                } else if (prType == P_PINE) {
                    p.setSway(prY + 1f, 0.12f);
                    p.frustum(prX, prY, prZ, 0.26f * s, 0.2f * s, 1.7f * s, 5, TRUNK, false);
                    for (int k = 0; k < 3; k++) {
                        float y = prY + (1.3f + k * 1.35f) * s, r = (1.55f - k * 0.38f) * s;
                        Color leaf = LEAF_PINE[(int) (prSeed + k) % LEAF_PINE.length];
                        p.frustum(prX, y, prZ, r, 0f, 2.1f * s, 7, leaf, false);
                        p.fan(prX, y, prZ, r, 7, leaf, true);
                    }
                    p.setSway(0f, 0f);
                } else {
                    Color[] leaves = prType == P_DARK ? LEAF_DARK : LEAF_ROUND;
                    float a = prSeed;
                    p.setSway(prY + 1f, 0.18f);
                    p.frustum(prX, prY, prZ, 0.32f * s, 0.18f * s, 3.0f * s, 5, TRUNK, false);
                    p.blob(prX, prY + 3.9f * s, prZ, 1.9f * s, 1.6f * s, 1.9f * s, 0.22f, leaves[(int) prSeed % leaves.length], prSeed);
                    p.blob(prX + MathUtils.cos(a) * s, prY + 3.1f * s, prZ + MathUtils.sin(a) * s,
                        1.25f * s, 1.05f * s, 1.25f * s, 0.22f, leaves[(int) (prSeed * 3f) % leaves.length], prSeed + 1f);
                    p.setSway(0f, 0f);
                }
            }
        }
        if (areaTown != null) townGeometry(p, areaTown, ox, oz, CHUNK, true);
        if (areaCave != null && inside(areaCave.x, areaCave.z, ox, oz, CHUNK)) caveGeometry(p, areaCave);
        // придорожні ліхтарі: по два на кожен відрізок дороги, по різні боки
        float[] rd = roads.items;
        for (int n = 0; n < areaRoads.size; n++) {
            int o = areaRoads.items[n];
            float ex = rd[o + 2] - rd[o], ez = rd[o + 3] - rd[o + 1], length = (float) Math.sqrt(ex * ex + ez * ez);
            for (int k = 0; k < 2; k++) {
                float tt = 0.25f + 0.5f * k, side = ((o / 4 + k) & 1) == 0 ? 4.6f : -4.6f;
                float lx = rd[o] + ex * tt - ez / length * side, lz = rd[o + 1] + ez * tt + ex / length * side;
                if (!inside(lx, lz, ox, oz, CHUNK) || townAt(lx, lz, 10f) >= 0) continue;
                float ly = heightRaw(lx, lz);
                if ((pCut > 0.06f && pCut < 0.94f) || pMount > 0.4f || pWet > -1.2f) continue;
                lamp(p, lx, ly - 0.3f, lz, 3.6f);
            }
        }
        for (int o = 0; o < huts.size; o += HUT_STRIDE) {
            if (inside(huts.items[o], huts.items[o + 2], ox, oz, CHUNK)) hut(p, o, true);
        }
        for (int o = 0; o < decks.size; o += DECK_STRIDE) {
            if (inside(decks.items[o], decks.items[o + 1], ox, oz, CHUNK)) deckGeometry(p, o);
        }
        // обеліск маяка
        for (Vector3 b : beacons) {
            if (b.x < ox || b.x >= ox + CHUNK || b.z < oz || b.z >= oz + CHUNK) continue;
            p.frustum(b.x, b.y - 1f, b.z, 3.2f, 2.4f, 1.6f, 8, STONE, true);
            p.frustum(b.x, b.y + 0.6f, b.z, 1.3f, 0.6f, 9f, 6, STONE, true);
            p.setGlow(0.8f);
            p.frustum(b.x, b.y + 9.6f, b.z, 0.9f, 0f, 1.6f, 6, BEACON, false);
            p.fan(b.x, b.y + 9.6f, b.z, 0.9f, 6, BEACON, true);
            p.setGlow(0f);
        }
        return finish(t, p, d, waterGeometry(ox, oz, CHUNK, true));
    }

    /** Чи вкрита точка бруківкою або каменем (площа, вулиці, край провалля) — там трава не росте. */
    private boolean paved(float x, float z) {
        Cave c = areaCave;
        if (c != null && Vector3.dst2(x, 0f, z, c.x, 0f, c.z) < (CAVE_RIM + 1f) * (CAVE_RIM + 1f)) return true;
        Town t = areaTown;
        if (t == null) return false;
        float dx = x - t.x, dz = z - t.z;
        if (dx * dx + dz * dz < 15f * 15f) return true;
        float u = dx * t.dirX + dz * t.dirZ, v = -dx * t.dirZ + dz * t.dirX;
        return (Math.abs(v) < 4.2f && Math.abs(u) < t.radius) || (Math.abs(u) < 3.8f && Math.abs(v) < t.radius * 0.72f);
    }

    /** Блок, повернутий довкола вертикалі: (ax, az) — одиничний напрямок його ширини hw; глибина hd — упоперек. */
    private void obox(GeoBuilder g, float x, float y, float z, float ax, float az, float hw, float hy, float hd, Color color) {
        float fx = -az, fz = ax;
        float x0 = x - ax * hw - fx * hd, z0 = z - az * hw - fz * hd, x1 = x + ax * hw - fx * hd, z1 = z + az * hw - fz * hd;
        float x2 = x + ax * hw + fx * hd, z2 = z + az * hw + fz * hd, x3 = x - ax * hw + fx * hd, z3 = z - az * hw + fz * hd;
        float lo = y - hy, hi = y + hy;
        float side = GeoBuilder.bits(color, 1f), top = GeoBuilder.bits(color, 1.06f);
        g.triOut(x0, lo, z0, x1, lo, z1, x1, hi, z1, x, y, z, side);
        g.triOut(x0, lo, z0, x1, hi, z1, x0, hi, z0, x, y, z, side);
        g.triOut(x1, lo, z1, x2, lo, z2, x2, hi, z2, x, y, z, side);
        g.triOut(x1, lo, z1, x2, hi, z2, x1, hi, z1, x, y, z, side);
        g.triOut(x2, lo, z2, x3, lo, z3, x3, hi, z3, x, y, z, side);
        g.triOut(x2, lo, z2, x3, hi, z3, x2, hi, z2, x, y, z, side);
        g.triOut(x3, lo, z3, x0, lo, z0, x0, hi, z0, x, y, z, side);
        g.triOut(x3, lo, z3, x0, hi, z0, x3, hi, z3, x, y, z, side);
        g.triOut(x0, hi, z0, x1, hi, z1, x2, hi, z2, x, y, z, top);
        g.triOut(x0, hi, z0, x2, hi, z2, x3, hi, z3, x, y, z, top);
    }

    /** Двосхилий дах: гребінь уздовж (ax, az), схили спадають у бік фасаду (fx, fz) і назад; y — верх стін. */
    private void roof(GeoBuilder g, float x, float y, float z, float ax, float az, float fx, float fz,
                      float hw, float hd, float rise, Color color, Color gable) {
        float ew = hw + 0.45f, ed = hd + 0.55f, ry = y + rise, oy = y - 1f;
        float x00 = x - ax * ew - fx * ed, z00 = z - az * ew - fz * ed, x10 = x + ax * ew - fx * ed, z10 = z + az * ew - fz * ed;
        float x01 = x - ax * ew + fx * ed, z01 = z - az * ew + fz * ed, x11 = x + ax * ew + fx * ed, z11 = z + az * ew + fz * ed;
        float rx0 = x - ax * ew, rz0 = z - az * ew, rx1 = x + ax * ew, rz1 = z + az * ew;
        float front = GeoBuilder.bits(color, 1.05f), back = GeoBuilder.bits(color, 0.92f), wall = GeoBuilder.bits(gable, 0.96f);
        g.triOut(x01, y, z01, x11, y, z11, rx1, ry, rz1, x, oy, z, front);
        g.triOut(x01, y, z01, rx1, ry, rz1, rx0, ry, rz0, x, oy, z, front);
        g.triOut(x00, y, z00, x10, y, z10, rx1, ry, rz1, x, oy, z, back);
        g.triOut(x00, y, z00, rx1, ry, rz1, rx0, ry, rz0, x, oy, z, back);
        // фронтони — у площині торцевих стін
        for (int side = -1; side <= 1; side += 2) {
            float gx = x + ax * hw * side, gz = z + az * hw * side;
            g.triOut(gx - fx * ed, y, gz - fz * ed, gx + fx * ed, y, gz + fz * ed, gx, ry, gz, x, oy, z, wall);
        }
    }

    private void lamp(GeoBuilder g, float x, float y, float z, float height) {
        g.frustum(x, y, z, 0.16f, 0.1f, height, 5, WOOD, false);
        g.setGlow(0.9f);
        g.frustum(x, y + height, z, 0.34f, 0.22f, 0.5f, 5, WINDOW, true);
        g.setGlow(0f);
        g.frustum(x, y + height + 0.5f, z, 0.46f, 0f, 0.35f, 5, WOOD, false);
    }

    private void house(GeoBuilder p, Town t, int h, boolean fine) {
        float x = t.hx[h], z = t.hz[h], fx = t.hfx[h], fz = t.hfz[h], ax = -fz, az = fx;
        float hw = t.hw[h], hd = t.hd[h], hh = t.hh[h], rise = t.hroof[h], y = t.y;
        int seed = t.hcolor[h];
        Color wall = t.hstyle[h] == 2 ? WOOD : WALLS[seed % WALLS.length];
        Color roofColor = ROOFS[(seed / 7 + t.index) % ROOFS.length];
        // тиньк трохи притлумлений: на сонці білі стіни інакше "вигорають" у сяйві
        if (t.hstyle[h] != 2) wall = col2.set(wall).mul(0.86f, 0.86f, 0.86f, 1f);
        obox(p, x, y + hh * 0.5f - 0.2f, z, ax, az, hw, hh * 0.5f + 0.2f, hd, wall);
        roof(p, x, y + hh, z, ax, az, fx, fz, hw, hd, rise, roofColor, wall);
        if (!fine) return;
        // двері з порогом — на фасаді, до вулиці
        Color door = t.hstyle[h] == 2 ? STONE : WOOD;
        obox(p, x + fx * (hd + 0.04f), y + 1.0f, z + fz * (hd + 0.04f), ax, az, t.hstyle[h] == 2 ? 1.2f : 0.55f, 1.0f, 0.06f, door);
        obox(p, x + fx * (hd + 0.5f), y + 0.06f, z + fz * (hd + 0.5f), ax, az, 0.9f, 0.08f, 0.45f, COBBLE);
        // вікна світяться теплим світлом
        p.setGlow(0.55f);
        int rows = t.hstyle[h] == 1 ? 2 : 1;
        for (int row = 0; row < rows; row++) {
            float wy = y + 1.75f + row * 2.6f;
            for (int side = -1; side <= 1; side += 2) {
                float off = hw * 0.58f * side;
                obox(p, x + ax * off + fx * (hd + 0.03f), wy, z + az * off + fz * (hd + 0.03f), ax, az, 0.42f, 0.5f, 0.05f, WINDOW);
                obox(p, x + ax * off - fx * (hd + 0.03f), wy, z + az * off - fz * (hd + 0.03f), ax, az, 0.42f, 0.5f, 0.05f, WINDOW);
                obox(p, x + ax * (hw + 0.03f) * side, wy, z + az * (hw + 0.03f) * side, fx, fz, 0.42f, 0.5f, 0.05f, WINDOW);
            }
        }
        p.setGlow(0f);
        // димар на задньому схилі даху
        obox(p, x + ax * hw * 0.5f - fx * hd * 0.45f, y + hh + rise * 0.6f + 0.2f, z + az * hw * 0.5f - fz * hd * 0.45f, ax, az, 0.32f, 0.9f, 0.32f, STONE);
    }

    /** Усе, що з містечка потрапляє в квадрат шматка. fine = false — спрощений вигляд для далеких шматків. */
    private void townGeometry(GeoBuilder p, Town t, float ox, float oz, float size, boolean fine) {
        float y = t.y, px = -t.dirZ, pz = t.dirX;
        for (int h = 0; h < t.houses; h++) {
            if (inside(t.hx[h], t.hz[h], ox, oz, size)) house(p, t, h, fine);
        }
        if (inside(t.millX, t.millZ, ox, oz, size)) {
            // вежа млина; крила крутяться, тож їх малює LandLife
            p.frustum(t.millX, y - 0.4f, t.millZ, 3.1f, 2.2f, 10.6f, 8, WALLS[1], false);
            p.frustum(t.millX, y + 10.2f, t.millZ, 2.8f, 0f, 2.8f, 8, ROOFS[t.index % ROOFS.length], false);
            p.fan(t.millX, y + 10.2f, t.millZ, 2.8f, 8, ROOFS[t.index % ROOFS.length], true);
            if (fine) {
                obox(p, t.millX + t.millDirX * 2.95f, y + 1f, t.millZ + t.millDirZ * 2.95f, -t.millDirZ, t.millDirX, 0.6f, 1.1f, 0.12f, WOOD);
                p.setGlow(0.55f);
                obox(p, t.millX + t.millDirX * 2.62f, y + 5.2f, t.millZ + t.millDirZ * 2.62f, -t.millDirZ, t.millDirX, 0.4f, 0.5f, 0.1f, WINDOW);
                p.setGlow(0f);
            }
        }
        if (!fine) return;
        for (int k = 0; k < 15; k += 3) {
            if (inside(t.hay[k], t.hay[k + 2], ox, oz, size)) {
                p.blob(t.hay[k], t.hay[k + 1] + 0.9f, t.hay[k + 2], 1.7f, 1.45f, 1.7f, 0.16f, HAY, k + t.index);
            }
        }
        if (!inside(t.x, t.z, ox, oz, size)) return;

        // вулиці й площа — пласка бруківка просто над рівною землею
        float street = GeoBuilder.bits(STREET, 1f), sy = y + 0.11f;
        float main = t.radius - 3f, cross = t.radius * 0.72f;
        quad(p, t.x - t.dirX * main - px * 3.4f, t.z - t.dirZ * main - pz * 3.4f, t.x + t.dirX * main - px * 3.4f, t.z + t.dirZ * main - pz * 3.4f,
            t.x + t.dirX * main + px * 3.4f, t.z + t.dirZ * main + pz * 3.4f, t.x - t.dirX * main + px * 3.4f, t.z - t.dirZ * main + pz * 3.4f, sy, street);
        quad(p, t.x - px * cross - t.dirX * 3f, t.z - pz * cross - t.dirZ * 3f, t.x + px * cross - t.dirX * 3f, t.z + pz * cross - t.dirZ * 3f,
            t.x + px * cross + t.dirX * 3f, t.z + pz * cross + t.dirZ * 3f, t.x - px * cross + t.dirX * 3f, t.z - pz * cross + t.dirZ * 3f, sy, street);
        for (int k = 0; k < 16; k++) {
            float a0 = k * MathUtils.PI2 / 16f, a1 = (k + 1) * MathUtils.PI2 / 16f;
            p.triOut(t.x, y + 0.17f, t.z, t.x + MathUtils.cos(a0) * 14f, y + 0.17f, t.z + MathUtils.sin(a0) * 14f,
                t.x + MathUtils.cos(a1) * 14f, y + 0.17f, t.z + MathUtils.sin(a1) * 14f, t.x, y - 10f, t.z,
                GeoBuilder.bits(COBBLE, 0.95f + 0.1f * hash(k, t.index, 51)));
        }
        // колодязь із дашком посеред площі
        p.frustum(t.x, y - 0.2f, t.z, 1.6f, 1.6f, 1.2f, 10, STONE, false);
        p.setGlow(0.45f);
        p.fan(t.x, y + 0.75f, t.z, 1.5f, 10, WATER, false);
        p.setGlow(0f);
        for (int side = -1; side <= 1; side += 2) {
            obox(p, t.x + t.dirX * 1.45f * side, y + 1.9f, t.z + t.dirZ * 1.45f * side, t.dirX, t.dirZ, 0.1f, 1.2f, 0.1f, WOOD);
        }
        roof(p, t.x, y + 3.0f, t.z, t.dirX, t.dirZ, px, pz, 1.5f, 0.6f, 0.8f, ROOFS[(t.index + 2) % ROOFS.length], WOOD);
        // ліхтарі довкола площі
        for (int k = 0; k < 12; k += 3) lamp(p, t.lamps[k], y - 0.1f, t.lamps[k + 2], 3.3f);
        // ярмаркові ятки: прилавок, два стовпчики, кольоровий навіс, товар
        for (int k = 0; k < 3; k++) {
            // на діагоналях площі (крім тієї, що веде до млина): там не ходять мешканці
            float a = (135f + k * 90f) * MathUtils.degreesToRadians;
            float rx = t.dirX * MathUtils.cos(a) + px * MathUtils.sin(a), rz = t.dirZ * MathUtils.cos(a) + pz * MathUtils.sin(a);
            float sx = t.x + rx * 10.6f, sz = t.z + rz * 10.6f, ax = -rz, az = rx;
            obox(p, sx, y + 0.5f, sz, ax, az, 1.3f, 0.5f, 0.55f, WOOD);
            for (int side = -1; side <= 1; side += 2) {
                obox(p, sx + ax * 1.3f * side + rx * 0.5f, y + 1.25f, sz + az * 1.3f * side + rz * 0.5f, ax, az, 0.07f, 1.25f, 0.07f, WOOD);
                obox(p, sx + ax * 1.3f * side - rx * 0.5f, y + 1.25f, sz + az * 1.3f * side - rz * 0.5f, ax, az, 0.07f, 1.25f, 0.07f, WOOD);
            }
            obox(p, sx, y + 2.5f, sz, ax, az, 1.65f, 0.07f, 0.95f, AWNINGS[(k + t.index) % AWNINGS.length]);
            p.setGlow(0.2f);
            for (int n = -1; n <= 1; n++) {
                p.blob(sx + ax * n * 0.75f, y + 1.18f, sz + az * n * 0.75f, 0.24f, 0.2f, 0.24f, 0.1f,
                    FLOWERS[(k + n + 5 + t.index) % FLOWERS.length], k * 3 + n);
            }
            p.setGlow(0f);
        }
        // стовпи з прапорцями при в'їздах на головну вулицю
        for (int end = -1; end <= 1; end += 2) {
            for (int side = -1; side <= 1; side += 2) {
                float gx = t.x + t.dirX * (t.radius - 3f) * end + px * 4.6f * side, gz = t.z + t.dirZ * (t.radius - 3f) * end + pz * 4.6f * side;
                p.frustum(gx, y - 0.2f, gz, 0.17f, 0.1f, 5.8f, 5, WOOD, false);
                float flag = GeoBuilder.bits(AWNINGS[(t.index + (side + 1) / 2) % AWNINGS.length], 1f);
                p.setSway(y + 4.2f, 0.45f);
                p.tri(gx, y + 5.5f, gz, gx, y + 4.5f, gz, gx - t.dirX * 1.9f * end, y + 5f, gz - t.dirZ * 1.9f * end, flag);
                p.tri(gx, y + 4.5f, gz, gx, y + 5.5f, gz, gx - t.dirX * 1.9f * end, y + 5f, gz - t.dirZ * 1.9f * end, flag);
                p.setSway(0f, 0f);
            }
        }
    }

    private void quad(GeoBuilder g, float x0, float z0, float x1, float z1, float x2, float z2, float x3, float z3, float y, float bits) {
        float mx = (x0 + x2) * 0.5f, mz = (z0 + z2) * 0.5f;
        g.triOut(x0, y, z0, x1, y, z1, x2, y, z2, mx, y - 10f, mz, bits);
        g.triOut(x0, y, z0, x2, y, z2, x3, y, z3, mx, y - 10f, mz, bits);
    }

    /** Радіус склепіння печери на рівні level (0 — підлога, 5 — горловина провалля); стіни нерівні, тільки назовні. */
    private float domeRadius(Cave c, int level, int s, float thetaMax) {
        float r = CAVE_R * MathUtils.cos(thetaMax * level / 5f);
        return level == 5 ? CAVE_HOLE : r * (1f + 0.08f * hash(s, level, 77 + (int) c.x));
    }

    /** Печера зсередини: підлога, склепіння, горловина провалля, кам'яний край нагорі, кристали, сталактити, гриби. */
    private void caveGeometry(GeoBuilder p, Cave c) {
        final int seg = 18;
        float fy = c.floorY, sy = c.surfaceY;
        float thetaMax = (float) Math.acos(CAVE_HOLE / CAVE_R);
        float[] ringR = {0f, 9f, 18f, CAVE_R + 3.5f};
        for (int k = 0; k < 3; k++) {
            for (int s = 0; s < seg; s++) {
                float a0 = s * MathUtils.PI2 / seg, a1 = (s + 1) * MathUtils.PI2 / seg;
                float c0 = MathUtils.cos(a0), s0 = MathUtils.sin(a0), c1 = MathUtils.cos(a1), s1 = MathUtils.sin(a1);
                float r0 = ringR[k], r1 = ringR[k + 1];
                if (k > 0) {
                    p.triToward(c.x + c0 * r0, fy, c.z + s0 * r0, c.x + c1 * r0, fy, c.z + s1 * r0, c.x + c1 * r1, fy, c.z + s1 * r1,
                        c.x, fy + 100f, c.z, GeoBuilder.bits(CAVE_FLOOR, 0.85f + 0.3f * hash(s, k, 91)));
                }
                p.triToward(c.x + c0 * r0, fy, c.z + s0 * r0, c.x + c1 * r1, fy, c.z + s1 * r1, c.x + c0 * r1, fy, c.z + s0 * r1,
                    c.x, fy + 100f, c.z, GeoBuilder.bits(CAVE_FLOOR, 0.85f + 0.3f * hash(s, k, 92)));
            }
        }
        for (int k = 0; k < 5; k++) {
            float y0 = fy + CAVE_H * MathUtils.sin(thetaMax * k / 5f), y1 = fy + CAVE_H * MathUtils.sin(thetaMax * (k + 1) / 5f);
            for (int s = 0; s < seg; s++) {
                int sn = (s + 1) % seg;
                float a0 = s * MathUtils.PI2 / seg, a1 = (s + 1) * MathUtils.PI2 / seg;
                float c0 = MathUtils.cos(a0), s0 = MathUtils.sin(a0), c1 = MathUtils.cos(a1), s1 = MathUtils.sin(a1);
                float r00 = domeRadius(c, k, s, thetaMax), r01 = domeRadius(c, k, sn, thetaMax);
                float r10 = domeRadius(c, k + 1, s, thetaMax), r11 = domeRadius(c, k + 1, sn, thetaMax);
                // вище світліше: туди падає світло з провалля
                float shade = 0.72f + 0.13f * k;
                p.triToward(c.x + c0 * r00, y0, c.z + s0 * r00, c.x + c1 * r01, y0, c.z + s1 * r01, c.x + c1 * r11, y1, c.z + s1 * r11,
                    c.x, fy + 4f, c.z, GeoBuilder.bits(CAVE_ROCK, shade + 0.2f * hash(s, k, 93)));
                p.triToward(c.x + c0 * r00, y0, c.z + s0 * r00, c.x + c1 * r11, y1, c.z + s1 * r11, c.x + c0 * r10, y1, c.z + s0 * r10,
                    c.x, fy + 4f, c.z, GeoBuilder.bits(CAVE_ROCK, shade + 0.2f * hash(s, k, 94)));
            }
        }
        float neck = fy + CAVE_H * MathUtils.sin(thetaMax), lip = sy + RIM_IN;
        for (int s = 0; s < seg; s++) {
            float a0 = s * MathUtils.PI2 / seg, a1 = (s + 1) * MathUtils.PI2 / seg;
            float c0 = MathUtils.cos(a0), s0 = MathUtils.sin(a0), c1 = MathUtils.cos(a1), s1 = MathUtils.sin(a1);
            float x0 = c.x + c0 * CAVE_HOLE, z0 = c.z + s0 * CAVE_HOLE, x1 = c.x + c1 * CAVE_HOLE, z1 = c.z + s1 * CAVE_HOLE;
            float wall = GeoBuilder.bits(CLAY_DARK, 0.8f + 0.25f * hash(s, 0, 95));
            p.triToward(x0, neck, z0, x1, neck, z1, x1, lip, z1, c.x, (neck + lip) * 0.5f, c.z, wall);
            p.triToward(x0, neck, z0, x1, lip, z1, x0, lip, z0, c.x, (neck + lip) * 0.5f, c.z, wall);
            // кам'яний край: від горловини до трави
            float mid = (CAVE_HOLE + CAVE_RIM) * 0.5f, midY = sy + (RIM_IN + RIM_OUT) * 0.5f, outY = sy + RIM_OUT;
            col.set(STONE).lerp(GREY, 0.4f);
            float inner = GeoBuilder.bits(col, 0.9f + 0.15f * hash(s, 1, 95));
            float outer = GeoBuilder.bits(col.lerp(GRASS, 0.55f), 0.92f + 0.12f * hash(s, 2, 95));
            p.triToward(x0, lip, z0, x1, lip, z1, c.x + c1 * mid, midY, c.z + s1 * mid, c.x, sy + 1000f, c.z, inner);
            p.triToward(x0, lip, z0, c.x + c1 * mid, midY, c.z + s1 * mid, c.x + c0 * mid, midY, c.z + s0 * mid, c.x, sy + 1000f, c.z, inner);
            p.triToward(c.x + c0 * mid, midY, c.z + s0 * mid, c.x + c1 * mid, midY, c.z + s1 * mid, c.x + c1 * CAVE_RIM, outY, c.z + s1 * CAVE_RIM,
                c.x, sy + 1000f, c.z, outer);
            p.triToward(c.x + c0 * mid, midY, c.z + s0 * mid, c.x + c1 * CAVE_RIM, outY, c.z + s1 * CAVE_RIM, c.x + c0 * CAVE_RIM, outY, c.z + s0 * CAVE_RIM,
                c.x, sy + 1000f, c.z, outer);
        }
        // світні кристали
        p.setGlow(0.85f);
        for (int k = 0; k < c.gems.size; k += 4) {
            float gx = c.gems.get(k), gz = c.gems.get(k + 2);
            Color gem = CAVE_GEMS[(int) c.gems.get(k + 3)];
            for (int n = 0; n < 3; n++) {
                float a = k + n * 2.1f, size = 0.7f + 0.5f * hash(k, n, 96);
                p.frustum(gx + MathUtils.cos(a) * 0.7f * n, fy - 0.2f, gz + MathUtils.sin(a) * 0.7f * n, 0.5f * size, 0f, (3.4f - n * 0.8f) * size, 5, gem, false);
            }
        }
        // світні гриби на підлозі
        p.setGlow(0.6f);
        for (int n = 0; n < 14; n++) {
            float a = hash(n, 1, 97) * MathUtils.PI2, r = 4.5f + hash(n, 2, 97) * 19f, h = 0.4f + 0.5f * hash(n, 3, 97);
            float mx = c.x + MathUtils.cos(a) * r, mz = c.z + MathUtils.sin(a) * r;
            Color cap = CAVE_GEMS[n % CAVE_GEMS.length];
            p.frustum(mx, fy, mz, 0.09f, 0.07f, h, 5, SNOW, false);
            p.frustum(mx, fy + h, mz, 0.42f, 0f, 0.3f, 6, cap, false);
            p.fan(mx, fy + h, mz, 0.42f, 6, cap, true);
        }
        p.setGlow(0f);
        // сталагміти під стінами й сталактити зі склепіння
        for (int n = 0; n < 10; n++) {
            float a = hash(n, 4, 97) * MathUtils.PI2, r = 20f + hash(n, 5, 97) * 4.5f;
            p.frustum(c.x + MathUtils.cos(a) * r, fy - 0.2f, c.z + MathUtils.sin(a) * r, 0.5f + 0.4f * hash(n, 6, 97), 0f, 1.6f + 3f * hash(n, 7, 97), 6, CAVE_ROCK, false);
            float a2 = hash(n, 8, 97) * MathUtils.PI2, r2 = 13f + hash(n, 9, 97) * 9f, k2 = r2 / CAVE_R;
            float top = fy + CAVE_H * (float) Math.sqrt(1f - k2 * k2) + 0.5f;
            p.frustum(c.x + MathUtils.cos(a2) * r2, top, c.z + MathUtils.sin(a2) * r2, 0.6f, 0f, -(1.5f + 3f * hash(n, 10, 97)), 6, CAVE_ROCK, false);
        }
    }

    /**
     * Поверхня води в межах шматка: озеро — пласка сітка квадратів (берег ховає зайве), річка — стрічка вздовж русла,
     * що спадає разом із ним. Річкова стрічка є лише в детальних шматках: здалеку русло просто пофарбоване.
     */
    private GeoBuilder waterGeometry(float ox, float oz, float size, boolean fine) {
        GeoBuilder w = null;
        float cell = fine ? 16f : 32f;
        int cells = Math.round(size / cell);
        for (int n = 0; n < lakes.size; n++) {
            Lake l = lakes.get(n);
            float reach = l.radius + cell;
            if (l.x + reach < ox || l.x - reach > ox + size || l.z + reach < oz || l.z - reach > oz + size) continue;
            float bits = GeoBuilder.bits(LAKE_WATER, 1f);
            for (int j = 0; j < cells; j++) {
                for (int i = 0; i < cells; i++) {
                    float x0 = ox + i * cell, z0 = oz + j * cell, mx = x0 + cell * 0.5f - l.x, mz = z0 + cell * 0.5f - l.z;
                    if (mx * mx + mz * mz > (l.radius + Math.min(21f, cell * 0.71f)) * (l.radius + Math.min(21f, cell * 0.71f))) continue;
                    if (w == null) w = new GeoBuilder(1 << 10);
                    w.triOut(x0, l.water, z0, x0 + cell, l.water, z0, x0 + cell, l.water, z0 + cell, x0, l.water - 50f, z0, bits);
                    w.triOut(x0, l.water, z0, x0 + cell, l.water, z0 + cell, x0, l.water, z0 + cell, x0, l.water - 50f, z0, bits);
                }
            }
        }
        if (!fine) return w;
        float[] r = rivers.items;
        final float half = RIVER_BANK + 1.5f;
        for (int n = 0; n < areaRivers.size; n++) {
            int o = areaRivers.items[n];
            if (!inside((r[o] + r[o + 2]) * 0.5f, (r[o + 1] + r[o + 3]) * 0.5f, ox, oz, size)) continue;
            if (w == null) w = new GeoBuilder(1 << 10);
            float ax = r[o] - r[o + 6] * half, az = r[o + 1] - r[o + 7] * half, bx = r[o] + r[o + 6] * half, bz = r[o + 1] + r[o + 7] * half;
            float cx2 = r[o + 2] + r[o + 8] * half, cz2 = r[o + 3] + r[o + 9] * half, dx = r[o + 2] - r[o + 8] * half, dz = r[o + 3] - r[o + 9] * half;
            if (r[o + 10] <= 0f && r[o + 11] <= 0f) continue;
            // прозорість задається кольором вершин: два трикутники зі спільним ребром, у кожного кінця — своя
            float c0 = Color.toFloatBits(LAKE_WATER.r, LAKE_WATER.g, LAKE_WATER.b, r[o + 10]);
            float c1 = Color.toFloatBits(LAKE_WATER.r, LAKE_WATER.g, LAKE_WATER.b, r[o + 11]);
            w.triColors(ax, r[o + 4], az, c0, cx2, r[o + 5], cz2, c1, bx, r[o + 4], bz, c0);
            w.triColors(ax, r[o + 4], az, c0, dx, r[o + 5], dz, c1, cx2, r[o + 5], cz2, c1);
        }
        return w;
    }

    /** Брус настилу між двома точками осі: верх повторює нахил, боки й низ закриті. */
    private void slab(GeoBuilder g, float ax, float ay, float az, float bx, float by, float bz, float px, float pz, float thick, Color color) {
        float top = GeoBuilder.bits(color, 1.04f), side = GeoBuilder.bits(color, 0.86f);
        float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f - thick * 0.5f, mz = (az + bz) * 0.5f;
        float x0 = ax - px, z0 = az - pz, x1 = ax + px, z1 = az + pz, x2 = bx + px, z2 = bz + pz, x3 = bx - px, z3 = bz - pz;
        g.triOut(x0, ay, z0, x1, ay, z1, x2, by, z2, mx, my, mz, top);
        g.triOut(x0, ay, z0, x2, by, z2, x3, by, z3, mx, my, mz, top);
        g.triOut(x0, ay - thick, z0, x1, ay - thick, z1, x2, by - thick, z2, mx, my, mz, side);
        g.triOut(x0, ay - thick, z0, x2, by - thick, z2, x3, by - thick, z3, mx, my, mz, side);
        g.triOut(x0, ay, z0, x3, by, z3, x3, by - thick, z3, mx, my, mz, side);
        g.triOut(x0, ay, z0, x3, by - thick, z3, x0, ay - thick, z0, mx, my, mz, side);
        g.triOut(x1, ay, z1, x2, by, z2, x2, by - thick, z2, mx, my, mz, side);
        g.triOut(x1, ay, z1, x2, by - thick, z2, x1, ay - thick, z1, mx, my, mz, side);
    }

    /** Міст (кам'яний, вигнутий, з поруччям і двома биками) або причал (дощатий, на палях, із човном). */
    private void deckGeometry(GeoBuilder p, int o) {
        float[] d = decks.items;
        float x = d[o], z = d[o + 1], dirX = d[o + 2], dirZ = d[o + 3], half = d[o + 4], width = d[o + 5];
        boolean pier = d[o + 9] != 0f;
        float px = -dirZ, pz = dirX;
        Color color = pier ? WOOD : STONE;
        final int parts = pier ? 6 : 12;
        for (int k = 0; k < parts; k++) {
            float u0 = -1f + 2f * k / parts, u1 = -1f + 2f * (k + 1) / parts;
            float ax = x + dirX * half * u0, az = z + dirZ * half * u0, bx = x + dirX * half * u1, bz = z + dirZ * half * u1;
            float ay = deckY(o, u0), by = deckY(o, u1);
            slab(p, ax, ay, az, bx, by, bz, px * width, pz * width, pier ? 0.22f : 0.6f, color);
            if (pier) {
                // палі під кожним стиком дощок
                for (int side = -1; side <= 1; side += 2) {
                    obox(p, ax + px * (width - 0.15f) * side, ay - 1.6f, az + pz * (width - 0.15f) * side, dirX, dirZ, 0.13f, 1.9f, 0.13f, WOOD);
                }
            } else {
                for (int side = -1; side <= 1; side += 2) {
                    float sx = px * (width - 0.2f) * side, sz = pz * (width - 0.2f) * side;
                    slab(p, ax + sx, ay + 0.8f, az + sz, bx + sx, by + 0.8f, bz + sz, px * 0.2f, pz * 0.2f, 0.8f, color);
                }
            }
        }
        if (pier) {
            // човен біля кінця причалу: корпус, борти, лавка
            float bx = x + dirX * (half - 3f) + px * 2.6f, bz = z + dirZ * (half - 3f) + pz * 2.6f, by = d[o + 6] - 0.75f;
            obox(p, bx, by + 0.15f, bz, dirX, dirZ, 1.9f, 0.18f, 0.7f, LOG);
            obox(p, bx + px * 0.68f, by + 0.42f, bz + pz * 0.68f, dirX, dirZ, 2.0f, 0.24f, 0.08f, WOOD);
            obox(p, bx - px * 0.68f, by + 0.42f, bz - pz * 0.68f, dirX, dirZ, 2.0f, 0.24f, 0.08f, WOOD);
            obox(p, bx, by + 0.42f, bz, dirX, dirZ, 0.14f, 0.05f, 0.66f, THATCH);
            p.frustum(bx + dirX * 2.3f, by + 0.05f, bz + dirZ * 2.3f, 0.55f, 0.05f, 0.6f, 4, WOOD, false);
            // ліхтар на кінці причалу
            lamp(p, x + dirX * (half - 0.4f) - px * (width - 0.2f), d[o + 6], z + dirZ * (half - 0.4f) - pz * (width - 0.2f), 2.2f);
        } else {
            for (int side = -1; side <= 1; side += 2) {
                float bx = x + dirX * half * 0.34f * side, bz = z + dirZ * half * 0.34f * side, top = deckY(o, 0.34f * side) - 0.5f;
                obox(p, bx, top - 3.2f, bz, dirX, dirZ, 0.8f, 3.2f, width - 0.5f, STONE);
            }
            lamp(p, x - dirX * (half - 1f) + px * (width + 0.4f), deckY(o, -0.95f) - 0.3f, z - dirZ * (half - 1f) + pz * (width + 0.4f), 3.2f);
            lamp(p, x + dirX * (half - 1f) - px * (width + 0.4f), deckY(o, 0.95f) - 0.3f, z + dirZ * (half - 1f) - pz * (width + 0.4f), 3.2f);
        }
    }

    /** Самотня хатинка: зруб на підмурівці, двосхилий дах, димар; зблизька — двері, вікна, дровітня, ліхтар, вогнище. */
    private void hut(GeoBuilder p, int o, boolean fine) {
        float[] h = huts.items;
        float x = h[o], y = h[o + 1], z = h[o + 2], fx = h[o + 3], fz = h[o + 4], seed = h[o + 6];
        boolean lake = h[o + 5] != 0f;
        float ax = -fz, az = fx;
        final float hw = 2.7f, hd = 2.1f, hh = 2.6f;
        obox(p, x, y - 0.9f, z, ax, az, hw + 0.25f, 1.2f, hd + 0.25f, STONE);
        obox(p, x, y + hh * 0.5f + 0.2f, z, ax, az, hw, hh * 0.5f, hd, LOG);
        Color roofColor = lake ? ROOFS[1] : seed < 0.4f ? THATCH : seed < 0.7f ? ROOFS[3] : ROOFS[2];
        roof(p, x, y + hh + 0.2f, z, ax, az, fx, fz, hw, hd, 2f, roofColor, LOG);
        obox(p, x + ax * 1.3f - fx * 0.9f, y + hh + 1.6f, z + az * 1.3f - fz * 0.9f, ax, az, 0.3f, 0.95f, 0.3f, STONE);
        if (!fine) return;
        obox(p, x + fx * (hd + 0.04f), y + 1.2f, z + fz * (hd + 0.04f), ax, az, 0.5f, 1.0f, 0.06f, WOOD);
        obox(p, x + fx * (hd + 0.5f), y + 0.12f, z + fz * (hd + 0.5f), ax, az, 0.8f, 0.1f, 0.45f, STONE);
        p.setGlow(0.6f);
        obox(p, x + ax * 1.6f + fx * (hd + 0.03f), y + 1.75f, z + az * 1.6f + fz * (hd + 0.03f), ax, az, 0.38f, 0.42f, 0.05f, WINDOW);
        obox(p, x - fx * (hd + 0.03f), y + 1.75f, z - fz * (hd + 0.03f), ax, az, 0.38f, 0.42f, 0.05f, WINDOW);
        obox(p, x + ax * (hw + 0.03f), y + 1.75f, z + az * (hw + 0.03f), fx, fz, 0.38f, 0.42f, 0.05f, WINDOW);
        p.setGlow(0f);
        // дровітня під стіною
        for (int k = 0; k < 3; k++) {
            obox(p, x - ax * (hw + 0.7f) + fx * (k - 1) * 0.75f, y + 0.45f + (k == 1 ? 0.3f : 0f), z - az * (hw + 0.7f) + fz * (k - 1) * 0.75f,
                fx, fz, 0.36f, 0.4f + (k == 1 ? 0.3f : 0f), 0.45f, WOOD);
        }
        lamp(p, x + fx * 3.4f - fz * 1.9f, y - 0.4f, z + fz * 3.4f + fx * 1.9f, 3f);
        // лавка
        obox(p, x + fx * (hd + 0.55f) - ax * 1.5f, y + 0.5f, z + fz * (hd + 0.55f) - az * 1.5f, ax, az, 0.75f, 0.07f, 0.24f, WOOD);
        if (hutFire(o / HUT_STRIDE, tmp)) {
            // вогнище: коло каміння й жар
            float fy = tmp.y - 0.5f, cxf = tmp.x, czf = tmp.z;
            for (int k = 0; k < 6; k++) {
                float a = k * MathUtils.PI2 / 6f;
                p.blob(cxf + MathUtils.cos(a) * 0.8f, fy + 0.12f, czf + MathUtils.sin(a) * 0.8f, 0.3f, 0.24f, 0.3f, 0.25f, GREY, k);
            }
            p.setGlow(0.95f);
            p.frustum(cxf, fy, czf, 0.5f, 0f, 0.9f, 5, EMBER, false);
            p.setGlow(0f);
            obox(p, cxf + fx * 1.9f, fy + 0.25f, czf + fz * 1.9f, ax, az, 0.9f, 0.2f, 0.22f, LOG);
        }
    }

    private Piece finish(GeoBuilder t, GeoBuilder p, GeoBuilder d, GeoBuilder w) {
        Piece piece = new Piece();
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        GeoBuilder[] layers = {t, p, d, w};
        for (GeoBuilder layer : layers) {
            if (layer == null || layer.isEmpty()) continue;
            minX = Math.min(minX, layer.minX);
            minY = Math.min(minY, layer.minY);
            minZ = Math.min(minZ, layer.minZ);
            maxX = Math.max(maxX, layer.maxX);
            maxY = Math.max(maxY, layer.maxY);
            maxZ = Math.max(maxZ, layer.maxZ);
        }
        piece.x = (minX + maxX) * 0.5f;
        piece.y = (minY + maxY) * 0.5f;
        piece.z = (minZ + maxZ) * 0.5f;
        float dx = maxX - minX, dy = maxY - minY, dz = maxZ - minZ;
        piece.radius = 0.5f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 1f;
        if (t != null && !t.isEmpty()) piece.terrain = t.build();
        if (p != null && !p.isEmpty()) piece.props = p.build();
        if (d != null && !d.isEmpty()) piece.detail = d.build();
        if (w != null && !w.isEmpty()) piece.water = w.build();
        return piece;
    }

    /** Звільняє всю підвантажену геометрію (коли гравець покидає землю). */
    public void unload() {
        for (Piece p : near.values()) p.dispose();
        for (Piece p : far.values()) p.dispose();
        near.clear();
        far.clear();
        focusSi = Integer.MIN_VALUE;
    }

    @Override
    public void dispose() {
        unload();
    }
}
