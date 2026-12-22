package com.ccs.aetheris;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.Touchpad;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.viewport.ScreenViewport;

import java.util.Comparator;
import java.util.Locale;
import java.util.Random;

/**
 * AETHERIS — гра про політ між ширяючими краями.
 * Уся графіка процедурна: ModelBuilder/MeshPartBuilder, власні меші та GLSL-шейдери, жодних зовнішніх асетів.
 */
public class AetherisGame extends ApplicationAdapter {

    // ------------------------------------------------------------------ константи
    private static final long SEED = 20261121L;
    /** Версія світу для збережень: змінюється разом із генератором, щоб старий прогрес не ліг на новий світ. */
    private static final int SAVE_VERSION = 5;
    private static final float CAM_FAR = 2600f;

    private static final float GRAVITY = 24f;
    private static final float RUN_SPEED = 8f;
    private static final float AIR_SPEED = 9f;
    private static final float GLIDE_CRUISE = 13f;
    private static final float GLIDE_MAX = 44f;
    private static final float JUMP_VELOCITY = 10.5f;
    private static final float DASH_VELOCITY = 16f;
    private static final float DASH_COST = 25f;
    private static final float CLIMB_SPEED = 3.4f;
    /** Здібності відкриваються за зібрані кристали. */
    private static final int SWIFT_CLIMB_AT = 2, DOUBLE_DASH_AT = 4, HOVER_AT = 6;
    private static final float DASH_RECHARGE = 1.3f;
    private static final float BASE_ENERGY = 100f;
    private static final float ENERGY_PER_LEVEL = 25f;
    private static final int SPARKS_PER_LEVEL = 25;
    private static final int MAX_CLOAK_LEVEL = 8;
    private static final float PLAYER_HEIGHT = 1.7f;
    private static final float BODY_RADIUS = 0.38f;
    private static final float STEP_HEIGHT = 0.9f;

    private static final float PULSE_RANGE = 1700f;
    private static final float PULSE_DURATION = 4.5f;
    private static final float PULSE_COOLDOWN = 4f;
    private static final float PORTAL_RADIUS = 7f;

    private static final int MAX_PARTICLES = 1400;
    private static final byte K_NORMAL = 0, K_HOMING = 1, K_STREAK = 2, K_RISING = 3, K_DRIFT = 4;

    private enum State {PLAYING, WON}

    /** Як починається гра: продовжити збережену, нова, пісочниця або Острів порталів (стартове місце). */
    private static final int MODE_CONTINUE = 0, MODE_NEW = 1, MODE_SANDBOX = 2, MODE_HUB = 3, MODE_LAND = 4;

    private static final class Crystal {
        final Vector3 pos = new Vector3();
        final Color color = new Color();
        ModelInstance instance;
        boolean collected;
        boolean pulseHit;
        float beacon;
        float phase;
    }

    private static final Comparator<World.Puff> FAR_FIRST = new Comparator<World.Puff>() {
        @Override
        public int compare(World.Puff a, World.Puff b) {
            return Float.compare(b.dist, a.dist);
        }
    };

    // ------------------------------------------------------------------ рендер
    private PerspectiveCamera camera;
    private ModelBatch modelBatch;
    private Environment environment;
    private DirectionalLight sunLight;
    private ColorAttribute ambientAttribute;
    private final Vector3 sunDir = new Vector3();   // напрямок НА сонце

    private ShaderProgram skyShader, seaShader, worldShader, cloudShader, capeShader;
    private ShaderProgram pulseShader, ringShader, portalShader, glowShader;
    private Mesh skyMesh, quadMesh, sphereMesh, discMesh;
    private CapeMesh cape;
    private GlowBatch glow;
    private PostFx post;
    private Sfx sfx;
    private final Array<Disposable> disposables = new Array<Disposable>();

    // ------------------------------------------------------------------ світ
    private PerlinNoise noise;
    private World world;
    private final Array<Crystal> crystals = new Array<Crystal>();
    private boolean portalOpen;
    private float portalAnim;
    private float wind;
    private float time;
    private float stormFlash;
    private float thunderCooldown;

    /** Поточна (змішана) атмосфера та та, до якої прямуємо. */
    private final Atmosphere atm = new Atmosphere();
    private final Atmosphere atmTarget = new Atmosphere();
    private boolean atmReady;
    private float[] realmWeight;
    private int currentRealm = -1;
    private int ambientBiome = -1;
    private float groveWeight;
    private float visibleDistance = CAM_FAR;

    // ------------------------------------------------------------------ гравець
    private ModelInstance playerInstance;
    private final Vector3 pos = new Vector3();
    private final Vector3 vel = new Vector3();
    private final Vector3 lastSafe = new Vector3();
    private final Vector3 playerCenter = new Vector3();
    private float yaw;
    private float glideSpeed, glidePitch, boostVy, bank;
    private float capeOpen, capeLateral, dashFlash;
    private float energy;
    private int cloakLevel;
    private boolean grounded, gliding, skimming, inCloud, inStorm, inUpdraft;
    /** Номер перешкоди, по якій зараз лізе персонаж, або -1. */
    private int climbIndex = -1;
    private int collected, sparksCollected, ringsPassed, ringCombo;
    private float ringComboTimer;
    private float playTime;
    private boolean flightHintShown, skimHintShown, climbHintShown;
    private boolean crystalsRecorded, sparksRecorded, allRecorded;
    private State state = State.PLAYING;
    private float stateTime;
    private float whiteFade;
    private float shake;
    private float fpsLogTimer = 10f;

    // ------------------------------------------------------------------ пробудження країв, здібності, духи, істоти
    /** Якому краю належить кожен кристал; скільки кристалів у краї; наскільки край пробуджено (0..1, плавно). */
    private int[] crystalRealm, realmCrystals;
    private float[] realmAwake;
    private float ambientAwake;
    private float dashCharges = 1f;
    private boolean hovering;
    /** Пісочниця: плащ максимального рівня, усі здібності, довгий політ; прогрес і рекорди не пишуться. */
    private boolean sandbox;
    /** Гравець на Острові порталів: режим обирається входом у портал; тут діють правила пісочниці. */
    private boolean hub;
    private boolean hubHasSave;
    /** Гравець на Великій землі: окрема карта з маяками, правила польоту — як у пісочниці. */
    private boolean land;
    private boolean[] beaconFound;
    private int beaconsFound;
    /** Перешкода, по якій лізе персонаж (копія: перешкоди Великої землі живуть у тимчасовому буфері). */
    private float climbX, climbZ, climbR, climbTop;
    private boolean climbStand;
    private int hubChoice = -1;
    private float hubTransition;
    private BitmapFont worldFont;
    private float worldScale;
    private com.badlogic.gdx.graphics.g2d.SpriteBatch worldBatch;
    private final String[] boardLines = new String[4 + Records.CATEGORIES * Records.ROWS];
    private String hubStoryTitle = "", hubStoryNote = "", hubLandNote = "";
    private static final Color TEXT_GOLD = new Color(1f, 0.86f, 0.5f, 1f), TEXT_DIM = new Color(1f, 1f, 1f, 0.5f);
    private static final float[][] PORTAL_TINTS = {{1f, 0.74f, 0.34f}, {0.25f, 0.88f, 1f}, {1f, 0.30f, 0.42f}, {0.42f, 1f, 0.40f}};
    private final Array<Actor> hudActors = new Array<Actor>();
    private boolean rayHintShown;
    private boolean[] spiritFound;
    private Vector3[] companion;
    private final Array<ModelInstance> spiritInstances = new Array<ModelInstance>();
    private int spiritsFound;
    private Creatures creatures;
    // Велика земля: мешканці, отари й млини; птахи над містечками; відвідані містечка
    private LandLife landLife;
    private Creatures landBirds;
    private boolean[] townFound;
    private int townsFound, townInside = -1;
    private float smokeAcc;
    private boolean pulseCall, landAtSpawn, caveHintShown, swimming;
    private int lakeInside = -1;
    private float swimAcc, hutSmokeAcc;
    private ShaderProgram creatureShader, waterShader;
    private float rayTrailAcc, raySparkAcc, tipTrailAcc;
    /** Пози польоту: фаза й розмах змаху, пікірування, кабрування, зависання. */
    private float flapPhase, flapAmount, diveWeight, flareWeight, hoverWeight;

    // ------------------------------------------------------------------ анімація персонажа
    private float debugStickX, debugStickY, camBaseDistance = 9.5f;
    private int propHits;
    private Node headNode, armL, armR, legL, legR;
    private float stridePhase, runWeight, airWeight, climbWeight, landSquash, idleTime;

    // ------------------------------------------------------------------ "Крик"
    private boolean pulseActive;
    private float pulseTime;
    private float pulseCooldown;
    private final Vector3 pulseOrigin = new Vector3();

    // ------------------------------------------------------------------ частинки
    private final float[] pX = new float[MAX_PARTICLES], pY = new float[MAX_PARTICLES], pZ = new float[MAX_PARTICLES];
    private final float[] pVX = new float[MAX_PARTICLES], pVY = new float[MAX_PARTICLES], pVZ = new float[MAX_PARTICLES];
    private final float[] pLife = new float[MAX_PARTICLES], pMaxLife = new float[MAX_PARTICLES], pSize = new float[MAX_PARTICLES];
    private final float[] pR = new float[MAX_PARTICLES], pG = new float[MAX_PARTICLES], pB = new float[MAX_PARTICLES];
    private final byte[] pKind = new byte[MAX_PARTICLES];
    private int particleCursor;
    private float cloudSpawnAcc, crystalSpawnAcc, trailSpawnAcc, streakSpawnAcc, updraftSpawnAcc, ambientSpawnAcc;

    // ------------------------------------------------------------------ камера
    private float camYaw = MathUtils.PI;
    private float camPitch = 0.3f;
    private float camDistance = 9.5f;
    private float camRoll;
    private float camClear = 100f;
    private float lastDragTime = -10f;
    private final Vector3 camTarget = new Vector3();

    // ------------------------------------------------------------------ HUD / ввід / збереження
    private final GlyphRasterizer rasterizer;
    private boolean cyrillicAvailable;
    private Preferences prefs;
    private Records records;
    private Menu menu;
    private boolean soundOn = true;
    private boolean saveDirty;
    private float saveTimer;

    private Stage stage;
    private BitmapFont font, bigFont;
    private Touchpad touchpad;
    private Stack flyButton, pulseButton;
    private TextButton menuButton;
    private Image flyImage, pulseImage;
    private Label flyLabel, pulseLabel;
    private Image energyBack, energyFill, fadeImage;
    private Label crystalLabel, sparkLabel, spiritLabel, messageLabel, energyLabel, timerLabel, bannerLabel;
    private int shownSpirits = -1;
    private boolean flyHeld, flyJustPressed, pulseRequested;
    private boolean keyFlyWasDown;
    private float messageTimer, bannerTimer;
    private int shownCollected = -1, shownSparks = -1, shownLevel = -1, shownSeconds = -1;

    // ------------------------------------------------------------------ тимчасові об'єкти
    private final Vector3 tmp = new Vector3();
    private final Vector3 tmp2 = new Vector3();
    private final Matrix4 tmpMat = new Matrix4();
    private final Random fxRandom = new Random();

    private String startMode;

    public AetherisGame() {
        this(null);
    }

    /** Режим, у якому гра стартує замість Острова порталів: "land" або "sandbox" (лише для перевірки збірки). */
    public void setStartMode(String mode) {
        startMode = mode;
    }

    private int startTown = -1, startHut = -1;

    /** Разом із режимом "land": одразу стати біля хатинки з цим номером (перші — рибальські, на озерах). */
    public void setStartHut(int index) {
        startHut = index;
    }

    /** Разом із режимом "land": одразу стати на вулиці містечка з цим номером (лише для перевірки збірки). */
    public void setStartTown(int index) {
        startTown = index;
    }

    /** @param rasterizer растеризатор системного шрифту платформи (для кирилиці); null — лише вбудований латинський шрифт. */
    public AetherisGame(GlyphRasterizer rasterizer) {
        this.rasterizer = rasterizer;
    }

    // ================================================================== ЖИТТЄВИЙ ЦИКЛ

    @Override
    public void create() {
        ShaderProgram.pedantic = false;
        noise = new PerlinNoise(SEED);
        prefs = Gdx.app.getPreferences("aetheris");
        records = new Records(prefs);
        soundOn = prefs.getBoolean("sound", true);

        camera = new PerspectiveCamera(67f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        camera.near = 0.4f;
        camera.far = CAM_FAR;

        // Освітлення для моделей ModelBatch (персонаж, кристали): ембієнт + сонце + туман; кольори щокадру беруться з атмосфери.
        // У libGDX туман задається як ColorAttribute.Fog в Environment (окремого класу FogAttribute в ядрі немає).
        Vector3 lightDir = new Vector3(-0.55f, -0.36f, -0.60f).nor();
        sunDir.set(lightDir).scl(-1f);
        environment = new Environment();
        ambientAttribute = new ColorAttribute(ColorAttribute.AmbientLight, 0.42f, 0.38f, 0.5f, 1f);
        environment.set(ambientAttribute);
        environment.set(new ColorAttribute(ColorAttribute.Fog, 0.9f, 0.75f, 0.7f, 1f));
        sunLight = new DirectionalLight().set(1f, 0.8f, 0.6f, lightDir.x, lightDir.y, lightDir.z);
        environment.add(sunLight);
        environment.add(new DirectionalLight().set(0.16f, 0.2f, 0.32f, 0.4f, -0.7f, 0.5f));
        modelBatch = new ModelBatch();

        skyShader = Shaders.compile("sky", Shaders.SKY_VERT, Shaders.SKY_FRAG);
        seaShader = Shaders.compile("sea", Shaders.SEA_VERT, Shaders.SEA_FRAG);
        worldShader = Shaders.compile("world", Shaders.WORLD_VERT, Shaders.WORLD_FRAG);
        cloudShader = Shaders.compile("cloud", Shaders.CLOUD_VERT, Shaders.CLOUD_FRAG);
        capeShader = Shaders.compile("cape", Shaders.CAPE_VERT, Shaders.CAPE_FRAG);
        pulseShader = Shaders.compile("pulse", Shaders.FX_VERT, Shaders.PULSE_FRAG);
        ringShader = Shaders.compile("ring", Shaders.FX_VERT, Shaders.RING_FRAG);
        portalShader = Shaders.compile("portal", Shaders.FX_VERT, Shaders.PORTAL_FRAG);
        glowShader = Shaders.compile("glow", Shaders.GLOW_VERT, Shaders.GLOW_FRAG);
        creatureShader = Shaders.compile("creature", Shaders.CREATURE_VERT, Shaders.CREATURE_FRAG);
        waterShader = Shaders.compile("water", Shaders.WATER_VERT, Shaders.WATER_FRAG);

        skyMesh = MeshFactory.buildSkyBox();
        quadMesh = MeshFactory.buildQuad();
        sphereMesh = MeshFactory.buildSphere(18, 10);
        discMesh = MeshFactory.buildDisc(48);
        cape = new CapeMesh();
        glow = new GlowBatch(glowShader);
        post = new PostFx(quadMesh);
        post.resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());

        world = new World(noise, SEED);
        realmWeight = new float[world.realms.size];

        Model crystalModel = MeshFactory.buildCrystal();
        disposables.add(crystalModel);
        Random rng = new Random(SEED + 5);
        for (Vector3 site : world.crystalSites) {
            Crystal crystal = new Crystal();
            crystal.pos.set(site);
            crystal.phase = rng.nextFloat() * MathUtils.PI2;
            hsvToColor(0.48f + rng.nextFloat() * 0.38f, 0.45f, 1f, crystal.color);
            crystal.instance = new ModelInstance(crystalModel);
            crystal.instance.materials.first().set(
                ColorAttribute.createDiffuse(crystal.color),
                ColorAttribute.createEmissive(crystal.color.r * 0.7f, crystal.color.g * 0.7f, crystal.color.b * 0.7f, 1f));
            crystals.add(crystal);
        }

        // кожен кристал належить найближчому краю: зібрані кристали пробуджують саме його
        int realmCount = world.realms.size;
        crystalRealm = new int[crystals.size];
        realmCrystals = new int[realmCount];
        realmAwake = new float[realmCount];
        for (int i = 0; i < crystals.size; i++) {
            Vector3 c = crystals.get(i).pos;
            float bestDist = Float.MAX_VALUE;
            for (int r = 0; r < realmCount; r++) {
                Island realm = world.realms.get(r);
                float d = Vector3.dst2(c.x, 0f, c.z, realm.cx, 0f, realm.cz);
                if (d < bestDist) {
                    bestDist = d;
                    crystalRealm[i] = r;
                }
            }
            realmCrystals[crystalRealm[i]]++;
        }

        Model spiritModel = MeshFactory.buildSpirit();
        disposables.add(spiritModel);
        spiritFound = new boolean[world.spirits.size];
        companion = new Vector3[world.spirits.size];
        for (int i = 0; i < world.spirits.size; i++) {
            spiritInstances.add(new ModelInstance(spiritModel));
            companion[i] = new Vector3(world.spirits.get(i));
        }
        creatures = new Creatures(world, SEED + 9);
        beaconFound = new boolean[world.land.beacons.size];
        townFound = new boolean[world.land.towns.size];
        landLife = new LandLife(world.land, SEED + 21);
        float[] flockCenters = new float[world.land.towns.size * 3];
        for (int i = 0; i < world.land.towns.size; i++) {
            Land.Town town = world.land.towns.get(i);
            flockCenters[i * 3] = town.x;
            flockCenters[i * 3 + 1] = town.y;
            flockCenters[i * 3 + 2] = town.z;
        }
        landBirds = new Creatures(flockCenters, SEED + 22);

        Model characterModel = MeshFactory.buildCharacter();
        disposables.add(characterModel);
        playerInstance = new ModelInstance(characterModel);
        headNode = playerInstance.getNode("head");
        armL = playerInstance.getNode("armL");
        armR = playerInstance.getNode("armR");
        legL = playerInstance.getNode("legL");
        legR = playerInstance.getNode("legR");

        buildFonts();
        // мова: збережена або системна; без кирилічного шрифту лишається тільки англійська
        String saved = prefs.getString("lang", Locale.getDefault().getLanguage().equals("uk") ? "uk" : "en");
        Text.lang = cyrillicAvailable && saved.equals("uk") ? Text.Lang.UK : Text.Lang.EN;

        buildHud();
        sfx = new Sfx();
        sfx.setEnabled(soundOn);
        // звичайний запуск починається з Острова порталів; лаунчер може попросити одразу інший режим (для перевірки)
        resetGame("land".equals(startMode) ? MODE_LAND : "sandbox".equals(startMode) ? MODE_SANDBOX : MODE_HUB);
    }

