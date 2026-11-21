package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;

/** Пакетний рендер 3D-білбордів (м'які світні плями): частинки, ореоли кристалів, світлові стовпи. */
public final class GlowBatch implements Disposable {
    private static final int MAX_QUADS = 1024;
    private static final int STRIDE = 6; // pos(3) + packed color(1) + uv(2)

    private final Mesh mesh;
    private final ShaderProgram shader;
    private final float[] vertices = new float[MAX_QUADS * 4 * STRIDE];
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 tmp = new Vector3();
    private Camera camera;
    private int count;

    public GlowBatch(ShaderProgram shader) {
        this.shader = shader;
        mesh = new Mesh(false, MAX_QUADS * 4, MAX_QUADS * 6,
            VertexAttribute.Position(), VertexAttribute.ColorPacked(), VertexAttribute.TexCoords(0));
        short[] indices = new short[MAX_QUADS * 6];
        for (int i = 0, v = 0; i < indices.length; i += 6, v += 4) {
            indices[i] = (short) v;
            indices[i + 1] = (short) (v + 1);
            indices[i + 2] = (short) (v + 2);
            indices[i + 3] = (short) (v + 2);
            indices[i + 4] = (short) (v + 3);
            indices[i + 5] = (short) v;
        }
        mesh.setIndices(indices);
    }

    public void begin(Camera camera) {
        this.camera = camera;
        right.set(camera.direction).crs(camera.up).nor();
        up.set(camera.up).nor();
        count = 0;
    }

    /** Білборд, повернутий до камери. */
    public void add(float x, float y, float z, float halfSize, float r, float g, float b, float a) {
        put(x, y, z, right.x * halfSize, right.y * halfSize, right.z * halfSize,
            up.x * halfSize, up.y * halfSize, up.z * halfSize, r, g, b, a);
    }

    /** Вертикальний стовп світла: обертається до камери лише навколо осі Y. */
    public void addBeam(float x, float y, float z, float halfWidth, float halfHeight, float r, float g, float b, float a) {
        tmp.set(camera.position.z - z, 0f, -(camera.position.x - x));
        if (tmp.len2() < 1e-6f) tmp.set(1f, 0f, 0f);
        tmp.nor().scl(halfWidth);
        put(x, y, z, tmp.x, tmp.y, tmp.z, 0f, halfHeight, 0f, r, g, b, a);
    }

    /** Витягнута смужка світла вздовж довільного одиничного напрямку (лінії швидкості). */
    public void addStreak(float x, float y, float z, float dx, float dy, float dz, float halfLength, float halfWidth,
                          float r, float g, float b, float a) {
        tmp.set(camera.position).sub(x, y, z).crs(dx, dy, dz);
        if (tmp.len2() < 1e-6f) return;
        tmp.nor().scl(halfWidth);
        put(x, y, z, tmp.x, tmp.y, tmp.z, dx * halfLength, dy * halfLength, dz * halfLength, r, g, b, a);
    }

    private void put(float x, float y, float z, float rx, float ry, float rz, float ux, float uy, float uz,
                     float r, float g, float b, float a) {
        if (a <= 0.003f) return;
        if (count == MAX_QUADS) flush();
        float color = Color.toFloatBits(clamp01(r), clamp01(g), clamp01(b), clamp01(a));
        int o = count * 4 * STRIDE;
        o = vertex(o, x - rx - ux, y - ry - uy, z - rz - uz, color, 0f, 0f);
        o = vertex(o, x + rx - ux, y + ry - uy, z + rz - uz, color, 1f, 0f);
        o = vertex(o, x + rx + ux, y + ry + uy, z + rz + uz, color, 1f, 1f);
        vertex(o, x - rx + ux, y - ry + uy, z - rz + uz, color, 0f, 1f);
        count++;
    }

    private int vertex(int o, float x, float y, float z, float color, float u, float v) {
        vertices[o] = x;
        vertices[o + 1] = y;
        vertices[o + 2] = z;
        vertices[o + 3] = color;
        vertices[o + 4] = u;
        vertices[o + 5] = v;
        return o + STRIDE;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private void flush() {
        if (count == 0) return;
        mesh.setVertices(vertices, 0, count * 4 * STRIDE);
        shader.bind();
        shader.setUniformMatrix("u_projView", camera.combined);
        mesh.render(shader, GL20.GL_TRIANGLES, 0, count * 6);
        count = 0;
    }

    public void end() {
        flush();
    }

    @Override
    public void dispose() {
        mesh.dispose();
    }
}
