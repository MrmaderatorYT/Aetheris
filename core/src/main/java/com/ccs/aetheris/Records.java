package com.ccs.aetheris;

import com.badlogic.gdx.Preferences;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/** Локальна таблиця рекордів: три незалежні списки найкращих часів, що зберігаються в Preferences. */
public final class Records {
    public static final int CRYSTALS = 0, SPARKS = 1, EVERYTHING = 2;
    public static final int CATEGORIES = 3;
    public static final int ROWS = 5;

    // Формат значення: "секунди@епоха_мс;секунди@епоха_мс;..." у порядку місць.
    // '@', а не ':' — щоб при ручному редагуванні "7:05" не сприймалось як валідний запис.
    private static final String[] KEYS = {"records_crystals", "records_sparks", "records_everything"};
    private static final char ENTRY_SEP = ';';
    private static final char FIELD_SEP = '@';
    // TimeZone.getDefault() щоразу клонує об'єкт, тому пояс звіряємо раз на секунду, а не на кожен виклик date().
    private static final long ZONE_CHECK_NANOS = 1_000_000_000L;

    private final Preferences prefs;
    // Усе тримаємо в масивах: time()/count() викликаються щокадру під час малювання UI.
    private final float[][] times = new float[CATEGORIES][ROWS];
    private final long[][] stamps = new long[CATEGORIES][ROWS];
    // Дату форматуємо ліниво при першому читанні й кешуємо, щоб не смітити рядками щокадру.
    // Кеш дійсний лише для поясу zone: дата залежить і від мітки часу, і від поясу пристрою.
    private final String[][] dates = new String[CATEGORIES][ROWS];
    private TimeZone zone;
    private Calendar calendar;
    private long zoneCheckedAt;
    private final int[] counts = new int[CATEGORIES];
    private final StringBuilder sb = new StringBuilder(160);

    public Records(Preferences prefs) {
        this.prefs = prefs;
        for (int c = 0; c < CATEGORIES; c++) load(c);
    }

    /** Inserts a finishing time (seconds). Persists immediately (flush). @return 1-based rank if it entered the table, otherwise 0. */
    public int submit(int category, float seconds) {
        if (category < 0 || category >= CATEGORIES) return 0;
        // !(x > 0) відсікає і NaN, і нуль, і від'ємні одним порівнянням.
        if (!(seconds > 0f) || Float.isInfinite(seconds)) return 0;
        int rank = insert(category, seconds, System.currentTimeMillis());
        if (rank > 0) save(category);
        return rank;
    }

    public int count(int category) {
        if (category < 0 || category >= CATEGORIES) return 0;
        return counts[category];
    }

    public float time(int category, int row) {
        if (category < 0 || category >= CATEGORIES) return 0f;
        if (row < 0 || row >= counts[category]) return 0f;
        return times[category][row];
    }

    public String date(int category, int row) {
        if (category < 0 || category >= CATEGORIES) return "";
        if (row < 0 || row >= counts[category]) return "";
        syncZone();
        String d = dates[category][row];
        if (d == null) {
            d = formatDate(calendar, stamps[category][row]);
            dates[category][row] = d;
        }
        return d;
    }

    public void clear() {
        for (int c = 0; c < CATEGORIES; c++) {
            counts[c] = 0;
            for (int r = 0; r < ROWS; r++) dates[c][r] = null;
        }
        if (prefs == null) return;
        try {
            for (int c = 0; c < CATEGORIES; c++) prefs.remove(KEYS[c]);
            prefs.flush();
        } catch (RuntimeException ignored) {
            // Збій диска не має валити гру: у пам'яті таблиці вже порожні.
        }
    }

    /** "m:ss" below one hour (e.g. "7:05", "59:59"), "h:mm:ss" from one hour up. Fractions are truncated. Negative/NaN -> "0:00". */
    public static String formatTime(float seconds) {
        // Нескінченність теж показуємо як "0:00": інакше вийшли б години на 16 цифр.
        if (!(seconds > 0f) || Float.isInfinite(seconds)) return "0:00";
        long total = (long) seconds;
        long h = total / 3600L;
        int m = (int) (total / 60L % 60L);
        int s = (int) (total % 60L);
        StringBuilder out = new StringBuilder(10);
        if (h > 0L) {
            out.append(h).append(':');
            if (m < 10) out.append('0');
        }
        out.append(m).append(':');
        if (s < 10) out.append('0');
        out.append(s);
        return out.toString();
    }

