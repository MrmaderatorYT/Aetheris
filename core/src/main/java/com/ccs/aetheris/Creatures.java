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

import java.util.Random;

/**
 * Живе небо: зграї птахів, що кружляють над краями й прилаштовуються до гравця в польоті,
 * та світні небесні скати, які пливуть між краями — поруч із ними гравця несе їхній потік.
 * Геометрія будується на CPU щокадру (кілька сотень трикутників) і йде одним викликом малювання.
 */
public final class Creatures implements Disposable {
    private static final int BIRDS_PER_FLOCK = 9;
    private static final int RAYS_PER_POD = 3;
    private static final int STRIDE = 4; // pos(3) + packed color(1), альфа кольору = власне світіння
    private static final int MAX_VERTICES = 3000;

    private static final class Flock {
        float cx, cy, cz, radius, angularSpeed, phase, follow;
        final float[] x = new float[BIRDS_PER_FLOCK], y = new float[BIRDS_PER_FLOCK], z = new float[BIRDS_PER_FLOCK];
        final float[] dx = new float[BIRDS_PER_FLOCK], dy = new float[BIRDS_PER_FLOCK], dz = new float[BIRDS_PER_FLOCK];
        boolean placed;
    }

    private static final class Pod {
        float cx, cy, cz, radiusA, radiusB, speed, phase, yAmp, tilt;
        float color;
    }

    private final Flock[] flocks;
    private final Pod[] pods;
    /** Позиції та напрямки скатів після останнього update (для потоку й шлейфів). */
    public final int rayCount;
    public final float[] rayX, rayY, rayZ, rayDX, rayDY, rayDZ;
    private final float[] raySpeed;

    private final Mesh mesh;
    private final float[] vertices = new float[MAX_VERTICES * STRIDE];
    private int vertexCount;
    private final Vector3 f = new Vector3(), r = new Vector3(), u = new Vector3(), t = new Vector3();
    private final float birdColor = Color.toFloatBits(0.96f, 0.96f, 1f, 0f);
    private final float birdShade = Color.toFloatBits(0.74f, 0.76f, 0.88f, 0f);

    public Creatures(World world, long seed) {
        Random rng = new Random(seed);
        // зграї: дві над домом, по одній над кожним іншим краєм, дві мандрівні між краями
        flocks = new Flock[world.realms.size + 3];
        for (int i = 0; i < flocks.length; i++) {
            Flock flock = new Flock();
            Island realm = world.realms.get(i % world.realms.size);
            boolean roaming = i >= world.realms.size + 1;
            flock.cx = roaming ? realm.cx * 0.5f : realm.cx + (rng.nextFloat() - 0.5f) * realm.radius * 0.6f;
            flock.cz = roaming ? realm.cz * 0.5f : realm.cz + (rng.nextFloat() - 0.5f) * realm.radius * 0.6f;
            // над Імлистим лісом зграя тримається вище крон велетенських дерев
            flock.cy = realm.cy + (realm.biome == Island.GROVE ? 125f : 62f) + rng.nextFloat() * 22f;
            flock.radius = roaming ? 150f + rng.nextFloat() * 60f : 55f + rng.nextFloat() * 50f;
            flock.angularSpeed = (9f + rng.nextFloat() * 3f) / flock.radius * (rng.nextBoolean() ? 1f : -1f);
            flock.phase = rng.nextFloat() * MathUtils.PI2;
            flocks[i] = flock;
        }
        // скати: одна зграйка обпливає дім, по одній — кожен інший край
        pods = new Pod[world.realms.size];
        for (int i = 0; i < pods.length; i++) {
            Island realm = world.realms.get(i);
            Pod pod = new Pod();
            pod.cx = realm.cx;
            pod.cz = realm.cz;
            pod.cy = realm.cy + (realm.biome == Island.GROVE ? 135f : 48f) + rng.nextFloat() * 14f;
            pod.radiusA = realm.radius + 55f + rng.nextFloat() * 40f;
            pod.radiusB = realm.radius + 35f + rng.nextFloat() * 40f;
            pod.speed = 10f + rng.nextFloat() * 2f;
            pod.phase = rng.nextFloat() * MathUtils.PI2;
            pod.yAmp = 9f + rng.nextFloat() * 8f;
            pod.tilt = rng.nextFloat() * MathUtils.PI2;
            pod.color = i % 2 == 0 ? Color.toFloatBits(0.50f, 0.92f, 1f, 0.75f) : Color.toFloatBits(0.74f, 0.66f, 1f, 0.75f);
            pods[i] = pod;
        }
        rayCount = pods.length * RAYS_PER_POD;
        rayX = new float[rayCount];
        rayY = new float[rayCount];
        rayZ = new float[rayCount];
        rayDX = new float[rayCount];
        rayDY = new float[rayCount];
        rayDZ = new float[rayCount];
        raySpeed = new float[rayCount];
        mesh = new Mesh(false, MAX_VERTICES, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked());
        update(0f, 0f, new Vector3(0f, -9999f, 0f), new Vector3(0f, 0f, 1f), false);
    }

