package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;

/**
 * Збирач гранованої (flat-shaded) геометрії: кожен трикутник має власну нормаль і колір.
 * Формат вершини: позиція(3) + нормаль(3) + колір(1, packed) + fx(2: гойдання на вітрі, світіння).
 */
public final class GeoBuilder {
    public static final int STRIDE = 9;

    private final FloatArray data;
    /** Межі накопиченої геометрії — для сфери видимості шматка світу. */
    public float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
    public float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
    private final Matrix4 xf = new Matrix4();
    private boolean useXf;
    private float swayBaseY, swayScale, glow;

    private final Vector3 a = new Vector3(), b = new Vector3(), c = new Vector3();
    private final Vector3 e1 = new Vector3(), e2 = new Vector3(), n = new Vector3();

    public GeoBuilder() {
        this(1 << 12);
    }

    public GeoBuilder(int initialFloats) {
        data = new FloatArray(initialFloats);
    }

    public boolean isEmpty() {
        return data.size == 0;
    }

    public void setTransform(Matrix4 m) {
        xf.set(m);
        useXf = true;
    }

    public void clearTransform() {
        useXf = false;
    }

    /** Вершини вище baseY гойдаються на вітрі тим сильніше, чим вони вище. scale = 0 вимикає. */
    public void setSway(float baseY, float scale) {
        swayBaseY = baseY;
        swayScale = scale;
    }

    public void setGlow(float glow) {
        this.glow = glow;
    }

    public static float bits(Color color, float mul) {
        return Color.toFloatBits(
            MathUtils.clamp(color.r * mul, 0f, 1f),
            MathUtils.clamp(color.g * mul, 0f, 1f),
            MathUtils.clamp(color.b * mul, 0f, 1f), 1f);
    }

