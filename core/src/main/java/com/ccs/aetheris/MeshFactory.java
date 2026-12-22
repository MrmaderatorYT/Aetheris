package com.ccs.aetheris;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.utils.MeshPartBuilder;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.graphics.g3d.utils.shapebuilders.ConeShapeBuilder;
import com.badlogic.gdx.graphics.g3d.utils.shapebuilders.CylinderShapeBuilder;
import com.badlogic.gdx.graphics.g3d.utils.shapebuilders.SphereShapeBuilder;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;

/** Процедурні моделі персонажа й кристала (ModelBuilder) та службові меші (небо, квадрат, сфера, диск). */
public final class MeshFactory {
    private MeshFactory() {
    }

    /**
     * Персонаж із примітивів, розбитий на вузли для процедурної анімації:
     * body (мантія), head (каптур + світна маска), armL/armR, legL/legR.
     * Кожен вузол обертається довкола свого суглоба. Дивиться вздовж +Z, ноги в (0,0,0).
     */
    public static Model buildCharacter() {
        ModelBuilder mb = new ModelBuilder();
        mb.begin();
        long attrs = Usage.Position | Usage.Normal;
        Matrix4 t = new Matrix4();
        Material dark = new Material(ColorAttribute.createDiffuse(0.10f, 0.09f, 0.17f, 1f));
        Material pale = new Material(ColorAttribute.createDiffuse(0.86f, 0.80f, 0.78f, 1f));
        Material maskMaterial = new Material(
            ColorAttribute.createDiffuse(1f, 0.95f, 0.84f, 1f),
            ColorAttribute.createEmissive(1f, 0.88f, 0.66f, 1f));
        Material eyeMaterial = new Material(ColorAttribute.createDiffuse(0.05f, 0.04f, 0.10f, 1f));

        mb.node().id = "body";
        MeshPartBuilder b = mb.part("robe", GL20.GL_TRIANGLES, attrs, dark);
        b.setVertexTransform(t.setToTranslation(0f, 0.86f, 0f));
        ConeShapeBuilder.build(b, 0.74f, 1.04f, 0.62f, 16);
        b.setVertexTransform(t.setToTranslation(0f, 1.16f, 0f));
        SphereShapeBuilder.build(b, 0.52f, 0.36f, 0.40f, 12, 8);

        Node head = mb.node();
        head.id = "head";
        head.translation.set(0f, 1.42f, 0f);
        b = mb.part("hood", GL20.GL_TRIANGLES, attrs, dark);
        b.setVertexTransform(t.setToTranslation(0f, 0.05f, -0.02f));
        SphereShapeBuilder.build(b, 0.46f, 0.48f, 0.46f, 14, 10);
        b.setVertexTransform(t.setToTranslation(0f, 0.30f, -0.08f).rotate(Vector3.X, -22f));
        ConeShapeBuilder.build(b, 0.34f, 0.34f, 0.34f, 10);
        b = mb.part("mask", GL20.GL_TRIANGLES, attrs, maskMaterial);
        b.setVertexTransform(t.setToTranslation(0f, 0.03f, 0.14f));
        SphereShapeBuilder.build(b, 0.30f, 0.34f, 0.22f, 12, 8);
        b = mb.part("eyes", GL20.GL_TRIANGLES, attrs, eyeMaterial);
        b.setVertexTransform(t.setToTranslation(-0.065f, 0.05f, 0.235f));
        SphereShapeBuilder.build(b, 0.07f, 0.035f, 0.04f, 8, 6);
        b.setVertexTransform(t.setToTranslation(0.065f, 0.05f, 0.235f));
        SphereShapeBuilder.build(b, 0.07f, 0.035f, 0.04f, 8, 6);

        for (int side = -1; side <= 1; side += 2) {
            String suffix = side < 0 ? "L" : "R";
            Node arm = mb.node();
            arm.id = "arm" + suffix;
            arm.translation.set(side * 0.27f, 1.22f, 0f);
            b = mb.part("sleeve" + suffix, GL20.GL_TRIANGLES, attrs, dark);
            b.setVertexTransform(t.setToTranslation(0f, -0.27f, 0f));
            CylinderShapeBuilder.build(b, 0.16f, 0.54f, 0.16f, 8);
            b = mb.part("hand" + suffix, GL20.GL_TRIANGLES, attrs, pale);
            b.setVertexTransform(t.setToTranslation(0f, -0.58f, 0f));
            SphereShapeBuilder.build(b, 0.13f, 0.13f, 0.13f, 8, 6);

            Node leg = mb.node();
            leg.id = "leg" + suffix;
            leg.translation.set(side * 0.12f, 0.5f, 0f);
            b = mb.part("leg" + suffix, GL20.GL_TRIANGLES, attrs, dark);
            b.setVertexTransform(t.setToTranslation(0f, -0.22f, 0f));
            CylinderShapeBuilder.build(b, 0.13f, 0.44f, 0.13f, 8);
            b.setVertexTransform(t.setToTranslation(0f, -0.45f, 0.05f));
            SphereShapeBuilder.build(b, 0.15f, 0.10f, 0.26f, 8, 6);
        }
        return mb.end();
    }

