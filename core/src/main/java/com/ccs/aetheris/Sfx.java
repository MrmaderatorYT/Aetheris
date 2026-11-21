package com.ccs.aetheris;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;

import java.util.Random;

/**
 * Процедурний звук без аудіофайлів: хвилі синтезуються на старті, записуються у тимчасові WAV
 * і відтворюються стандартними Sound/Music. Якщо щось пішло не так — гра просто лишається без звуку.
 */
public final class Sfx implements Disposable {
    private static final int RATE = 22050;
    /** Пентатоніка: дзвін кілець і кристалів піднімається нею з кожним наступним у серії. */
    private static final float[] SCALE = {1f, 1.125f, 1.25f, 1.5f, 1.6667f, 2f, 2.25f, 2.5f};

    private Sound wind, chime, whoosh, thunder;
    private Music pad;
    private long windId = -1;
    private float windRetry = 1f;
    private boolean ready;
    private boolean enabled = true;

    public Sfx() {
        try {
            // шлях беремо через Gdx.files: Android-бекенд приймає лише власні FileHandle
            FileHandle dir = Gdx.files.absolute(FileHandle.tempDirectory("aetheris").path());
            wind = Gdx.audio.newSound(write(dir.child("wind.wav"), synthWind()));
            chime = Gdx.audio.newSound(write(dir.child("chime.wav"), synthChime()));
            whoosh = Gdx.audio.newSound(write(dir.child("whoosh.wav"), synthWhoosh()));
            thunder = Gdx.audio.newSound(write(dir.child("thunder.wav"), synthThunder()));
            pad = Gdx.audio.newMusic(write(dir.child("pad.wav"), synthPad()));
            pad.setLooping(true);
            pad.setVolume(0.35f);
            pad.play();
            ready = true;
        } catch (Throwable t) {
            Gdx.app.error("Aetheris", "Audio disabled: " + t);
            ready = false;
        }
    }

    /** Вмикає/вимикає весь звук (налаштування гравця). */
    public void setEnabled(boolean on) {
        enabled = on;
        if (!ready) return;
        if (on) {
            pad.play();
        } else {
            pad.pause();
            if (windId != -1) wind.setVolume(windId, 0f);
        }
    }

    /** Шум вітру: гучність і висота залежать від швидкості польоту. */
    public void update(float dt, float speed01, boolean airborne) {
        if (!ready) return;
        if (windId == -1) {
            // на Android звук вантажиться асинхронно — пробуємо запустити цикл, доки не вдасться
            windRetry -= dt;
            if (windRetry <= 0f) {
                windRetry = 0.5f;
                windId = wind.loop(0.05f);
            }
            return;
        }
        if (!enabled) return;
        float volume = 0.06f + (airborne ? 0.10f : 0f) + 0.55f * speed01 * speed01;
        wind.setVolume(windId, MathUtils.clamp(volume, 0f, 0.8f));
        wind.setPitch(windId, 0.7f + 0.9f * speed01);
    }

    public void chime(int step, float volume) {
        if (ready && enabled) chime.play(volume, SCALE[Math.abs(step) % SCALE.length], 0f);
    }

    public void chord() {
        if (!ready || !enabled) return;
        chime.play(0.5f, 1f, -0.3f);
        chime.play(0.4f, 1.25f, 0.3f);
        chime.play(0.35f, 1.5f, 0f);
    }

    public void whoosh(float volume, float pitch) {
        if (ready && enabled) whoosh.play(volume, pitch, 0f);
    }

    public void thunder(float volume) {
        if (ready && enabled) thunder.play(volume, 0.8f + MathUtils.random(0.4f), 0f);
    }

    public void pause() {
        if (ready) pad.pause();
    }

    public void resume() {
        if (ready && enabled) pad.play();
    }

    // ------------------------------------------------------------------ синтез

