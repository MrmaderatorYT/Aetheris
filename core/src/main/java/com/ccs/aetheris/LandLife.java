package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.LongArray;
import com.badlogic.gdx.utils.LongMap;

import java.util.Random;

/**
 * Життя Великої землі: мешканці містечок, отари на пасовиськах і крила вітряків.
 * Мешканці ходять між площею, дверима будинків, млином і полями, а помітивши гравця — зупиняються,
 * обертаються до нього й підстрибують на знак привітання. Отари пасуться на рівнинах (виникають із хешу
 * координат, як дерева) і розбігаються, якщо підійти надто близько. Уся геометрія будується щокадру
 * в один динамічний меш і малюється шейдером істот.
 */
final class LandLife implements Disposable {
    private static final int STRIDE = 4, MAX_VERTICES = 15000;
    private static final int MAX_VILLAGERS = 14;
    private static final float HERD_CELL = 600f;
    private static final float LIGHT_X = 0.55f, LIGHT_Z = 0.83f;

    private static final float[][] ROBES = {
        {0.80f, 0.36f, 0.32f}, {0.30f, 0.52f, 0.70f}, {0.92f, 0.76f, 0.40f},
        {0.44f, 0.64f, 0.44f}, {0.70f, 0.52f, 0.78f}, {0.90f, 0.88f, 0.82f}};
    private static final float[][] COATS = {{0.97f, 0.95f, 0.89f}, {0.86f, 0.80f, 0.72f}, {0.50f, 0.42f, 0.40f}};

    private static final class Herd {
        float cx, cz;
        int count;
        float[] x, y, z, tx, tz, yaw, wait, flee, phase, scale, graze;
        int[] coat;
    }

    private final Land land;
    private final long seed;
    private final Random random;
    private final Mesh mesh;
    private final float[] vertices = new float[MAX_VERTICES * STRIDE];
    private int vertexCount;
    private final Vector3 t = new Vector3();

    // ---- мешканці містечка, біля якого зараз гравець
    private int town = -1, villagers;
    private final float[] vx = new float[MAX_VILLAGERS], vy = new float[MAX_VILLAGERS], vz = new float[MAX_VILLAGERS];
    private final float[] tx = new float[MAX_VILLAGERS], tz = new float[MAX_VILLAGERS], wait = new float[MAX_VILLAGERS];
    private final float[] yaw = new float[MAX_VILLAGERS], speed = new float[MAX_VILLAGERS], hop = new float[MAX_VILLAGERS];
    private final float[] phase = new float[MAX_VILLAGERS], scale = new float[MAX_VILLAGERS], greetCool = new float[MAX_VILLAGERS];
    private final int[] robe = new int[MAX_VILLAGERS], hat = new int[MAX_VILLAGERS];
    private final boolean[] atPlaza = new boolean[MAX_VILLAGERS];
    private boolean greeted;

    // ---- господарі самотніх хатинок: походжають перед дверима
    private final float[] hermitHop, hermitCool;
    private float clock;

    // ---- отари
    private final LongMap<Herd> herds = new LongMap<Herd>();
    private final LongArray removeKeys = new LongArray();
    private float herdTimer;

    LandLife(Land land, long seed) {
        this.land = land;
        this.seed = seed;
        random = new Random(seed);
        mesh = new Mesh(false, MAX_VERTICES, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked());
        hermitHop = new float[land.hutCount()];
        hermitCool = new float[land.hutCount()];
    }

    /** Містечко, мешканці якого зараз "живі" (найближче в межах пів кілометра), або -1. */
    int activeTown() {
        return town;
    }

    /** true один раз після того, як хтось із мешканців привітався з гравцем. */
    boolean consumeGreeting() {
        boolean result = greeted;
        greeted = false;
        return result;
    }

    /** Центр найближчої до точки отари (для перевірки збірки); false, якщо отар поблизу немає. */
    boolean nearestHerd(Vector3 point, Vector3 out) {
        float best = Float.MAX_VALUE;
        for (Herd h : herds.values()) {
            if (h.count == 0) continue;
            float d = (h.cx - point.x) * (h.cx - point.x) + (h.cz - point.z) * (h.cz - point.z);
            if (d < best) {
                best = d;
                out.set(h.cx, land.height(h.cx, h.cz), h.cz);
            }
        }
        return best != Float.MAX_VALUE;
    }

