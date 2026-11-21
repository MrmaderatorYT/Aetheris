package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;

import java.nio.ByteBuffer;

/**
 * Збирає BitmapFont libGDX із гліфів системного шрифту (українська + латиниця для HUD).
 * Файлів .fnt/.png у грі немає: атлас і метрики будуються в пам'яті під час запуску.
 * Викликати лише з GL-потоку (створюється текстура).
 */
public final class FontBuilder {
    /** ASCII 32..126 + full Ukrainian alphabet upper & lower (incl. Є І Ї Ґ є і ї ґ) + typographic extras: ’ ʼ « » — – … · × № ° */
    public static final String CHARSET = buildCharset();

    private static final int MAX_ATLAS = 2048; // більше не тягнуть старі GLES2-пристрої
    private static final int GAP = 1;          // проміжок між комірками, щоб лінійний фільтр не чіпляв сусіда

    // темний синьо-фіолетовий контур: на яскравому небі білий текст без нього зникає
    private static final float OUTLINE_R = 0.07f, OUTLINE_G = 0.06f, OUTLINE_B = 0.14f;
    private static final float OUTLINE_ALPHA = 0.8f;

    private FontBuilder() {
    }

    public static BitmapFont build(GlyphRasterizer rasterizer, int pixelSize) {
        if (pixelSize < 4) pixelSize = 4;

        float[] metrics = rasterizer.metrics(pixelSize);
        float ascent = metric(metrics, 0, pixelSize * 0.93f);
        float descent = metric(metrics, 1, pixelSize * 0.25f);
        float lineHeight = Math.max(metric(metrics, 2, pixelSize * 1.18f), ascent + descent);

        // --- растеризація всіх символів (null = шрифт не вміє, тихо пропускаємо)
        int total = CHARSET.length();
        char[] chars = new char[total];
        GlyphRasterizer.Glyph[] glyphs = new GlyphRasterizer.Glyph[total];
        int count = 0;
        for (int i = 0; i < total; i++) {
            char c = CHARSET.charAt(i);
            GlyphRasterizer.Glyph g = rasterizer.rasterize(c, pixelSize);
            if (g == null) continue;
            if (g.width <= 0 || g.height <= 0 || g.alpha == null || g.alpha.length < g.width * g.height) {
                g.width = 0; // порожній або зіпсований растр поводиться як пробіл
                g.height = 0;
            }
            chars[count] = c;
            glyphs[count++] = g;
        }

        // --- розкладка: найменший атлас, у який усе влазить; якщо не влазить у 2048 — тоншає контур
        int[] order = sortByHeight(glyphs, count);
        int[] cellX = new int[count];
        int[] cellY = new int[count];
        int needed = 0;
        for (int i = 0; i < count; i++) if (glyphs[i].width > 0) needed++;

        int radius = Math.max(2, pixelSize / 14);
        int pad = 0, atlasW = 0, atlasH = 0;
        boolean packed = false;
        for (; radius >= 0 && !packed; radius--) {
            pad = radius > 0 ? radius + 1 : 0; // +1: кільце нульової альфи довкола м'якого краю
            for (int h = 64; h <= MAX_ATLAS && !packed; h *= 2) {
                for (int w = h; w <= Math.min(MAX_ATLAS, h * 2) && !packed; w *= 2) {
                    if (pack(glyphs, order, count, pad, w, h, cellX, cellY) == needed) {
                        atlasW = w;
                        atlasH = h;
                        packed = true;
                    }
                }
            }
            if (packed) break;
        }
        if (!packed) {
            // завеликий кегль: краще шрифт без кількох літер, ніж виняток під час запуску
            radius = 0;
            pad = 0;
            atlasW = atlasH = MAX_ATLAS;
            pack(glyphs, order, count, pad, atlasW, atlasH, cellX, cellY);
        }

        // --- атлас: прозорий, але вже кольору контуру, щоб фільтрація не давала чорної облямівки
        final Pixmap atlas = new Pixmap(atlasW, atlasH, Pixmap.Format.RGBA8888);
        atlas.setBlending(Pixmap.Blending.None);
        atlas.setColor(OUTLINE_R, OUTLINE_G, OUTLINE_B, 0f);
        atlas.fill();
        ByteBuffer pixels = atlas.getPixels();

        int maxCell = 1;
        for (int i = 0; i < count; i++) {
            maxCell = Math.max(maxCell, (glyphs[i].width + 2 * pad) * (glyphs[i].height + 2 * pad));
        }
        int[] halo = new int[maxCell];
        int[] kernel = outlineKernel(radius, pad);

        // --- метрики шрифту в термінах libGDX
        BitmapFont.BitmapFontData data = new BitmapFont.BitmapFontData();
        data.name = "system-" + pixelSize;
        data.flipped = false;
        data.markupEnabled = false;
        // libGDX віднімає ці поля від першого/останнього гліфа рядка: контур не зсуває і не розширює текст
        data.padLeft = data.padRight = data.padTop = data.padBottom = pad;

        int baseLine = Math.round(ascent); // px від верху рядкової комірки до базової лінії
        float maxDescender = 0f;
        BitmapFont.Glyph space = null;

        for (int i = 0; i < count; i++) {
            GlyphRasterizer.Glyph g = glyphs[i];
            BitmapFont.Glyph out = new BitmapFont.Glyph();
            out.id = chars[i];
            out.page = 0;
            out.xadvance = Math.max(0, Math.round(g.advance)); // контур НЕ збільшує крок пера
            if (g.width > 0) {
                if (cellX[i] < 0) continue; // не влізло в аварійний атлас
                bake(g, pad, kernel, halo, pixels, atlasW, cellX[i], cellY[i]);
                out.srcX = cellX[i];
                out.srcY = cellY[i];
                out.width = g.width + 2 * pad;
                out.height = g.height + 2 * pad;
                out.xoffset = g.left - pad;
                // yoffset = -(висота квада + відстань від верху комірки до верху квада)
                out.yoffset = -(out.height + (baseLine - g.top - pad));
                maxDescender = Math.max(maxDescender, g.height - g.top);
            } else {
                // невидимий гліф: ширина = крок, щоб кінцеві пробіли враховувались у ширині рядка (як у BitmapFontData.load)
                out.width = out.xadvance + 2 * pad;
                out.height = 0;
                out.xoffset = -pad;
                out.yoffset = 0;
            }
            data.setGlyph(chars[i], out);
            if (chars[i] == ' ') space = out;
        }

        if (space == null) {
            // без пробілу GlyphLayout не вміє переносити рядки
            space = new BitmapFont.Glyph();
            space.id = ' ';
            space.xadvance = Math.max(1, Math.round(pixelSize * 0.28f));
            space.width = space.xadvance + 2 * pad;
            space.xoffset = -pad;
            data.setGlyph(' ', space);
        }

        float capHeight = inkHeight(glyphs, chars, count, "HMNBDEFKTIXZ", pixelSize * 0.72f);
        float xHeight = inkHeight(glyphs, chars, count, "xzvwnou", pixelSize * 0.52f);
        data.lineHeight = Math.max(1, Math.round(lineHeight));
        data.capHeight = capHeight;
        data.xHeight = xHeight;
        data.ascent = baseLine - capHeight;  // малювання в y ставить верх великих літер рівно в y
        data.descent = -maxDescender;        // у libGDX від'ємний
        data.down = -data.lineHeight;
        data.spaceXadvance = space.xadvance;

        // керована текстура: Android може втратити GL-контекст, тому растр лишається в пам'яті для перезаливки
        Texture texture = new Texture(new PixmapTextureData(atlas, null, false, false, true)) {
            @Override
            public void dispose() {
                super.dispose();
                if (!atlas.isDisposed()) atlas.dispose();
            }
        };
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

        BitmapFont font = new BitmapFont(data, new TextureRegion(texture), true);
        font.setOwnsTexture(true);
        font.getData().markupEnabled = false;
        return font;
    }

