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
    private static final int SAVE_VERSION = 4;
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
    private Label crystalLabel, sparkLabel, messageLabel, energyLabel, timerLabel, bannerLabel;
    private boolean flyHeld, flyJustPressed, pulseRequested;
    private boolean keyFlyWasDown;
    private float messageTimer, bannerTimer;
    private int shownCollected = -1, shownSparks = -1, shownLevel = -1, shownSeconds = -1;

    // ------------------------------------------------------------------ тимчасові об'єкти
    private final Vector3 tmp = new Vector3();
    private final Vector3 tmp2 = new Vector3();
    private final Matrix4 tmpMat = new Matrix4();
    private final Random fxRandom = new Random();

    public AetherisGame() {
        this(null);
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
        resetGame(false);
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
            updateParticles(dt);
            saveTimer -= dt;
            if (saveDirty && saveTimer <= 0f && state == State.PLAYING) saveRun();
        } else {
            flyJustPressed = false;
            pulseRequested = false;
        }
        updateAtmosphere(paused ? 0f : dt);
        updateCamera(paused ? 0f : dt);
        updateHud(dt);
        sfx.update(dt, paused ? 0f : MathUtils.clamp(vel.len() / 34f, 0f, 1f), !grounded && !paused);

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
        for (Disposable d : disposables) d.dispose();
        disposables.clear();
    }

    // ================================================================== НОВА ГРА / ЗБЕРЕЖЕННЯ

    /** @param fresh true — почати з нуля (старий прогрес стирається); false — спробувати продовжити збережену гру. */
    private void resetGame(boolean fresh) {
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
        shownCollected = shownSparks = shownLevel = shownSeconds = -1;
        portalOpen = false;
        portalAnim = 0f;
        pulseActive = false;
        pulseCooldown = 0f;
        energy = 60f;
        pos.set(world.spawn);
        lastSafe.set(world.spawn);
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
        state = State.PLAYING;
        stateTime = 0f;
        whiteFade = 1f;
        flightHintShown = skimHintShown = climbHintShown = false;
        currentRealm = -1;
        atmReady = false;

        boolean restored = !fresh && loadRun();
        if (fresh) clearRun();
        camTarget.set(pos.x, pos.y + 1.5f, pos.z);
        showMessage(restored ? Text.WELCOME_BACK.get() : Text.INTRO.get(), restored ? 4f : 9f);
    }

    private void saveRun() {
        StringBuilder bits = new StringBuilder(world.sparks.size);
        for (World.Spark spark : world.sparks) bits.append(spark.taken ? '1' : '0');
        int mask = 0;
        for (int i = 0; i < crystals.size; i++) if (crystals.get(i).collected) mask |= 1 << i;
        prefs.putInteger("run_v", SAVE_VERSION);
        prefs.putFloat("run_time", playTime);
        prefs.putInteger("run_crystals", mask);
        prefs.putString("run_sparks", bits.toString());
        prefs.putInteger("run_rings", ringsPassed);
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

    protected void debugNewRun() {
        resetGame(true);
    }

    protected void debugLanguage(boolean ukrainian) {
        Text.lang = ukrainian && cyrillicAvailable ? Text.Lang.UK : Text.Lang.EN;
        applyLanguage();
        menu.rebuild();
        showMessage(Text.INTRO.get(), 9f);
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
            + " rings " + world.rings.size + " puffs " + world.puffs.size;
    }

    protected void debugCamera(float yawRad, float pitchRad) {
        camYaw = yawRad;
        camPitch = pitchRad;
        lastDragTime = time;
    }

    private float maxEnergy() {
        return BASE_ENERGY + cloakLevel * ENERGY_PER_LEVEL;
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
                } else if (energy >= DASH_COST) {
                    energy -= DASH_COST;
                    vel.y = DASH_VELOCITY;
                    if (gliding) {
                        boostVy = 14f;
                        glideSpeed = Math.min(GLIDE_MAX, glideSpeed + 5f);
                    }
                    dashFlash = 1f;
                    burst(pos.x, pos.y + 0.6f, pos.z, 26, 6f, 0.4f, 1f, 0.85f, 0.5f, 0.8f);
                    sfx.whoosh(0.6f, 1f);
                } else {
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

            if (gliding) {
                // ---- модель ширяння: пікірування перетворює висоту на швидкість, кабрування — навпаки
                yaw -= ix * 1.9f * dt;
                bank += (ix - bank) * Math.min(1f, 5f * dt);
                float targetPitch = iy > 0f ? iy * 0.78f : iy * 0.5f;
                glidePitch += (targetPitch - glidePitch) * Math.min(1f, 3.5f * dt);
                float sinPitch = MathUtils.sin(glidePitch);
                glideSpeed += (13f * sinPitch - 0.35f * (glideSpeed - GLIDE_CRUISE)) * dt;
                glideSpeed = MathUtils.clamp(glideSpeed, 4f, GLIDE_MAX);
                // повільне зниження 0,7 м/с (спершу було 1,6): на крейсерській швидкості плащ несе ~18 м уперед на метр висоти
                float sink = 0.7f + Math.max(0f, 9f - glideSpeed) * 0.45f; // на малій швидкості плащ "звалюється"
                if (inUpdraft) boostVy += (15f - boostVy) * Math.min(1f, 3f * dt);
                else if (boostVy > 0f) boostVy = Math.max(0f, boostVy - 11f * dt);
                else boostVy = Math.min(0f, boostVy + 6f * dt);
                if (inStorm) {
                    boostVy = Math.max(-9f, boostVy - 16f * dt);
                    glideSpeed = Math.max(5f, glideSpeed - 7f * dt);
                }
                float horizontal = glideSpeed * MathUtils.cos(glidePitch);
                vel.set(MathUtils.sin(yaw) * horizontal, -glideSpeed * sinPitch - sink + boostVy, MathUtils.cos(yaw) * horizontal);

                // ---- ширяння над самою землею: плащ тримає на повітряній подушці, поки є енергія
                if (iy <= 0.25f && energy > 0f) {
                    float below = pos.y - groundHeight(pos.x, pos.z, pos.y + 0.5f);
                    if (below < 2.4f) {
                        vel.y = Math.max(vel.y, (1.5f - below) * 5f);
                        energy = Math.max(0f, energy - 3f * dt);
                        skimming = true;
                    }
                }
            } else {
                // ---- рух по землі та звичайне падіння
                bank += (0f - bank) * Math.min(1f, 5f * dt);
                float maxSpeed = grounded ? RUN_SPEED : AIR_SPEED;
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
        if (pulseRequested && pulseCooldown <= 0f) startPulse();
        pulseRequested = false;
    }

    /** Лазіння по камені / колоні / стовбуру: тримай джойстик у бік перешкоди; ПОЛІТ — відштовхнутися. */
    private void updateClimb(float dt, float wishX, float wishZ, boolean jumpPressed) {
        float[] c = world.colliders.items;
        int o = climbIndex * 5;
        float cx = c[o], cz = c[o + 1], r = c[o + 2], top = c[o + 4];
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
        pos.y += CLIMB_SPEED * dt;
        vel.set(0f, CLIMB_SPEED, 0f);
        yaw = MathUtils.lerpAngle(yaw, MathUtils.atan2(-nx, -nz), Math.min(1f, 12f * dt));
        grounded = false;
        if (pos.y >= top) {
            // вилізли: крок на верхівку
            float inner = Math.max(r * 0.5f, r - 0.8f);
            pos.set(cx + nx * inner, top, cz + nz * inner);
            vel.setZero();
            climbIndex = -1;
            grounded = (world.colliderFlags.get((o) / 5) & World.C_STAND) != 0;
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
        if (stateTime > 2.5f && Gdx.input.justTouched()) resetGame(true);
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
            atmTarget.addScaled(Atmosphere.forBiome(realm.biome), w);
            if (realm.biome == Island.GROVE) groveWeight = w;
        }
        if (open > 0f) atmTarget.addScaled(Atmosphere.OPEN, open / norm);
        if (!atmReady) {
            atm.set(atmTarget);
            atmReady = true;
        } else {
            atm.lerp(atmTarget, Math.min(1f, 1.8f * dt));
        }
        ambientBiome = bestWeight > 0.5f ? world.realms.get(best).biome : -1;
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
        if (playing) whiteFade = Math.max(inCloud ? 0.12f : 0f, whiteFade - dt * 0.9f);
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
            ambientSpawnAcc += dt * (ambientBiome == Island.GROVE ? 22f : 12f);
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
                clearRun();
                showMessage(Text.WIN.get(Records.formatTime(playTime), sparksCollected, world.sparks.size, ringsPassed), 600f);
            }
        }

        // ---- плащ: перерахунок вершин щокадру
        cape.update(time, MathUtils.clamp(speed / 18f, 0f, 1f), capeOpen, wind, capeLateral);
        animateCharacter(dt);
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

    /**
     * Процедурна анімація: біг (махи рук і ніг, підстрибування кроку), спокій (дихання, поворот голови),
     * стрибок/падіння (руки вгору, ноги підібгані), політ (руки розведені, ноги витягнуті) і лазіння
     * (руки по черзі тягнуться вгору). Стани плавно змішуються вагами.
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

        // фаза кроку росте з пройденою відстанню — ноги не "ковзають"
        float prevPhase = stridePhase;
        stridePhase += (climbing ? 6.5f * dt : hs * dt * 1.55f * (grounded ? 1f : 0.3f));
        if (grounded && runWeight > 0.5f
            && (int) Math.floor(stridePhase / MathUtils.PI) != (int) Math.floor(prevPhase / MathUtils.PI)) {
            burst(pos.x, pos.y + 0.05f, pos.z, 2, 1.2f, 0.16f, 1f, 0.95f, 0.88f, 0.35f); // пил з-під ніг
        }
        float swing = MathUtils.sin(stridePhase);
        float flutter = MathUtils.sin(time * 9f) * 3f * glide;
        float breathe = MathUtils.sin(idleTime * 1.8f);

        // ---- ноги
        float legRun = swing * 38f * (runWeight + 0.6f * climbWeight);
        float legAir = airWeight * (vel.y > 0f ? 1f : 0.6f);
        float legGlide = 16f * glide;
        legL.rotation.setEulerAngles(0f, -legRun - 34f * legAir + legGlide + flutter - 12f * climbWeight, 0f);
        legR.rotation.setEulerAngles(0f, legRun + 22f * legAir + legGlide - flutter - 12f * climbWeight, 0f);

        // ---- руки: у бігу в протифазі з ногами, у стрибку вгору й убік, у польоті розведені, у лазінні — вгору по черзі
        float armRun = swing * 46f * runWeight;
        float spread = 8f * idle + 12f * runWeight + 50f * airWeight + 82f * glide + 10f * climbWeight;
        float armAir = -30f * airWeight * (vel.y > 0f ? 1f : -0.4f);
        float reachL = (-140f + swing * 26f) * climbWeight;
        float reachR = (-140f - swing * 26f) * climbWeight;
        armL.rotation.setEulerAngles(0f, armRun + armAir + breathe * 2f * idle + reachL, -spread - flutter);
        armR.rotation.setEulerAngles(0f, -armRun + armAir + breathe * 2f * idle + reachR, spread - flutter);

        // ---- голова: роззирається у спокої, у польоті дивиться вперед, у віражі — в бік повороту
        float headYaw = MathUtils.sin(idleTime * 0.55f) * 22f * idle - bank * 25f * glide;
        float headPitch = -42f * glide - 8f * glidePitch * glide + 6f * runWeight
            + 10f * airWeight * (vel.y < 0f ? 1f : -1f) - 24f * climbWeight;
        headNode.rotation.setEulerAngles(headYaw, headPitch, 0f);
        headNode.translation.set(0f, 1.42f + breathe * 0.012f * idle, 0f);
        playerInstance.calculateTransforms();

        // ---- тіло: підстрибування кроку, нахил у біг і політ, крен у віражі, пружинка приземлення
        float bob = Math.abs(MathUtils.cos(stridePhase)) * 0.07f * runWeight + breathe * 0.01f * idle;
        float lean = glide * (52f + glidePitch * 35f) + 9f * runWeight - 6f * airWeight + 6f * climbWeight;
        float squash = landSquash * landSquash;
        playerInstance.transform.setToTranslation(pos.x, pos.y + bob, pos.z)
            .rotateRad(Vector3.Y, yaw)
            .scale(1f + 0.14f * squash, 1f - 0.22f * squash, 1f + 0.14f * squash)
            .translate(0f, 0.9f, 0f)
            .rotate(Vector3.X, lean)
            .rotate(Vector3.Z, bank * 38f * glide - swing * 3f * runWeight + swing * 4f * climbWeight)
            .translate(0f, -0.9f, 0f);
    }

    private void passRing(World.Ring ring) {
        ring.cooldown = 6f;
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
            checkRecords();
        } else {
            showMessage(Text.CRYSTAL_FOUND.get(collected, crystals.size), 2.5f);
        }
        saveRun();
    }

    /** Фіксує час у таблиці рекордів у мить, коли зібрано всі кристали, всі іскри або все разом. */
    private void checkRecords() {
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
        pulseCooldown = PULSE_COOLDOWN;
        pulseOrigin.set(playerCenter);
        sfx.chime(0, 0.5f);
        sfx.whoosh(0.3f, 0.7f);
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
                menu.hide();
                resetGame(true);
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
        shownCollected = shownSparks = shownLevel = -1;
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
        float fullWidth = stage.getWidth() * 0.2f * (max / BASE_ENERGY) * 0.6f + stage.getWidth() * 0.08f;
        energyBack.setWidth(fullWidth);
        energyFill.setWidth(fullWidth * charge);
        energyFill.setColor(
            MathUtils.lerp(0.30f, 1f, charge),
            MathUtils.lerp(0.72f, 0.86f, charge),
            MathUtils.lerp(1f, 0.45f, charge),
            0.9f);

        if (shownCollected != collected) {
            shownCollected = collected;
            crystalLabel.setText(Text.CRYSTALS.get(collected, crystals.size));
        }
        if (shownSparks != sparksCollected) {
            shownSparks = sparksCollected;
            sparkLabel.setText(Text.SPARKS.get(sparksCollected, world.sparks.size));
        }
        if (shownLevel != cloakLevel) {
            shownLevel = cloakLevel;
            energyLabel.setText(Text.CLOAK_LEVEL.get(cloakLevel + 1));
        }
        int seconds = (int) playTime;
        if (shownSeconds != seconds) {
            shownSeconds = seconds;
            timerLabel.setText(Records.formatTime(playTime));
        }

        boolean canDash = !grounded && energy >= DASH_COST;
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

        // персонаж і кристали — моделі ModelBuilder через стандартний ModelBatch
        modelBatch.begin(camera);
        for (int i = 0; i < crystals.size; i++) {
            Crystal c = crystals.get(i);
            if (!c.collected && camera.frustum.sphereInFrustum(c.pos, 2f)) modelBatch.render(c.instance, environment);
        }
        modelBatch.render(playerInstance, environment);
        modelBatch.end();

        drawCape(gl);
        drawClouds(gl);
        drawEffects(gl);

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
        }
        gl.glDisable(GL20.GL_CULL_FACE);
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
            quadMesh.render(portalShader, GL20.GL_TRIANGLES);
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