    /** Забуває все (коли гравець покидає землю). */
    void reset() {
        town = -1;
        villagers = 0;
        herds.clear();
        herdTimer = 0f;
    }

    // ================================================================== ОНОВЛЕННЯ

    /** call = true в кадр, коли гравець подав "Крик": мешканці поблизу відгукуються. */
    void update(float dt, Vector3 player, boolean call) {
        int nearest = -1;
        float best = 520f * 520f;
        for (int i = 0; i < land.towns.size; i++) {
            Land.Town tn = land.towns.get(i);
            float d = (tn.x - player.x) * (tn.x - player.x) + (tn.z - player.z) * (tn.z - player.z);
            if (d < best) {
                best = d;
                nearest = i;
            }
        }
        if (nearest != town) {
            town = nearest;
            villagers = 0;
            if (town >= 0) populate(land.towns.get(town));
        }
        if (town >= 0) updateVillagers(land.towns.get(town), dt, player, call);

        clock += dt;
        for (int i = 0; i < hermitHop.length; i++) {
            if (hermitHop[i] > 0f) hermitHop[i] -= dt;
            if (hermitCool[i] > 0f) hermitCool[i] -= dt;
            int o = i * 7;
            float hx = land.huts.get(o), hz = land.huts.get(o + 2);
            float d2 = (hx - player.x) * (hx - player.x) + (hz - player.z) * (hz - player.z);
            if (d2 > 80f * 80f) continue;
            hermit(i, t);
            float px = player.x - t.x, pz = player.z - t.z;
            boolean close = px * px + pz * pz < 5.5f * 5.5f && Math.abs(player.y - t.y) < 3.5f;
            if ((close && hermitCool[i] <= 0f) || (call && d2 < 70f * 70f)) {
                hermitHop[i] = 0.9f;
                if (close) {
                    hermitCool[i] = 9f;
                    greeted = true;
                }
            }
        }

        herdTimer -= dt;
        if (herdTimer <= 0f) {
            herdTimer = 0.7f;
            refreshHerds(player);
        }
        for (Herd h : herds.values()) {
            if (h.count == 0) continue;
            float dx = h.cx - player.x, dz = h.cz - player.z;
            if (dx * dx + dz * dz < 320f * 320f) updateHerd(h, dt, player);
        }
    }

    private void populate(Land.Town tn) {
        Random r = new Random(seed * 31L + tn.index);
        villagers = Math.min(MAX_VILLAGERS, 7 + tn.houses / 3);
        for (int i = 0; i < villagers; i++) {
            atPlaza[i] = r.nextBoolean();
            // спершу ставимо в якусь точку маршруту, потім одразу обираємо наступну
            pickTarget(tn, i, r);
            vx[i] = tx[i];
            vz[i] = tz[i];
            vy[i] = groundY(tn, vx[i], vz[i]);
            pickTarget(tn, i, r);
            wait[i] = r.nextFloat() * 5f;
            yaw[i] = r.nextFloat() * MathUtils.PI2;
            scale[i] = r.nextFloat() < 0.22f ? 0.62f : 0.9f + r.nextFloat() * 0.2f;      // частина — діти
            speed[i] = (1.15f + r.nextFloat() * 0.6f) * (scale[i] < 0.7f ? 1.5f : 1f);
            hop[i] = 0f;
            greetCool[i] = 0f;
            phase[i] = r.nextFloat() * 6f;
            robe[i] = r.nextInt(ROBES.length);
            hat[i] = r.nextInt(3);
        }
    }

    private float groundY(Land.Town tn, float x, float z) {
        float dx = x - tn.x, dz = z - tn.z;
        return dx * dx + dz * dz < (tn.radius - 1f) * (tn.radius - 1f) ? tn.y : land.height(x, z);
    }