    // ------------------------------------------------------------------ набір символів

    private static String buildCharset() {
        StringBuilder sb = new StringBuilder(192);
        for (char c = 32; c <= 126; c++) sb.append(c);
        // Поза коментарями тут лише ASCII: зібраний не в UTF-8 файл інакше мовчки втратив би ці літери
        // (відсутні гліфи пропускаються без помилки), тому все задано кодами.
        // А..Я та а..я без російських Ъ Ы Э
        for (char c = 0x0410; c <= 0x044F; c++) {
            if (c == 0x042A || c == 0x042B || c == 0x042D || c == 0x044A || c == 0x044B || c == 0x044D) continue;
            sb.append(c);
        }
        sb.append("\u0404\u0406\u0407\u0490"); // Є І Ї Ґ
        sb.append("\u0454\u0456\u0457\u0491"); // є і ї ґ
        sb.append("\u2019\u02BC\u00AB\u00BB"); // ’ ʼ « »
        sb.append("\u2014\u2013\u2026\u00B7"); // — – … ·
        sb.append("\u00D7\u2116\u00B0");       // × № °
        return sb.toString();
    }

    // ------------------------------------------------------------------ пакування

    /** Індекси гліфів від найвищого до найнижчого: полиці виходять щільними. */
    private static int[] sortByHeight(GlyphRasterizer.Glyph[] glyphs, int count) {
        int[] order = new int[count];
        for (int i = 0; i < count; i++) {
            int j = i;
            while (j > 0 && glyphs[order[j - 1]].height < glyphs[i].height) {
                order[j] = order[j - 1];
                j--;
            }
            order[j] = i;
        }
        return order;
    }

