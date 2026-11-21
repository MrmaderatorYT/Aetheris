package com.ccs.aetheris;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.GLFrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.Disposable;

/**
 * Пост-обробка: сцена малюється в FBO, яскраві ділянки розмиваються у чверть роздільності (bloom)
 * і накладаються назад разом із корекцією кольору та віньєткою.
 * Якщо FBO створити не вдалося — тихо вимикається, і гра малює прямо на екран.
 */
public final class PostFx implements Disposable {
    private static final int GL_DEPTH_COMPONENT24 = 0x81A6;

    private final Mesh quad;
    private final ShaderProgram bright, blur, composite;
    private FrameBuffer scene, bloomA, bloomB;
    private boolean enabled;

    public PostFx(Mesh quad) {
        this.quad = quad;
        bright = Shaders.compile("bright", Shaders.POST_VERT, Shaders.BRIGHT_FRAG);
        blur = Shaders.compile("blur", Shaders.POST_VERT, Shaders.BLUR_FRAG);
        composite = Shaders.compile("composite", Shaders.POST_VERT, Shaders.COMPOSITE_FRAG);
    }

    public void resize(int width, int height) {
        disposeBuffers();
        if (width <= 0 || height <= 0) return;
        try {
            scene = buildScene(width, height);
            int bw = Math.max(1, width / 4), bh = Math.max(1, height / 4);
            bloomA = new FrameBuffer(Pixmap.Format.RGBA8888, bw, bh, false);
            bloomB = new FrameBuffer(Pixmap.Format.RGBA8888, bw, bh, false);
            linear(scene);
            linear(bloomA);
            linear(bloomB);
            enabled = true;
        } catch (RuntimeException e) {
            Gdx.app.error("Aetheris", "Post-processing disabled: " + e.getMessage());
            disposeBuffers();
        }
    }

    private static FrameBuffer buildScene(int width, int height) {
        try {
            // 24-бітна глибина: з 16 бітами далекі острови мерехтять
            GLFrameBuffer.FrameBufferBuilder builder = new GLFrameBuffer.FrameBufferBuilder(width, height);
            builder.addBasicColorTextureAttachment(Pixmap.Format.RGBA8888);
            builder.addDepthRenderBuffer(GL_DEPTH_COMPONENT24);
            return builder.build();
        } catch (RuntimeException e) {
            return new FrameBuffer(Pixmap.Format.RGBA8888, width, height, true);
        }
    }

    private static void linear(FrameBuffer buffer) {
        Texture texture = buffer.getColorBufferTexture();
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        texture.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
    }

    /** Починає рендер сцени у FBO. Повертає false, якщо пост-обробка вимкнена. */
    public boolean begin() {
        if (!enabled) return false;
        scene.begin();
        return true;
    }

    /** Завершує сцену й виводить оброблений кадр на екран. */
    public void end(float bloomStrength) {
        if (!enabled) return;
        scene.end();
        GL20 gl = Gdx.gl;
        gl.glDisable(GL20.GL_DEPTH_TEST);
        gl.glDisable(GL20.GL_BLEND);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glDepthMask(false);

        bloomA.begin();
        scene.getColorBufferTexture().bind(0);
        bright.bind();
        bright.setUniformi("u_texture", 0);
        bright.setUniformf("u_texel", 1f / scene.getWidth(), 1f / scene.getHeight());
        quad.render(bright, GL20.GL_TRIANGLES);
        bloomA.end();

        float tx = 1f / bloomA.getWidth(), ty = 1f / bloomA.getHeight();
        blur.bind();
        blur.setUniformi("u_texture", 0);
        for (int pass = 0; pass < 2; pass++) {
            float spread = 1f + pass * 1.2f;
            bloomB.begin();
            bloomA.getColorBufferTexture().bind(0);
            blur.bind();
            blur.setUniformf("u_dir", tx * spread, 0f);
            quad.render(blur, GL20.GL_TRIANGLES);
            bloomB.end();

            bloomA.begin();
            bloomB.getColorBufferTexture().bind(0);
            blur.bind();
            blur.setUniformf("u_dir", 0f, ty * spread);
            quad.render(blur, GL20.GL_TRIANGLES);
            bloomA.end();
        }

        bloomA.getColorBufferTexture().bind(1);
        scene.getColorBufferTexture().bind(0);
        composite.bind();
        composite.setUniformi("u_texture", 0);
        composite.setUniformi("u_bloom", 1);
        composite.setUniformf("u_bloomStrength", bloomStrength);
        quad.render(composite, GL20.GL_TRIANGLES);
        gl.glActiveTexture(GL20.GL_TEXTURE0);
        gl.glDepthMask(true);
    }

    private void disposeBuffers() {
        enabled = false;
        if (scene != null) scene.dispose();
        if (bloomA != null) bloomA.dispose();
        if (bloomB != null) bloomB.dispose();
        scene = null;
        bloomA = null;
        bloomB = null;
    }

    @Override
    public void dispose() {
        disposeBuffers();
        bright.dispose();
        blur.dispose();
        composite.dispose();
    }
}