    /**
     * Маршрут завжди пролягає через площу: з площі — до дверей якогось будинку, до млина чи в поле за околицю,
     * звідти — назад на площу. Так пряма між двома точками йде вулицею, а не крізь будинки.
     */
    private void pickTarget(Land.Town tn, int i, Random r) {
        if (atPlaza[i]) {
            atPlaza[i] = false;
            float roll = r.nextFloat();
            if (roll < 0.7f && tn.houses > 0) {
                int h = r.nextInt(tn.houses);
                tx[i] = tn.hx[h] + tn.hfx[h] * (tn.hd[h] + 1.7f);
                tz[i] = tn.hz[h] + tn.hfz[h] * (tn.hd[h] + 1.7f);
            } else if (roll < 0.82f) {
                tx[i] = tn.millX + tn.millDirX * 5.5f + (r.nextFloat() - 0.5f) * 2f;
                tz[i] = tn.millZ + tn.millDirZ * 5.5f + (r.nextFloat() - 0.5f) * 2f;
            } else {
                float end = r.nextBoolean() ? 1f : -1f, side = (r.nextFloat() - 0.5f) * 5f;
                tx[i] = tn.x + tn.dirX * (tn.radius + 14f) * end - tn.dirZ * side;
                tz[i] = tn.z + tn.dirZ * (tn.radius + 14f) * end + tn.dirX * side;
            }
        } else {
            atPlaza[i] = true;
            float a = r.nextFloat() * MathUtils.PI2, d = 3.6f + r.nextFloat() * 2.4f;
            tx[i] = tn.x + MathUtils.cos(a) * d;
            tz[i] = tn.z + MathUtils.sin(a) * d;
        }
    }

    private void updateVillagers(Land.Town tn, float dt, Vector3 player, boolean call) {
        for (int i = 0; i < villagers; i++) {
            if (hop[i] > 0f) hop[i] -= dt;
            if (greetCool[i] > 0f) greetCool[i] -= dt;
            float px = player.x - vx[i], pz = player.z - vz[i];
            float playerDist2 = px * px + pz * pz;
            boolean close = playerDist2 < 5.5f * 5.5f && Math.abs(player.y - vy[i]) < 3.5f;
            if (call && playerDist2 < 70f * 70f) {
                // на "Крик" відгукуються всі, хто поблизу
                hop[i] = 0.5f + random.nextFloat() * 0.5f;
                wait[i] = Math.max(wait[i], 1.6f);
                yaw[i] = MathUtils.atan2(px, pz);
            }
            if (close) {
                yaw[i] = MathUtils.lerpAngle(yaw[i], MathUtils.atan2(px, pz), Math.min(1f, 8f * dt));
                if (greetCool[i] <= 0f) {
                    greetCool[i] = 9f;
                    hop[i] = 0.9f;
                    greeted = true;
                }
                continue;
            }
            if (wait[i] > 0f) {
                wait[i] -= dt;
                continue;
            }
            float dx = tx[i] - vx[i], dz = tz[i] - vz[i];
            float dist = (float) Math.sqrt(dx * dx + dz * dz);
            if (dist < 0.35f) {
                wait[i] = 1.5f + random.nextFloat() * (atPlaza[i] ? 9f : 5f);
                pickTarget(tn, i, random);
                continue;
            }
            float move = Math.min(dist, speed[i] * dt);
            vx[i] += dx / dist * move;
            vz[i] += dz / dist * move;
            vy[i] = groundY(tn, vx[i], vz[i]);
            yaw[i] = MathUtils.lerpAngle(yaw[i], MathUtils.atan2(dx, dz), Math.min(1f, 7f * dt));
            phase[i] += dt * speed[i] * 5.5f;
        }
    }

    /** Де зараз господар хатинки: ходить туди-сюди перед дверима, на кінцях зупиняється. Результат — у out. */
    private float hermit(int i, Vector3 out) {
        int o = i * 7;
        float fx = land.huts.get(o + 3), fz = land.huts.get(o + 4);
        float a = clock * 0.22f + i * 1.9f, s = MathUtils.sin(a);
        float x = land.huts.get(o) + fx * 4.4f - fz * 2.6f * s, z = land.huts.get(o + 2) + fz * 4.4f + fx * 2.6f * s;
        out.set(x, Math.max(land.height(x, z), land.huts.get(o + 5) != 0f ? land.huts.get(o + 1) : -1e9f), z);
        float c = MathUtils.cos(a);
        // посередині шляху дивиться, куди йде; на кінцях — у бік від хатинки
        return Math.abs(c) > 0.3f ? MathUtils.atan2(-fz * c, fx * c) : MathUtils.atan2(fx, fz);
    }

    private static long key(int i, int j) {
        return ((long) i << 32) ^ (j & 0xffffffffL);
    }