    /** Трикутник із порядком обходу як є (проти годинникової = лицьовий бік). */
    public void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float color) {
        a.set(ax, ay, az);
        b.set(bx, by, bz);
        c.set(cx, cy, cz);
        emit(color);
    }

    /** Трикутник, автоматично зорієнтований назовні від точки (ox, oy, oz). */
    public void triOut(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                       float ox, float oy, float oz, float color) {
        float nx = (by - ay) * (cz - az) - (bz - az) * (cy - ay);
        float ny = (bz - az) * (cx - ax) - (bx - ax) * (cz - az);
        float nz = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        float mx = (ax + bx + cx) / 3f - ox;
        float my = (ay + by + cy) / 3f - oy;
        float mz = (az + bz + cz) / 3f - oz;
        if (nx * mx + ny * my + nz * mz < 0f) {
            tri(ax, ay, az, cx, cy, cz, bx, by, bz, color);
        } else {
            tri(ax, ay, az, bx, by, bz, cx, cy, cz, color);
        }
    }

    /** Трикутник із власним кольором у кожної вершини (поверхня води з плавною прозорістю). */
    public void triColors(float ax, float ay, float az, float ca, float bx, float by, float bz, float cb,
                          float cx, float cy, float cz, float cc) {
        int before = data.size;
        tri(ax, ay, az, bx, by, bz, cx, cy, cz, ca);
        if (data.size == before) return;                    // вироджений трикутник не додано
        // tri() записав один колір у всі три вершини — поправляємо другу й третю (колір — сьоме число вершини)
        data.items[data.size - STRIDE * 2 + 6] = cb;
        data.items[data.size - STRIDE + 6] = cc;
    }

    /** Трикутник, зорієнтований лицем ДО точки (ox, oy, oz) — для внутрішніх стін: склепіння печери тощо. */
    public void triToward(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                          float ox, float oy, float oz, float color) {
        float nx = (by - ay) * (cz - az) - (bz - az) * (cy - ay);
        float ny = (bz - az) * (cx - ax) - (bx - ax) * (cz - az);
        float nz = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        float mx = (ax + bx + cx) / 3f - ox;
        float my = (ay + by + cy) / 3f - oy;
        float mz = (az + bz + cz) / 3f - oz;
        if (nx * mx + ny * my + nz * mz > 0f) {
            tri(ax, ay, az, cx, cy, cz, bx, by, bz, color);
        } else {
            tri(ax, ay, az, bx, by, bz, cx, cy, cz, color);
        }
    }

    private void emit(float color) {
        if (useXf) {
            a.mul(xf);
            b.mul(xf);
            c.mul(xf);
        }
        e1.set(b).sub(a);
        e2.set(c).sub(a);
        n.set(e1).crs(e2);
        if (n.len2() < 1e-10f) return;
        n.nor();
        put(a, color);
        put(b, color);
        put(c, color);
    }

    private void put(Vector3 p, float color) {
        float sway = swayScale <= 0f ? 0f : MathUtils.clamp((p.y - swayBaseY) * swayScale, 0f, 1.6f);
        if (p.x < minX) minX = p.x;
        if (p.y < minY) minY = p.y;
        if (p.z < minZ) minZ = p.z;
        if (p.x > maxX) maxX = p.x;
        if (p.y > maxY) maxY = p.y;
        if (p.z > maxZ) maxZ = p.z;
        data.add(p.x, p.y, p.z);
        data.add(n.x, n.y, n.z);
        data.add(color, sway, glow);
    }

    /** Зрізаний конус / циліндр / піраміда (r1 = 0) з основою в (cx, y0, cz). */
    public void frustum(float cx, float y0, float cz, float r0, float r1, float h, int sides, Color color, boolean capTop) {
        float oy = y0 + h * 0.5f;
        float y1 = y0 + h;
        for (int i = 0; i < sides; i++) {
            float a0 = i / (float) sides * MathUtils.PI2;
            float a1 = (i + 1) / (float) sides * MathUtils.PI2;
            float c0 = MathUtils.cos(a0), s0 = MathUtils.sin(a0);
            float c1 = MathUtils.cos(a1), s1 = MathUtils.sin(a1);
            // грані трохи різняться за яскравістю — читається об'єм навіть у тіні
            float col = bits(color, 0.92f + 0.16f * ((i * 7) % sides) / (float) sides);
            if (r1 <= 0.0001f) {
                triOut(cx + c0 * r0, y0, cz + s0 * r0, cx + c1 * r0, y0, cz + s1 * r0, cx, y1, cz, cx, oy, cz, col);
            } else {
                triOut(cx + c0 * r0, y0, cz + s0 * r0, cx + c1 * r0, y0, cz + s1 * r0, cx + c1 * r1, y1, cz + s1 * r1, cx, oy, cz, col);
                triOut(cx + c0 * r0, y0, cz + s0 * r0, cx + c1 * r1, y1, cz + s1 * r1, cx + c0 * r1, y1, cz + s0 * r1, cx, oy, cz, col);
                if (capTop) {
                    triOut(cx, y1, cz, cx + c0 * r1, y1, cz + s0 * r1, cx + c1 * r1, y1, cz + s1 * r1, cx, oy, cz, bits(color, 1.08f));
                }
            }
        }
    }

    /** Травинка / пелюстка: трикутник, видимий з обох боків (світ малюється з відсіканням граней). */
    public void blade(float x, float y, float z, float dirX, float dirZ, float halfWidth, float height,
                      float leanX, float leanZ, float color) {
        float ax = x - dirX * halfWidth, az = z - dirZ * halfWidth;
        float bx = x + dirX * halfWidth, bz = z + dirZ * halfWidth;
        float tx = x + leanX, ty = y + height, tz = z + leanZ;
        tri(ax, y, az, bx, y, bz, tx, ty, tz, color);
        tri(bx, y, bz, ax, y, az, tx, ty, tz, color);
    }

    /** Плоский диск-віяло; down = true — лицем донизу (дно крони хвойного дерева тощо). */
    public void fan(float cx, float y, float cz, float r, int sides, Color color, boolean down) {
        float col = bits(color, down ? 0.7f : 1.05f);
        float oy = down ? y + 1f : y - 1f;
        for (int i = 0; i < sides; i++) {
            float a0 = i / (float) sides * MathUtils.PI2;
            float a1 = (i + 1) / (float) sides * MathUtils.PI2;
            triOut(cx, y, cz, cx + MathUtils.cos(a0) * r, y, cz + MathUtils.sin(a0) * r,
                cx + MathUtils.cos(a1) * r, y, cz + MathUtils.sin(a1) * r, cx, oy, cz, col);
        }
    }

    /** Прямокутний блок із центром (cx, cy, cz) та півромірами hx, hy, hz. */
    public void box(float cx, float cy, float cz, float hx, float hy, float hz, Color color) {
        float[] sx = {-1, 1, 1, -1, -1, 1, 1, -1};
        float[] sy = {-1, -1, 1, 1, -1, -1, 1, 1};
        float[] sz = {-1, -1, -1, -1, 1, 1, 1, 1};
        int[][] faces = {{0, 1, 2, 3}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 2, 6, 7}, {0, 3, 7, 4}, {1, 2, 6, 5}};
        float[] shade = {0.92f, 0.98f, 0.8f, 1.1f, 0.95f, 1.02f};
        for (int f = 0; f < 6; f++) {
            int[] q = faces[f];
            float col = bits(color, shade[f]);
            triOut(cx + sx[q[0]] * hx, cy + sy[q[0]] * hy, cz + sz[q[0]] * hz,
                cx + sx[q[1]] * hx, cy + sy[q[1]] * hy, cz + sz[q[1]] * hz,
                cx + sx[q[2]] * hx, cy + sy[q[2]] * hy, cz + sz[q[2]] * hz, cx, cy, cz, col);
            triOut(cx + sx[q[0]] * hx, cy + sy[q[0]] * hy, cz + sz[q[0]] * hz,
                cx + sx[q[2]] * hx, cy + sy[q[2]] * hy, cz + sz[q[2]] * hz,
                cx + sx[q[3]] * hx, cy + sy[q[3]] * hy, cz + sz[q[3]] * hz, cx, cy, cz, col);
        }
    }

    private static final float[][] OCTA = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[][] OCTA_FACES = {
        {0, 2, 4}, {4, 2, 1}, {1, 2, 5}, {5, 2, 0}, {0, 4, 3}, {4, 1, 3}, {1, 5, 3}, {5, 0, 3}};
    private final float[] blobTmp = new float[18];

    /** Нерівна низькополігональна "брила" (32 грані): крони дерев, каміння, уламки скель. */
    public void blob(float cx, float cy, float cz, float rx, float ry, float rz, float jitter, Color color, float seed) {
        for (int[] face : OCTA_FACES) {
            float[] v0 = OCTA[face[0]], v1 = OCTA[face[1]], v2 = OCTA[face[2]];
            // середини ребер, нормалізовані на одиничну сферу
            mid(v0, v1, blobTmp, 0);
            mid(v1, v2, blobTmp, 3);
            mid(v2, v0, blobTmp, 6);
            blobFace(cx, cy, cz, rx, ry, rz, jitter, color, seed, v0[0], v0[1], v0[2], blobTmp[0], blobTmp[1], blobTmp[2], blobTmp[6], blobTmp[7], blobTmp[8]);
            blobFace(cx, cy, cz, rx, ry, rz, jitter, color, seed, v1[0], v1[1], v1[2], blobTmp[3], blobTmp[4], blobTmp[5], blobTmp[0], blobTmp[1], blobTmp[2]);
            blobFace(cx, cy, cz, rx, ry, rz, jitter, color, seed, v2[0], v2[1], v2[2], blobTmp[6], blobTmp[7], blobTmp[8], blobTmp[3], blobTmp[4], blobTmp[5]);
            blobFace(cx, cy, cz, rx, ry, rz, jitter, color, seed, blobTmp[0], blobTmp[1], blobTmp[2], blobTmp[3], blobTmp[4], blobTmp[5], blobTmp[6], blobTmp[7], blobTmp[8]);
        }
    }

    private static void mid(float[] p, float[] q, float[] out, int o) {
        float x = p[0] + q[0], y = p[1] + q[1], z = p[2] + q[2];
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        out[o] = x / len;
        out[o + 1] = y / len;
        out[o + 2] = z / len;
    }

    private void blobFace(float cx, float cy, float cz, float rx, float ry, float rz, float jitter, Color color, float seed,
                          float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2) {
        float f0 = 1f + jitter * hash(x0, y0, z0, seed);
        float f1 = 1f + jitter * hash(x1, y1, z1, seed);
        float f2 = 1f + jitter * hash(x2, y2, z2, seed);
        float up = (y0 + y1 + y2) / 3f;
        float col = bits(color, 0.84f + 0.24f * (up * 0.5f + 0.5f) + 0.05f * hash(x0 + x1, y1 + y2, z2 + z0, seed));
        triOut(cx + x0 * rx * f0, cy + y0 * ry * f0, cz + z0 * rz * f0,
            cx + x1 * rx * f1, cy + y1 * ry * f1, cz + z1 * rz * f1,
            cx + x2 * rx * f2, cy + y2 * ry * f2, cz + z2 * rz * f2, cx, cy, cz, col);
    }

    /** Детермінований псевдовипадковий шум у [-1, 1] від напрямку вершини — спільні вершини зсуваються однаково. */
    private static float hash(float x, float y, float z, float seed) {
        double v = Math.sin(x * 127.1 + y * 311.7 + z * 74.7 + seed * 13.37) * 43758.5453;
        return (float) ((v - Math.floor(v)) * 2.0 - 1.0);
    }

    public int vertexCount() {
        return data.size / STRIDE;
    }

    public Mesh build() {
        Mesh mesh = new Mesh(true, vertexCount(), 0,
            VertexAttribute.Position(), VertexAttribute.Normal(), VertexAttribute.ColorPacked(),
            new VertexAttribute(Usage.Generic, 2, "a_fx"));
        mesh.setVertices(data.items, 0, data.size);
        return mesh;
    }
}
