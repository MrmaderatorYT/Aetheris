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
 *
 * Музика генеративна: у кожного краю свій гул-бурдон і свій лад, а мелодію з окремих нот
 * складає секвенсер, темп і щільність якого залежать від швидкості гравця.
 */
public final class Sfx implements Disposable {
    private static final int RATE = 22050;
    /** Пентатоніка: дзвін кілець і кристалів піднімається нею з кожним наступним у серії. */
    private static final float[] SCALE = {1f, 1.125f, 1.25f, 1.5f, 1.6667f, 2f, 2.25f, 2.5f};

    /** Бурдони: 0..4 — краї за номером біома, 5 — відкрите небо. */
    private static final int DRONES = 6;
    private static final float DRONE_VOLUME = 0.30f;
    private static final float PLUCK_BASE = 220f;
    /** Тоніка мелодії кожного краю (Гц) та його лад у півтонах від тоніки. */
    private static final float[] ROOTS = {220f, 293.66f, 164.81f, 246.94f, 185f, 220f};
    private static final int[][] MODES = {
        {0, 2, 4, 7, 9, 12, 14, 16},      // луки: мажорна пентатоніка
        {0, 2, 4, 6, 7, 9, 11, 12},       // висоти: лідійський
        {0, 3, 5, 7, 10, 12, 15},         // ліс: мінорна пентатоніка
        {0, 1, 4, 5, 7, 8, 12},           // руїни: фригійський домінантовий
        {0, 2, 3, 7, 8, 12, 14},          // скелі: мінор
        {0, 7, 12, 14, 19},               // небо: квінти
    };
    /** Склад бурдона: тоніка (Гц) і відношення обертонів. */
    private static final float[] DRONE_ROOTS = {110f, 146.83f, 82.41f, 123.47f, 92.5f, 110f};
    private static final float[][] DRONE_PARTIALS = {
        {1f, 1.5f, 2f, 2.5f, 3f},
        {1f, 1.5f, 2f, 2.25f, 3.75f},
        {1f, 1.5f, 2f, 2.4f, 3f},
        {1f, 1.5f, 2f, 2.1333f, 2.5f},
        {1f, 1.5f, 2f, 2.4f, 3.6f},
        {1f, 1.5f, 2f, 3f},
    };

    private Sound wind, chime, whoosh, thunder, pluck;
    private final Music[] drone = new Music[DRONES];
    private final float[] droneVolume = new float[DRONES];
    private long windId = -1;
    private float windRetry = 1f;
    private boolean ready;
    private boolean enabled = true;
    private boolean suspended;

    // секвенсер
    private final Random random = new Random();
    private float beatTimer = 1.5f;
    private int beat, rest, noteIndex = 2;