    /** Полицеве пакування. @return скільки гліфів розміщено; для нерозміщених cellX = -1. */
    private static int pack(GlyphRasterizer.Glyph[] glyphs, int[] order, int count, int pad, int atlasW, int atlasH,
                            int[] cellX, int[] cellY) {
        int x = GAP, y = GAP, shelf = 0, placed = 0;
        for (int n = 0; n < count; n++) {
            int i = order[n];
            cellX[i] = -1;
            GlyphRasterizer.Glyph g = glyphs[i];
            if (g.width <= 0) continue;
            int w = g.width + 2 * pad, h = g.height + 2 * pad;
            if (x + w + GAP > atlasW) {
                x = GAP;
                y += shelf + GAP;
                shelf = 0;
            }
            if (x + w + GAP > atlasW || y + h + GAP > atlasH) continue;
            cellX[i] = x;
            cellY[i] = y;
            x += w + GAP;
            shelf = Math.max(shelf, h);
            placed++;
        }
        return placed;
    }

    // ------------------------------------------------------------------ контур

    /** Профіль контуру: суцільний до radius-0.5 px від краю літери, далі м'яко гасне до нуля на radius+1. */
    private static int[] outlineKernel(int radius, int pad) {
        int size = 2 * pad + 1;
        int[] kernel = new int[size * size];
        if (radius <= 0) return kernel;
        float solid = radius - 0.5f, fade = 1.5f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - pad, dy = y - pad;
                float t = (solid + fade - (float) Math.sqrt(dx * dx + dy * dy)) / fade;
                t = t < 0f ? 0f : (t > 1f ? 1f : t);
                kernel[y * size + x] = Math.round(t * t * (3f - 2f * t) * 255f);
            }
        }
        return kernel;
    }

    /** Малює в атлас одну комірку: розширений темний контур, а поверх нього біле тіло літери. */
    private static void bake(GlyphRasterizer.Glyph g, int pad, int[] kernel, int[] halo, ByteBuffer pixels,
                             int atlasW, int cellX, int cellY) {
        int gw = g.width, gh = g.height;
        int cw = gw + 2 * pad, ch = gh + 2 * pad;
        byte[] alpha = g.alpha;
        for (int i = 0, n = cw * ch; i < n; i++) halo[i] = 0;

        if (pad > 0) {
            int size = 2 * pad + 1;
            for (int sy = 0; sy < gh; sy++) {
                for (int sx = 0; sx < gw; sx++) {
                    int si = sy * gw + sx;
                    int v = alpha[si] & 0xFF;
                    if (v == 0) continue;
                    // повністю внутрішній піксель нічого не додає до контуру (його сусіди ближчі до будь-якої зовнішньої точки)
                    if (v == 255 && sx > 0 && sy > 0 && sx < gw - 1 && sy < gh - 1
                        && alpha[si - 1] == -1 && alpha[si + 1] == -1 && alpha[si - gw] == -1 && alpha[si + gw] == -1) {
                        continue;
                    }
                    // розширення "максимумом": ядро з центром у (sx+pad, sy+pad) завжди в межах комірки
                    for (int ky = 0; ky < size; ky++) {
                        int row = (sy + ky) * cw + sx;
                        int krow = ky * size;
                        for (int kx = 0; kx < size; kx++) {
                            int value = v * kernel[krow + kx];
                            if (value > halo[row + kx]) halo[row + kx] = value;
                        }
                    }
                }
            }
        }

        for (int y = 0; y < ch; y++) {
            int gy = y - pad;
            int dst = ((cellY + y) * atlasW + cellX) * 4;
            for (int x = 0; x < cw; x++, dst += 4) {
                int gx = x - pad;
                float body = (gx >= 0 && gy >= 0 && gx < gw && gy < gh) ? (alpha[gy * gw + gx] & 0xFF) / 255f : 0f;
                float under = halo[y * cw + x] / 65025f * OUTLINE_ALPHA * (1f - body);
                float a = body + under;
                if (a <= 0f) continue;
                // НЕ premultiplied: колір = зважена суміш білого тіла й темного контуру, альфа окремо
                float white = body / a;
                pixels.put(dst, (byte) Math.round((OUTLINE_R + (1f - OUTLINE_R) * white) * 255f));
                pixels.put(dst + 1, (byte) Math.round((OUTLINE_G + (1f - OUTLINE_G) * white) * 255f));
                pixels.put(dst + 2, (byte) Math.round((OUTLINE_B + (1f - OUTLINE_B) * white) * 255f));
                pixels.put(dst + 3, (byte) Math.round(Math.min(1f, a) * 255f));
            }
        }
    }

    // ------------------------------------------------------------------ дрібниці

    private static float metric(float[] metrics, int index, float fallback) {
        if (metrics == null || metrics.length <= index) return fallback;
        float v = metrics[index];
        return v > 0f && !Float.isNaN(v) && !Float.isInfinite(v) ? v : fallback;
    }

    /** Висота над базовою лінією першої наявної літери зі списку (так само capHeight/xHeight шукає сам libGDX). */
    private static float inkHeight(GlyphRasterizer.Glyph[] glyphs, char[] chars, int count, String candidates,
                                   float fallback) {
        for (int k = 0; k < candidates.length(); k++) {
            char c = candidates.charAt(k);
            for (int i = 0; i < count; i++) {
                if (chars[i] == c && glyphs[i].height > 0 && glyphs[i].top > 0) return glyphs[i].top;
            }
        }
        return fallback;
    }
}