    /** Лише зграї птахів довкола заданих точок (x, y, z) — над містечками Великої землі. */
    public Creatures(float[] centers, long seed) {
        Random rng = new Random(seed);
        flocks = new Flock[centers.length / 3];
        for (int i = 0; i < flocks.length; i++) {
            Flock flock = new Flock();
            flock.cx = centers[i * 3];
            flock.cy = centers[i * 3 + 1] + 26f + rng.nextFloat() * 18f;
            flock.cz = centers[i * 3 + 2];
            flock.radius = 45f + rng.nextFloat() * 40f;
            flock.angularSpeed = (8f + rng.nextFloat() * 3f) / flock.radius * (rng.nextBoolean() ? 1f : -1f);
            flock.phase = rng.nextFloat() * MathUtils.PI2;
            flocks[i] = flock;
        }
        pods = new Pod[0];
        rayCount = 0;
        rayX = new float[0];
        rayY = new float[0];
        rayZ = new float[0];
        rayDX = new float[0];
        rayDY = new float[0];
        rayDZ = new float[0];
        raySpeed = new float[0];
        mesh = new Mesh(false, MAX_VERTICES, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked());
        update(0f, 0f, new Vector3(0f, -9999f, 0f), new Vector3(0f, 0f, 1f), false);
    }