    /** Кристал: витягнута гранована біпіраміда з емісійним матеріалом. */
    public static Model buildCrystal() {
        ModelBuilder mb = new ModelBuilder();
        mb.begin();
        Matrix4 t = new Matrix4();
        Material material = new Material(
            ColorAttribute.createDiffuse(0.75f, 0.95f, 1f, 1f),
            ColorAttribute.createEmissive(0.30f, 0.60f, 0.70f, 1f));
        MeshPartBuilder b = mb.part("crystal", GL20.GL_TRIANGLES, Usage.Position | Usage.Normal, material);
        b.setVertexTransform(t.setToTranslation(0f, 0.6f, 0f));
        ConeShapeBuilder.build(b, 0.75f, 1.2f, 0.75f, 6);
        b.setVertexTransform(t.setToTranslation(0f, -0.4f, 0f).rotate(Vector3.X, 180f));
        ConeShapeBuilder.build(b, 0.75f, 0.8f, 0.75f, 6);
        return mb.end();
    }

    /** Загублений дух: маленька світна постать у каптурі (стоїть на землі, дивиться вздовж +Z). */
    public static Model buildSpirit() {
        ModelBuilder mb = new ModelBuilder();
        mb.begin();
        long attrs = Usage.Position | Usage.Normal;
        Matrix4 t = new Matrix4();
        Material body = new Material(
            ColorAttribute.createDiffuse(0.78f, 0.95f, 1f, 1f),
            ColorAttribute.createEmissive(0.42f, 0.78f, 0.95f, 1f));
        MeshPartBuilder b = mb.part("spirit", GL20.GL_TRIANGLES, attrs, body);
        b.setVertexTransform(t.setToTranslation(0f, 0.36f, 0f));
        ConeShapeBuilder.build(b, 0.52f, 0.72f, 0.52f, 10);
        b.setVertexTransform(t.setToTranslation(0f, 0.78f, 0f));
        SphereShapeBuilder.build(b, 0.36f, 0.36f, 0.36f, 10, 8);
        b.setVertexTransform(t.setToTranslation(0f, 1.0f, -0.03f).rotate(Vector3.X, -18f));
        ConeShapeBuilder.build(b, 0.24f, 0.26f, 0.24f, 8);
        Material eyes = new Material(ColorAttribute.createDiffuse(0.05f, 0.08f, 0.2f, 1f));
        b = mb.part("spiritEyes", GL20.GL_TRIANGLES, attrs, eyes);
        b.setVertexTransform(t.setToTranslation(-0.07f, 0.80f, 0.16f));
        SphereShapeBuilder.build(b, 0.06f, 0.07f, 0.04f, 6, 5);
        b.setVertexTransform(t.setToTranslation(0.07f, 0.80f, 0.16f));
        SphereShapeBuilder.build(b, 0.06f, 0.07f, 0.04f, 6, 5);
        return mb.end();
    }