    @Override
    public void resize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        camera.viewportWidth = width;
        camera.viewportHeight = height;
        camera.update();
        post.resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        stage.getViewport().update(width, height, true);
        layoutHud(width, height);
        menu.rebuild();
    }

    @Override
    public void pause() {
        if (sfx != null) sfx.pause();
        if (state == State.PLAYING && world != null) saveRun();
        if (land && world != null) saveLand();
        flyHeld = false;
    }

    @Override
    public void resume() {
        if (sfx != null) sfx.resume();
    }

    @Override
    public void render() {
        float dt = Math.min(Gdx.graphics.getDeltaTime(), 1f / 30f);
        stage.act(dt);
        pollKeyboard();
        boolean paused = menu.isVisible();
        if (!paused) {
            time += dt;
            stateTime += dt;
            if (state == State.PLAYING) {
                playTime += dt;
                updatePlayer(dt);
            } else {
                updateWin(dt);
            }
            updateWorld(dt);
            if (hub && state == State.PLAYING) updateHub(dt);
            if (land && state == State.PLAYING) updateLand(dt);
            updateParticles(dt);
            saveTimer -= dt;
            if (saveDirty && saveTimer <= 0f && state == State.PLAYING) saveRun();
        } else {
            flyJustPressed = false;
            pulseRequested = false;
        }
        // Велика земля добудовує по шматку за кадр там, куди рухається гравець
        if (land) world.land.update(pos, visibleDistance, 1);
        updateAtmosphere(paused ? 0f : dt);
        updateCamera(paused ? 0f : dt);
        updateHud(dt);
        sfx.update(dt, paused ? 0f : MathUtils.clamp(vel.len() / 34f, 0f, 1f), !grounded && !paused);
        sfx.music(dt, paused ? 0f : MathUtils.clamp(vel.len() / 30f, 0f, 1f), ambientBiome, ambientAwake, !grounded);

        draw();

        fpsLogTimer -= dt;
        if (fpsLogTimer <= 0f) {
            fpsLogTimer = 10f;
            Gdx.app.log("Aetheris", "fps " + Gdx.graphics.getFramesPerSecond());
        }
    }

    @Override
    public void dispose() {
        modelBatch.dispose();
        skyShader.dispose();
        seaShader.dispose();
        worldShader.dispose();
        cloudShader.dispose();
        capeShader.dispose();
        pulseShader.dispose();
        ringShader.dispose();
        portalShader.dispose();
        glowShader.dispose();
        creatureShader.dispose();
        waterShader.dispose();
        creatures.dispose();
        landLife.dispose();
        landBirds.dispose();
        skyMesh.dispose();
        quadMesh.dispose();
        sphereMesh.dispose();
        discMesh.dispose();
        cape.dispose();
        glow.dispose();
        post.dispose();
        sfx.dispose();
        world.dispose();
        stage.dispose();
        font.dispose();
        bigFont.dispose();
        worldFont.dispose();
        worldBatch.dispose();
        for (Disposable d : disposables) d.dispose();
        disposables.clear();
    }

    // ================================================================== НОВА ГРА / ЗБЕРЕЖЕННЯ

    /** @param fresh true — почати з нуля (старий прогрес стирається); false — спробувати продовжити збережену гру. */
    private void resetGame(int mode) {
        boolean fresh = mode != MODE_CONTINUE;
        hub = mode == MODE_HUB;
        land = mode == MODE_LAND;
        sandbox = mode == MODE_SANDBOX || hub || land;
        Vector3 start = hub ? world.hubSpawn : land ? world.land.spawn : world.spawn;
        if (!land) world.land.unload();
        for (Crystal crystal : crystals) {
            crystal.collected = false;
            crystal.beacon = 0f;
            crystal.pulseHit = false;
        }
        for (World.Spark spark : world.sparks) {
            spark.taken = false;
            spark.pos.set(spark.home);
        }
        for (World.Ring ring : world.rings) {
            ring.cooldown = 0f;
            ring.flash = 0f;
        }
        for (int i = 0; i < MAX_PARTICLES; i++) pLife[i] = 0f;
        collected = 0;
        sparksCollected = 0;
        ringsPassed = 0;
        ringCombo = 0;
        cloakLevel = 0;
        playTime = 0f;
        crystalsRecorded = sparksRecorded = allRecorded = false;
        shownCollected = shownSparks = shownLevel = shownSeconds = shownSpirits = -1;
        spiritsFound = 0;
        for (int i = 0; i < spiritFound.length; i++) spiritFound[i] = false;
        for (int i = 0; i < realmAwake.length; i++) realmAwake[i] = 0f;
        dashCharges = 1f;
        hovering = false;
        rayHintShown = false;
        portalOpen = false;
        portalAnim = 0f;
        pulseActive = false;
        pulseCooldown = 0f;
        energy = 60f;
        pos.set(start);
        if (land) {
            // прогрес Великої землі: запалені маяки й місце, де гравець був востаннє
            int mask = prefs.getInteger("land_found", 0);
            beaconsFound = 0;
            for (int i = 0; i < beaconFound.length; i++) {
                beaconFound[i] = (mask & (1 << i)) != 0;
                if (beaconFound[i]) beaconsFound++;
            }
            int townMask = prefs.getInteger("land_towns", 0);
            townsFound = 0;
            for (int i = 0; i < townFound.length; i++) {
                townFound[i] = (townMask & (1 << i)) != 0;
                if (townFound[i]) townsFound++;
            }
            townInside = -1;
            lakeInside = -1;
            swimming = false;
            landLife.reset();
            float lx = prefs.getFloat("land_x", start.x), lz = prefs.getFloat("land_z", start.z);
            if (world.land.contains(lx, lz) && world.land.height(lx, lz) > World.SEA_Y + 20f) {
                pos.set(lx, world.land.height(lx, lz), lz);
            }
            if (startTown >= 0 && startTown < world.land.towns.size) {
                Land.Town town = world.land.towns.get(startTown);
                pos.set(town.x - town.dirX * 18f, town.y, town.z - town.dirZ * 18f);
                startTown = -1;
            }
            if (startHut >= 0 && startHut < world.land.hutCount()) {
                world.land.hutLamp(startHut, pos);
                pos.y = world.land.height(pos.x, pos.z);
                startHut = -1;
            }
            landAtSpawn = pos.dst2(start) < 4f;
            world.land.buildAround(pos, CAM_FAR);
        }
        lastSafe.set(pos);
        vel.setZero();
        grounded = true;
        gliding = false;
        skimming = false;
        climbIndex = -1;
        yaw = 0f;
        capeOpen = 0f;
        boostVy = 0f;
        camYaw = MathUtils.PI;
        camPitch = 0.3f;
        if (land && landAtSpawn) {
            // перша поява на землі: гравець і камера дивляться на містечко попереду
            yaw = world.land.spawnYaw;
            camYaw = yaw + MathUtils.PI;
            camPitch = 0.22f;
        }
        state = State.PLAYING;
        stateTime = 0f;
        whiteFade = 1f;
        flightHintShown = skimHintShown = climbHintShown = false;
        currentRealm = -1;
        atmReady = false;

        boolean restored = !fresh && loadRun();
        // збережена гра: краї одразу в тому стані, до якого їх довели, без повторної анімації пробудження
        for (int r = 0; r < realmAwake.length; r++) realmAwake[r] = awakeGoal(r);
        if (restored) rayHintShown = true;
        if (mode == MODE_NEW) clearRun();
        if (sandbox) {
            cloakLevel = MAX_CLOAK_LEVEL;
            energy = maxEnergy();
            flightHintShown = skimHintShown = climbHintShown = rayHintShown = true;
        }
        camTarget.set(pos.x, pos.y + 1.5f, pos.z);
        setHudVisible(true);
        menu.hide();
        hubChoice = -1;
        hubTransition = 0f;
        camBaseDistance = hub ? 17f : 9.5f;
        if (hub) {
            // на острові камера стоїть далі й вище — у кадр потрапляють усі чотири арки
            camDistance = 17f;
            camPitch = 0.36f;
        }
        if (land) {
            spiritLabel.setVisible(false);
            timerLabel.setVisible(false);
            bannerLabel.setText(Text.LAND_NAME.get());
            bannerTimer = 5f;
            showMessage(Text.LAND_HINT.get(beaconFound.length), 12f);
            return;
        }
        if (hub) {
            // на Острові порталів лічильники гри та "Крик" ні до чого
            crystalLabel.setVisible(false);
            sparkLabel.setVisible(false);
            spiritLabel.setVisible(false);
            timerLabel.setVisible(false);
            pulseButton.setVisible(false);
            refreshHubTexts();
            bannerLabel.setText(Text.HUB_NAME.get());
            bannerTimer = 4.5f;
            showMessage(Text.HUB_HINT.get(), 10f);
        } else {
            showMessage(sandbox ? Text.SANDBOX_HINT.get() : restored ? Text.WELCOME_BACK.get() : Text.INTRO.get(),
                restored ? 4f : 9f);
        }
    }

    /** Написи над порталами та рядки плити рекордів (оновлюються при вході на острів і зміні мови). */
    private void refreshHubTexts() {
        hubHasSave = hasSave();
        hubStoryTitle = hubHasSave ? Text.PORTAL_CONTINUE.get() : Text.PORTAL_NEW.get();
        if (hubHasSave) {
            hubStoryNote = Text.PORTAL_SAVED.get(Records.formatTime(prefs.getFloat("run_time", 0f)),
                Integer.bitCount(prefs.getInteger("run_crystals", 0)), crystals.size);
        } else {
            hubStoryNote = "";
        }
        hubLandNote = Text.PORTAL_LAND_NOTE.get(Integer.bitCount(prefs.getInteger("land_found", 0)), world.land.beacons.size);
        int n = 0;
        boardLines[n++] = Text.LEADERBOARD.get();
        boardLines[n++] = Text.COL_CRYSTALS.get();
        boardLines[n++] = Text.COL_SPARKS.get();
        boardLines[n++] = Text.COL_ALL.get();
        for (int c = 0; c < Records.CATEGORIES; c++) {
            for (int r = 0; r < Records.ROWS; r++) {
                boardLines[n++] = (r + 1) + ".  " + (r < records.count(c) ? Records.formatTime(records.time(c, r)) : Text.EMPTY_ROW.get());
            }
        }
    }

    private void saveLand() {
        int mask = 0;
        for (int i = 0; i < beaconFound.length; i++) if (beaconFound[i]) mask |= 1 << i;
        prefs.putInteger("land_found", mask);
        int townMask = 0;
        for (int i = 0; i < townFound.length; i++) if (townFound[i]) townMask |= 1 << i;
        prefs.putInteger("land_towns", townMask);
        prefs.putFloat("land_x", lastSafe.x);
        prefs.putFloat("land_z", lastSafe.z);
        prefs.flush();
    }

    /** Велика земля: маяк запалюється, коли гравець дістається до нього. */
    private void updateLand(float dt) {
        Array<Vector3> beacons = world.land.beacons;
        for (int i = 0; i < beacons.size; i++) {
            if (beaconFound[i]) continue;
            Vector3 b = beacons.get(i);
            float dx = pos.x - b.x, dz = pos.z - b.z;
            if (dx * dx + dz * dz > 8f * 8f || Math.abs(pos.y - b.y - 4f) > 14f) continue;
            beaconFound[i] = true;
            beaconsFound++;
            shownCollected = -1;
            energy = maxEnergy();
            dashFlash = 1f;
            sfx.chord();
            burst(b.x, b.y + 10f, b.z, 90, 14f, 0.5f, 1f, 0.90f, 0.6f, 2f);
            showMessage(beaconsFound >= beacons.size ? Text.BEACONS_ALL.get() : Text.BEACON_FOUND.get(beaconsFound, beacons.size), 6f);
            saveLand();
        }

        // ---- містечка: назва на вході, нове містечко — на мапу
        Land map = world.land;
        int inside = map.townAt(pos.x, pos.z, 4f);
        if (inside >= 0 && pos.y - map.towns.get(inside).y > 45f) inside = -1;      // високо над дахами — ще не "в містечку"
        if (inside != townInside) {
            townInside = inside;
            if (inside >= 0) {
                String name = map.townName(inside, Text.lang == Text.Lang.UK);
                bannerLabel.setText(name);
                bannerTimer = 4.5f;
                if (!townFound[inside]) {
                    townFound[inside] = true;
                    townsFound++;
                    energy = maxEnergy();
                    sfx.chord();
                    showMessage(Text.TOWN_FOUND.get(name, townsFound, townFound.length), 6f);
                    saveLand();
                } else {
                    sfx.chime(2, 0.3f);
                }
            }
        }

        // ---- озера: назва на березі; у воді гравець пливе, лишаючи бризки
        int lakeNow = map.lakeAt(pos.x, pos.z, 8f);
        if (lakeNow >= 0 && pos.y - map.lakes.get(lakeNow).level > 30f) lakeNow = -1;
        if (lakeNow != lakeInside) {
            lakeInside = lakeNow;
            if (lakeNow >= 0) {
                bannerLabel.setText(map.lakeName(lakeNow, Text.lang == Text.Lang.UK));
                bannerTimer = 4f;
                sfx.chime(4, 0.25f);
            }
        }
        float waterY = map.waterLevel(pos.x, pos.z);
        swimming = grounded && waterY > pos.y + 0.4f;
        if (swimming) {
            float hs = (float) Math.sqrt(vel.x * vel.x + vel.z * vel.z);
            swimAcc += dt * (1.5f + hs * 1.6f);
            while (swimAcc >= 1f) {
                swimAcc -= 1f;
                float a = fxRandom.nextFloat() * MathUtils.PI2, r = 0.5f + fxRandom.nextFloat() * 0.7f;
                spawn(pos.x + MathUtils.cos(a) * r, waterY + 0.05f, pos.z + MathUtils.sin(a) * r,
                    MathUtils.cos(a) * 1.1f, 0.5f, MathUtils.sin(a) * 1.1f, 0.7f, 0.12f, 0.85f, 0.95f, 1f, K_NORMAL);
            }
        }

        // ---- дим із хатинок поблизу
        hutSmokeAcc += dt * 3f;
        if (hutSmokeAcc >= 1f) {
            hutSmokeAcc -= 1f;
            for (int i = 0; i < map.hutCount(); i++) {
                map.hutChimney(i, tmp);
                if (tmp.dst2(pos) > 300f * 300f) continue;
                spawn(tmp.x, tmp.y, tmp.z, 0.5f, 1.2f, 0.2f, 3.6f, 0.4f, 0.60f, 0.60f, 0.68f, K_DRIFT);
            }
        }

        // ---- мешканці, отари, птахи над дахами
        landLife.update(dt, pos, pulseCall);
        pulseCall = false;
        if (landLife.consumeGreeting()) {
            sfx.chime(fxRandom.nextInt(5), 0.3f);
            burst(pos.x, pos.y + 2.3f, pos.z, 7, 1.6f, 0.1f, 1f, 0.82f, 0.6f, 0.9f);
        }
        landBirds.update(dt, time, playerCenter, vel, gliding);

        // ---- дим із димарів містечка, біля якого гравець
        int active = landLife.activeTown();
        if (active >= 0 && map.towns.get(active).houses > 0) {
            Land.Town town = map.towns.get(active);
            smokeAcc += dt * 10f;
            while (smokeAcc >= 1f) {
                smokeAcc -= 1f;
                int h = fxRandom.nextInt(town.houses);
                if (h % 3 == 2) continue;                                             // топлять не в кожній хаті
                map.chimney(town, h, tmp);
                spawn(tmp.x, tmp.y, tmp.z, 0.55f, 1.3f, 0.25f, 3.4f, 0.4f, 0.60f, 0.60f, 0.68f, K_DRIFT);
            }
        }
    }

    protected Vector3 debugTown(int index) {
        Land.Town town = world.land.towns.get(index);
        return new Vector3(town.x - town.dirX * 18f, town.y, town.z - town.dirZ * 18f);
    }

    protected Vector3 debugHouse(int town, int house) {
        Land.Town t = world.land.towns.get(town);
        return new Vector3(t.hx[house], t.y, t.hz[house]);
    }

    protected Vector3 debugLake(int index) {
        Land.Lake lake = world.land.lakes.get(index);
        return new Vector3(lake.x, lake.level, lake.z);
    }

    protected Vector3 debugHut(int index) {
        return world.land.hutLamp(index, new Vector3());
    }

    /** Середина відрізка річки з цим номером (номери йдуть підряд від витоку першої річки); null, якщо такого немає. */
    protected Vector3 debugRiver(int segment) {
        com.badlogic.gdx.utils.FloatArray r = world.land.rivers;
        if (segment * 12 + 11 >= r.size) return null;
        int o = segment * 12;
        return new Vector3((r.get(o) + r.get(o + 2)) * 0.5f, r.get(o + 4), (r.get(o + 1) + r.get(o + 3)) * 0.5f);
    }

    protected String debugLandInfo() {
        Land map = world.land;
        StringBuilder sb = new StringBuilder("LAND towns " + map.towns.size + " lakes " + map.lakes.size + " riverSegments " + map.rivers.size / 12
            + " decks " + map.decks.size / 10 + " huts " + map.hutCount());
        for (int o = 0; o < map.decks.size; o += 10) {
            sb.append(map.decks.get(o + 9) == 0f ? " bridge(" : " pier(").append((int) map.decks.get(o)).append(',').append((int) map.decks.get(o + 1)).append(')');
        }
        return sb.toString();
    }

    protected Vector3 debugCave(int index) {
        Land.Cave cave = world.land.caves.get(index);
        return new Vector3(cave.x, cave.surfaceY, cave.z);
    }

    /** Переносить до найближчої отари (за ~17 м від неї); false, якщо отар поблизу немає. */
    protected boolean debugHerd() {
        Vector3 c = new Vector3();
        if (!landLife.nearestHerd(pos, c)) return false;
        debugTeleport(c.x + 17f, c.y + 0.5f, c.z + 4f);
        return true;
    }

    /** Острів порталів: вхід у портал запускає обраний режим; хто відлетів надто далеко — повертається. */
    private void updateHub(float dt) {
        Island isle = world.hub;
        float dx = pos.x - isle.cx, dz = pos.z - isle.cz;
        if (dx * dx + dz * dz > 170f * 170f || pos.y < isle.cy - 110f) {
            pos.set(world.hubSpawn).add(0f, 0.5f, 0f);
            vel.setZero();
            boostVy = 0f;
            grounded = false;
            gliding = false;
            climbIndex = -1;
            whiteFade = 1f;
            camTarget.set(pos.x, pos.y + 1.5f, pos.z);
            return;
        }
        if (hubChoice < 0) {
            for (int k = 0; k < world.hubPortal.length; k++) {
                if (playerCenter.dst2(world.hubPortal[k]) < 2.7f * 2.7f) {
                    hubChoice = k;
                    hubTransition = 0f;
                    sfx.chord();
                    float[] tint = PORTAL_TINTS[k];
                    burst(playerCenter.x, playerCenter.y, playerCenter.z, 50, 9f, 0.45f, tint[0], tint[1], tint[2], 1.2f);
                    break;
                }
            }
            return;
        }
        // спалах світла — і гравець уже в обраному режимі
        hubTransition += dt;
        whiteFade = Math.min(1f, hubTransition * 2.2f);
        if (hubTransition < 0.55f) return;
        int choice = hubChoice;
        hubChoice = -1;
        if (choice == World.HUB_EXIT) Gdx.app.exit();
        else if (choice == World.HUB_SANDBOX) resetGame(MODE_SANDBOX);
        else if (choice == World.HUB_LAND) resetGame(MODE_LAND);
        else resetGame(hubHasSave ? MODE_CONTINUE : MODE_NEW);
    }

    private boolean hasSave() {
        return prefs.getInteger("run_v", 0) == SAVE_VERSION && prefs.getFloat("run_time", 0f) > 0f
            && prefs.getString("run_sparks", "").length() == world.sparks.size;
    }

    private void setHudVisible(boolean visible) {
        for (int i = 0; i < hudActors.size; i++) hudActors.get(i).setVisible(visible);
    }

    private void saveRun() {
        if (sandbox) return; // пісочниця й Острів порталів не чіпають збережену гру
        StringBuilder bits = new StringBuilder(world.sparks.size);
        for (World.Spark spark : world.sparks) bits.append(spark.taken ? '1' : '0');
        int mask = 0;
        for (int i = 0; i < crystals.size; i++) if (crystals.get(i).collected) mask |= 1 << i;
        prefs.putInteger("run_v", SAVE_VERSION);
        prefs.putFloat("run_time", playTime);
        prefs.putInteger("run_crystals", mask);
        prefs.putString("run_sparks", bits.toString());
        prefs.putInteger("run_rings", ringsPassed);
        StringBuilder spiritBits = new StringBuilder(spiritFound.length);
        for (boolean found : spiritFound) spiritBits.append(found ? '1' : '0');
        prefs.putString("run_spirits", spiritBits.toString());
        prefs.putFloat("run_x", lastSafe.x);
        prefs.putFloat("run_y", lastSafe.y);
        prefs.putFloat("run_z", lastSafe.z);
        prefs.putInteger("run_flags", (crystalsRecorded ? 1 : 0) | (sparksRecorded ? 2 : 0) | (allRecorded ? 4 : 0));
        prefs.flush();
        saveDirty = false;
        saveTimer = 20f;
    }

    private boolean loadRun() {
        if (prefs.getInteger("run_v", 0) != SAVE_VERSION) return false;
        String bits = prefs.getString("run_sparks", "");
        if (bits.length() != world.sparks.size) return false;
        float savedTime = prefs.getFloat("run_time", 0f);
        if (!(savedTime > 0f)) return false;
        playTime = savedTime;
        int mask = prefs.getInteger("run_crystals", 0);
        for (int i = 0; i < crystals.size; i++) {
            if ((mask & (1 << i)) != 0) {
                crystals.get(i).collected = true;
                collected++;
            }
        }
        for (int i = 0; i < bits.length(); i++) {
            if (bits.charAt(i) == '1') {
                world.sparks.get(i).taken = true;
                sparksCollected++;
            }
        }
        String spiritBits = prefs.getString("run_spirits", "");
        for (int i = 0; i < spiritFound.length && i < spiritBits.length(); i++) {
            if (spiritBits.charAt(i) == '1') {
                spiritFound[i] = true;
                spiritsFound++;
            }
        }
        cloakLevel = Math.min(MAX_CLOAK_LEVEL, sparksCollected / SPARKS_PER_LEVEL);
        energy = maxEnergy();
        ringsPassed = prefs.getInteger("run_rings", 0);
        int flags = prefs.getInteger("run_flags", 0);
        crystalsRecorded = (flags & 1) != 0;
        sparksRecorded = (flags & 2) != 0;
        allRecorded = (flags & 4) != 0;
        portalOpen = collected >= crystals.size;
        float x = prefs.getFloat("run_x", world.spawn.x), y = prefs.getFloat("run_y", world.spawn.y), z = prefs.getFloat("run_z", world.spawn.z);
        // стаємо на збережене місце, лише якщо під ним справді є опора
        float ground = groundHeight(x, z, y + 1f);
        if (ground != Float.NEGATIVE_INFINITY && Math.abs(ground - y) < 2f) {
            pos.set(x, ground, z);
            lastSafe.set(pos);
        }
        flightHintShown = skimHintShown = climbHintShown = true;
        return true;
    }

    private void clearRun() {
        prefs.remove("run_v");
        prefs.remove("run_time");
        prefs.remove("run_crystals");
        prefs.remove("run_sparks");
        prefs.remove("run_rings");
        prefs.remove("run_spirits");
        prefs.remove("run_x");
        prefs.remove("run_y");
        prefs.remove("run_z");
        prefs.remove("run_flags");
        prefs.flush();
        saveDirty = false;
    }

    /** Гачки для автоматичної перевірки з десктопного лаунчера (у грі не використовуються). */
    protected void debugFly(boolean held) {
        if (held && !flyHeld) flyJustPressed = true;
        flyHeld = held;
    }

    protected void debugStick(float x, float y) {
        debugStickX = x;
        debugStickY = y;
    }

    protected void debugZoom(float distance) {
        camBaseDistance = distance;
    }

    protected void debugTeleport(float x, float y, float z) {
        pos.set(x, y, z);
        if (y < -9000f) {
            // y не задано: стаємо на найвищу поверхню під точкою
            float ground = groundHeight(x, z, Float.MAX_VALUE);
            pos.y = ground != Float.NEGATIVE_INFINITY ? ground : world.spawn.y;
        }
        lastSafe.set(pos);
        vel.setZero();
        grounded = false;
        climbIndex = -1;
        camTarget.set(pos.x, pos.y + 1.5f, pos.z);
    }

    protected void debugMenu(boolean open, boolean leaderboard) {
        if (!open) {
            menu.hide();
        } else {
            menu.show();
            if (leaderboard) menu.showLeaderboard();
        }
    }

    /**
     * Ставить гравця на землю впритул до найближчої високої перешкоди, по якій можна лізти,
     * і розвертає камеру так, щоб "вперед" на джойстику означало "в перешкоду".
     */
    protected void debugClimbTarget() {
        float[] c = world.colliders.items;
        int best = -1;
        float bestDist = Float.MAX_VALUE, bestX = 0f, bestZ = 0f, bestYaw = 0f;
        for (int k = 0; k < world.colliderFlags.size; k++) {
            int o = k * 5;
            if ((world.colliderFlags.get(k) & World.C_CLIMB) == 0 || c[o + 4] - c[o + 3] < 4.5f) continue;
            float d = Vector3.dst2(c[o], 0f, c[o + 1], pos.x, 0f, pos.z);
            if (d >= bestDist) continue;
            for (int side = 0; side < 4; side++) {
                float dx = side == 0 ? 1f : side == 1 ? -1f : 0f, dz = side == 2 ? 1f : side == 3 ? -1f : 0f;
                float x = c[o] + dx * (c[o + 2] + 1.5f), z = c[o + 1] + dz * (c[o + 2] + 1.5f);
                float ground = groundHeight(x, z, Float.MAX_VALUE);
                if (ground == Float.NEGATIVE_INFINITY || ground > c[o + 4] - 3.5f || ground < c[o + 3] - 1f) continue;
                best = k;
                bestDist = d;
                bestX = x;
                bestZ = z;
                bestYaw = MathUtils.atan2(dx, dz);
                break;
            }
        }
        if (best < 0) return;
        debugTeleport(bestX, -9999f, bestZ);
        grounded = true;
        camYaw = bestYaw;
        Gdx.app.log("Aetheris", "climb target " + best + " radius " + c[best * 5 + 2] + " top " + c[best * 5 + 4] + " start " + pos);
    }

    /** Збирає перші count кристалів, ніби гравець їх знайшов (пробудження країв, здібності). */
    protected void debugCollect(int count) {
        for (int i = 0; i < crystals.size && i < count; i++) {
            if (!crystals.get(i).collected) collectCrystal(crystals.get(i));
        }
    }

    /** Ставить гравця поруч зі скатом (трохи вище й позаду), обличчям у напрямку його руху. */
    protected void debugRay(int index) {
        debugTeleport(creatures.rayX[index] - creatures.rayDX[index] * 6f, creatures.rayY[index] + 3f,
            creatures.rayZ[index] - creatures.rayDZ[index] * 6f);
        yaw = MathUtils.atan2(creatures.rayDX[index], creatures.rayDZ[index]);
        vel.set(creatures.rayDX[index] * 12f, 0f, creatures.rayDZ[index] * 12f);
    }

    protected Vector3 debugSpirit(int index) {
        return new Vector3(world.spirits.get(index));
    }

    protected void debugNewRun() {
        resetGame(MODE_NEW);
    }

    protected void debugSandbox() {
        resetGame(MODE_SANDBOX);
    }

    protected void debugHub() {
        resetGame(MODE_HUB);
    }

    protected void debugLand() {
        resetGame(MODE_LAND);
    }

    protected Vector3 debugBeacon(int index) {
        return new Vector3(world.land.beacons.get(index));
    }

    protected Vector3 debugHubPortal(int index) {
        return new Vector3(world.hubPortal[index]);
    }

    protected void debugLanguage(boolean ukrainian) {
        Text.lang = ukrainian && cyrillicAvailable ? Text.Lang.UK : Text.Lang.EN;
        applyLanguage();
        menu.rebuild();
        showMessage(hub ? Text.HUB_HINT.get() : land ? Text.LAND_HINT.get(beaconFound.length) : Text.INTRO.get(), 9f);
    }

    protected Vector3 debugRealmCenter(int index) {
        Island realm = world.realms.get(index);
        return new Vector3(realm.cx, realm.cy, realm.cz);
    }

    protected Vector3 debugCrystal(int index) {
        return new Vector3(crystals.get(index).pos);
    }

    protected String debugStatus() {
        return "pos " + pos + " grounded " + grounded + " gliding " + gliding + " climb " + climbIndex + " propHits " + propHits
            + " crystals " + collected + "/" + crystals.size + " sparks " + sparksCollected + "/" + world.sparks.size
            + " realm " + currentRealm + " chunks " + world.chunks.size + " colliders " + world.colliderFlags.size
            + " rings " + world.rings.size + " puffs " + world.puffs.size
            + " spirits " + spiritsFound + "/" + world.spirits.size + " awake " + java.util.Arrays.toString(realmAwake)
            + " hover " + hovering + " dashCharges " + dashCharges + " energy " + (int) energy;
    }

    protected void debugCamera(float yawRad, float pitchRad) {
        camYaw = yawRad;
        camPitch = pitchRad;
        lastDragTime = time;
    }

    private float maxEnergy() {
        return BASE_ENERGY + cloakLevel * ENERGY_PER_LEVEL + spiritsFound * 4f;
    }

    // ================================================================== ГРАВЕЦЬ І ФІЗИКА ПОЛЬОТУ

    private void pollKeyboard() {
        // Клавіатура — лише для зручності налагодження на десктопі/емуляторі.
        boolean keyFly = Gdx.input.isKeyPressed(Input.Keys.SPACE);
        if (keyFly && !keyFlyWasDown) {
            flyHeld = true;
            flyJustPressed = true;
        } else if (!keyFly && keyFlyWasDown) {
            flyHeld = false;
        }
        keyFlyWasDown = keyFly;
        if (Gdx.input.isKeyJustPressed(Input.Keys.E)) pulseRequested = true;
    }

    private void updatePlayer(float dt) {
        float ix = touchpad.getKnobPercentX();
        float iy = touchpad.getKnobPercentY();
        ix += debugStickX;
        iy += debugStickY;
        if (Gdx.input.isKeyPressed(Input.Keys.A)) ix -= 1f;
        if (Gdx.input.isKeyPressed(Input.Keys.D)) ix += 1f;
        if (Gdx.input.isKeyPressed(Input.Keys.W)) iy += 1f;
        if (Gdx.input.isKeyPressed(Input.Keys.S)) iy -= 1f;
        float inputLen = (float) Math.sqrt(ix * ix + iy * iy);
        if (inputLen > 1f) {
            ix /= inputLen;
            iy /= inputLen;
        }
        // напрямок руху відносно камери: вперед = від камери до гравця
        float sinYaw = MathUtils.sin(camYaw);
        float cosYaw = MathUtils.cos(camYaw);
        float wishX = -sinYaw * iy + cosYaw * ix;
        float wishZ = -cosYaw * iy - sinYaw * ix;

        boolean pressed = flyJustPressed;
        flyJustPressed = false;
        float prevYaw = yaw;
        // ривок має перепочинок; здібність "Подвійний ривок" дає другий заряд
        float maxCharges = (sandbox || collected >= DOUBLE_DASH_AT) ? 2f : 1f;
        dashCharges = grounded ? maxCharges : Math.min(maxCharges, dashCharges + dt / DASH_RECHARGE);

        if (climbIndex >= 0) {
            updateClimb(dt, wishX, wishZ, pressed);
        } else {
            // ---- кнопка польоту: стрибок на землі, ривок у повітрі
            if (pressed) {
                if (grounded) {
                    vel.y = JUMP_VELOCITY;
                    grounded = false;
                    burst(pos.x, pos.y + 0.2f, pos.z, 8, 2.5f, 0.25f, 1f, 0.9f, 0.8f, 0.5f);
                    sfx.whoosh(0.25f, 1.4f);
                } else if (energy >= DASH_COST && dashCharges >= 1f) {
                    dashCharges -= 1f;
                    energy -= DASH_COST;
                    vel.y = DASH_VELOCITY;
                    if (gliding) {
                        boostVy = 14f;
                        glideSpeed = Math.min(GLIDE_MAX, glideSpeed + 5f);
                    }
                    dashFlash = 1f;
                    burst(pos.x, pos.y + 0.6f, pos.z, 26, 6f, 0.4f, 1f, 0.85f, 0.5f, 0.8f);
                    sfx.whoosh(0.6f, 1f);
                } else if (energy < DASH_COST) {
                    showMessage(Text.NO_ENERGY.get(), 2.5f);
                }
            }

            boolean wantGlide = flyHeld && !grounded;
            if (wantGlide && !gliding) {
                // розкриття плаща: поточний рух переходить у політ
                glideSpeed = Math.max((float) Math.sqrt(vel.x * vel.x + vel.z * vel.z), GLIDE_CRUISE - 1f);
                boostVy = Math.max(vel.y, 0f);
                glidePitch = 0f;
                if (!flightHintShown) {
                    flightHintShown = true;
                    showMessage(Text.FLIGHT_HINT.get(), 7f);
                }
            }
            gliding = wantGlide;
            skimming = false;
            hovering = false;

            if (gliding) {
                // ---- модель ширяння: пікірування перетворює висоту на швидкість, кабрування — навпаки
                yaw -= ix * 1.9f * dt;
                bank += (ix - bank) * Math.min(1f, 5f * dt);
                float targetPitch = iy > 0f ? iy * 0.78f : iy * 0.5f;
                glidePitch += (targetPitch - glidePitch) * Math.min(1f, 3.5f * dt);
                float sinPitch = MathUtils.sin(glidePitch);
                // здібність "Зависання": джойстик на себе на малій швидкості — плащ тримає на місці за рахунок енергії
                hovering = (sandbox || collected >= HOVER_AT) && iy < -0.6f && glideSpeed < 10f && energy > 0f;
                if (hovering) {
                    glideSpeed += (1.2f - glideSpeed) * Math.min(1f, 2.5f * dt);
                    energy = Math.max(0f, energy - (sandbox ? 2f : 7f) * dt);
                } else {
                    glideSpeed += (13f * sinPitch - 0.35f * (glideSpeed - GLIDE_CRUISE)) * dt;
                }
                glideSpeed = MathUtils.clamp(glideSpeed, hovering ? 1f : 4f, GLIDE_MAX);
                // повільне зниження 0,7 м/с (спершу було 1,6): на крейсерській швидкості плащ несе ~18 м уперед на метр висоти
                float sink = (hovering ? 0f : 0.7f + Math.max(0f, 9f - glideSpeed) * 0.45f) * (sandbox ? 0.4f : 1f); // на малій швидкості плащ "звалюється"
                if (inUpdraft) boostVy += (15f - boostVy) * Math.min(1f, 3f * dt);
                else if (boostVy > 0f) boostVy = Math.max(0f, boostVy - 11f * dt);
                else boostVy = Math.min(0f, boostVy + 6f * dt);
                if (inStorm) {
                    boostVy = Math.max(-9f, boostVy - 16f * dt);
                    glideSpeed = Math.max(5f, glideSpeed - 7f * dt);
                }
                float horizontal = glideSpeed * MathUtils.cos(glidePitch);
                vel.set(MathUtils.sin(yaw) * horizontal, (hovering ? 0f : -glideSpeed * sinPitch) - sink + boostVy, MathUtils.cos(yaw) * horizontal);

                // ---- ширяння над самою землею: плащ тримає на повітряній подушці, поки є енергія
                if (iy <= 0.25f && energy > 0f) {
                    float below = pos.y - groundHeight(pos.x, pos.z, pos.y + 0.5f);
                    if (below < 2.4f) {
                        vel.y = Math.max(vel.y, (1.5f - below) * 5f);
                        energy = Math.max(0f, energy - (sandbox ? 0f : 3f) * dt);
                        skimming = true;
                    }
                }
            } else {
                // ---- рух по землі та звичайне падіння
                bank += (0f - bank) * Math.min(1f, 5f * dt);
                float maxSpeed = grounded ? (swimming && land ? RUN_SPEED * 0.6f : RUN_SPEED) : AIR_SPEED;
                float blend = Math.min(1f, (grounded ? 14f : 2.2f) * dt);
                float hs = (float) Math.sqrt(vel.x * vel.x + vel.z * vel.z);
                // у повітрі набрану в польоті швидкість не гасимо миттєво
                float keep = (!grounded && hs > maxSpeed) ? hs : maxSpeed;
                vel.x += (wishX * keep - vel.x) * blend;
                vel.z += (wishZ * keep - vel.z) * blend;
                if (!grounded) {
                    vel.y -= GRAVITY * dt;
                    if (inUpdraft) vel.y += (11f - vel.y) * Math.min(1f, 2.5f * dt);
                    if (vel.y < -50f) vel.y = -50f;
                }
                if (hs > 0.6f) yaw = MathUtils.lerpAngle(yaw, MathUtils.atan2(vel.x, vel.z), Math.min(1f, 10f * dt));
            }

            // ---- інтегрування та колізії
            float prevX = pos.x, prevY = pos.y, prevZ = pos.z;
            pos.mulAdd(vel, dt);
            if (insideIsland(pos.x, pos.y, pos.z)) {
                pos.x = prevX;
                pos.z = prevZ;
                vel.x = 0f;
                vel.z = 0f;
                glideSpeed = 4f;
                if (insideIsland(pos.x, pos.y, pos.z)) {
                    pos.y = prevY;
                    if (vel.y > 0f) vel.y = 0f;
                    boostVy = Math.min(boostVy, 0f);
                }
            }
            collideProps(wishX, wishZ);
            if (climbIndex >= 0) {
                vel.setZero();
                gliding = false;
                grounded = false;
            } else {
                resolveGround(prevX, prevY, prevZ);
            }
        }
        if (grounded) lastSafe.set(pos);

        // ---- падіння в море хмар: повернення на останню тверду точку
        if (pos.y < World.SEA_Y + 3f) {
            pos.set(lastSafe).add(0f, 0.5f, 0f);
            vel.setZero();
            boostVy = 0f;
            grounded = false;
            gliding = false;
            climbIndex = -1;
            whiteFade = 1f;
            energy = Math.max(energy, 50f);
            camTarget.set(pos.x, pos.y + 1.5f, pos.z);
            showMessage(Text.SEA_RETURN.get(), 2.5f);
        }

        float yawDelta = yaw - prevYaw;
        while (yawDelta > MathUtils.PI) yawDelta -= MathUtils.PI2;
        while (yawDelta < -MathUtils.PI) yawDelta += MathUtils.PI2;
        float lateralTarget = MathUtils.clamp(yawDelta / Math.max(dt, 0.001f) * 0.25f, -1f, 1f);
        capeLateral += (lateralTarget - capeLateral) * Math.min(1f, 6f * dt);

        if (grounded) energy += 12f * dt;
        else if (sandbox) energy += 5f * dt; // у пісочниці плащ потроху заряджається й у повітрі
        if (pulseRequested && pulseCooldown <= 0f) startPulse();
        pulseRequested = false;
    }

    /** Лазіння по камені / колоні / стовбуру: тримай джойстик у бік перешкоди; ПОЛІТ — відштовхнутися. */
    private void updateClimb(float dt, float wishX, float wishZ, boolean jumpPressed) {
        float cx = climbX, cz = climbZ, r = climbR, top = climbTop;
        float dx = pos.x - cx, dz = pos.z - cz;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        float nx = d < 0.001f ? -MathUtils.sin(yaw) : dx / d;
        float nz = d < 0.001f ? -MathUtils.cos(yaw) : dz / d;
        gliding = false;
        skimming = false;
        if (jumpPressed) {
            vel.set(nx * 5f, 8.5f, nz * 5f);
            climbIndex = -1;
            grounded = false;
            sfx.whoosh(0.25f, 1.4f);
            return;
        }
        if (-(wishX * nx + wishZ * nz) < 0.2f) {
            // відпустили — зісковзуємо вниз
            climbIndex = -1;
            vel.setZero();
            grounded = false;
            return;
        }
        float reach = r + BODY_RADIUS;
        pos.x = cx + nx * reach;
        pos.z = cz + nz * reach;
        float climbSpeed = CLIMB_SPEED * (sandbox || collected >= SWIFT_CLIMB_AT ? 2.2f : 1f);
        pos.y += climbSpeed * dt;
        vel.set(0f, climbSpeed, 0f);
        yaw = MathUtils.lerpAngle(yaw, MathUtils.atan2(-nx, -nz), Math.min(1f, 12f * dt));
        grounded = false;
        if (pos.y >= top) {
            // вилізли: крок на верхівку
            float inner = Math.max(r * 0.5f, r - 0.8f);
            pos.set(cx + nx * inner, top, cz + nz * inner);
            vel.setZero();
            climbIndex = -1;
            grounded = climbStand;
            landSquash = 0.35f;
        }
    }

    /** Приземлення, хода по рельєфу (з обмеженням крутизни схилу) та по верхівках перешкод. */
    private void resolveGround(float prevX, float prevY, float prevZ) {
        float fromY = Math.max(prevY, pos.y);
        float terrain = islandGround(pos.x, pos.z, fromY);
        float propTop = colliderGround(pos.x, pos.z, fromY);
        float ground = Math.max(terrain, propTop);
        if (grounded) {
            if (ground != Float.NEGATIVE_INFINITY && pos.y - ground < STEP_HEIGHT) {
                float dx = pos.x - prevX, dz = pos.z - prevZ;
                float horizontal = (float) Math.sqrt(dx * dx + dz * dz);
                float rise = terrain - prevY;
                if (terrain >= propTop && rise > 0.02f && horizontal > 1e-4f) {
                    // крутий схил гальмує, прямовисний — не пускає
                    float slope = rise / horizontal;
                    if (slope > 0.9f) {
                        float k = slope > 2.2f ? 0f : MathUtils.clamp(1f - (slope - 0.9f) / 1.3f * 0.9f, 0.1f, 1f);
                        pos.x = prevX + dx * k;
                        pos.z = prevZ + dz * k;
                        ground = groundHeight(pos.x, pos.z, prevY);
                        if (ground == Float.NEGATIVE_INFINITY) ground = prevY;
                    }
                }
                pos.y = ground;
                vel.y = 0f;
            } else {
                grounded = false;
            }
        } else if (vel.y <= 0f && ground != Float.NEGATIVE_INFINITY && pos.y <= ground) {
            pos.y = ground;
            if (vel.y < -6f || glideSpeed > 16f) burst(pos.x, pos.y + 0.1f, pos.z, 12, 3.5f, 0.3f, 1f, 0.92f, 0.85f, 0.5f);
            landSquash = MathUtils.clamp(Math.max(-vel.y, gliding ? glideSpeed * 0.4f : 0f) / 14f, 0.3f, 1f);
            if (gliding && !skimHintShown) {
                skimHintShown = true;
                showMessage(Text.SKIM_HINT.get(), 6f);
            }
            vel.y = 0f;
            grounded = true;
            gliding = false;
        }
    }

    /** Найвища поверхня острова під точкою, на яку можна стати з висоти fromY. */
    private float islandGround(float x, float z, float fromY) {
        float best = Float.NEGATIVE_INFINITY;
        if (land && world.land.contains(x, z)) return world.land.groundAt(x, z, fromY, STEP_HEIGHT);
        Array<Island> islands = world.islands;
        for (int i = 0; i < islands.size; i++) {
            Island island = islands.get(i);
            if (!island.near(x, z) || !island.sample(x, z)) continue;
            float h = island.sTop;
            if (h > best && h <= fromY + STEP_HEIGHT) best = h;
        }
        return best;
    }

    /** Найвища верхівка перешкоди під точкою, на яку можна стати з висоти fromY (камінь, колона, крона). */
    private float colliderGround(float x, float z, float fromY) {
        IntArray list = world.collidersNear(x, z);
        if (list == null) return Float.NEGATIVE_INFINITY;
        float best = Float.NEGATIVE_INFINITY;
        float[] c = world.colliders.items;
        int[] flags = world.colliderFlags.items;
        for (int n = 0; n < list.size; n++) {
            int k = list.items[n];
            if ((flags[k] & World.C_STAND) == 0) continue;
            int o = k * 5;
            float dx = x - c[o], dz = z - c[o + 1];
            float r = c[o + 2] * 0.92f;
            if (dx * dx + dz * dz > r * r) continue;
            float top = c[o + 4];
            if (top > best && top <= fromY + STEP_HEIGHT) best = top;
        }
        return best;
    }

    private float groundHeight(float x, float z, float fromY) {
        return Math.max(islandGround(x, z, fromY), colliderGround(x, z, fromY));
    }

    /** Чи перебуває тіло гравця всередині об'єму острова (нижче поверхні, вище днища). */
    private boolean insideIsland(float x, float y, float z) {
        if (land && world.land.contains(x, z)) return world.land.solidAt(x, y, z, PLAYER_HEIGHT, STEP_HEIGHT);
        Array<Island> islands = world.islands;
        for (int i = 0; i < islands.size; i++) {
            Island island = islands.get(i);
            if (!island.near(x, z) || !island.sample(x, z)) continue;
            if (y < island.sTop - STEP_HEIGHT && y + PLAYER_HEIGHT > island.sBottom) return true;
        }
        return false;
    }

    /**
     * Виштовхує гравця з перешкод і гасить швидкість у їхній бік.
     * Якщо гравець тисне джойстиком у перешкоду, по якій можна лізти, — починає лазіння.
     */
    private void collideProps(float wishX, float wishZ) {
        IntArray list = world.collidersNear(pos.x, pos.z);
        if (list == null) return;
        float[] c = world.colliders.items;
        int[] flags = world.colliderFlags.items;
        for (int n = 0; n < list.size; n++) {
            int k = list.items[n];
            int o = k * 5;
            float dx = pos.x - c[o], dz = pos.z - c[o + 1];
            float reach = c[o + 2] + BODY_RADIUS;
            if (dx > reach || dx < -reach || dz > reach || dz < -reach) continue;
            float top = c[o + 4];
            boolean standable = (flags[k] & World.C_STAND) != 0;
            // на верхівку, до якої лишився один крок, просто заходимо; над верхівкою — не чіпаємо
            if (pos.y >= top - (standable ? STEP_HEIGHT : 0f)) continue;
            if (pos.y + PLAYER_HEIGHT <= c[o + 3]) continue;
            float d2 = dx * dx + dz * dz;
            if (d2 >= reach * reach) continue;
            float d = (float) Math.sqrt(d2);
            float nx, nz;
            if (d < 0.001f) {
                nx = -MathUtils.sin(yaw);
                nz = -MathUtils.cos(yaw);
            } else {
                nx = dx / d;
                nz = dz / d;
            }
            propHits++;
            if (!climbHintShown && !gliding && (flags[k] & World.C_CLIMB) != 0) {
                climbHintShown = true;
                showMessage(Text.CLIMB_HINT.get(), 5f);
            }
            pos.x = c[o] + nx * reach;
            pos.z = c[o + 1] + nz * reach;
            float into = vel.x * nx + vel.z * nz;
            if (into < 0f) {
                vel.x -= nx * into;
                vel.z -= nz * into;
                if (gliding) {
                    // удар у польоті: швидкість падає до тієї, що лишилась уздовж перешкоди
                    if (into < -8f) {
                        shake = Math.max(shake, 0.35f);
                        burst(pos.x, pos.y + 0.9f, pos.z, 8, 3f, 0.25f, 1f, 0.9f, 0.8f, 0.4f);
                    }
                    glideSpeed = Math.max(4f, (float) Math.sqrt(vel.x * vel.x + vel.z * vel.z));
                }
            }
            if (!gliding && climbIndex < 0 && (flags[k] & World.C_CLIMB) != 0
                && -(wishX * nx + wishZ * nz) > 0.35f) {
                climbIndex = k;
                climbX = c[o];
                climbZ = c[o + 1];
                climbR = c[o + 2];
                climbTop = top;
                climbStand = standable;
            }
        }
    }

    private void updateWin(float dt) {
        vel.scl(Math.max(0f, 1f - 3f * dt));
        pos.mulAdd(vel, dt);
        pos.lerp(world.portal, Math.min(1f, 1.5f * dt));
        whiteFade = Math.min(0.8f, whiteFade + dt * 0.5f);
        gliding = true;
        flyJustPressed = false;
        pulseRequested = false;
        if (stateTime > 2.5f && Gdx.input.justTouched()) resetGame(MODE_HUB);
    }

    // ================================================================== АТМОСФЕРА КРАЇВ

    /** Змішує атмосфери за відстанню до країв: усередині краю — його власна, між краями — відкрите небо. */
    private void updateAtmosphere(float dt) {
        float total = 0f;
        int best = -1;
        float bestWeight = 0f;
        for (int i = 0; i < world.realms.size; i++) {
            Island realm = world.realms.get(i);
            float dx = pos.x - realm.cx, dz = pos.z - realm.cz;
            float outside = (float) Math.sqrt(dx * dx + dz * dz) - realm.radius;
            float w = 1f - Island.smooth(-20f, 240f, outside);
            realmWeight[i] = w;
            total += w;
            if (w > bestWeight) {
                bestWeight = w;
                best = i;
            }
        }
        float open = Math.max(0f, 1f - total);
        float norm = total + open;
        atmTarget.setZero();
        groveWeight = 0f;
        for (int i = 0; i < world.realms.size; i++) {
            Island realm = world.realms.get(i);
            float w = realmWeight[i] / norm;
            if (w <= 0f) continue;
            float awake = Island.smooth(0f, 1f, realmAwake[i]);
            atmTarget.addScaled(Atmosphere.forBiome(realm.biome), w * (1f - awake));
            if (awake > 0f) atmTarget.addScaled(Atmosphere.awakeFor(realm.biome), w * awake);
            if (realm.biome == Island.GROVE) groveWeight = w;
        }
        if (open > 0f) atmTarget.addScaled(Atmosphere.OPEN, open / norm);
        if (land) atmTarget.set(Atmosphere.LAND);
        if (!atmReady) {
            atm.set(atmTarget);
            atmReady = true;
        } else {
            atm.lerp(atmTarget, Math.min(1f, 1.8f * dt));
        }
        ambientBiome = bestWeight > 0.5f ? world.realms.get(best).biome : -1;
        ambientAwake = bestWeight > 0.5f ? realmAwake[best] : 0f;
        // усе, що туман ховає більш ніж на 98%, можна не малювати
        visibleDistance = Math.min(CAM_FAR, 4f / Math.max(atm.fogDensity, 0.0005f));

        int realmNow = bestWeight > 0.8f ? best : -1;
        if (realmNow != -1 && realmNow != currentRealm) {
            currentRealm = realmNow;
            bannerLabel.setText(Text.realm(world.realms.get(realmNow).biome).get());
            bannerTimer = 4.5f;
        } else if (bestWeight < 0.3f) {
            currentRealm = -1;
        }

        sunLight.color.set(Math.min(1f, atm.sun.r), Math.min(1f, atm.sun.g), Math.min(1f, atm.sun.b), 1f);
        ambientAttribute.color.set(atm.skyAmb.r * 0.85f, atm.skyAmb.g * 0.8f, atm.skyAmb.b * 0.8f, 1f);
    }

    // ================================================================== СВІТ

    private void updateWorld(float dt) {
        wind = MathUtils.clamp(0.45f + 0.55f * noise.noise(time * 0.13f, 3.7f) + 0.15f * MathUtils.sin(time * 0.6f), 0f, 1f);
        playerCenter.set(pos.x, pos.y + 0.9f, pos.z);
        boolean playing = state == State.PLAYING;

        float speed = vel.len();
        float speed01 = MathUtils.clamp(speed / 30f, 0f, 1f);
        capeOpen += ((gliding ? 1f : 0f) - capeOpen) * Math.min(1f, 6f * dt);
        dashFlash = Math.max(0f, dashFlash - dt * 1.6f);
        if (state != State.WON) whiteFade = Math.max(inCloud ? 0.12f : 0f, whiteFade - dt * 0.9f);
        pulseCooldown = Math.max(0f, pulseCooldown - dt);
        shake = Math.max(0f, shake - dt * 2f);
        ringComboTimer -= dt;
        if (ringComboTimer <= 0f) ringCombo = 0;

        // ---- хмари: дрейф на вітрі, підзарядка у звичайних, небезпека в грозових
        inCloud = false;
        inStorm = false;
        Array<World.Puff> puffs = world.puffs;
        for (int i = 0; i < puffs.size; i++) {
            World.Puff p = puffs.get(i);
            p.x = p.bx + MathUtils.sin(time * 0.07f + p.phase) * 4f;
            p.y = p.by + MathUtils.sin(time * 0.11f + p.phase * 1.7f) * 0.8f;
            p.z = p.bz + MathUtils.cos(time * 0.05f + p.phase) * 2.5f;
            float dx = (playerCenter.x - p.x) / p.rx;
            float dy = (playerCenter.y - p.y) / p.ry;
            float dz = (playerCenter.z - p.z) / p.rz;
            if (dx * dx + dy * dy + dz * dz < 1f) {
                if (p.storm) inStorm = true;
                else inCloud = true;
            }
        }
        stormFlash = Math.max(0f, stormFlash - dt * 5f);
        thunderCooldown -= dt;
        if (fxRandom.nextFloat() < dt * 0.35f) stormFlash = 1f;
        if (playing && inStorm) {
            energy -= 26f * dt;
            shake = Math.max(shake, 0.5f);
            if (thunderCooldown <= 0f) {
                thunderCooldown = 2.5f;
                stormFlash = 1f;
                sfx.thunder(0.7f);
                showMessage(Text.STORM.get(), 2.5f);
            }
        } else if (playing && inCloud) {
            energy += 45f * dt;
            cloudSpawnAcc += dt * 34f;
            while (cloudSpawnAcc >= 1f) {
                cloudSpawnAcc -= 1f;
                randomUnit(tmp).scl(1.5f + fxRandom.nextFloat() * 2.5f).add(playerCenter);
                spawn(tmp.x, tmp.y, tmp.z, vel.x * 0.6f, vel.y * 0.6f + 0.5f, vel.z * 0.6f, 0.9f, 0.32f, 1f, 0.93f, 0.85f, K_HOMING);
            }
        }

        // ---- висхідні потоки
        inUpdraft = false;
        updraftSpawnAcc += dt * 16f;
        boolean spawnUpdraft = updraftSpawnAcc >= 1f;
        if (spawnUpdraft) updraftSpawnAcc -= 1f;
        if (land) {
            // печера "дихає": хто розкрив плащ, того вітер піднімає й підтягує до провалля; без плаща падаєш вільно
            Land.Cave cave = world.land.caveAround(playerCenter.x, playerCenter.y, playerCenter.z);
            if (cave == null) {
                caveHintShown = false;
            } else if (grounded && !caveHintShown && pos.y < cave.floorY + 1f) {
                // щойно ступив на дно — підказуємо, як звідси вибратися
                caveHintShown = true;
                showMessage(Text.CAVE_HINT.get(), 8f);
            }
            if (cave != null) {
                float r = world.land.caveDistance();
                if (gliding) {
                    inUpdraft = true;
                    if (r > 5f && playerCenter.y < cave.surfaceY + 2f) {
                        float pull = (r - 5f) / r * Math.min(1f, 1.6f * dt);
                        pos.x += (cave.x - pos.x) * pull;
                        pos.z += (cave.z - pos.z) * pull;
                    }
                }
                if (spawnUpdraft) {
                    float a = fxRandom.nextFloat() * MathUtils.PI2, pr = Land.CAVE_HOLE * (float) Math.sqrt(fxRandom.nextFloat());
                    spawn(cave.x + MathUtils.cos(a) * pr, cave.floorY + fxRandom.nextFloat() * 30f, cave.z + MathUtils.sin(a) * pr,
                        -MathUtils.sin(a) * 2f, 9f, MathUtils.cos(a) * 2f, 1.9f, 0.07f, 0.80f, 0.95f, 1f, K_RISING);
                }
            }
        }
        Array<World.Updraft> updrafts = world.updrafts;
        for (int i = 0; i < updrafts.size; i++) {
            World.Updraft u = updrafts.get(i);
            float dx = playerCenter.x - u.x, dz = playerCenter.z - u.z;
            float d2 = dx * dx + dz * dz;
            if (d2 < u.radius * u.radius && playerCenter.y > u.y0 && playerCenter.y < u.y1) inUpdraft = true;
            if (spawnUpdraft && d2 < 230f * 230f) {
                float a = fxRandom.nextFloat() * MathUtils.PI2;
                float r = u.radius * (float) Math.sqrt(fxRandom.nextFloat());
                float y = MathUtils.clamp(playerCenter.y + (fxRandom.nextFloat() - 0.4f) * 70f, u.y0, u.y1);
                spawn(u.x + MathUtils.cos(a) * r, y, u.z + MathUtils.sin(a) * r,
                    -MathUtils.sin(a) * 2f, 9f, MathUtils.cos(a) * 2f, 1.9f, 0.07f, 0.80f, 0.95f, 1f, K_RISING);
            }
        }

        // ---- кільця вітру: прискорення, енергія, серія
        Array<World.Ring> rings = world.rings;
        float hit2 = World.RING_RADIUS * World.RING_RADIUS * 0.95f;
        for (int i = 0; i < rings.size; i++) {
            World.Ring ring = rings.get(i);
            ring.cooldown = Math.max(0f, ring.cooldown - dt);
            ring.flash = Math.max(0f, ring.flash - dt * 2.5f);
            if (!playing || ring.cooldown > 0f || grounded) continue;
            if (playerCenter.dst2(ring.pos) < hit2) passRing(ring);
        }

        // ---- іскри: притягуються до гравця й прокачують плащ
        if (playing) {
            Array<World.Spark> sparks = world.sparks;
            for (int i = 0; i < sparks.size; i++) {
                World.Spark s = sparks.get(i);
                if (s.taken) continue;
                float d2 = playerCenter.dst2(s.pos);
                if (d2 < 2.2f) {
                    collectSpark(s);
                } else if (d2 < 48f) {
                    s.pos.lerp(playerCenter, Math.min(1f, (10f + speed) * dt / (float) Math.sqrt(d2)));
                }
            }
        }

        // ---- кристали: обертання, підзарядка поруч, збір
        for (int i = 0; i < crystals.size; i++) {
            Crystal c = crystals.get(i);
            if (c.collected) continue;
            c.beacon = Math.max(0f, c.beacon - dt);
            float bob = MathUtils.sin(time * 1.4f + c.phase) * 0.3f;
            c.instance.transform.setToTranslation(c.pos.x, c.pos.y + bob, c.pos.z)
                .rotate(Vector3.Y, time * 40f + c.phase * 57.3f);
            if (!playing) continue;
            float dist = playerCenter.dst(c.pos);
            if (dist < 2.4f) {
                collectCrystal(c);
            } else if (dist < 12f) {
                energy += 30f * dt;
                crystalSpawnAcc += dt * 22f;
                while (crystalSpawnAcc >= 1f) {
                    crystalSpawnAcc -= 1f;
                    randomUnit(tmp).scl(0.6f);
                    spawn(c.pos.x + tmp.x, c.pos.y + bob + tmp.y, c.pos.z + tmp.z, tmp.x * 4f, tmp.y * 4f + 1f, tmp.z * 4f,
                        1.1f, 0.3f, c.color.r, c.color.g, c.color.b, K_HOMING);
                }
            }
        }
        energy = MathUtils.clamp(energy, 0f, maxEnergy());

        // ---- слід від плаща та лінії швидкості
        if (gliding && speed > 6f) {
            trailSpawnAcc += dt * 16f;
            while (trailSpawnAcc >= 1f) {
                trailSpawnAcc -= 1f;
                randomUnit(tmp).scl(0.5f).add(playerCenter);
                spawn(tmp.x, tmp.y, tmp.z, -vel.x * 0.1f, 0.3f, -vel.z * 0.1f, 0.7f, 0.18f, 1f, 0.85f, 0.7f, K_NORMAL);
            }
        }
        if (!grounded && speed > 15f) {
            streakSpawnAcc += dt * (speed - 12f) * 2.2f;
            while (streakSpawnAcc >= 1f) {
                streakSpawnAcc -= 1f;
                randomUnit(tmp).scl(2.5f + fxRandom.nextFloat() * 6f);
                tmp.mulAdd(vel, (0.45f + fxRandom.nextFloat() * 0.5f)).add(playerCenter);
                spawn(tmp.x, tmp.y, tmp.z, 0f, 0f, 0f, 0.7f, 0.04f, 1f, 1f, 1f, K_STREAK);
            }
        }

        // ---- повітря краю: пилок, світлячки, жар, зоряний пил
        if (ambientBiome >= 0) {
            ambientSpawnAcc += dt * (ambientBiome == Island.GROVE ? 22f : 12f) * (1f + 1.5f * ambientAwake);
            while (ambientSpawnAcc >= 1f) {
                ambientSpawnAcc -= 1f;
                spawnAmbient(ambientBiome);
            }
        }

        // ---- хвиля "Крику": коли фронт доходить до кристала, над ним спалахує маяк
        if (pulseActive) {
            pulseTime += dt;
            float radius = pulseTime / PULSE_DURATION * PULSE_RANGE;
            for (int i = 0; i < crystals.size; i++) {
                Crystal c = crystals.get(i);
                if (c.collected || c.pulseHit) continue;
                if (pulseOrigin.dst(c.pos) <= radius) {
                    c.pulseHit = true;
                    c.beacon = 14f;
                    burst(c.pos.x, c.pos.y, c.pos.z, 14, 5f, 0.4f, c.color.r, c.color.g, c.color.b, 1f);
                }
            }
            if (pulseTime >= PULSE_DURATION) pulseActive = false;
        }

        // ---- портал
        if (portalOpen) {
            portalAnim = Math.min(1f, portalAnim + dt * 0.5f);
            if (fxRandom.nextFloat() < dt * 30f) {
                randomUnit(tmp).scl(PORTAL_RADIUS * 0.7f).add(world.portal);
                spawn(tmp.x, tmp.y, tmp.z, 0f, 1.5f, 0f, 1.6f, 0.35f, 1f, 0.9f, 0.65f, K_NORMAL);
            }
            if (playing && portalAnim > 0.6f && playerCenter.dst(world.portal) < PORTAL_RADIUS * 0.7f) {
                state = State.WON;
                stateTime = 0f;
                climbIndex = -1;
                sfx.chord();
                burst(world.portal.x, world.portal.y, world.portal.z, 80, 12f, 0.6f, 1f, 0.92f, 0.7f, 2f);
                if (!sandbox) clearRun();
                showMessage(Text.WIN.get(Records.formatTime(playTime), sparksCollected, world.sparks.size, ringsPassed), 600f);
            }
        }

        // ---- плащ: перерахунок вершин щокадру
        updateLiving(dt, playing);
        animateCharacter(dt);
        cape.update(time, MathUtils.clamp(speed / 18f, 0f, 1f), capeOpen, wind, capeLateral,
            MathUtils.sin(flapPhase) * flapAmount, diveWeight, flareWeight, bank);
    }

    private void spawnAmbient(int biome) {
        float a = fxRandom.nextFloat() * MathUtils.PI2;
        float r = 5f + fxRandom.nextFloat() * 24f;
        float x = playerCenter.x + MathUtils.cos(a) * r + vel.x * 1.2f;
        float z = playerCenter.z + MathUtils.sin(a) * r + vel.z * 1.2f;
        float y = playerCenter.y - 1f + fxRandom.nextFloat() * 9f;
        float life = 4f + fxRandom.nextFloat() * 3f;
        switch (biome) {
            case Island.SKYFIELD:
                spawn(x, y, z, 0.9f, 0.1f, 0.4f, life, 0.10f, 1f, 1f, 1f, K_DRIFT);
                break;
            case Island.GROVE:
                spawn(x, y, z, (fxRandom.nextFloat() - 0.5f) * 0.8f, 0.15f, (fxRandom.nextFloat() - 0.5f) * 0.8f,
                    life, 0.2f, 0.70f, 1f, 0.50f, K_DRIFT);
                break;
            case Island.EMBER:
                spawn(x, y - 1f, z, 0.5f, 1.4f, 0.2f, life, 0.11f, 1f, 0.60f, 0.25f, K_DRIFT);
                break;
            case Island.NIGHT:
                spawn(x, y + 3f, z, 0.1f, -0.5f, 0.1f, life, 0.10f, 0.72f, 0.82f, 1f, K_DRIFT);
                break;
            default:
                spawn(x, y, z, 0.4f, 0.25f, 0.2f, life, 0.09f, 1f, 0.95f, 0.70f, K_DRIFT);
                break;
        }
    }

    private static final float[][] LANTERN_COLORS = {
        {1f, 0.85f, 0.50f}, {1f, 0.95f, 0.75f}, {0.50f, 1f, 0.80f}, {1f, 0.60f, 0.30f}, {0.60f, 0.75f, 1f}};

    /** Частка зібраних кристалів краю: 0 — спить, 1 — пробуджений. */
    private float awakeGoal(int realm) {
        if (realmCrystals[realm] == 0) return 0f;
        int found = 0;
        for (int i = 0; i < crystals.size; i++) if (crystalRealm[i] == realm && crystals.get(i).collected) found++;
        return found / (float) realmCrystals[realm];
    }

    /** Усе живе у світі: пробудження країв, птахи й скати, загублені духи та їхній супровід. */
    private void updateLiving(float dt, boolean playing) {
        // ---- краї оживають плавно, за кілька секунд після кристала
        for (int r = 0; r < realmAwake.length; r++) {
            float goal = awakeGoal(r);
            realmAwake[r] += MathUtils.clamp(goal - realmAwake[r], -0.25f * dt, 0.25f * dt);
        }

        // ---- птахи та небесні скати
        creatures.update(dt, time, playerCenter, vel, gliding && playing);
        if (playing && gliding) {
            int ray = creatures.nearestRay(playerCenter, 17f);
            if (ray >= 0) {
                // потік ската: несе вперед, тримає висоту й наповнює плащ
                energy += 14f * dt;
                float carry = creatures.raySpeed(ray) + 9f;
                if (glideSpeed < carry) glideSpeed += (carry - glideSpeed) * Math.min(1f, 1.2f * dt);
                boostVy = Math.max(boostVy, 1.4f);
                raySparkAcc += dt * 18f;
                while (raySparkAcc >= 1f) {
                    raySparkAcc -= 1f;
                    randomUnit(tmp).scl(2.5f);
                    spawn(creatures.rayX[ray] + tmp.x, creatures.rayY[ray] + tmp.y, creatures.rayZ[ray] + tmp.z,
                        vel.x * 0.8f, vel.y * 0.8f, vel.z * 0.8f, 0.9f, 0.26f, 0.6f, 0.92f, 1f, K_HOMING);
                }
                if (!rayHintShown) {
                    rayHintShown = true;
                    showMessage(Text.RAY_HINT.get(), 6f);
                }
            }
        }
        // шлейф світла за скатами (лише тими, що поблизу)
        rayTrailAcc += dt * 26f;
        while (rayTrailAcc >= 1f) {
            rayTrailAcc -= 1f;
            int i = fxRandom.nextInt(creatures.rayCount);
            if (playerCenter.dst2(creatures.rayX[i], creatures.rayY[i], creatures.rayZ[i]) > 300f * 300f) continue;
            spawn(creatures.rayX[i] - creatures.rayDX[i] * 3.5f + (fxRandom.nextFloat() - 0.5f) * 3f, creatures.rayY[i],
                creatures.rayZ[i] - creatures.rayDZ[i] * 3.5f + (fxRandom.nextFloat() - 0.5f) * 3f,
                0f, 0.2f, 0f, 2.6f, 0.22f, 0.55f, 0.88f, 1f, K_DRIFT);
        }

        // ---- духи: незнайдені чекають і повертаються до гравця, знайдені летять за ним роєм вогників
        int order = 0;
        for (int i = 0; i < spiritFound.length; i++) {
            Vector3 sp = world.spirits.get(i);
            if (spiritFound[i]) {
                float angle = time * 1.3f + order * 2.4f;
                float radius = 1.3f + 0.3f * (order % 3);
                tmp.set(playerCenter.x + MathUtils.cos(angle) * radius,
                    playerCenter.y + 0.5f + 0.45f * MathUtils.sin(time * 1.7f + order),
                    playerCenter.z + MathUtils.sin(angle) * radius);
                companion[i].lerp(tmp, Math.min(1f, 5f * dt));
                order++;
                continue;
            }
            float dx = playerCenter.x - sp.x, dz = playerCenter.z - sp.z;
            float d2 = dx * dx + dz * dz + (playerCenter.y - sp.y - 0.6f) * (playerCenter.y - sp.y - 0.6f);
            if (playing && d2 < 3.2f * 3.2f) {
                findSpirit(i);
                continue;
            }
            float facing = d2 < 20f * 20f ? MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees : time * 25f + i * 40f;
            float bob = 0.12f + 0.1f * MathUtils.sin(time * 2.2f + i * 1.3f);
            spiritInstances.get(i).transform.setToTranslation(sp.x, sp.y + bob, sp.z).rotate(Vector3.Y, facing);
        }
    }

    private void findSpirit(int index) {
        spiritFound[index] = true;
        spiritsFound++;
        saveDirty = true;
        Vector3 sp = world.spirits.get(index);
        companion[index].set(sp.x, sp.y + 0.7f, sp.z);
        energy = maxEnergy();
        dashFlash = 0.8f;
        burst(sp.x, sp.y + 0.7f, sp.z, 34, 6f, 0.4f, 0.6f, 0.92f, 1f, 1.2f);
        sfx.chord();
        showMessage(Text.SPIRIT_FOUND.get(spiritsFound, world.spirits.size), 4f);
    }

    /**
     * Процедурна анімація: біг (махи рук і ніг, підстрибування кроку), спокій (дихання, поворот голови),
     * стрибок/падіння (руки вгору, ноги підібгані), лазіння (руки по черзі тягнуться вгору) і політ.
     * Політ має власні пози: у спокійному ширянні руки-крила повільно змахують; у пікіруванні відведені
     * назад уздовж тіла, ноги витягнуті; у кабруванні й зависанні розкинуті й часто б'ють, ноги підібгані;
     * у віражі внутрішнє крило опускається. Усі стани плавно змішуються вагами.
     */
    private void animateCharacter(float dt) {
        float hs = (float) Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        boolean playing = state == State.PLAYING;
        boolean climbing = climbIndex >= 0;
        float runTarget = playing && grounded ? MathUtils.clamp(hs / RUN_SPEED, 0f, 1f) : 0f;
        float airTarget = !grounded && !gliding && !climbing ? 1f : 0f;
        runWeight += (runTarget - runWeight) * Math.min(1f, 10f * dt);
        airWeight += (airTarget - airWeight) * Math.min(1f, 8f * dt);
        climbWeight += ((climbing ? 1f : 0f) - climbWeight) * Math.min(1f, 10f * dt);
        landSquash = Math.max(0f, landSquash - dt * 4f);
        idleTime += dt;
        float glide = capeOpen;
        float idle = Math.max(0f, 1f - runWeight - airWeight - glide - climbWeight);

        // ---- фази польоту
        float diveTarget = gliding && !hovering ? MathUtils.clamp(glidePitch / 0.78f, 0f, 1f) : 0f;
        float flareTarget = gliding ? MathUtils.clamp(-glidePitch / 0.5f, 0f, 1f) : 0f;
        diveWeight += (diveTarget - diveWeight) * Math.min(1f, 6f * dt);
        flareWeight += (flareTarget - flareWeight) * Math.min(1f, 6f * dt);
        hoverWeight += ((hovering ? 1f : 0f) - hoverWeight) * Math.min(1f, 5f * dt);
        float effort = Math.max(Math.max(flareWeight, hoverWeight), dashFlash);
        // змах: рідкий і неглибокий у спокійному ширянні, частий і широкий у наборі висоти, ривку та зависанні
        flapAmount = glide * (1f - diveWeight) * Math.min(1f, 0.32f + 0.68f * effort);
        flapPhase += dt * (3.0f + 6.5f * effort);
        float flap = MathUtils.sin(flapPhase) * flapAmount;

        // фаза кроку росте з пройденою відстанню — ноги не "ковзають"
        float prevPhase = stridePhase;
        stridePhase += (climbing ? 6.5f * dt : hs * dt * 1.55f * (grounded ? 1f : 0.3f));
        if (grounded && runWeight > 0.5f
            && (int) Math.floor(stridePhase / MathUtils.PI) != (int) Math.floor(prevPhase / MathUtils.PI)) {
            burst(pos.x, pos.y + 0.05f, pos.z, 2, 1.2f, 0.16f, 1f, 0.95f, 0.88f, 0.35f); // пил з-під ніг
        }
        float swing = MathUtils.sin(stridePhase);
        float flutter = MathUtils.sin(time * 9f) * 3f * glide * (0.4f + 0.6f * diveWeight);
        float breathe = MathUtils.sin(idleTime * 1.8f);

        // ---- ноги: у пікіруванні витягнуті назад, у кабруванні й зависанні підібгані, у ширянні ледь перебирають
        float legRun = swing * 38f * (runWeight + 0.6f * climbWeight);
        float legAir = airWeight * (vel.y > 0f ? 1f : 0.6f);
        float legGlide = glide * (16f + 12f * diveWeight - 30f * flareWeight - 36f * hoverWeight);
        float kick = MathUtils.sin(flapPhase * 0.5f) * 7f * glide * (1f - diveWeight);
        legL.rotation.setEulerAngles(0f, -legRun - 34f * legAir + legGlide + flutter + kick - 12f * climbWeight, 0f);
        legR.rotation.setEulerAngles(0f, legRun + 22f * legAir + legGlide - flutter - kick - 12f * climbWeight, 0f);

        // ---- руки-крила
        float armRun = swing * 46f * runWeight;
        float wing = glide * (80f - 52f * diveWeight + 12f * flareWeight);
        float spread = 8f * idle + 12f * runWeight + 50f * airWeight + wing + 10f * climbWeight;
        float armAir = -30f * airWeight * (vel.y > 0f ? 1f : -0.4f);
        float armFlap = flap * 18f;
        float armBank = bank * 16f * glide;                                   // у віражі внутрішнє крило нижче
        float armSweep = glide * (40f * diveWeight - 20f * flareWeight);      // + назад уздовж тіла, - вперед
        float reachL = (-140f + swing * 26f) * climbWeight;
        float reachR = (-140f - swing * 26f) * climbWeight;
        armL.rotation.setEulerAngles(0f, armRun + armAir + breathe * 2f * idle + reachL + armSweep, -(spread + armFlap + armBank));
        armR.rotation.setEulerAngles(0f, -armRun + armAir + breathe * 2f * idle + reachR + armSweep, spread + armFlap - armBank);

        // ---- голова: роззирається у спокої, у польоті дивиться вперед, у віражі — в бік повороту
        float headYaw = MathUtils.sin(idleTime * 0.55f) * 22f * idle - bank * 25f * glide;
        float headPitch = -42f * glide * (1f - 0.8f * hoverWeight) - 8f * glidePitch * glide + 6f * runWeight
            + 10f * airWeight * (vel.y < 0f ? 1f : -1f) - 24f * climbWeight;
        headNode.rotation.setEulerAngles(headYaw, headPitch, 0f);
        headNode.translation.set(0f, 1.42f + breathe * 0.012f * idle, 0f);
        playerInstance.calculateTransforms();

        // ---- тіло: крок, нахил у біг і політ (у зависанні майже прямо), крен, гойдання від змаху, пружинка приземлення
        float bob = Math.abs(MathUtils.cos(stridePhase)) * 0.07f * runWeight + breathe * 0.01f * idle - flap * 0.07f;
        float lean = glide * (52f + glidePitch * 35f) * (1f - 0.85f * hoverWeight) + 9f * runWeight - 6f * airWeight + 6f * climbWeight;
        float squash = landSquash * landSquash;
        playerInstance.transform.setToTranslation(pos.x, pos.y + bob, pos.z)
            .rotateRad(Vector3.Y, yaw)
            .scale(1f + 0.14f * squash, 1f - 0.22f * squash, 1f + 0.14f * squash)
            .translate(0f, 0.9f, 0f)
            .rotate(Vector3.X, lean)
            .rotate(Vector3.Z, bank * 38f * glide - swing * 3f * runWeight + swing * 4f * climbWeight)
            .translate(0f, -0.9f, 0f);

        // ---- світлові сліди від кінчиків плаща на швидкості
        if (playing && gliding && hs > 14f) {
            tipTrailAcc += dt * 36f;
            while (tipTrailAcc >= 1f) {
                tipTrailAcc -= 1f;
                float tipX = 1.32f * (1f - 0.5f * diveWeight);
                for (int side = -1; side <= 1; side += 2) {
                    tmp.set(side * tipX, 0.55f + flap * 0.25f, -0.95f).mul(playerInstance.transform);
                    spawn(tmp.x, tmp.y, tmp.z, 0f, 0f, 0f, 0.5f, 0.11f, 1f, 0.9f, 0.72f, K_NORMAL);
                }
            }
        }
    }

    private void passRing(World.Ring ring) {
        ring.cooldown = 6f;
        dashCharges = 2f; // кільце повертає ривки (зайвий заряд зріжеться, якщо здібності ще немає)
        ring.flash = 1f;
        ringsPassed++;
        ringCombo = ringComboTimer > 0f ? ringCombo + 1 : 1;
        ringComboTimer = 5f;
        energy += 14f;
        dashFlash = 0.7f;
        float sign = vel.dot(ring.normal) >= 0f ? 1f : -1f;
        if (gliding) {
            glideSpeed = Math.min(GLIDE_MAX, Math.max(glideSpeed + 9f, 28f));
            boostVy = Math.max(boostVy, 5f + 11f * Math.max(0f, ring.normal.y * sign));
        } else {
            vel.mulAdd(ring.normal, sign * 13f);
            vel.y += 6f;
        }
        burst(ring.pos.x, ring.pos.y, ring.pos.z, 22, 9f, 0.35f, 0.7f, 0.95f, 1f, 0.7f);
        sfx.chime(ringCombo - 1, 0.5f);
        sfx.whoosh(0.45f, 1.2f);
        if (ringCombo >= 3) showMessage(Text.WIND_CHAIN.get(ringCombo), 1.5f);
    }

    private void collectSpark(World.Spark spark) {
        spark.taken = true;
        sparksCollected++;
        saveDirty = true;
        energy += 6f;
        burst(spark.pos.x, spark.pos.y, spark.pos.z, 6, 3f, 0.2f, 1f, 0.9f, 0.5f, 0.5f);
        sfx.chime(sparksCollected % 5, 0.22f);
        int level = Math.min(MAX_CLOAK_LEVEL, sparksCollected / SPARKS_PER_LEVEL);
        if (level > cloakLevel) {
            cloakLevel = level;
            energy = maxEnergy();
            dashFlash = 1f;
            sfx.chord();
            burst(playerCenter.x, playerCenter.y, playerCenter.z, 40, 7f, 0.4f, 1f, 0.88f, 0.5f, 1.2f);
            showMessage(Text.CLOAK_UP.get(cloakLevel + 1), 3.5f);
        }
        if (sparksCollected >= world.sparks.size) checkRecords();
    }

    private void collectCrystal(Crystal c) {
        c.collected = true;
        collected++;
        energy = maxEnergy();
        dashFlash = 1f;
        sfx.chord();
        burst(c.pos.x, c.pos.y, c.pos.z, 46, 8f, 0.5f, c.color.r, c.color.g, c.color.b, 1.3f);
        if (collected >= crystals.size) {
            portalOpen = true;
            showMessage(Text.PORTAL_OPEN.get(), 8f);
        } else {
            showMessage(Text.CRYSTAL_FOUND.get(collected, crystals.size), 2.5f);
        }
        // нова здібність за прогрес
        if (sandbox) {
            // у пісочниці всі здібності є від початку — оголошувати нічого
        } else if (collected == SWIFT_CLIMB_AT) showMessage(Text.ABILITY_CLIMB.get(), 8f);
        else if (collected == DOUBLE_DASH_AT) showMessage(Text.ABILITY_DASH.get(), 8f);
        else if (collected == HOVER_AT) showMessage(Text.ABILITY_HOVER.get(), 9f);
        // край цього кристала оживає; коли зібрано всі його кристали — пробуджується повністю
        int realm = crystalRealm[crystals.indexOf(c, true)];
        Island island = world.realms.get(realm);
        String realmName = Text.realm(island.biome).get();
        boolean full = awakeGoal(realm) >= 1f;
        bannerLabel.setText(full ? Text.REALM_AWAKE.get(realmName) : Text.REALM_STIRS.get(realmName));
        bannerTimer = 6f;
        if (full) burst(playerCenter.x, playerCenter.y, playerCenter.z, 90, 16f, 0.5f, 1f, 0.92f, 0.6f, 2.2f);
        if (collected >= crystals.size) checkRecords();
        saveRun();
    }

    /** Фіксує час у таблиці рекордів у мить, коли зібрано всі кристали, всі іскри або все разом. */
    private void checkRecords() {
        if (sandbox) return; // час пісочниці до таблиці рекордів не йде
        boolean allCrystals = collected >= crystals.size;
        boolean allSparks = sparksCollected >= world.sparks.size;
        String time = Records.formatTime(playTime);
        String message = null;
        if (allCrystals && !crystalsRecorded) {
            crystalsRecorded = true;
            message = withPlace(Text.RECORD_CRYSTALS.get(time), records.submit(Records.CRYSTALS, playTime));
        }
        if (allSparks && !sparksRecorded) {
            sparksRecorded = true;
            message = withPlace(Text.RECORD_SPARKS.get(time), records.submit(Records.SPARKS, playTime));
        }
        if (allCrystals && allSparks && !allRecorded) {
            allRecorded = true;
            message = withPlace(Text.RECORD_ALL.get(time), records.submit(Records.EVERYTHING, playTime));
        }
        if (message != null) {
            bannerLabel.setText(message);
            bannerTimer = 7f;
            saveRun();
        }
    }

    private static String withPlace(String text, int rank) {
        return rank > 0 ? text + Text.RECORD_PLACE.get(rank) : text;
    }

    private void startPulse() {
        pulseActive = true;
        pulseTime = 0f;
        pulseCall = true;
        pulseCooldown = PULSE_COOLDOWN;
        pulseOrigin.set(playerCenter);
        sfx.chime(0, 0.5f);
        sfx.whoosh(0.3f, 0.7f);
        if (land) {
            // на Великій землі "Крик" веде до трьох найближчих ще не запалених маяків
            Array<Vector3> beacons = world.land.beacons;
            boolean[] shown = new boolean[beacons.size];
            for (int n = 0; n < 3; n++) {
                int best = -1;
                float bestDist = Float.MAX_VALUE;
                for (int i = 0; i < beacons.size; i++) {
                    if (beaconFound[i] || shown[i]) continue;
                    float d2 = playerCenter.dst2(beacons.get(i));
                    if (d2 < bestDist) {
                        bestDist = d2;
                        best = i;
                    }
                }
                if (best < 0) break;
                shown[best] = true;
                tmp2.set(beacons.get(best)).add(0f, 10f, 0f);
                emitPointer(tmp2, 0.55f, 0.85f, 1f, 1f - n * 0.25f);
            }
            burst(playerCenter.x, playerCenter.y, playerCenter.z, 20, 7f, 0.35f, 0.75f, 0.92f, 1f, 0.7f);
            return;
        }
        // Промені-вказівники: струмені іскор від гравця у бік кожного незібраного кристала (і порталу).
        for (int i = 0; i < crystals.size; i++) {
            Crystal c = crystals.get(i);
            c.pulseHit = false;
            if (c.collected) continue;
            emitPointer(c.pos, c.color.r, c.color.g, c.color.b, 1f);
        }
        if (portalOpen) emitPointer(world.portal, 1f, 0.9f, 0.6f, 1f);
        // тонкий золотий промінь до найближчої незібраної іскри — щоб можна було знайти останні
        World.Spark nearest = null;
        float nearestDist = Float.MAX_VALUE;
        for (int i = 0; i < world.sparks.size; i++) {
            World.Spark s = world.sparks.get(i);
            if (s.taken) continue;
            float d2 = playerCenter.dst2(s.pos);
            if (d2 < nearestDist) {
                nearestDist = d2;
                nearest = s;
            }
        }
        if (nearest != null && nearestDist > 20f * 20f) emitPointer(nearest.pos, 1f, 0.86f, 0.4f, 0.6f);
        // і блакитний — до найближчого ще не знайденого духа, якщо він у межах чутності
        int nearestSpirit = -1;
        float spiritDist = 450f * 450f;
        for (int i = 0; i < spiritFound.length; i++) {
            if (spiritFound[i]) continue;
            float d2 = playerCenter.dst2(world.spirits.get(i));
            if (d2 < spiritDist) {
                spiritDist = d2;
                nearestSpirit = i;
            }
        }
        if (nearestSpirit >= 0) emitPointer(world.spirits.get(nearestSpirit), 0.6f, 0.92f, 1f, 0.75f);
        burst(playerCenter.x, playerCenter.y, playerCenter.z, 20, 7f, 0.35f, 0.75f, 0.92f, 1f, 0.7f);
    }

    private void emitPointer(Vector3 target, float r, float g, float b, float scale) {
        tmp2.set(target).sub(pulseOrigin);
        float dist = tmp2.len();
        if (dist < 0.01f) return;
        tmp2.scl(1f / dist);
        // ближчі цілі — довший і яскравіший промінь
        int count = dist < 200f ? 16 : (dist < 600f ? 12 : 8);
        for (int k = 0; k < count; k++) {
            float d = 2f + k * 0.55f;
            float speed = 5f + k * 0.5f;
            spawn(pulseOrigin.x + tmp2.x * d, pulseOrigin.y + tmp2.y * d, pulseOrigin.z + tmp2.z * d,
                tmp2.x * speed, tmp2.y * speed, tmp2.z * speed,
                2.6f + k * 0.06f, (0.42f - k * 0.015f) * scale, r, g, b, K_NORMAL);
        }
    }

    // ================================================================== ЧАСТИНКИ (3D-БІЛБОРДИ)

    private void spawn(float x, float y, float z, float vx, float vy, float vz, float life, float size,
                       float r, float g, float b, byte kind) {
        int i = particleCursor;
        particleCursor = (particleCursor + 1) % MAX_PARTICLES;
        pX[i] = x;
        pY[i] = y;
        pZ[i] = z;
        pVX[i] = vx;
        pVY[i] = vy;
        pVZ[i] = vz;
        pLife[i] = life;
        pMaxLife[i] = life;
        pSize[i] = size;
        pR[i] = r;
        pG[i] = g;
        pB[i] = b;
        pKind[i] = kind;
    }

    private void burst(float x, float y, float z, int count, float speed, float size, float r, float g, float b, float life) {
        for (int i = 0; i < count; i++) {
            randomUnit(tmp).scl(speed * (0.35f + fxRandom.nextFloat() * 0.65f));
            spawn(x, y, z, tmp.x, tmp.y, tmp.z, life * (0.6f + fxRandom.nextFloat() * 0.6f),
                size * (0.6f + fxRandom.nextFloat() * 0.6f), r, g, b, K_NORMAL);
        }
    }

    private Vector3 randomUnit(Vector3 out) {
        float u = fxRandom.nextFloat() * 2f - 1f;
        float a = fxRandom.nextFloat() * MathUtils.PI2;
        float s = (float) Math.sqrt(1f - u * u);
        return out.set(s * MathUtils.cos(a), u, s * MathUtils.sin(a));
    }

    private void updateParticles(float dt) {
        for (int i = 0; i < MAX_PARTICLES; i++) {
            if (pLife[i] <= 0f) continue;
            pLife[i] -= dt;
            byte kind = pKind[i];
            if (kind == K_HOMING) {
                // частинки заряду втягуються в плащ
                float dx = playerCenter.x - pX[i];
                float dy = playerCenter.y - pY[i];
                float dz = playerCenter.z - pZ[i];
                float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d < 0.45f) {
                    pLife[i] = 0f;
                    continue;
                }
                float pull = 16f / d;
                float k = Math.min(1f, 5f * dt);
                pVX[i] += (dx * pull - pVX[i]) * k;
                pVY[i] += (dy * pull - pVY[i]) * k;
                pVZ[i] += (dz * pull - pVZ[i]) * k;
            } else if (kind == K_NORMAL) {
                float damp = Math.max(0f, 1f - 1.2f * dt);
                pVX[i] *= damp;
                pVY[i] *= damp;
                pVZ[i] *= damp;
            } else if (kind == K_DRIFT) {
                // легке блукання, у кожної частинки своя фаза
                pVX[i] += MathUtils.sin(time * 1.3f + i * 1.7f) * 0.6f * dt;
                pVZ[i] += MathUtils.cos(time * 1.1f + i * 2.3f) * 0.6f * dt;
            }
            pX[i] += pVX[i] * dt;
            pY[i] += pVY[i] * dt;
            pZ[i] += pVZ[i] * dt;
        }
    }

    // ================================================================== КАМЕРА ВІД ТРЕТЬОЇ ОСОБИ

    private void updateCamera(float dt) {
        float speed01 = MathUtils.clamp(vel.len() / 30f, 0f, 1f);
        if (gliding && time - lastDragTime > 1.2f) {
            // у польоті камера сама стає за спину; свайп тимчасово перехоплює керування
            camYaw = MathUtils.lerpAngle(camYaw, yaw + MathUtils.PI, Math.min(1f, 2.4f * dt));
            camPitch += (0.2f + glidePitch * 0.45f - camPitch) * Math.min(1f, 1.6f * dt);
        }
        camDistance += (camBaseDistance + 3.5f * speed01 * capeOpen - camDistance) * Math.min(1f, 2f * dt);
        float clear = cameraClearance(camDistance);
        // до перешкоди камера підступає одразу, а відходить назад плавно
        camClear = clear < camClear ? clear : camClear + (clear - camClear) * Math.min(1f, 3f * dt);
        camRoll += (-bank * 9f * capeOpen - camRoll) * Math.min(1f, 3f * dt);

        tmp.set(pos.x, pos.y + 1.5f, pos.z);
        if (dt > 0f) camTarget.lerp(tmp, Math.min(1f, 10f * dt));
        float cosPitch = MathUtils.cos(camPitch);
        float distance = Math.min(camDistance, camClear);
        camera.position.set(camTarget).add(
            MathUtils.sin(camYaw) * cosPitch * distance,
            MathUtils.sin(camPitch) * distance,
            MathUtils.cos(camYaw) * cosPitch * distance);
        // камера не провалюється під поверхню острова
        float floor = islandGround(camera.position.x, camera.position.z, Float.MAX_VALUE);
        if (floor != Float.NEGATIVE_INFINITY && camera.position.y < floor + 2.2f && camera.position.y > floor - 8f) {
            camera.position.y = floor + 2.2f;
        }
        if (shake > 0f && dt > 0f) {
            camera.position.add((fxRandom.nextFloat() - 0.5f) * shake * 0.4f, (fxRandom.nextFloat() - 0.5f) * shake * 0.4f, 0f);
        }
        camera.up.set(Vector3.Y);
        camera.lookAt(camTarget);
        camera.rotate(camera.direction, camRoll);
        camera.fieldOfView += (66f + 16f * speed01 * capeOpen - camera.fieldOfView) * Math.min(1f, 3f * dt);
        camera.update();
    }

    /**
     * Наскільки далеко камера може відійти від гравця, не опинившись усередині стовбура, скелі чи вежі:
     * крокуємо променем від гравця до камери й зупиняємося перед першою перешкодою.
     */
    private float cameraClearance(float wanted) {
        float cosPitch = MathUtils.cos(camPitch);
        float dx = MathUtils.sin(camYaw) * cosPitch, dy = MathUtils.sin(camPitch), dz = MathUtils.cos(camYaw) * cosPitch;
        float[] c = world.colliders.items;
        final int steps = 12;
        for (int s = 1; s <= steps; s++) {
            float t = wanted * s / steps;
            float x = camTarget.x + dx * t, y = camTarget.y + dy * t, z = camTarget.z + dz * t;
            IntArray list = world.collidersNear(x, z);
            if (list == null) continue;
            for (int n = 0; n < list.size; n++) {
                int o = list.items[n] * 5;
                if (y < c[o + 3] || y > c[o + 4] + 0.3f) continue;
                float ex = x - c[o], ez = z - c[o + 1];
                float r = c[o + 2] + 0.35f;
                if (ex * ex + ez * ez < r * r) return Math.max(1.6f, wanted * (s - 1) / steps);
            }
        }
        return wanted;
    }

    /** Свайп по вільній частині екрана обертає камеру; кнопка "назад" відкриває меню. Стоїть після HUD. */
    private final class CameraInput extends InputAdapter {
        private int pointer = -1;
        private int lastX, lastY;

        @Override
        public boolean keyDown(int keycode) {
            if (keycode == Input.Keys.BACK || keycode == Input.Keys.ESCAPE) {
                toggleMenu();
                return true;
            }
            return false;
        }

        @Override
        public boolean touchDown(int screenX, int screenY, int pointerId, int button) {
            if (pointer != -1) return false;
            pointer = pointerId;
            lastX = screenX;
            lastY = screenY;
            return true;
        }

        @Override
        public boolean touchDragged(int screenX, int screenY, int pointerId) {
            if (pointerId != pointer) return false;
            float sensitivity = MathUtils.PI / Math.max(1, Gdx.graphics.getWidth());
            camYaw -= (screenX - lastX) * sensitivity;
            camPitch = MathUtils.clamp(camPitch + (screenY - lastY) * sensitivity, -0.7f, 1.25f);
            lastX = screenX;
            lastY = screenY;
            lastDragTime = time;
            return true;
        }

        @Override
        public boolean touchUp(int screenX, int screenY, int pointerId, int button) {
            if (pointerId != pointer) return false;
            pointer = -1;
            return true;
        }

        @Override
        public boolean touchCancelled(int screenX, int screenY, int pointerId, int button) {
            return touchUp(screenX, screenY, pointerId, button);
        }
    }

    // ================================================================== ШРИФТИ, HUD, МЕНЮ

    /** Шрифти з системного шрифту платформи (є кирилиця); якщо не вийшло — вбудований латинський. */
    private void buildFonts() {
        int h = Math.max(Gdx.graphics.getHeight(), 320);
        cyrillicAvailable = rasterizer != null;
        font = makeFont(MathUtils.clamp(Math.round(h / 27f), 12, 64));
        bigFont = makeFont(MathUtils.clamp(Math.round(h / 15f), 20, 96));
        // окремий шрифт для написів у самому світі (плита рекордів, назви порталів): розмір у метрах, без округлення до пікселя
        worldFont = makeFont(48);
        worldFont.setUseIntegerPositions(false);
        worldFont.getData().setScale(1f);
        worldScale = 0.46f / worldFont.getLineHeight();
        worldBatch = new com.badlogic.gdx.graphics.g2d.SpriteBatch(400);
    }

    private BitmapFont makeFont(int pixelSize) {
        if (rasterizer != null && cyrillicAvailable) {
            try {
                return FontBuilder.build(rasterizer, pixelSize);
            } catch (RuntimeException e) {
                Gdx.app.error("Aetheris", "System font unavailable, falling back to the built-in one: " + e);
                cyrillicAvailable = false;
            }
        }
        BitmapFont fallback = new BitmapFont();
        fallback.getRegion().getTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        fallback.getData().setScale(Math.max(1f, pixelSize / 17f));
        return fallback;
    }

    /**
     * Текстура з процедурного Pixmap. Звичайна new Texture(pixmap) не відновлюється після втрати GL-контексту
     * (згортання гри на Android), тому робимо її керованою: libGDX сам перезаллє її з того самого Pixmap.
     * Pixmap через це лишається живим до кінця гри.
     */
    private Texture managedTexture(Pixmap pixmap) {
        Texture texture = new Texture(new PixmapTextureData(pixmap, null, false, false, true));
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        disposables.add(texture);
        disposables.add(pixmap);
        return texture;
    }

    private NinePatchDrawable roundRect(float r, float g, float b, float a) {
        int size = 48, radius = 16;
        Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                // відстань до заокругленого прямокутника -> згладжений край
                float cx = Math.max(Math.max(radius - x - 0.5f, x + 0.5f - (size - radius)), 0f);
                float cy = Math.max(Math.max(radius - y - 0.5f, y + 0.5f - (size - radius)), 0f);
                float d = (float) Math.sqrt(cx * cx + cy * cy);
                float edge = MathUtils.clamp(radius - d, 0f, 1f);
                pixmap.drawPixel(x, y, Color.rgba8888(r, g, b, a * edge));
            }
        }
        return new NinePatchDrawable(new NinePatch(managedTexture(pixmap), radius, radius, radius, radius));
    }

    private void buildHud() {
        stage = new Stage(new ScreenViewport());

        Texture padTexture = circleTexture(256, 0.16f, 0.45f);
        Texture knobTexture = circleTexture(128, 0.55f, 0.85f);
        Texture buttonTexture = circleTexture(192, 0.22f, 0.6f);
        Pixmap whitePixmap = new Pixmap(2, 2, Pixmap.Format.RGBA8888);
        whitePixmap.setColor(Color.WHITE);
        whitePixmap.fill();
        Texture whiteTexture = managedTexture(whitePixmap);

        Touchpad.TouchpadStyle padStyle = new Touchpad.TouchpadStyle();
        padStyle.background = new TextureRegionDrawable(new TextureRegion(padTexture));
        padStyle.knob = new TextureRegionDrawable(new TextureRegion(knobTexture));
        touchpad = new Touchpad(8f, padStyle);
        stage.addActor(touchpad);

        Label.LabelStyle labelStyle = new Label.LabelStyle(font, Color.WHITE);
        Label.LabelStyle bigStyle = new Label.LabelStyle(bigFont, Color.WHITE);

        flyImage = new Image(new TextureRegionDrawable(new TextureRegion(buttonTexture)));
        flyLabel = new Label("", labelStyle);
        flyButton = makeButton(flyImage, flyLabel);
        flyButton.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                flyHeld = true;
                flyJustPressed = true;
                return true;
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                flyHeld = false;
            }
        });

        pulseImage = new Image(new TextureRegionDrawable(new TextureRegion(buttonTexture)));
        pulseLabel = new Label("", labelStyle);
        pulseButton = makeButton(pulseImage, pulseLabel);
        pulseButton.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                pulseRequested = true;
                return true;
            }
        });

        TextureRegionDrawable white = new TextureRegionDrawable(new TextureRegion(whiteTexture));
        energyBack = new Image(white);
        energyBack.setColor(0.1f, 0.08f, 0.18f, 0.35f);
        energyBack.setTouchable(Touchable.disabled);
        energyFill = new Image(white);
        energyFill.setTouchable(Touchable.disabled);
        stage.addActor(energyBack);
        stage.addActor(energyFill);

        energyLabel = hudLabel(labelStyle, Align.left);
        crystalLabel = hudLabel(labelStyle, Align.right);
        sparkLabel = hudLabel(labelStyle, Align.right);
        spiritLabel = hudLabel(labelStyle, Align.right);
        timerLabel = hudLabel(labelStyle, Align.center);
        messageLabel = hudLabel(labelStyle, Align.center);
        messageLabel.setWrap(true);
        bannerLabel = hudLabel(bigStyle, Align.center);
        bannerLabel.setWrap(true);

        NinePatchDrawable buttonUp = roundRect(0.16f, 0.14f, 0.30f, 0.78f);
        NinePatchDrawable buttonDown = roundRect(0.36f, 0.32f, 0.58f, 0.9f);
        NinePatchDrawable buttonSelected = roundRect(0.52f, 0.40f, 0.20f, 0.9f);
        NinePatchDrawable panel = roundRect(0.08f, 0.07f, 0.18f, 0.88f);
        NinePatchDrawable hudButton = roundRect(0.12f, 0.10f, 0.24f, 0.45f);

        menuButton = new TextButton("", new TextButton.TextButtonStyle(hudButton, buttonDown, null, font));
        menuButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                toggleMenu();
            }
        });
        stage.addActor(menuButton);

        fadeImage = new Image(white);
        fadeImage.setTouchable(Touchable.disabled);
        fadeImage.setColor(1f, 0.97f, 0.92f, 0f);
        stage.addActor(fadeImage);
        messageLabel.toFront();
        bannerLabel.toFront();
        menuButton.toFront();

        TextureRegionDrawable dim = new TextureRegionDrawable(new TextureRegion(whiteTexture));
        menu = new Menu(stage, font, bigFont, dim.tint(new Color(0.03f, 0.02f, 0.08f, 0.6f)), panel,
            buttonUp, buttonDown, buttonSelected, records, new Menu.Listener() {
            @Override
            public void onResume() {
                menu.hide();
            }

            @Override
            public void onLanguage(Text.Lang lang) {
                Text.lang = lang;
                prefs.putString("lang", lang == Text.Lang.UK ? "uk" : "en");
                prefs.flush();
                applyLanguage();
                menu.rebuild();
            }

            @Override
            public void onSoundToggle() {
                soundOn = !soundOn;
                sfx.setEnabled(soundOn);
                prefs.putBoolean("sound", soundOn);
                prefs.flush();
                menu.rebuild();
            }

            @Override
            public void onNewRun() {
                resetGame(MODE_NEW);
            }

            @Override
            public void onMainMenu() {
                if (state == State.PLAYING) saveRun();
                if (land) saveLand();
                resetGame(MODE_HUB);
            }

            @Override
            public String heading() {
                if (hub) return Text.TITLE.get();
                if (land) return Text.TITLE.get() + " - " + Text.LAND_NAME.get();
                return sandbox ? Text.TITLE.get() + " - " + Text.SANDBOX.get() : Text.TITLE.get();
            }

            @Override
            public boolean hub() {
                return hub;
            }

            @Override
            public boolean sandbox() {
                return sandbox;
            }

            @Override
            public boolean soundOn() {
                return soundOn;
            }

            @Override
            public boolean canChooseLanguage() {
                return cyrillicAvailable;
            }

            @Override
            public String runSummary() {
                return Text.CURRENT_RUN.get(Records.formatTime(playTime), collected, crystals.size, sparksCollected, world.sparks.size);
            }
        });

        // HUD отримує дотики першим; усе, що не влучило у віджети, дістається камері.
        hudActors.addAll(touchpad, flyButton, pulseButton, energyBack, energyFill, energyLabel, crystalLabel,
            sparkLabel, spiritLabel, timerLabel, messageLabel, bannerLabel, menuButton);
        Gdx.input.setCatchKey(Input.Keys.BACK, true);
        Gdx.input.setInputProcessor(new InputMultiplexer(stage, new CameraInput()));
        applyLanguage();
        layoutHud(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    private void toggleMenu() {
        if (menu.isVisible()) {
            menu.hide();
        } else {
            flyHeld = false;
            menu.show();
        }
    }

    /** Оновлює всі написи HUD після зміни мови. */
    private void applyLanguage() {
        flyLabel.setText(Text.FLY.get());
        pulseLabel.setText(Text.PULSE.get());
        menuButton.setText(Text.MENU.get());
        shownCollected = shownSparks = shownLevel = shownSpirits = shownSeconds = -1;
        if (hub) refreshHubTexts();
        if (currentRealm >= 0 && bannerTimer > 0f) bannerLabel.setText(Text.realm(world.realms.get(currentRealm).biome).get());
        messageTimer = Math.min(messageTimer, 0.01f); // підказка старою мовою зникає одразу
    }

    private Label hudLabel(Label.LabelStyle style, int align) {
        Label label = new Label("", style);
        label.setTouchable(Touchable.disabled);
        label.setAlignment(align);
        stage.addActor(label);
        return label;
    }

    private Stack makeButton(Image image, Label label) {
        label.setAlignment(Align.center);
        label.setTouchable(Touchable.disabled);
        image.setTouchable(Touchable.disabled);
        Stack stack = new Stack();
        stack.add(image);
        stack.add(label);
        stack.setTouchable(Touchable.enabled);
        stage.addActor(stack);
        return stack;
    }

    private void layoutHud(float w, float h) {
        if (stage == null) return;
        float margin = h * 0.06f;
        float line = h * 0.055f;

        float padSize = h * 0.36f;
        touchpad.getStyle().knob.setMinWidth(padSize * 0.4f);
        touchpad.getStyle().knob.setMinHeight(padSize * 0.4f);
        touchpad.setBounds(margin * 1.4f, margin, padSize, padSize);

        float flySize = h * 0.25f;
        flyButton.setBounds(w - margin * 1.4f - flySize, margin, flySize, flySize);
        float pulseSize = h * 0.18f;
        pulseButton.setBounds(w - margin * 1.4f - flySize - pulseSize * 0.9f, margin + flySize * 0.95f, pulseSize, pulseSize);

        float barH = h * 0.022f;
        float barY = h - margin - barH;
        energyBack.setBounds(margin, barY, w * 0.2f, barH);
        energyFill.setBounds(margin, barY, w * 0.2f, barH);
        energyLabel.setBounds(margin, barY - line * 1.15f, w * 0.34f, line);
        crystalLabel.setBounds(w - margin - w * 0.34f, h - margin - line, w * 0.34f, line);
        sparkLabel.setBounds(w - margin - w * 0.34f, h - margin - line * 2.1f, w * 0.34f, line);
        spiritLabel.setBounds(w - margin - w * 0.34f, h - margin - line * 3.2f, w * 0.34f, line);
        float menuW = h * 0.2f, menuH = h * 0.085f;
        menuButton.setBounds(w * 0.5f - menuW * 0.5f, h - margin * 0.7f - menuH, menuW, menuH);
        timerLabel.setBounds(w * 0.5f - w * 0.1f, h - margin * 0.7f - menuH - line * 1.05f, w * 0.2f, line);
        bannerLabel.setBounds(w * 0.12f, h * 0.62f, w * 0.76f, h * 0.14f);
        // підказки — внизу між джойстиком і кнопками, щоб не закривати персонажа
        messageLabel.setBounds(w * 0.26f, h * 0.04f, w * 0.46f, h * 0.24f);
        fadeImage.setBounds(0f, 0f, w, h);
    }

    private void updateHud(float dt) {
        float max = maxEnergy();
        float charge = energy / max;
        // смуга заряду довшає разом із рівнем плаща
        // ...але не далі кнопки меню посередині екрана
        float fullWidth = Math.min(stage.getWidth() * 0.37f,
            stage.getWidth() * 0.2f * (max / BASE_ENERGY) * 0.6f + stage.getWidth() * 0.08f);
        energyBack.setWidth(fullWidth);
        energyFill.setWidth(fullWidth * charge);
        energyFill.setColor(
            MathUtils.lerp(0.30f, 1f, charge),
            MathUtils.lerp(0.72f, 0.86f, charge),
            MathUtils.lerp(1f, 0.45f, charge),
            0.9f);

        if (shownCollected != collected) {
            shownCollected = collected;
            crystalLabel.setText(land ? Text.BEACONS.get(beaconsFound, beaconFound.length) : Text.CRYSTALS.get(collected, crystals.size));
        }
        // на Великій землі замість іскор рахуємо знайдені містечка
        int sparkValue = land ? -100 - townsFound : sparksCollected;
        if (shownSparks != sparkValue) {
            shownSparks = sparkValue;
            sparkLabel.setText(land ? Text.TOWNS.get(townsFound, townFound.length) : Text.SPARKS.get(sparksCollected, world.sparks.size));
        }
        if (shownLevel != cloakLevel) {
            shownLevel = cloakLevel;
            energyLabel.setText(Text.CLOAK_LEVEL.get(cloakLevel + 1));
        }
        int seconds = (int) playTime;
        if (shownSeconds != seconds) {
            shownSeconds = seconds;
            timerLabel.setText(sandbox ? Text.SANDBOX.get() + "  " + Records.formatTime(playTime) : Records.formatTime(playTime));
        }

        if (shownSpirits != spiritsFound) {
            shownSpirits = spiritsFound;
            spiritLabel.setText(Text.SPIRITS.get(spiritsFound, world.spirits.size));
        }
        boolean canDash = !grounded && energy >= DASH_COST && dashCharges >= 1f;
        float flyAlpha = flyHeld ? 1f : 0.75f;
        if (grounded) flyImage.setColor(1f, 1f, 1f, flyAlpha);
        else if (canDash) flyImage.setColor(1f, 0.88f, 0.55f, flyAlpha);
        else flyImage.setColor(0.6f, 0.65f, 0.9f, flyAlpha * 0.7f);
        float pulseReady = 1f - pulseCooldown / PULSE_COOLDOWN;
        pulseImage.setColor(0.7f, 0.92f, 1f, 0.3f + 0.5f * pulseReady);

        if (messageTimer > 0f) {
            messageTimer -= dt;
            messageLabel.getColor().a = MathUtils.clamp(messageTimer, 0f, 1f);
        } else {
            messageLabel.getColor().a = 0f;
        }
        if (bannerTimer > 0f) {
            bannerTimer -= dt;
            bannerLabel.getColor().a = MathUtils.clamp(bannerTimer, 0f, 1f);
        } else {
            bannerLabel.getColor().a = 0f;
        }
        if (inStorm) fadeImage.setColor(0.25f, 0.2f, 0.4f, 0.3f + stormFlash * 0.3f);
        else fadeImage.setColor(1f, 0.97f, 0.92f, whiteFade);
    }

    private void showMessage(String text, float seconds) {
        if (messageLabel == null) return;
        messageLabel.setText(text);
        messageTimer = seconds;
    }

    /** Процедурна текстура кола з обідком для джойстика та кнопок. */
    private Texture circleTexture(int size, float fillAlpha, float ringAlpha) {
        Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        float half = size / 2f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x + 0.5f - half;
                float dy = y + 0.5f - half;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                float edge = MathUtils.clamp(half - d, 0f, 1f);                 // згладжений зовнішній край
                float ring = MathUtils.clamp((d - half * 0.9f) * 0.5f, 0f, 1f); // обідок
                float alpha = MathUtils.lerp(fillAlpha, ringAlpha, ring) * edge;
                pixmap.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, alpha));
            }
        }
        return managedTexture(pixmap);
    }

    // ================================================================== РЕНДЕР

    private void draw() {
        GL20 gl = Gdx.gl;
        boolean postActive = post.begin();
        if (!postActive) gl.glViewport(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        gl.glClearColor(atm.horizon.r, atm.horizon.g, atm.horizon.b, 1f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);

        drawSky(gl);
        drawSea(gl);
        drawWorld(gl);
        drawCreatures(gl);

        // персонаж і кристали — моделі ModelBuilder через стандартний ModelBatch
        modelBatch.begin(camera);
        for (int i = 0; i < crystals.size; i++) {
            Crystal c = crystals.get(i);
            if (!c.collected && camera.frustum.sphereInFrustum(c.pos, 2f)) modelBatch.render(c.instance, environment);
        }
        for (int i = 0; i < spiritInstances.size; i++) {
            if (spiritFound[i]) continue;
            Vector3 sp = world.spirits.get(i);
            if (camera.position.dst2(sp) < 220f * 220f && camera.frustum.sphereInFrustum(sp, 2f)) {
                modelBatch.render(spiritInstances.get(i), environment);
            }
        }
        modelBatch.render(playerInstance, environment);
        modelBatch.end();

        drawCape(gl);
        if (land) drawWater(gl);
        drawClouds(gl);
        drawEffects(gl);
        if (hub) drawHubText(gl);

        if (postActive) post.end(atm.bloom + dashFlash * 0.3f);

        stage.getViewport().apply();
        stage.draw();
    }

    private void drawSky(GL20 gl) {
        gl.glDisable(GL20.GL_DEPTH_TEST);
        gl.glDepthMask(false);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glDisable(GL20.GL_BLEND);
        skyShader.bind();
        skyShader.setUniformMatrix("u_projView", camera.combined);
        skyShader.setUniformf("u_camPos", camera.position);
        skyShader.setUniformf("u_sunDir", sunDir);
        skyShader.setUniformf("u_horizon", atm.horizon.r, atm.horizon.g, atm.horizon.b);
        skyShader.setUniformf("u_mid", atm.mid.r, atm.mid.g, atm.mid.b);
        skyShader.setUniformf("u_zenith", atm.zenith.r, atm.zenith.g, atm.zenith.b);
        skyShader.setUniformf("u_halo", atm.fogSun.r, atm.fogSun.g, atm.fogSun.b);
        skyShader.setUniformf("u_skyTime", time % 4000f);
        skyShader.setUniformf("u_stars", atm.stars);
        skyShader.setUniformf("u_aurora", atm.aurora);
        skyShader.setUniformf("u_sunDisc", atm.sunDisc);
        skyMesh.render(skyShader, GL20.GL_TRIANGLES);
        gl.glDepthMask(true);
    }

    private void drawSea(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDepthMask(true);
        seaShader.bind();
        seaShader.setUniformMatrix("u_projView", camera.combined);
        seaShader.setUniformf("u_center", camera.position.x, World.SEA_Y, camera.position.z);
        seaShader.setUniformf("u_radius", CAM_FAR * 0.95f);
        seaShader.setUniformf("u_eye", camera.position);
        seaShader.setUniformf("u_sunDir", sunDir);
        seaShader.setUniformf("u_fogColor", atm.horizon.r, atm.horizon.g, atm.horizon.b);
        seaShader.setUniformf("u_fogSun", atm.fogSun.r, atm.fogSun.g, atm.fogSun.b);
        seaShader.setUniformf("u_seaLight", atm.seaLight.r, atm.seaLight.g, atm.seaLight.b);
        seaShader.setUniformf("u_seaShadow", atm.seaShadow.r, atm.seaShadow.g, atm.seaShadow.b);
        seaShader.setUniformf("u_seaTime", time % 4000f);
        seaShader.setUniformf("u_seaFog", atm.fogDensity * 1.5f);
        discMesh.render(seaShader, GL20.GL_TRIANGLES);
    }

    private void drawWorld(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDepthMask(true);
        gl.glEnable(GL20.GL_CULL_FACE);
        gl.glCullFace(GL20.GL_BACK);
        gl.glDisable(GL20.GL_BLEND);
        worldShader.bind();
        worldShader.setUniformMatrix("u_projView", camera.combined);
        worldShader.setUniformf("u_camPos", camera.position);
        worldShader.setUniformf("u_time", time % 4000f);
        worldShader.setUniformf("u_wind", wind);
        worldShader.setUniformf("u_grow", 1f);
        worldShader.setUniformf("u_fogDensity", atm.fogDensity);
        worldShader.setUniformf("u_sunDir", sunDir);
        worldShader.setUniformf("u_sunColor", atm.sun.r, atm.sun.g, atm.sun.b);
        worldShader.setUniformf("u_skyAmb", atm.skyAmb.r, atm.skyAmb.g, atm.skyAmb.b);
        worldShader.setUniformf("u_groundAmb", atm.groundAmb.r, atm.groundAmb.g, atm.groundAmb.b);
        worldShader.setUniformf("u_fogColor", atm.horizon.r, atm.horizon.g, atm.horizon.b);
        worldShader.setUniformf("u_fogSun", atm.fogSun.r, atm.fogSun.g, atm.fogSun.b);
        Array<World.Chunk> chunks = world.chunks;
        for (int i = 0; i < chunks.size; i++) {
            World.Chunk chunk = chunks.get(i);
            float dist = camera.position.dst(chunk.x, chunk.y, chunk.z) - chunk.radius;
            if (dist > visibleDistance) continue;
            tmp.set(chunk.x, chunk.y, chunk.z);
            if (!camera.frustum.sphereInFrustum(tmp, chunk.radius)) continue;
            // три шари деталізації: рельєф завжди, об'єкти — до кілометра, трава — лише поблизу
            if (chunk.terrain != null) chunk.terrain.render(worldShader, GL20.GL_TRIANGLES);
            if (chunk.props != null && dist < 950f) chunk.props.render(worldShader, GL20.GL_TRIANGLES);
            if (chunk.detail != null && dist < 150f) chunk.detail.render(worldShader, GL20.GL_TRIANGLES);
            if (chunk.bloom != null && chunk.realm >= 0 && dist < 240f && realmAwake[chunk.realm] > 0.01f) {
                // цвіт пробудження виростає із землі разом із тим, як край оживає
                worldShader.setUniformf("u_grow", Island.smooth(0f, 1f, realmAwake[chunk.realm]));
                chunk.bloom.render(worldShader, GL20.GL_TRIANGLES);
                worldShader.setUniformf("u_grow", 1f);
            }
        }
        if (land) world.land.draw(worldShader, camera, visibleDistance);
        gl.glDisable(GL20.GL_CULL_FACE);
    }

    /**
     * Написи у світі на Острові порталів: таблиця рекордів на кам'яній плиті та назви над арками.
     * Малюються SpriteBatch-ем у площині об'єкта з перевіркою глибини, тож їх закривають дерева й сам герой.
     */
    private void drawHubText(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDisable(GL20.GL_CULL_FACE);
        worldBatch.setProjectionMatrix(camera.combined);
        worldBatch.begin();

        // ---- плита рекордів: заголовок, три стовпці, по п'ять рядків
        float bs = World.HUB_BOARD_SCALE;
        tmpMat.setToTranslation(world.hubBoard).rotate(Vector3.Y, world.hubBoardRot).scale(bs, bs, bs).translate(0f, 0f, 0.36f);
        worldBatch.setTransformMatrix(tmpMat);
        worldText(boardLines[0], 0f, 6.35f, 10f, 1.45f, Color.WHITE);
        for (int c = 0; c < Records.CATEGORIES; c++) {
            float x = (c - 1) * 3.6f;
            worldText(boardLines[1 + c], x, 5.25f, 3.6f, 0.92f, TEXT_GOLD);
            for (int r = 0; r < Records.ROWS; r++) {
                worldText(boardLines[4 + c * Records.ROWS + r], x, 4.45f - r * 0.68f, 3.6f, 1.05f,
                    r < records.count(c) ? Color.WHITE : TEXT_DIM);
            }
        }

        // ---- назви над арками порталів
        for (int k = 0; k < world.hubPortal.length; k++) {
            Vector3 hp = world.hubPortal[k];
            // напис розвертається до того боку арки, з якого дивиться камера, — інакше ззаду він дзеркальний
            float rot = world.hubPortalRot[k];
            float behind = (camera.position.x - hp.x) * MathUtils.sinDeg(rot) + (camera.position.z - hp.z) * MathUtils.cosDeg(rot);
            tmpMat.setToTranslation(hp.x, hp.y - 3.3f, hp.z).rotate(Vector3.Y, behind < 0f ? rot + 180f : rot);
            worldBatch.setTransformMatrix(tmpMat);
            String title = k == World.HUB_STORY ? hubStoryTitle : k == World.HUB_SANDBOX ? Text.PORTAL_SANDBOX.get()
                : k == World.HUB_LAND ? Text.PORTAL_LAND.get() : Text.PORTAL_EXIT.get();
            String note = k == World.HUB_STORY ? hubStoryNote : k == World.HUB_SANDBOX ? Text.PORTAL_SANDBOX_NOTE.get()
                : k == World.HUB_LAND ? hubLandNote : "";
            // назва — у просвіті арки між порталом і перемичкою (її видно одразу), примітка — над аркою
            worldText(title, 0f, 9.0f, 8f, 1.75f, Color.WHITE);
            if (note.length() > 0) worldText(note, 0f, 12.5f, 16f, 1.2f, TEXT_GOLD);
        }
        worldBatch.end();
    }

    /** Рядок тексту у світових одиницях: centerX, top — у локальних координатах об'єкта, scale — відносно базової висоти рядка. */
    private void worldText(String text, float centerX, float top, float width, float scale, Color color) {
        worldFont.getData().setScale(worldScale * scale);
        worldFont.setColor(color);
        worldFont.draw(worldBatch, text, centerX - width * 0.5f, top, width, Align.center, false);
    }

    /** Вода Великої землі: напівпрозора, з брижами й відблисками; малюється після непрозорого світу й персонажа. */
    private void drawWater(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDepthMask(false);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glEnable(GL20.GL_BLEND);
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        waterShader.bind();
        waterShader.setUniformMatrix("u_projView", camera.combined);
        waterShader.setUniformf("u_camPos", camera.position);
        waterShader.setUniformf("u_origin", (float) Math.floor(camera.position.x / 40f) * 40f, (float) Math.floor(camera.position.z / 40f) * 40f);
        waterShader.setUniformf("u_fogDensity", atm.fogDensity);
        waterShader.setUniformf("u_fogColor", atm.horizon.r, atm.horizon.g, atm.horizon.b);
        waterShader.setUniformf("u_skyColor", atm.mid.r, atm.mid.g, atm.mid.b);
        waterShader.setUniformf("u_sunColor", atm.sun.r, atm.sun.g, atm.sun.b);
        waterShader.setUniformf("u_time", time % 1000f);
        world.land.drawWater(waterShader, camera, visibleDistance);
        gl.glDepthMask(true);
        gl.glDisable(GL20.GL_BLEND);
    }

    private void drawCreatures(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDepthMask(true);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glDisable(GL20.GL_BLEND);
        creatureShader.bind();
        creatureShader.setUniformMatrix("u_projView", camera.combined);
        creatureShader.setUniformf("u_camPos", camera.position);
        creatureShader.setUniformf("u_fogDensity", atm.fogDensity);
        creatureShader.setUniformf("u_fogColor", atm.horizon.r, atm.horizon.g, atm.horizon.b);
        // птахів фарбує світло краю: білі вдень, рожеві на світанку, сині вночі
        creatureShader.setUniformf("u_tint", atm.sun.r * 0.55f + atm.skyAmb.r, atm.sun.g * 0.55f + atm.skyAmb.g, atm.sun.b * 0.55f + atm.skyAmb.b);
        creatures.draw(creatureShader, camera, time, Math.min(visibleDistance, 900f));
        if (land) {
            landBirds.draw(creatureShader, camera, time, Math.min(visibleDistance, 900f));
            landLife.draw(creatureShader, camera, time);
        }
    }

    private void drawCape(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDepthMask(true);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glDisable(GL20.GL_BLEND);
        capeShader.bind();
        capeShader.setUniformMatrix("u_projView", camera.combined);
        capeShader.setUniformMatrix("u_world", playerInstance.transform);
        capeShader.setUniformf("u_camPos", camera.position);
        capeShader.setUniformf("u_sunDir", sunDir);
        capeShader.setUniformf("u_sunColor", atm.sun.r, atm.sun.g, atm.sun.b);
        capeShader.setUniformf("u_skyAmb", atm.skyAmb.r, atm.skyAmb.g, atm.skyAmb.b);
        capeShader.setUniformf("u_capeColor", 0.17f, 0.13f, 0.30f);
        capeShader.setUniformf("u_hemColor", 0.62f, 0.26f, 0.40f);
        capeShader.setUniformf("u_charge", energy / maxEnergy());
        capeShader.setUniformf("u_capeTime", time % 1000f);
        capeShader.setUniformf("u_flash", dashFlash);
        cape.render(capeShader);
    }

    private void drawClouds(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDepthMask(false);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glEnable(GL20.GL_BLEND);
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        Array<World.Puff> puffs = world.puffs;
        for (int i = 0; i < puffs.size; i++) {
            World.Puff p = puffs.get(i);
            p.dist = camera.position.dst2(p.x, p.y, p.z);
        }
        puffs.sort(FAR_FIRST);

        cloudShader.bind();
        cloudShader.setUniformMatrix("u_projView", camera.combined);
        cloudShader.setUniformf("u_camPos", camera.position);
        cloudShader.setUniformf("u_fogDensity", atm.fogDensity);
        cloudShader.setUniformf("u_sunDir", sunDir);
        cloudShader.setUniformf("u_fogColor", atm.horizon.r, atm.horizon.g, atm.horizon.b);
        boolean stormState = false;
        setCloudColors(false);
        float maxDist2 = (visibleDistance + 90f) * (visibleDistance + 90f);
        for (int i = 0; i < puffs.size; i++) {
            World.Puff p = puffs.get(i);
            if (p.dist > maxDist2) continue;
            tmp.set(p.x, p.y, p.z);
            if (!camera.frustum.sphereInFrustum(tmp, p.rx)) continue;
            if (p.storm != stormState) {
                stormState = p.storm;
                setCloudColors(stormState);
            }
            tmpMat.setToTranslation(p.x, p.y, p.z).scale(p.rx, p.ry, p.rz);
            cloudShader.setUniformMatrix("u_world", tmpMat);
            cloudShader.setUniformf("u_invScale", 1f / p.rx, 1f / p.ry, 1f / p.rz);
            cloudShader.setUniformf("u_alpha", p.alpha);
            sphereMesh.render(cloudShader, GL20.GL_TRIANGLES);
        }
        gl.glDepthMask(true);
        gl.glDisable(GL20.GL_BLEND);
    }

    private void setCloudColors(boolean storm) {
        if (storm) {
            cloudShader.setUniformf("u_light", atm.cloudShadow.r * 0.6f, atm.cloudShadow.g * 0.55f, atm.cloudShadow.b * 0.7f);
            cloudShader.setUniformf("u_shadow", 0.14f, 0.11f, 0.24f);
            cloudShader.setUniformf("u_flash", stormFlash * 0.9f);
        } else {
            cloudShader.setUniformf("u_light", atm.cloudLight.r, atm.cloudLight.g, atm.cloudLight.b);
            cloudShader.setUniformf("u_shadow", atm.cloudShadow.r, atm.cloudShadow.g, atm.cloudShadow.b);
            cloudShader.setUniformf("u_flash", 0f);
        }
    }

    private void drawEffects(GL20 gl) {
        gl.glEnable(GL20.GL_DEPTH_TEST);
        gl.glDepthFunc(GL20.GL_LEQUAL);
        gl.glDepthMask(false);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glEnable(GL20.GL_BLEND);
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        float fxTime = time % 1000f;

        // ---- кільця вітру
        ringShader.bind();
        ringShader.setUniformMatrix("u_projView", camera.combined);
        ringShader.setUniformf("u_fxTime", fxTime);
        Array<World.Ring> rings = world.rings;
        for (int i = 0; i < rings.size; i++) {
            World.Ring ring = rings.get(i);
            if (camera.position.dst2(ring.pos) > 420f * 420f) continue;
            if (!camera.frustum.sphereInFrustum(ring.pos, World.RING_RADIUS * 1.3f)) continue;
            float ready = ring.cooldown > 0f ? 0.25f : 1f;
            ringShader.setUniformMatrix("u_world", ring.transform);
            ringShader.setUniformf("u_flash", ring.flash);
            ringShader.setUniformf("u_color", 0.62f, 0.94f, 1f, 0.9f * ready);
            quadMesh.render(ringShader, GL20.GL_TRIANGLES);
        }

        // ---- хвиля "Крику": горизонтальне кільце, що розходиться від гравця
        if (pulseActive) {
            tmpMat.setToTranslation(pulseOrigin).rotate(Vector3.X, 90f).scale(PULSE_RANGE, PULSE_RANGE, 1f);
            pulseShader.bind();
            pulseShader.setUniformMatrix("u_projView", camera.combined);
            pulseShader.setUniformMatrix("u_world", tmpMat);
            pulseShader.setUniformf("u_progress", pulseTime / PULSE_DURATION);
            pulseShader.setUniformf("u_color", 0.75f, 0.93f, 1f, 0.9f);
            quadMesh.render(pulseShader, GL20.GL_TRIANGLES);
        }

        // ---- портал: диск, завжди розвернутий до камери навколо осі Y
        Vector3 portal = world.portal;
        if (portalAnim > 0f) {
            float angle = MathUtils.atan2(camera.position.x - portal.x, camera.position.z - portal.z);
            float s = PORTAL_RADIUS * 1.4f * portalAnim;
            tmpMat.setToTranslation(portal).rotateRad(Vector3.Y, angle).scale(s, s, 1f);
            portalShader.bind();
            portalShader.setUniformMatrix("u_projView", camera.combined);
            portalShader.setUniformMatrix("u_world", tmpMat);
            portalShader.setUniformf("u_fxTime", fxTime);
            portalShader.setUniformf("u_open", portalAnim);
            portalShader.setUniformf("u_tint", 1f, 1f, 1f);
            quadMesh.render(portalShader, GL20.GL_TRIANGLES);
        }
        // портали режимів на Острові порталів: стоять в арках, кожен свого кольору
        if (hub) {
            portalShader.bind();
            portalShader.setUniformMatrix("u_projView", camera.combined);
            portalShader.setUniformf("u_fxTime", fxTime);
            // звичайне (не адитивне) змішування: на тлі світлого неба адитивний портал вигорає в білу пляму й губить колір
            gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            portalShader.setUniformf("u_open", 0.92f);
            for (int k = 0; k < world.hubPortal.length; k++) {
                float grow = k == hubChoice ? 1f + hubTransition * 1.5f : 1f;
                tmpMat.setToTranslation(world.hubPortal[k]).rotate(Vector3.Y, world.hubPortalRot[k]).scale(4.1f * grow, 4.1f * grow, 1f);
                portalShader.setUniformMatrix("u_world", tmpMat);
                portalShader.setUniformf("u_tint", PORTAL_TINTS[k][0], PORTAL_TINTS[k][1], PORTAL_TINTS[k][2]);
                quadMesh.render(portalShader, GL20.GL_TRIANGLES);
            }
            gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        }

        // ---- білборди: ореоли, маяки, снопи світла, іскри, частинки
        glow.begin(camera);
        for (int i = 0; i < crystals.size; i++) {
            Crystal c = crystals.get(i);
            if (c.collected) continue;
            float flicker = 0.85f + 0.15f * MathUtils.sin(time * 3f + c.phase);
            glow.add(c.pos.x, c.pos.y, c.pos.z, 2.8f * flicker, c.color.r, c.color.g, c.color.b, 0.6f);
            if (c.beacon > 0f) {
                // маяк видно через увесь світ: стовп світла заввишки понад сто метрів
                float a = Math.min(1f, c.beacon * 0.5f) * 0.6f;
                glow.addBeam(c.pos.x, c.pos.y + 130f, c.pos.z, 3.2f, 140f, c.color.r, c.color.g, c.color.b, a);
                glow.add(c.pos.x, c.pos.y, c.pos.z, 9f, c.color.r, c.color.g, c.color.b, a);
            }
        }
        // ліхтарі пробуджених країв
        float[] lan = world.lanterns.items;
        for (int i = 0; i < world.lanterns.size; i += 4) {
            int realm = (int) lan[i + 3];
            float lit = realmAwake[realm];
            if (lit < 0.02f || camera.position.dst2(lan[i], lan[i + 1], lan[i + 2]) > 320f * 320f) continue;
            float[] lc = LANTERN_COLORS[world.realms.get(realm).biome];
            float flick = 0.88f + 0.12f * MathUtils.sin(time * 6f + i * 1.7f);
            glow.add(lan[i], lan[i + 1], lan[i + 2], 1.25f * flick, lc[0], lc[1], lc[2], 0.9f * lit);
            glow.add(lan[i], lan[i + 1], lan[i + 2], 3.4f, lc[0], lc[1], lc[2], 0.22f * lit);
        }
        // загублені духи світяться й тягнуть угору тонкий промінь, а знайдені кружляють довкола гравця
        for (int i = 0; i < spiritFound.length; i++) {
            if (spiritFound[i]) {
                glow.add(companion[i].x, companion[i].y, companion[i].z, 0.34f, 0.62f, 0.94f, 1f, 0.95f);
                continue;
            }
            Vector3 sp = world.spirits.get(i);
            if (camera.position.dst2(sp) > 300f * 300f) continue;
            float pulse = 0.8f + 0.2f * MathUtils.sin(time * 2.4f + i);
            glow.add(sp.x, sp.y + 0.7f, sp.z, 1.5f * pulse, 0.55f, 0.90f, 1f, 0.6f);
            glow.addBeam(sp.x, sp.y + 7f, sp.z, 0.5f, 7f, 0.55f, 0.90f, 1f, 0.22f * pulse);
        }
        if (groveWeight > 0.05f) {
            float[] shafts = world.shafts.items;
            for (int i = 0; i < world.shafts.size; i += 3) {
                if (camera.position.dst2(shafts[i], shafts[i + 1], shafts[i + 2]) > 320f * 320f) continue;
                glow.addBeam(shafts[i], shafts[i + 1] + 34f, shafts[i + 2], 5f, 40f, 0.5f, 0.92f, 0.85f, 0.075f * groveWeight);
            }
        }
        Array<World.Spark> sparks = world.sparks;
        for (int i = 0; i < sparks.size; i++) {
            World.Spark s = sparks.get(i);
            if (s.taken || camera.position.dst2(s.pos) > 280f * 280f) continue;
            float tw = 0.75f + 0.25f * MathUtils.sin(time * 5f + s.phase);
            float bob = MathUtils.sin(time * 2f + s.phase) * 0.2f;
            glow.add(s.pos.x, s.pos.y + bob, s.pos.z, 0.55f * tw, 1f, 0.88f, 0.5f, 0.95f);
        }
        if (portalAnim > 0f) {
            glow.addBeam(portal.x, portal.y - 32f, portal.z, 2.2f, 36f, 1f, 0.9f, 0.65f, 0.35f * portalAnim);
            glow.addBeam(portal.x, portal.y + 150f, portal.z, 3.5f, 150f, 1f, 0.9f, 0.65f, 0.25f * portalAnim);
            glow.add(portal.x, portal.y, portal.z, PORTAL_RADIUS * 2.2f, 1f, 0.85f, 0.6f, 0.3f * portalAnim);
        }
        if (hub) {
            for (int k = 0; k < world.hubPortal.length; k++) {
                Vector3 hp = world.hubPortal[k];
                float[] tint = PORTAL_TINTS[k];
                glow.addBeam(hp.x, hp.y + 24f, hp.z, 1.2f, 20f, tint[0], tint[1], tint[2], 0.14f);
            }
        }
        if (land) {
            // маяки Великої землі: стовп світла видно здалеку; запалений — золотий, ще не знайдений — блакитний
            Array<Vector3> beacons = world.land.beacons;
            for (int i = 0; i < beacons.size; i++) {
                Vector3 b = beacons.get(i);
                boolean lit = beaconFound[i];
                float r = lit ? 1f : 0.55f, g = lit ? 0.86f : 0.85f, bl = lit ? 0.5f : 1f;
                glow.addBeam(b.x, b.y + 190f, b.z, 5f, 180f, r, g, bl, lit ? 0.3f : 0.42f);
                glow.add(b.x, b.y + 10.6f, b.z, 4.5f + 0.5f * MathUtils.sin(time * 3f + i), r, g, bl, 0.7f);
            }
            // ліхтарі на площах містечок
            Land map = world.land;
            for (int i = 0; i < map.towns.size; i++) {
                Land.Town town = map.towns.get(i);
                if (camera.position.dst2(town.x, town.y, town.z) > 520f * 520f) continue;
                for (int k = 0; k < 12; k += 3) {
                    float flick = 1f + 0.08f * MathUtils.sin(time * 6f + k + i);
                    glow.add(town.lamps[k], town.lamps[k + 1], town.lamps[k + 2], 1.2f * flick, 1f, 0.82f, 0.5f, 0.9f);
                    glow.add(town.lamps[k], town.lamps[k + 1], town.lamps[k + 2], 3.4f, 1f, 0.8f, 0.5f, 0.2f);
                }
            }
            // хатинки: ліхтар біля дверей і жар вогнища
            for (int i = 0; i < map.hutCount(); i++) {
                map.hutLamp(i, tmp);
                if (camera.position.dst2(tmp) > 450f * 450f) continue;
                glow.add(tmp.x, tmp.y, tmp.z, 1.1f, 1f, 0.82f, 0.5f, 0.85f);
                glow.add(tmp.x, tmp.y, tmp.z, 3f, 1f, 0.8f, 0.5f, 0.18f);
                if (map.hutFire(i, tmp)) {
                    float flick = 1f + 0.2f * MathUtils.sin(time * 9f + i) * MathUtils.sin(time * 5.3f);
                    glow.add(tmp.x, tmp.y, tmp.z, 1.5f * flick, 1f, 0.6f, 0.25f, 0.9f);
                    glow.add(tmp.x, tmp.y + 0.3f, tmp.z, 4.5f, 1f, 0.55f, 0.2f, 0.2f * flick);
                }
            }
            // кристали в печерах: м'яке світло довкола кожного грона та сяйво на дні провалля
            for (int i = 0; i < map.caves.size; i++) {
                Land.Cave cave = map.caves.get(i);
                if (camera.position.dst2(cave.x, cave.floorY, cave.z) > 420f * 420f) continue;
                for (int k = 0; k < cave.gems.size; k += 4) {
                    Color gem = Land.CAVE_GEMS[(int) cave.gems.get(k + 3)];
                    float pulse = 1f + 0.12f * MathUtils.sin(time * 1.7f + k);
                    glow.add(cave.gems.get(k), cave.gems.get(k + 1) + 1.6f, cave.gems.get(k + 2), 3.2f * pulse, gem.r, gem.g, gem.b, 0.5f);
                }
                glow.add(cave.x, cave.floorY + 4f, cave.z, 14f, 0.5f, 0.8f, 1f, 0.1f);
                // світло, що падає крізь провалля
                glow.addBeam(cave.x, cave.floorY + 14f, cave.z, 7f, 15f, 0.75f, 0.9f, 1f, 0.07f);
            }
        }
        // сяйво маски
        tmp.set(0f, 0.04f, 0.24f).mul(headNode.globalTransform).mul(playerInstance.transform);
        glow.add(tmp.x, tmp.y, tmp.z, 0.5f, 1f, 0.88f, 0.65f, 0.4f);
        if (dashFlash > 0f) {
            glow.add(playerCenter.x, playerCenter.y, playerCenter.z, 1.2f + 2.5f * dashFlash, 1f, 0.85f, 0.5f, dashFlash * 0.6f);
        }
        float speed = vel.len();
        tmp2.set(vel);
        if (speed > 0.01f) tmp2.scl(1f / speed);
        for (int i = 0; i < MAX_PARTICLES; i++) {
            if (pLife[i] <= 0f) continue;
            float k = pLife[i] / pMaxLife[i];
            byte kind = pKind[i];
            if (kind == K_STREAK) {
                glow.addStreak(pX[i], pY[i], pZ[i], tmp2.x, tmp2.y, tmp2.z, 0.8f + speed * 0.07f, pSize[i],
                    pR[i], pG[i], pB[i], 0.3f * MathUtils.sin(k * MathUtils.PI));
            } else if (kind == K_RISING) {
                glow.addStreak(pX[i], pY[i], pZ[i], 0f, 1f, 0f, 1.1f, pSize[i], pR[i], pG[i], pB[i], 0.5f * MathUtils.sin(k * MathUtils.PI));
            } else if (kind == K_DRIFT) {
                glow.add(pX[i], pY[i], pZ[i], pSize[i], pR[i], pG[i], pB[i], 0.8f * MathUtils.sin(k * MathUtils.PI));
            } else {
                glow.add(pX[i], pY[i], pZ[i], pSize[i] * (0.4f + 0.6f * k), pR[i], pG[i], pB[i], Math.min(1f, k * 1.6f));
            }
        }
        glow.end();

        gl.glDepthMask(true);
        gl.glDisable(GL20.GL_BLEND);
        gl.glDisable(GL20.GL_DEPTH_TEST);
    }

    // ================================================================== УТИЛІТИ

    private static void hsvToColor(float h, float s, float v, Color out) {
        float i = (float) Math.floor(h * 6f);
        float f = h * 6f - i;
        float p = v * (1f - s);
        float q = v * (1f - f * s);
        float t = v * (1f - (1f - f) * s);
        switch (((int) i) % 6) {
            case 0: out.set(v, t, p, 1f); break;
            case 1: out.set(q, v, p, 1f); break;
            case 2: out.set(p, v, t, 1f); break;
            case 3: out.set(p, q, v, 1f); break;
            case 4: out.set(t, p, v, 1f); break;
            default: out.set(v, p, q, 1f); break;
        }
    }
}