    /** Рух істот. Зграя, повз яку гравець летить на плащі, на якийсь час прилаштовується до нього клином. */
    public void update(float dt, float time, Vector3 player, Vector3 playerVelocity, boolean gliding) {
        float playerSpeed = playerVelocity.len();
        for (Flock flock : flocks) {
            float angle = flock.phase + time * flock.angularSpeed;
            float cx = flock.cx + MathUtils.cos(angle) * flock.radius;
            float cz = flock.cz + MathUtils.sin(angle) * flock.radius;
            float cy = flock.cy + MathUtils.sin(angle * 2.3f) * 6f;
            float sign = flock.angularSpeed >= 0f ? 1f : -1f;
            f.set(-MathUtils.sin(angle) * sign, 0f, MathUtils.cos(angle) * sign);

            // коли гравець ширяє поруч, зграя летить із ним; відстає — повертається на своє коло
            float lead = flock.follow > 0.5f ? 90f : 48f;
            boolean near = gliding && playerSpeed > 6f && player.dst2(cx, cy, cz) < lead * lead;
            flock.follow += ((near ? 1f : 0f) - flock.follow) * Math.min(1f, 0.8f * dt);
            if (flock.follow > 0.01f && playerSpeed > 0.1f) {
                t.set(playerVelocity).scl(1f / playerSpeed);
                float w = flock.follow;
                cx += (player.x - t.x * 2f - cx) * w;
                cy += (player.y + 2.2f - cy) * w;
                cz += (player.z - t.z * 2f - cz) * w;
                f.lerp(t, w).nor();
            }
            r.set(f).crs(Vector3.Y).nor();
            for (int i = 0; i < BIRDS_PER_FLOCK; i++) {
                // клин: ватажок попереду, решта по черзі ліворуч і праворуч позаду
                int rank = (i + 1) / 2;
                float side = (i % 2 == 0 ? -1f : 1f) * rank * 2.1f;
                float back = rank * 2.4f;
                float lift = MathUtils.sin(time * 1.7f + i * 1.9f) * 0.5f;
                float tx = cx + r.x * side - f.x * back;
                float ty = cy + lift;
                float tz = cz + r.z * side - f.z * back;
                if (!flock.placed) {
                    flock.x[i] = tx;
                    flock.y[i] = ty;
                    flock.z[i] = tz;
                }
                float k = Math.min(1f, (2.2f + 2.5f * flock.follow) * dt);
                float mx = (tx - flock.x[i]) * k, my = (ty - flock.y[i]) * k, mz = (tz - flock.z[i]) * k;
                flock.x[i] += mx;
                flock.y[i] += my;
                flock.z[i] += mz;
                // напрямок носа — згладжений напрямок руху
                float len = (float) Math.sqrt(mx * mx + my * my + mz * mz);
                if (len > 1e-4f) {
                    float s = Math.min(1f, 4f * dt);
                    flock.dx[i] += (mx / len - flock.dx[i]) * s;
                    flock.dy[i] += (my / len - flock.dy[i]) * s;
                    flock.dz[i] += (mz / len - flock.dz[i]) * s;
                } else if (!flock.placed) {
                    flock.dx[i] = f.x;
                    flock.dy[i] = 0f;
                    flock.dz[i] = f.z;
                }
            }
            flock.placed = true;
        }

        int n = 0;
        for (Pod pod : pods) {
            float mean = (pod.radiusA + pod.radiusB) * 0.5f;
            for (int k = 0; k < RAYS_PER_POD; k++) {
                float angle = pod.phase + time * pod.speed / mean - k * (11f / mean);
                float lateral = (k == 1 ? 5f : k == 2 ? -5f : 0f);
                float ca = MathUtils.cos(angle), sa = MathUtils.sin(angle);
                float ct = MathUtils.cos(pod.tilt), st = MathUtils.sin(pod.tilt);
                // еліпс, повернутий на кут tilt
                float ex = ca * (pod.radiusA + lateral), ez = sa * (pod.radiusB + lateral);
                float tx = -sa * pod.radiusA, tz = ca * pod.radiusB;
                rayX[n] = pod.cx + ex * ct - ez * st;
                rayZ[n] = pod.cz + ex * st + ez * ct;
                rayY[n] = pod.cy + MathUtils.sin(angle * 2f + k) * pod.yAmp;
                float dx = tx * ct - tz * st, dz = tx * st + tz * ct;
                float len = (float) Math.sqrt(dx * dx + dz * dz);
                // скат пливе рівно: пологі підйоми й спуски на нахил тіла не впливають
                rayDX[n] = dx / len;
                rayDY[n] = 0f;
                rayDZ[n] = dz / len;
                raySpeed[n] = pod.speed;
                n++;
            }
        }
    }