    /** Куб навколо камери для шейдера неба (потрібен лише напрямок погляду). */
    public static Mesh buildSkyBox() {
        Mesh mesh = new Mesh(true, 8, 36, VertexAttribute.Position());
        mesh.setVertices(new float[] {
            -1, -1, -1, 1, -1, -1, 1, 1, -1, -1, 1, -1,
            -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1});
        mesh.setIndices(new short[] {
            0, 1, 2, 2, 3, 0,
            4, 6, 5, 6, 4, 7,
            0, 4, 5, 5, 1, 0,
            3, 2, 6, 6, 7, 3,
            0, 3, 7, 7, 4, 0,
            1, 5, 6, 6, 2, 1});
        return mesh;
    }

    /** Одиничний квадрат [-1..1] у площині XY з UV — хвиля "Крику", портал, кільця, пост-обробка. */
    public static Mesh buildQuad() {
        Mesh mesh = new Mesh(true, 4, 6, VertexAttribute.Position(), VertexAttribute.TexCoords(0));
        mesh.setVertices(new float[] {
            -1, -1, 0, 0, 0,
            1, -1, 0, 1, 0,
            1, 1, 0, 1, 1,
            -1, 1, 0, 0, 1});
        mesh.setIndices(new short[] {0, 1, 2, 2, 3, 0});
        return mesh;
    }

    /** Одинична сфера (позиція = нормаль) — "клубок" хмари. */
    public static Mesh buildSphere(int slices, int stacks) {
        float[] vertices = new float[(slices + 1) * (stacks + 1) * 3];
        int v = 0;
        for (int i = 0; i <= stacks; i++) {
            float phi = i / (float) stacks * MathUtils.PI;
            for (int j = 0; j <= slices; j++) {
                float theta = j / (float) slices * MathUtils.PI2;
                vertices[v++] = MathUtils.sin(phi) * MathUtils.cos(theta);
                vertices[v++] = MathUtils.cos(phi);
                vertices[v++] = MathUtils.sin(phi) * MathUtils.sin(theta);
            }
        }
        short[] indices = new short[slices * stacks * 6];
        int k = 0;
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                int a = i * (slices + 1) + j;
                int b = a + slices + 1;
                indices[k++] = (short) a;
                indices[k++] = (short) b;
                indices[k++] = (short) (a + 1);
                indices[k++] = (short) (a + 1);
                indices[k++] = (short) b;
                indices[k++] = (short) (b + 1);
            }
        }
        Mesh mesh = new Mesh(true, vertices.length / 3, indices.length, VertexAttribute.Position());
        mesh.setVertices(vertices);
        mesh.setIndices(indices);
        return mesh;
    }

    /** Одиничний диск у площині XY (віяло) — море хмар; шейдер розгортає його горизонтально. */
    public static Mesh buildDisc(int segments) {
        float[] vertices = new float[(segments + 2) * 3];
        for (int i = 0; i <= segments; i++) {
            float a = i / (float) segments * MathUtils.PI2;
            vertices[(i + 1) * 3] = MathUtils.cos(a);
            vertices[(i + 1) * 3 + 1] = MathUtils.sin(a);
        }
        short[] indices = new short[segments * 3];
        for (int i = 0; i < segments; i++) {
            indices[i * 3] = 0;
            indices[i * 3 + 1] = (short) (i + 1);
            indices[i * 3 + 2] = (short) (i + 2);
        }
        Mesh mesh = new Mesh(true, vertices.length / 3, indices.length, VertexAttribute.Position());
        mesh.setVertices(vertices);
        mesh.setIndices(indices);
        return mesh;
    }
}