    public Sfx() {
        try {
            // шлях беремо через Gdx.files: Android-бекенд приймає лише власні FileHandle
            FileHandle dir = Gdx.files.absolute(FileHandle.tempDirectory("aetheris").path());
            wind = Gdx.audio.newSound(write(dir.child("wind.wav"), synthWind()));
            chime = Gdx.audio.newSound(write(dir.child("chime.wav"), synthChime()));
            whoosh = Gdx.audio.newSound(write(dir.child("whoosh.wav"), synthWhoosh()));
            thunder = Gdx.audio.newSound(write(dir.child("thunder.wav"), synthThunder()));
            pluck = Gdx.audio.newSound(write(dir.child("pluck.wav"), synthPluck()));
            for (int i = 0; i < DRONES; i++) {
                drone[i] = Gdx.audio.newMusic(write(dir.child("drone" + i + ".wav"), synthDrone(DRONE_ROOTS[i], DRONE_PARTIALS[i])));
                drone[i].setLooping(true);
                drone[i].setVolume(0f);
            }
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
        if (!on) {
            silenceDrones();
            if (windId != -1) wind.setVolume(windId, 0f);
        }
    }

    private void silenceDrones() {
        for (int i = 0; i < DRONES; i++) {
            droneVolume[i] = 0f;
            if (drone[i].isPlaying()) drone[i].pause();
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

    /**
     * Музика, що реагує на гру.
     * @param speed01  швидкість гравця 0..1: що швидше, то частіші й вищі ноти
     * @param biome    край, у якому гравець (0..4), або -1 для відкритого неба: визначає бурдон і лад
     * @param awake    наскільки край пробуджений 0..1: додає другий голос
     * @param airborne у повітрі темп трохи жвавіший, ніж на землі
     */
    public void music(float dt, float speed01, int biome, float awake, boolean airborne) {
        if (!ready || suspended) return;
        int target = biome < 0 || biome >= DRONES - 1 ? DRONES - 1 : biome;

        // бурдони плавно перетікають один в одного; мовчазні ставимо на паузу, щоб не тримати зайві потоки
        float step = 0.22f * dt;
        for (int i = 0; i < DRONES; i++) {
            float goal = enabled && i == target ? DRONE_VOLUME : 0f;
            droneVolume[i] += MathUtils.clamp(goal - droneVolume[i], -step, step);
            if (droneVolume[i] > 0.004f) {
                if (!drone[i].isPlaying()) drone[i].play();
                drone[i].setVolume(droneVolume[i]);
            } else if (drone[i].isPlaying()) {
                drone[i].pause();
            }
        }
        if (!enabled) return;

        beatTimer -= dt;
        if (beatTimer > 0f) return;
        float interval = MathUtils.lerp(0.92f, 0.30f, speed01) * (airborne ? 1f : 1.15f);
        beatTimer = beatTimer < -1f ? interval : beatTimer + interval;
        beat++;
        if (rest > 0) {
            rest--;
            return;
        }
        if (beat % 16 == 0) rest = 2 + random.nextInt(2); // пауза між фразами
        if (random.nextFloat() > 0.34f + 0.50f * speed01 + 0.16f * awake) return;

        int[] mode = MODES[target];
        // мелодія блукає сусідніми ступенями ладу й відбивається від його країв
        noteIndex += random.nextInt(5) - 2;
        if (noteIndex < 0) noteIndex = -noteIndex;
        if (noteIndex >= mode.length) noteIndex = 2 * (mode.length - 1) - noteIndex;
        noteIndex = MathUtils.clamp(noteIndex, 0, mode.length - 1);
        boolean high = speed01 > 0.6f && random.nextFloat() < 0.35f;
        float volume = 0.10f + 0.13f * speed01;
        playNote(target, noteIndex, high, volume, random.nextFloat() * 0.6f - 0.3f);
        if (awake > 0.5f && beat % 4 == 0) {
            playNote(target, Math.min(noteIndex + 2, mode.length - 1), false, volume * 0.7f, random.nextFloat() * 0.6f - 0.3f);
        }
    }

    private void playNote(int target, int index, boolean high, float volume, float pan) {
        float freq = ROOTS[target] * (float) Math.pow(2.0, MODES[target][index] / 12.0) * (high ? 2f : 1f);
        float pitch = freq / PLUCK_BASE;
        // зсув висоти в SoundPool обмежений двома октавами — складаємо ноту в цей діапазон
        while (pitch > 2f) pitch *= 0.5f;
        while (pitch < 0.5f) pitch *= 2f;
        pluck.play(volume, pitch, pan);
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

    /** Гру згорнуто: музика замовкає, доки не повернемось. */
    public void pause() {
        suspended = true;
        if (!ready) return;
        for (int i = 0; i < DRONES; i++) if (drone[i].isPlaying()) drone[i].pause();
    }

    public void resume() {
        suspended = false; // бурдони, що мають звучати, запустить найближчий виклик music()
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

    /** М'яка нота-"калімба" для мелодії: чистий тон із коротким дзвінким початком. */
    private static float[] synthPluck() {
        int n = (int) (RATE * 1.7f);
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double phase = 2.0 * Math.PI * PLUCK_BASE * t;
            double env = Math.exp(-t * 3.0) * Math.min(1.0, t * 250.0) * Math.min(1.0, (1.7 - t) * 20.0);
            out[i] = (float) (env * (0.62 * Math.sin(phase)
                + 0.26 * Math.sin(phase * 2.0) * Math.exp(-t * 5.0)
                + 0.12 * Math.sin(phase * 4.0) * Math.exp(-t * 12.0)));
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

    /** Гул краю: тоніка з обертонами, кожен повільно "дихає". Частоти підігнані під цілу кількість періодів у петлі. */
    private static float[] synthDrone(float root, float[] partials) {
        final float seconds = 8f;
        int n = (int) (RATE * seconds);
        float[] out = new float[n];
        float total = 0f;
        for (int k = 0; k < partials.length; k++) {
            double f = Math.round(root * partials[k] * seconds) / (double) seconds;
            double tremolo = (k + 1) / (double) seconds;
            float gain = 0.34f / (1f + k * 0.55f);
            total += gain;
            double w = 2.0 * Math.PI * f / RATE, wt = 2.0 * Math.PI * tremolo / RATE;
            for (int i = 0; i < n; i++) {
                out[i] += gain * (float) ((0.6 + 0.4 * Math.sin(wt * i + k * 1.3)) * Math.sin(w * i));
            }
        }
        float scale = 0.7f / total;
        for (int i = 0; i < n; i++) out[i] *= scale;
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
        if (pluck != null) pluck.dispose();
        for (Music music : drone) if (music != null) music.dispose();
    }
}
