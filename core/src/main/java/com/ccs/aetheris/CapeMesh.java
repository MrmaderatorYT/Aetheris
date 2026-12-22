package com.ccs.aetheris;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;

/**
 * Динамічний плащ: сітка COLS x ROWS, вершини якої щокадру перераховуються на CPU
 * (хвилі залежать від швидкості гравця, вітру та ступеня розкриття) і заливаються в динамічний Mesh.
 * У польоті плащ працює як крила: змахує, звужується в пікіруванні, здіймається в кабруванні, кренить у віражі.
 * Координати — у локальному просторі персонажа (вперед +Z, плащ за спиною, -Z).
 */
public final class CapeMesh implements Disposable {
    public static final int COLS = 11;
    public static final int ROWS = 15;
    private static final int STRIDE = 8; // pos(3) + normal(3) + uv(2)
    private static final float LENGTH = 1.22f;
    private static final float SHOULDER_Y = 1.30f;
    private static final float BACK_Z = -0.16f;

    private final Mesh mesh;
    private final float[] vertices = new float[COLS * ROWS * STRIDE];

    public CapeMesh() {
        mesh = new Mesh(false, COLS * ROWS, (COLS - 1) * (ROWS - 1) * 6,
            VertexAttribute.Position(), VertexAttribute.Normal(), VertexAttribute.TexCoords(0));
        short[] indices = new short[(COLS - 1) * (ROWS - 1) * 6];
        int k = 0;
        for (int r = 0; r < ROWS - 1; r++) {
            for (int c = 0; c < COLS - 1; c++) {
                short a = (short) (r * COLS + c);
                short b = (short) (r * COLS + c + 1);
                short d = (short) ((r + 1) * COLS + c);
                short e = (short) ((r + 1) * COLS + c + 1);
                indices[k++] = a;
                indices[k++] = d;
                indices[k++] = b;
                indices[k++] = b;
                indices[k++] = d;
                indices[k++] = e;
            }
        }
        mesh.setIndices(indices);
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int o = (r * COLS + c) * STRIDE;
                vertices[o + 6] = c / (float) (COLS - 1);
                vertices[o + 7] = r / (float) (ROWS - 1);
            }
        }
        update(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
    }

    /**
     * @param time    час у секундах
     * @param speed01 нормалізована швидкість гравця 0..1
     * @param open    розкриття плаща 0 (висить) .. 1 (ширяння, "крила")
     * @param wind    сила вітру 0..1
     * @param lateral бічний занос від повороту, -1..1
     * @param flap    фаза змаху крил -1 (унизу) .. 1 (угорі)
     * @param dive    пікірування 0..1: плащ звужується й витягується вздовж тіла
     * @param flare   кабрування/гальмування 0..1: плащ розкривається ширше й здіймається
     * @param bank    крен у віражі -1..1: внутрішнє крило опускається, зовнішнє піднімається
     */
    public void update(float time, float speed01, float open, float wind, float lateral,
                       float flap, float dive, float flare, float bank) {
        float waveSpeed = 3.5f + 7f * speed01 + 2f * wind;
        float spread = 1f + open * (0.14f * flare - 0.5f * dive);
        float stretch = 1f + 0.22f * dive * open;
        for (int r = 0; r < ROWS; r++) {
            float t = r / (float) (ROWS - 1);
            float halfWidth = MathUtils.lerp(0.20f + 0.30f * open, 0.40f + 0.95f * open, t) * spread;
            // Кут відхилення полотнища від вертикалі: що швидше рух — то сильніше плащ тягнеться назад.
            float phi = (0.18f + 0.85f * speed01 * (1f - open) + 0.30f * open + 0.12f * wind
                + open * (0.26f * flare - 0.10f * dive)) * (0.35f + 0.65f * t);
            float sinPhi = MathUtils.sin(phi);
            float cosPhi = MathUtils.cos(phi);
            float d = t * LENGTH * stretch;
            // у пікіруванні полотнище напнуте й майже не тріпоче
            float amp = (0.02f + 0.11f * speed01 + 0.06f * wind) * t * (1f - 0.6f * dive * open);
            for (int c = 0; c < COLS; c++) {
                float s = c / (float) (COLS - 1) * 2f - 1f;
                float edge = 0.6f + 0.4f * Math.abs(s);
                float wave = MathUtils.sin(t * 6.5f - time * waveSpeed + s * 1.8f)
                    + 0.5f * MathUtils.sin(t * 11f - time * (waveSpeed * 1.7f) - s * 3.1f + 1.3f);
                float disp = amp * wave * edge;

                float x = s * halfWidth
                    - lateral * t * t * 0.38f
                    + MathUtils.sin(time * 1.3f + t * 2f) * 0.05f * wind * t;
                // кінчики крил: базовий вигин, змах, здіймання в кабруванні та перекіс у віражі
                float wing = open * t * (0.24f * s * s + flap * 0.26f * s * s + flare * 0.18f * s * s - bank * 0.20f * s);
                float y = SHOULDER_Y - d * cosPhi + wing;
                float z = BACK_Z - d * sinPhi + (1f - open) * s * s * 0.13f * (1f - 0.5f * t);
                // зміщення хвилі вздовж нормалі полотнища (0, sin, -cos)
                y += sinPhi * disp;
                z -= cosPhi * disp;

                int o = (r * COLS + c) * STRIDE;
                vertices[o] = x;
                vertices[o + 1] = y;
                vertices[o + 2] = z;
            }
        }
        computeNormals();
        mesh.setVertices(vertices);
    }

    private void computeNormals() {
        for (int r = 0; r < ROWS; r++) {
            int r0 = Math.max(r - 1, 0);
            int r1 = Math.min(r + 1, ROWS - 1);
            for (int c = 0; c < COLS; c++) {
                int c0 = Math.max(c - 1, 0);
                int c1 = Math.min(c + 1, COLS - 1);
                int left = (r * COLS + c0) * STRIDE;
                int right = (r * COLS + c1) * STRIDE;
                int up = (r0 * COLS + c) * STRIDE;
                int down = (r1 * COLS + c) * STRIDE;
                float ux = vertices[right] - vertices[left];
                float uy = vertices[right + 1] - vertices[left + 1];
                float uz = vertices[right + 2] - vertices[left + 2];
                float vx = vertices[down] - vertices[up];
                float vy = vertices[down + 1] - vertices[up + 1];
                float vz = vertices[down + 2] - vertices[up + 2];
                float nx = uy * vz - uz * vy;
                float ny = uz * vx - ux * vz;
                float nz = ux * vy - uy * vx;
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len < 1e-6f) {
                    nx = 0f;
                    ny = 0f;
                    nz = -1f;
                    len = 1f;
                }
                int o = (r * COLS + c) * STRIDE;
                vertices[o + 3] = nx / len;
                vertices[o + 4] = ny / len;
                vertices[o + 5] = nz / len;
            }
        }
    }

    public void render(ShaderProgram shader) {
        mesh.render(shader, GL20.GL_TRIANGLES);
    }

    @Override
    public void dispose() {
        mesh.dispose();
    }
}