    private static float[] synthWind() {
        int n = RATE * 3, fade = RATE / 2;
        Random random = new Random(7);
        float[] raw = new float[n + fade];
        float low = 0f, low2 = 0f;
        for (int i = 0; i < raw.length; i++) {
            float white = random.nextFloat() * 2f - 1f;
            low += (white - low) * 0.06f;
            low2 += (low - low2) * 0.25f;
            float gust = 0.75f + 0.25f * MathUtils.sin(i / (float) RATE * MathUtils.PI2 * 0.6667f);
            raw[i] = low2 * gust * 5f;
        }
        // безшовна петля: хвіст плавно переходить у початок
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            if (i < fade) {
                float t = i / (float) fade;
                out[i] = raw[i] * t + raw[n + i] * (1f - t);
            } else {
                out[i] = raw[i];
            }
        }
        return out;
    }

    private static float[] synthChime() {
        int n = (int) (RATE * 1.4f);
        float[] out = new float[n];
        float f = 660f;
        for (int i = 0; i < n; i++) {
            float t = i / (float) RATE;
            float env = (float) Math.exp(-t * 3.2f) * Math.min(1f, t * 400f);
            out[i] = env * (0.6f * MathUtils.sin(MathUtils.PI2 * f * t)
                + 0.25f * MathUtils.sin(MathUtils.PI2 * f * 2.76f * t) * (float) Math.exp(-t * 6f)
                + 0.12f * MathUtils.sin(MathUtils.PI2 * f * 5.4f * t) * (float) Math.exp(-t * 10f));
        }
        return out;
    }

    private static float[] synthWhoosh() {
        int n = (int) (RATE * 0.7f);
        Random random = new Random(11);
        float[] out = new float[n];
        float low = 0f, band = 0f;
        for (int i = 0; i < n; i++) {
            float t = i / (float) n;
            float cutoff = 0.04f + 0.3f * MathUtils.sin(t * MathUtils.PI);
            float white = random.nextFloat() * 2f - 1f;
            low += (white - low) * cutoff;
            band += (low - band) * 0.5f;
            float env = MathUtils.sin(t * MathUtils.PI);
            out[i] = band * env * env * 2.2f;
        }
        return out;
    }

    private static float[] synthThunder() {
        int n = (int) (RATE * 1.8f);
        Random random = new Random(23);
        float[] out = new float[n];
        float low = 0f, low2 = 0f;
        for (int i = 0; i < n; i++) {
            float t = i / (float) RATE;
            float white = random.nextFloat() * 2f - 1f;
            low += (white - low) * 0.02f;
            low2 += (low - low2) * 0.1f;
            float env = (float) Math.exp(-t * 2.2f) * Math.min(1f, t * 60f);
            out[i] = low2 * env * 14f;
        }
        return out;
    }

    private static float[] synthPad() {
        float seconds = 12f;
        int n = (int) (RATE * seconds);
        float[] out = new float[n];
        // ноти підігнані під цілу кількість періодів у петлі, тож стик не чути
        float[] notes = {110f, 164.83f, 220f, 277.17f, 329.67f, 493.92f};
        float[] gains = {0.30f, 0.22f, 0.20f, 0.14f, 0.12f, 0.06f};
        for (int k = 0; k < notes.length; k++) {
            float f = Math.round(notes[k] * seconds) / seconds;
            float trem = (k + 1) / seconds;
            for (int i = 0; i < n; i++) {
                float t = i / (float) RATE;
                float lfo = 0.6f + 0.4f * MathUtils.sin(MathUtils.PI2 * trem * t + k * 1.3f);
                out[i] += gains[k] * lfo * (float) Math.sin(MathUtils.PI2 * f * t);
            }
        }
        for (int i = 0; i < n; i++) out[i] *= 0.6f;
        return out;
    }

    private static FileHandle write(FileHandle file, float[] samples) {
        int dataLength = samples.length * 2;
        byte[] bytes = new byte[44 + dataLength];
        putAscii(bytes, 0, "RIFF");
        putInt(bytes, 4, 36 + dataLength);
        putAscii(bytes, 8, "WAVE");
        putAscii(bytes, 12, "fmt ");
        putInt(bytes, 16, 16);
        putShort(bytes, 20, 1);        // PCM
        putShort(bytes, 22, 1);        // моно
        putInt(bytes, 24, RATE);
        putInt(bytes, 28, RATE * 2);
        putShort(bytes, 32, 2);
        putShort(bytes, 34, 16);
        putAscii(bytes, 36, "data");
        putInt(bytes, 40, dataLength);
        for (int i = 0; i < samples.length; i++) {
            int v = (int) (MathUtils.clamp(samples[i], -1f, 1f) * 32767f);
            putShort(bytes, 44 + i * 2, v);
        }
        file.writeBytes(bytes, false);
        return file;
    }

    private static void putAscii(byte[] b, int o, String s) {
        for (int i = 0; i < s.length(); i++) b[o + i] = (byte) s.charAt(i);
    }

    private static void putInt(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
        b[o + 2] = (byte) (v >> 16);
        b[o + 3] = (byte) (v >> 24);
    }

    private static void putShort(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
    }

    @Override
    public void dispose() {
        if (wind != null) wind.dispose();
        if (chime != null) chime.dispose();
        if (whoosh != null) whoosh.dispose();
        if (thunder != null) thunder.dispose();
        if (pad != null) pad.dispose();
    }
}