    /** Скидає кеш дат, якщо пояс пристрою змінився, поки гра працює (подорож, автооновлення поясу). */
    private void syncZone() {
        // nanoTime, а не currentTimeMillis: переведення годинника назад не має заморозити перевірку.
        long now = System.nanoTime();
        if (calendar != null && now - zoneCheckedAt < ZONE_CHECK_NANOS) return;
        zoneCheckedAt = now;
        TimeZone current = TimeZone.getDefault();
        // За правилами, а не за посиланням: getDefault() повертає новий клон навіть для того самого поясу.
        if (calendar != null && current.getID().equals(zone.getID()) && current.hasSameRules(zone)) return;
        zone = current;
        // Явно григоріанський: Calendar.getInstance() у тайській локалі дав би буддійський рік.
        calendar = new GregorianCalendar(current);
        // Скидаємо всі рядки разом, інакше в одній таблиці опинились би дати з різних поясів.
        for (int c = 0; c < CATEGORIES; c++) {
            for (int r = 0; r < ROWS; r++) dates[c][r] = null;
        }
    }

    /** Вставка зі збереженням порядку. @return місце (з 1) або 0, якщо час не потрапив у таблицю. */
    private int insert(int c, float seconds, long stamp) {
        float[] t = times[c];
        int n = counts[c];
        // "<=" ставить новий запис ПІСЛЯ рівних: при однаковому часі вище той, хто був раніше.
        int pos = 0;
        while (pos < n && t[pos] <= seconds) pos++;
        if (pos >= ROWS) return 0;
        int last = n < ROWS ? n : ROWS - 1; // якщо таблиця повна — найгірший рядок випадає
        for (int i = last; i > pos; i--) {
            t[i] = t[i - 1];
            stamps[c][i] = stamps[c][i - 1];
            dates[c][i] = dates[c][i - 1];
        }
        t[pos] = seconds;
        stamps[c][pos] = stamp;
        dates[c][pos] = null;
        if (n < ROWS) counts[c] = n + 1;
        return pos + 1;
    }

    private void load(int c) {
        counts[c] = 0;
        if (prefs == null) return;
        String raw;
        try {
            raw = prefs.getString(KEYS[c], "");
        } catch (RuntimeException e) {
            // На Android getString кидає ClassCastException, якщо під ключем лежить не рядок.
            return;
        }
        if (raw == null) return;
        int len = raw.length();
        int start = 0;
        while (start <= len) {
            int end = raw.indexOf(ENTRY_SEP, start);
            if (end < 0) end = len;
            if (end > start) parseEntry(c, raw, start, end);
            start = end + 1;
        }
    }

    /** Розбирає один запис; будь-яке відхилення від формату — запис мовчки пропускаємо, решту лишаємо. */
    private void parseEntry(int c, String raw, int start, int end) {
        // Шукаємо лише в межах запису: indexOf до кінця рядка робив би розбір сміття без '@' квадратичним.
        int sep = -1;
        for (int i = start; i < end; i++) {
            if (raw.charAt(i) != FIELD_SEP) continue;
            if (sep >= 0) return;                                   // зайвий роздільник
            sep = i;
        }
        if (sep <= start || sep >= end - 1) return;                 // немає одного з полів
        float seconds;
        long stamp;
        try {
            seconds = Float.parseFloat(raw.substring(start, sep).trim());
            stamp = Long.parseLong(raw.substring(sep + 1, end).trim());
        } catch (NumberFormatException e) {
            return;
        }
        // Завеликі числа parseFloat перетворює на Infinity — такі теж відкидаємо.
        if (!(seconds > 0f) || Float.isInfinite(seconds) || stamp < 0L) return;
        // Через insert, а не напряму: файл могли відредагувати руками, порядок і кількість не гарантовані.
        insert(c, seconds, stamp);
    }

    private void save(int c) {
        if (prefs == null) return;
        sb.setLength(0);
        for (int r = 0; r < counts[c]; r++) {
            if (r > 0) sb.append(ENTRY_SEP);
            // Float.toString не залежить від локалі та відновлюється parseFloat біт-у-біт.
            sb.append(Float.toString(times[c][r])).append(FIELD_SEP).append(stamps[c][r]);
        }
        try {
            prefs.putString(KEYS[c], sb.toString());
            prefs.flush();
        } catch (RuntimeException ignored) {
            // Рекорд лишається в пам'яті до кінця сесії; падати на фінішному екрані гірше, ніж не зберегти.
        }
    }

    /** "dd.MM.yy" у поясі переданого календаря. Цифри збираємо вручну, щоб локаль не підставила не-ASCII. */
    private static String formatDate(Calendar cal, long stamp) {
        cal.setTimeInMillis(stamp);
        int d = cal.get(Calendar.DAY_OF_MONTH);
        int m = cal.get(Calendar.MONTH) + 1;
        int y = cal.get(Calendar.YEAR) % 100;
        StringBuilder out = new StringBuilder(8);
        if (d < 10) out.append('0');
        out.append(d).append('.');
        if (m < 10) out.append('0');
        out.append(m).append('.');
        if (y < 10) out.append('0');
        out.append(y);
        return out.toString();
    }
}