    /**
     * Найближчий скат до точки.
     * @return його номер або -1, якщо жодного ближче ніж maxDistance.
     */
    public int nearestRay(Vector3 point, float maxDistance) {
        int best = -1;
        float bestDist = maxDistance * maxDistance;
        for (int i = 0; i < rayCount; i++) {
            float d = point.dst2(rayX[i], rayY[i], rayZ[i]);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    public float raySpeed(int index) {
        return raySpeed[index];
    }

    /** Будує геометрію видимих істот і малює її. Стан GL (глибина, без відсікання граней) виставляє викликач. */
    public void draw(ShaderProgram shader, Camera camera, float time, float maxDistance) {
        vertexCount = 0;
        float max2 = maxDistance * maxDistance;
        for (Flock flock : flocks) {
            for (int i = 0; i < BIRDS_PER_FLOCK; i++) {
                if (camera.position.dst2(flock.x[i], flock.y[i], flock.z[i]) > max2) continue;
                t.set(flock.x[i], flock.y[i], flock.z[i]);
                if (!camera.frustum.sphereInFrustum(t, 2f)) continue;
                bird(flock.x[i], flock.y[i], flock.z[i], flock.dx[i], flock.dy[i], flock.dz[i], time * 9f + i * 1.3f + flock.phase);
            }
        }
        int n = 0;
        for (Pod pod : pods) {
            for (int k = 0; k < RAYS_PER_POD; k++, n++) {
                if (camera.position.dst2(rayX[n], rayY[n], rayZ[n]) > max2) continue;
                t.set(rayX[n], rayY[n], rayZ[n]);
                if (!camera.frustum.sphereInFrustum(t, 7f)) continue;
                ray(rayX[n], rayY[n], rayZ[n], rayDX[n], rayDZ[n], time * 2.1f + n * 0.9f, pod.color);
            }
        }
        if (vertexCount == 0) return;
        mesh.setVertices(vertices, 0, vertexCount * STRIDE);
        mesh.render(shader, GL20.GL_TRIANGLES, 0, vertexCount);
    }

    private void basis(float dx, float dy, float dz) {
        f.set(dx, dy, dz);
        if (f.len2() < 1e-6f) f.set(0f, 0f, 1f);
        f.nor();
        r.set(f).crs(Vector3.Y);
        if (r.len2() < 1e-6f) r.set(1f, 0f, 0f);
        r.nor();
        u.set(r).crs(f).nor();
    }

    private void bird(float x, float y, float z, float dx, float dy, float dz, float phase) {
        basis(dx, dy, dz);
        float flap = MathUtils.sin(phase) * 0.5f;
        float nx = x + f.x * 0.5f, ny = y + f.y * 0.5f, nz = z + f.z * 0.5f;
        float tx = x - f.x * 0.5f, ty = y - f.y * 0.5f, tz = z - f.z * 0.5f;
        float lx = x - r.x * 1.0f + u.x * flap - f.x * 0.15f, ly = y - r.y * 1.0f + u.y * flap - f.y * 0.15f, lz = z - r.z * 1.0f + u.z * flap - f.z * 0.15f;
        float rx = x + r.x * 1.0f + u.x * flap - f.x * 0.15f, ry = y + r.y * 1.0f + u.y * flap - f.y * 0.15f, rz = z + r.z * 1.0f + u.z * flap - f.z * 0.15f;
        tri(nx, ny, nz, tx, ty, tz, lx, ly, lz, birdColor);
        tri(nx, ny, nz, rx, ry, rz, tx, ty, tz, birdShade);
        // тулуб
        tri(nx, ny, nz, tx - r.x * 0.1f, ty - 0.08f, tz - r.z * 0.1f, tx + r.x * 0.1f, ty - 0.08f, tz + r.z * 0.1f, birdShade);
    }

    private void ray(float x, float y, float z, float dx, float dz, float phase, float color) {
        basis(dx, 0f, dz);
        float w1 = MathUtils.sin(phase - 0.7f) * 0.55f, w2 = MathUtils.sin(phase) * 1.4f;
        float nx = x + f.x * 2.4f, nz = z + f.z * 2.4f;            // ніс
        float bx = x - f.x * 2.2f, bz = z - f.z * 2.2f;            // основа хвоста
        float ex = x - f.x * 5.4f, ez = z - f.z * 5.4f;            // кінчик хвоста
        float cy = y + 0.4f;                                        // спина
        for (int side = -1; side <= 1; side += 2) {
            float mx = x + r.x * side * 1.9f - f.x * 0.2f, mz = z + r.z * side * 1.9f - f.z * 0.2f, my = y + w1;
            float tx = x + r.x * side * 3.9f - f.x * 1.0f, tz = z + r.z * side * 3.9f - f.z * 1.0f, ty = y + w2;
            tri(nx, y, nz, x, cy, z, mx, my, mz, color);
            tri(x, cy, z, bx, y, bz, mx, my, mz, color);
            tri(nx, y, nz, mx, my, mz, tx, ty, tz, color);
            tri(mx, my, mz, bx, y, bz, tx, ty, tz, color);
        }
        tri(bx + r.x * 0.14f, y, bz + r.z * 0.14f, bx - r.x * 0.14f, y, bz - r.z * 0.14f, ex, y + w1 * 0.4f, ez, color);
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
