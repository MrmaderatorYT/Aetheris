package com.ccs.aetheris;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;

/**
 * Android-растеризатор: системний Roboto (кирилиця є на кожному пристрої з Android 5.0+) через Paint/Canvas.
 * Малює програмно в невеликий Bitmap, тож може викликатися з GL-потоку.
 */
public final class AndroidGlyphRasterizer implements GlyphRasterizer {
    private static final int MARGIN = 2; // getTextBounds буває на піксель тіснішим за згладжений растр

    // один Paint на всі літери: створення Paint і зміна гарнітури — дорогі операції
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint.FontMetrics fontMetrics = new Paint.FontMetrics();
    private final Canvas canvas = new Canvas();
    private final Rect bounds = new Rect();
    private int[] argb = new int[0];

    public AndroidGlyphRasterizer() {
        paint.setTypeface(pickTypeface());
        paint.setColor(0xFFFFFFFF);
        paint.setStyle(Paint.Style.FILL);
    }

    /** Напівжирне накреслення краще читається в HUD; на старих API беремо найближче доступне. */
    private static Typeface pickTypeface() {
        Typeface face = null;
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                face = Typeface.create(Typeface.SANS_SERIF, 600, false); // довільна вага з'явилась в API 28
            } catch (RuntimeException ignored) {
                // прошивка з нестандартним набором шрифтів — нижче є запасні варіанти
            }
        }
        // Roboto Medium є з API 21; якщо родини немає, create() сам повертає типовий шрифт
        if (face == null) face = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        if (face == null) face = Typeface.SANS_SERIF;
        return face;
    }

    @Override
    public float[] metrics(int pixelSize) {
        paint.setTextSize(pixelSize);
        paint.getFontMetrics(fontMetrics);
        float ascent = -fontMetrics.ascent; // в Android висхідна частина від'ємна (вісь Y униз)
        float descent = fontMetrics.descent;
        return new float[] {ascent, descent, ascent + descent + fontMetrics.leading};
    }

    @Override
    public Glyph rasterize(char c, int pixelSize) {
        paint.setTextSize(pixelSize);
        String text = String.valueOf(c);
        // до API 23 перевірити наявність гліфа нічим — там покладаємось на системний fallback
        if (Build.VERSION.SDK_INT >= 23 && !paint.hasGlyph(text)) return null;

        Glyph glyph = new Glyph();
        glyph.advance = paint.measureText(text);
        glyph.alpha = new byte[0];

        // для пробілу getTextBounds повертає порожній прямокутник — це гліф без растру, а не помилка
        paint.getTextBounds(text, 0, 1, bounds);
        if (bounds.isEmpty()) return glyph;

        int w = bounds.width() + 2 * MARGIN;
        int h = bounds.height() + 2 * MARGIN;
        int originX = MARGIN - bounds.left; // позиція пера всередині растру
        int originY = MARGIN - bounds.top;  // базова лінія всередині растру
        if (argb.length < w * h) argb = new int[w * h];

        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try {
            canvas.setBitmap(bitmap);
            canvas.drawText(text, originX, originY, paint);
            // у пам'яті Bitmap зберігає premultiplied ARGB, але альфа-канал — це і є покриття, а getPixels
            // повертає вже розмножені назад кольори; беремо лише альфу, тож множення нам не шкодить
            bitmap.getPixels(argb, 0, w, 0, 0, w, h);
        } finally {
            canvas.setBitmap(null);
            bitmap.recycle(); // нативну пам'ять віддаємо одразу, а не чекаємо на GC
        }

        // обрізання до фактичного чорнила
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if ((argb[row + x] >>> 24) != 0) {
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
        glyph.left = minX - originX;
        glyph.top = originY - minY;
        glyph.alpha = new byte[glyph.width * glyph.height];
        for (int y = 0; y < glyph.height; y++) {
            int src = (minY + y) * w + minX;
            int dst = y * glyph.width;
            for (int x = 0; x < glyph.width; x++) glyph.alpha[dst + x] = (byte) (argb[src + x] >>> 24);
        }
        return glyph;
    }
}