    /** Отари існують лише в дев'яти клітинках довкола гравця; далі вони зникають і з'являться ті самі, коли він повернеться. */
    private void refreshHerds(Vector3 player) {
        int ci = (int) Math.floor((player.x - land.cx) / HERD_CELL), cj = (int) Math.floor((player.z - land.cz) / HERD_CELL);
        removeKeys.clear();
        for (LongMap.Entry<Herd> e : herds) {
            if (Math.abs((int) (e.key >> 32) - ci) > 2 || Math.abs((int) e.key - cj) > 2) removeKeys.add(e.key);
        }
        for (int k = 0; k < removeKeys.size; k++) herds.remove(removeKeys.get(k));
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                long k = key(ci + a, cj + b);
                if (!herds.containsKey(k)) herds.put(k, createHerd(ci + a, cj + b));
            }
        }
    }

    private Herd createHerd(int i, int j) {
        Herd h = new Herd();
        Random r = new Random(seed ^ (key(i, j) * 0x9E3779B97F4A7C15L));
        if (r.nextFloat() < 0.3f) return h;
        boolean found = false;
        for (int attempt = 0; attempt < 4 && !found; attempt++) {
            h.cx = land.cx + (i + 0.15f + 0.7f * r.nextFloat()) * HERD_CELL;
            h.cz = land.cz + (j + 0.15f + 0.7f * r.nextFloat()) * HERD_CELL;
            found = land.pasture(h.cx, h.cz);
        }
        if (!found) return h;
        int n = 5 + r.nextInt(4);
        h.count = n;
        h.x = new float[n];
        h.y = new float[n];
        h.z = new float[n];
        h.tx = new float[n];
        h.tz = new float[n];
        h.yaw = new float[n];
        h.wait = new float[n];
        h.flee = new float[n];
        h.phase = new float[n];
        h.scale = new float[n];
        h.graze = new float[n];
        h.coat = new int[n];
        for (int k = 0; k < n; k++) {
            float a = r.nextFloat() * MathUtils.PI2, d = 2f + r.nextFloat() * 12f;
            h.x[k] = h.tx[k] = h.cx + MathUtils.cos(a) * d;
            h.z[k] = h.tz[k] = h.cz + MathUtils.sin(a) * d;
            h.y[k] = land.height(h.x[k], h.z[k]);
            h.yaw[k] = r.nextFloat() * MathUtils.PI2;
            h.wait[k] = r.nextFloat() * 6f;
            h.scale[k] = r.nextFloat() < 0.25f ? 0.6f : 0.92f + r.nextFloat() * 0.2f;   // ягнята
            h.coat[k] = r.nextFloat() < 0.16f ? 2 : r.nextInt(2);
            h.graze[k] = 1f;
            h.phase[k] = r.nextFloat() * 6f;
        }
        return h;
    }

    private void updateHerd(Herd h, float dt, Vector3 player) {
        for (int k = 0; k < h.count; k++) {
            float dx = h.x[k] - player.x, dz = h.z[k] - player.z;
            float d2 = dx * dx + dz * dz;
            if (d2 < 12f * 12f && Math.abs(player.y - h.y[k]) < 7f && h.flee[k] <= 0.4f) {
                // гравець надто близько — тікаємо від нього, кожна тварина трохи у свій бік
                float d = (float) Math.sqrt(d2) + 0.001f;
                float a = MathUtils.atan2(dz / d, dx / d) + (random.nextFloat() - 0.5f) * 1.1f;
                h.tx[k] = h.x[k] + MathUtils.cos(a) * 30f;
                h.tz[k] = h.z[k] + MathUtils.sin(a) * 30f;
                h.flee[k] = 1.8f + random.nextFloat() * 1.2f;
                h.wait[k] = 0f;
            }
            float pace;
            if (h.flee[k] > 0f) {
                h.flee[k] -= dt;
                pace = 6.5f;
                if (h.flee[k] <= 0f) {
                    h.wait[k] = 1f + random.nextFloat() * 2f;
                    h.tx[k] = h.x[k];
                    h.tz[k] = h.z[k];
                }
            } else if (h.wait[k] > 0f) {
                h.wait[k] -= dt;
                h.graze[k] += (1f - h.graze[k]) * Math.min(1f, 3f * dt);
                if (h.wait[k] <= 0f) {
                    float a = random.nextFloat() * MathUtils.PI2, d = random.nextFloat() * 16f;
                    h.tx[k] = h.cx + MathUtils.cos(a) * d;
                    h.tz[k] = h.cz + MathUtils.sin(a) * d;
                }
                continue;
            } else {
                pace = 1.0f;
            }
            h.graze[k] += (0f - h.graze[k]) * Math.min(1f, 5f * dt);
            float mx = h.tx[k] - h.x[k], mz = h.tz[k] - h.z[k];
            float dist = (float) Math.sqrt(mx * mx + mz * mz);
            if (dist < 0.4f) {
                if (h.flee[k] <= 0f) h.wait[k] = 2f + random.nextFloat() * 8f;
                continue;
            }
            float move = Math.min(dist, pace * h.scale[k] * dt);
            h.x[k] += mx / dist * move;
            h.z[k] += mz / dist * move;
            h.y[k] = land.height(h.x[k], h.z[k]);
            h.yaw[k] = MathUtils.lerpAngle(h.yaw[k], MathUtils.atan2(mx, mz), Math.min(1f, 6f * dt));
            h.phase[k] += dt * pace * 5f;
        }
    }

    // ================================================================== МАЛЮВАННЯ

    /** Будує геометрію видимих мешканців, тварин і крил млинів та малює її. Стан GL виставляє викликач. */
    void draw(ShaderProgram shader, Camera camera, float time) {
        vertexCount = 0;
        for (int i = 0; i < land.towns.size; i++) {
            Land.Town tn = land.towns.get(i);
            if (camera.position.dst2(tn.millX, tn.y + 8f, tn.millZ) > 1900f * 1900f) continue;
            t.set(tn.millX, tn.y + 8.6f, tn.millZ);
            if (camera.frustum.sphereInFrustum(t, 9f)) mill(tn, time);
        }
        for (int i = 0; i < villagers; i++) {
            t.set(vx[i], vy[i] + 1f, vz[i]);
            if (camera.position.dst2(t) > 420f * 420f || !camera.frustum.sphereInFrustum(t, 1.6f)) continue;
            float jump = hop[i] > 0f ? Math.abs(MathUtils.sin(hop[i] * 10.5f)) * 0.42f : 0f;
            float bob = wait[i] > 0f ? 0f : Math.abs(MathUtils.sin(phase[i])) * 0.07f;
            villager(vx[i], vy[i] + jump + bob, vz[i], yaw[i], scale[i], ROBES[robe[i]], hat[i]);
        }
        for (int i = 0; i < hermitHop.length; i++) {
            int o = i * 7;
            if (camera.position.dst2(land.huts.get(o), land.huts.get(o + 1), land.huts.get(o + 2)) > 260f * 260f) continue;
            float yawNow = hermit(i, t);
            float hx = t.x, hy = t.y, hz = t.z;
            t.y += 1f;
            if (!camera.frustum.sphereInFrustum(t, 1.6f)) continue;
            boolean walking = Math.abs(MathUtils.cos(clock * 0.22f + i * 1.9f)) > 0.3f;
            float jump = hermitHop[i] > 0f ? Math.abs(MathUtils.sin(hermitHop[i] * 10.5f)) * 0.42f : 0f;
            float bob = walking ? Math.abs(MathUtils.sin(clock * 6f + i)) * 0.07f : 0f;
            if (hermitHop[i] > 0f) yawNow = MathUtils.atan2(camera.position.x - hx, camera.position.z - hz);
            villager(hx, hy + jump + bob, hz, yawNow, 0.98f, ROBES[(i * 5 + 2) % ROBES.length], i % 3);
        }
        for (Herd h : herds.values()) {
            for (int k = 0; k < h.count; k++) {
                t.set(h.x[k], h.y[k] + 0.8f, h.z[k]);
                if (camera.position.dst2(t) > 380f * 380f || !camera.frustum.sphereInFrustum(t, 1.8f)) continue;
                boolean moving = h.flee[k] > 0f || h.wait[k] <= 0f;
                animal(h.x[k], h.y[k], h.z[k], h.yaw[k], h.scale[k], COATS[h.coat[k]], moving ? h.phase[k] : 0f, moving, h.graze[k]);
            }
        }
        if (vertexCount == 0) return;
        mesh.setVertices(vertices, 0, vertexCount * STRIDE);
        mesh.render(shader, GL20.GL_TRIANGLES, 0, vertexCount);
    }

    private static float bits(float[] c, float shade) {
        return Color.toFloatBits(Math.min(1f, c[0] * shade), Math.min(1f, c[1] * shade), Math.min(1f, c[2] * shade), 0f);
    }

    private static float shadeOf(float nx, float nz) {
        return 0.82f + 0.14f * (nx * LIGHT_X + nz * LIGHT_Z);
    }

    private static final float[] SKIN = {0.98f, 0.90f, 0.78f}, STRAW = {0.93f, 0.80f, 0.44f}, DARK = {0.24f, 0.20f, 0.26f};
    private static final float[] SAIL = {0.95f, 0.92f, 0.84f}, SPAR = {0.42f, 0.28f, 0.22f}, HORN = {0.92f, 0.86f, 0.74f};

    /** Мешканець: мантія-конус, голова, світле обличчя спереду й капелюх (солом'яний бриль, гостра шапка або каптур). */
    private void villager(float x, float y, float z, float yaw, float s, float[] robe, int hat) {
        float fx = MathUtils.sin(yaw), fz = MathUtils.cos(yaw), rx = fz, rz = -fx;
        final int sides = 6;
        float r0 = 0.40f * s, r1 = 0.19f * s, top = y + 1.02f * s;
        for (int k = 0; k < sides; k++) {
            float a0 = k * MathUtils.PI2 / sides, a1 = (k + 1) * MathUtils.PI2 / sides, am = (a0 + a1) * 0.5f;
            float c0 = MathUtils.cos(a0), s0 = MathUtils.sin(a0), c1 = MathUtils.cos(a1), s1 = MathUtils.sin(a1);
            float color = bits(robe, shadeOf(MathUtils.cos(am), MathUtils.sin(am)));
            tri(x + c0 * r0, y, z + s0 * r0, x + c1 * r0, y, z + s1 * r0, x + c1 * r1, top, z + s1 * r1, color);
            tri(x + c0 * r0, y, z + s0 * r0, x + c1 * r1, top, z + s1 * r1, x + c0 * r1, top, z + s0 * r1, color);
        }
        // голова — октаедр
        float hy = y + 1.24f * s, hr = 0.23f * s;
        float[] head = hat == 2 ? robe : SKIN;
        for (int k = 0; k < 4; k++) {
            float a0 = k * MathUtils.HALF_PI + yaw + MathUtils.PI * 0.25f, a1 = a0 + MathUtils.HALF_PI, am = a0 + MathUtils.PI * 0.25f;
            // кут рахуємо від напрямку погляду: sin — уздовж X, cos — уздовж Z (як yaw)
            float x0 = x + MathUtils.sin(a0) * hr, z0 = z + MathUtils.cos(a0) * hr, x1 = x + MathUtils.sin(a1) * hr, z1 = z + MathUtils.cos(a1) * hr;
            float shade = shadeOf(MathUtils.sin(am), MathUtils.cos(am));
            tri(x0, hy, z0, x1, hy, z1, x, hy + hr * 1.15f, z, bits(head, shade * 1.04f));
            tri(x0, hy, z0, x1, hy, z1, x, hy - hr, z, bits(head, shade * 0.8f));
        }
        // обличчя: світла маска спереду (трохи світиться, як у гравця)
        float mx = x + fx * hr * 0.78f, mz = z + fz * hr * 0.78f, mw = hr * 0.62f;
        float mask = Color.toFloatBits(1f, 0.93f, 0.80f, hat == 2 ? 0.45f : 0.2f);
        tri(mx - rx * mw, hy + hr * 0.42f, mz - rz * mw, mx + rx * mw, hy + hr * 0.42f, mz + rz * mw, mx + fx * 0.02f, hy - hr * 0.5f, mz + fz * 0.02f, mask);
        float eye = Color.toFloatBits(0.10f, 0.08f, 0.16f, 0f), ew = hr * 0.16f;
        for (int side = -1; side <= 1; side += 2) {
            float ex = mx + rx * mw * 0.42f * side + fx * 0.015f, ez = mz + rz * mw * 0.42f * side + fz * 0.015f;
            tri(ex - rx * ew, hy + hr * 0.22f, ez - rz * ew, ex + rx * ew, hy + hr * 0.22f, ez + rz * ew, ex, hy + hr * 0.02f, ez, eye);
        }
        // капелюх
        float hatBase = hy + hr * 0.55f;
        float brim = (hat == 0 ? 0.46f : 0.27f) * s, crown = (hat == 0 ? 0.24f : 0.44f) * s;
        float[] hatColor = hat == 0 ? STRAW : robe;
        float tipX = x - (hat == 0 ? 0f : fx * 0.1f * s), tipZ = z - (hat == 0 ? 0f : fz * 0.1f * s);
        for (int k = 0; k < sides; k++) {
            float a0 = k * MathUtils.PI2 / sides, a1 = (k + 1) * MathUtils.PI2 / sides, am = (a0 + a1) * 0.5f;
            tri(x + MathUtils.cos(a0) * brim, hatBase, z + MathUtils.sin(a0) * brim, x + MathUtils.cos(a1) * brim, hatBase, z + MathUtils.sin(a1) * brim,
                tipX, hatBase + crown, tipZ, bits(hatColor, shadeOf(MathUtils.cos(am), MathUtils.sin(am)) * (hat == 0 ? 1.05f : 0.82f)));
        }
    }

    /** Тварина з отари: кудлатий тулуб, темна голова з ріжками, чотири ноги; пасучись, опускає голову. */
    private void animal(float x, float y, float z, float yaw, float s, float[] coat, float phase, boolean moving, float graze) {
        float fx = MathUtils.sin(yaw), fz = MathUtils.cos(yaw), rx = fz, rz = -fx;
        float lift = moving ? Math.abs(MathUtils.sin(phase)) * 0.05f * s : 0f;
        box(x, y + 0.80f * s + lift, z, fx, fz, 0.40f * s, 0.34f * s, 0.70f * s, coat, 1f, true);
        box(x - fx * 0.05f * s, y + 1.18f * s + lift, z - fz * 0.05f * s, fx, fz, 0.30f * s, 0.12f * s, 0.52f * s, coat, 1.05f, true);
        float headY = y + (1.02f - 0.62f * graze) * s + lift, headF = (0.92f - 0.06f * graze) * s;
        float hx = x + fx * headF, hz = z + fz * headF;
        box(hx, headY, hz, fx, fz, 0.17f * s, 0.18f * s, 0.24f * s, DARK, 1f, true);
        for (int side = -1; side <= 1; side += 2) {
            // ріжки
            float bx = hx + rx * 0.14f * s * side - fx * 0.08f * s, bz = hz + rz * 0.14f * s * side - fz * 0.08f * s;
            float horn = bits(HORN, 1f);
            tri(bx - fx * 0.06f * s, headY + 0.16f * s, bz - fz * 0.06f * s, bx + fx * 0.06f * s, headY + 0.16f * s, bz + fz * 0.06f * s,
                bx + rx * 0.14f * s * side - fx * 0.1f * s, headY + 0.42f * s, bz + rz * 0.14f * s * side - fz * 0.1f * s, horn);
            for (int end = -1; end <= 1; end += 2) {
                float swing = moving ? MathUtils.sin(phase + (side * end > 0 ? 0f : MathUtils.PI)) * 0.2f * s : 0f;
                float lx = x + rx * 0.26f * s * side + fx * (0.48f * s * end + swing), lz = z + rz * 0.26f * s * side + fz * (0.48f * s * end + swing);
                box(lx, y + 0.24f * s, lz, fx, fz, 0.07f * s, 0.25f * s, 0.07f * s, DARK, 1f, false);
            }
        }
    }

    /** Крила вітряка: чотири лопаті на осі, що стирчить із вежі в бік містечка. */
    private void mill(Land.Town tn, float time) {
        float hx = tn.millX + tn.millDirX * 3.0f, hy = tn.y + 8.6f, hz = tn.millZ + tn.millDirZ * 3.0f;
        float sx = -tn.millDirZ, sz = tn.millDirX;
        float angle = time * 0.8f + tn.index * 1.7f;
        box(tn.millX + tn.millDirX * 2.6f, hy, tn.millZ + tn.millDirZ * 2.6f, tn.millDirX, tn.millDirZ, 0.22f, 0.22f, 0.55f, SPAR, 1f, true);
        float sail = bits(SAIL, 1f), sailShade = bits(SAIL, 0.86f), spar = bits(SPAR, 1f);
        for (int k = 0; k < 4; k++) {
            float a = angle + k * MathUtils.HALF_PI, c = MathUtils.cos(a), s = MathUtils.sin(a);
            // уздовж лопаті — d, упоперек у площині крил — w
            float dx = sx * c, dy = s, dz = sz * c, wx = -sx * s, wy = c, wz = -sz * s;
            float x0 = hx + dx * 0.4f, y0 = hy + dy * 0.4f, z0 = hz + dz * 0.4f, x1 = hx + dx * 6.7f, y1 = hy + dy * 6.7f, z1 = hz + dz * 6.7f;
            tri(x0 - wx * 0.09f, y0 - wy * 0.09f, z0 - wz * 0.09f, x1 - wx * 0.09f, y1 - wy * 0.09f, z1 - wz * 0.09f, x1 + wx * 0.09f, y1 + wy * 0.09f, z1 + wz * 0.09f, spar);
            tri(x0 - wx * 0.09f, y0 - wy * 0.09f, z0 - wz * 0.09f, x1 + wx * 0.09f, y1 + wy * 0.09f, z1 + wz * 0.09f, x0 + wx * 0.09f, y0 + wy * 0.09f, z0 + wz * 0.09f, spar);
            float ax = hx + dx * 1.5f + wx * 0.12f, ay = hy + dy * 1.5f + wy * 0.12f, az = hz + dz * 1.5f + wz * 0.12f;
            float bx = hx + dx * 6.5f + wx * 0.12f, by = hy + dy * 6.5f + wy * 0.12f, bz = hz + dz * 6.5f + wz * 0.12f;
            tri(ax, ay, az, bx, by, bz, bx + wx * 1.25f, by + wy * 1.25f, bz + wz * 1.25f, k % 2 == 0 ? sail : sailShade);
            tri(ax, ay, az, bx + wx * 1.25f, by + wy * 1.25f, bz + wz * 1.25f, ax + wx * 1.25f, ay + wy * 1.25f, az + wz * 1.25f, k % 2 == 0 ? sail : sailShade);
        }
    }

    /** Блок, повернутий довкола вертикалі: (fx, fz) — напрямок "уперед" (півдовжина hl), hw — півширина, hh — піввисота. */
    private void box(float x, float y, float z, float fx, float fz, float hw, float hh, float hl, float[] c, float mul, boolean caps) {
        float rx = fz, rz = -fx;
        float x0 = x - rx * hw - fx * hl, z0 = z - rz * hw - fz * hl, x1 = x + rx * hw - fx * hl, z1 = z + rz * hw - fz * hl;
        float x2 = x + rx * hw + fx * hl, z2 = z + rz * hw + fz * hl, x3 = x - rx * hw + fx * hl, z3 = z - rz * hw + fz * hl;
        float lo = y - hh, hi = y + hh;
        float back = bits(c, shadeOf(-fx, -fz) * mul), right = bits(c, shadeOf(rx, rz) * mul);
        float front = bits(c, shadeOf(fx, fz) * mul), left = bits(c, shadeOf(-rx, -rz) * mul);
        quad(x0, lo, z0, x1, lo, z1, x1, hi, z1, x0, hi, z0, back);
        quad(x1, lo, z1, x2, lo, z2, x2, hi, z2, x1, hi, z1, right);
        quad(x2, lo, z2, x3, lo, z3, x3, hi, z3, x2, hi, z2, front);
        quad(x3, lo, z3, x0, lo, z0, x0, hi, z0, x3, hi, z3, left);
        if (!caps) return;
        quad(x0, hi, z0, x1, hi, z1, x2, hi, z2, x3, hi, z3, bits(c, 1.04f * mul));
        quad(x0, lo, z0, x1, lo, z1, x2, lo, z2, x3, lo, z3, bits(c, 0.6f * mul));
    }

    private void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                      float dx, float dy, float dz, float color) {
        tri(ax, ay, az, bx, by, bz, cx, cy, cz, color);
        tri(ax, ay, az, cx, cy, cz, dx, dy, dz, color);
    }

    private void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float color) {
        if (vertexCount + 3 > MAX_VERTICES) return;
        int o = vertexCount * STRIDE;
        vertices[o] = ax;
        vertices[o + 1] = ay;
        vertices[o + 2] = az;
        vertices[o + 3] = color;
        vertices[o + 4] = bx;
        vertices[o + 5] = by;
        vertices[o + 6] = bz;
        vertices[o + 7] = color;
        vertices[o + 8] = cx;
        vertices[o + 9] = cy;
        vertices[o + 10] = cz;
        vertices[o + 11] = color;
        vertexCount += 3;
    }

    @Override
    public void dispose() {
        mesh.dispose();
    }
}
