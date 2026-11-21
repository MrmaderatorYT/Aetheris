package com.ccs.aetheris.desktop;

import com.ccs.aetheris.GlyphRasterizer;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

/**
 * Десктопний растеризатор: системний гротеск через Java2D у BufferedImage.
 * Працює лише в пам'яті й ніколи не відкриває вікно чи дисплей: на macOS AWT поруч із GLFW
 * (-XstartOnFirstThread) зависає, тому лаунчер вмикає java.awt.headless до першого звернення до AWT.
 */
public final class AwtGlyphRasterizer implements GlyphRasterizer {
    static {
        // страховка, якщо лаунчер забув: поки AWT не ініціалізовано, прапорець ще діє.
        // Чи він справді подіяв, перевіряє конструктор.
        if (System.getProperty("java.awt.headless") == null) System.setProperty("java.awt.headless", "true");
    }

    private static final int MARGIN = 2; // запас під згладжені краї

    // згладжування + дробові метрики: кроки літер не округлюються до цілих на рівні шрифту
    private final FontRenderContext context = new FontRenderContext(null, true, true);
    private final char[] one = new char[1];
    private Font font;
    private int fontSize = -1;
    private BufferedImage canvas;
    private Graphics2D graphics;

    /**
     * @throws IllegalStateException якщо AWT уже зафіксував НЕ headless-режим (прапорець "false" або хтось
     *         звернувся до AWT раніше за лаунчер)
     */
    public AwtGlyphRasterizer() {
        // AWT читає прапорець один раз і запам'ятовує: пізній setProperty нічого не міняє. Без headless перший
        // же шрифт підніме AppKit/X11, і на macOS гра мовчки зависне поруч із GLFW — краще зрозуміла помилка
        // одразу. isHeadless() лише читає запам'ятоване значення і сам Toolkit не запускає.
        if (!GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("AWT is already running in non-headless mode. AwtGlyphRasterizer needs "
                + "java.awt.headless=true BEFORE the first AWT call: set it as the first line of main() "
                + "or pass -Djava.awt.headless=true");
        }
    }

    @Override
    public float[] metrics(int pixelSize) {
        LineMetrics lm = font(pixelSize).getLineMetrics("Hg", context);
        float ascent = lm.getAscent(), descent = lm.getDescent();
        return new float[] {ascent, descent, ascent + descent + lm.getLeading()};
    }

    @Override
    public Glyph rasterize(char c, int pixelSize) {
        Font f = font(pixelSize);
        if (!f.canDisplay(c)) return null;
        one[0] = c;
        GlyphVector vector = f.createGlyphVector(context, one);
        if (vector.getNumGlyphs() == 0 || vector.getGlyphCode(0) == f.getMissingGlyphCode()) return null;

        Glyph glyph = new Glyph();
        glyph.advance = vector.getGlyphMetrics(0).getAdvanceX();
        glyph.alpha = new byte[0];

        // контур малюється як векторна фігура: чисте покриття 0..255 без системного хінтингу та гами тексту
        Shape outline = vector.getOutline();
        Rectangle2D box = outline.getBounds2D();
        if (box.isEmpty()) return glyph; // пробіл

        int x0 = (int) Math.floor(box.getMinX()) - MARGIN;
        int y0 = (int) Math.floor(box.getMinY()) - MARGIN; // вісь Y униз, базова лінія в нулі
        int w = (int) Math.ceil(box.getMaxX()) + MARGIN - x0;
        int h = (int) Math.ceil(box.getMaxY()) + MARGIN - y0;
        Graphics2D g = canvas(w, h);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.WHITE);
        g.translate(-x0, -y0);
        g.fill(outline);
        g.translate(x0, y0);

        // обрізання до фактичного чорнила
        byte[] gray = ((DataBufferByte) canvas.getRaster().getDataBuffer()).getData();
        int stride = canvas.getWidth();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            int row = y * stride;
            for (int x = 0; x < w; x++) {
                if (gray[row + x] != 0) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    maxY = y;
                }
            }
        }
        if (maxX < 0) return glyph;

        glyph.width = maxX - minX + 1;
        glyph.height = maxY - minY + 1;
        glyph.left = x0 + minX;
        glyph.top = -(y0 + minY);
        glyph.alpha = new byte[glyph.width * glyph.height];
        for (int y = 0; y < glyph.height; y++) {
            System.arraycopy(gray, (minY + y) * stride + minX, glyph.alpha, y * glyph.width, glyph.width);
        }
        return glyph;
    }

    private Font font(int pixelSize) {
        if (font == null || fontSize != pixelSize) {
            // логічний SansSerif є на кожній ОС і сам добирає гарнітуру з кирилицею
            font = new Font(Font.SANS_SERIF, Font.BOLD, pixelSize);
            fontSize = pixelSize;
        }
        return font;
    }

    /** Спільне полотно, що лише росте: не створюємо зображення на кожну літеру. */
    private Graphics2D canvas(int w, int h) {
        if (canvas == null || canvas.getWidth() < w || canvas.getHeight() < h) {
            if (graphics != null) graphics.dispose();
            int cw = Math.max(w, canvas == null ? 64 : canvas.getWidth());
            int ch = Math.max(h, canvas == null ? 64 : canvas.getHeight());
            canvas = new BufferedImage(cw, ch, BufferedImage.TYPE_BYTE_GRAY);
            graphics = canvas.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        }
        return graphics;
    }
}
