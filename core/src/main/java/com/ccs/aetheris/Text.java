package com.ccs.aetheris;

/** Усі написи гри двома мовами. Поточна мова — {@link #lang}; підстановки позначаються {0}, {1}, ... */
public enum Text {
    FLY("FLY", "ПОЛІТ"),
    PULSE("PULSE", "КРИК"),
    MENU("MENU", "МЕНЮ"),
    CRYSTALS("CRYSTALS {0} / {1}", "КРИСТАЛИ {0} / {1}"),
    SPARKS("SPARKS {0} / {1}", "ІСКРИ {0} / {1}"),
    CLOAK_LEVEL("CLOAK LV {0}", "ПЛАЩ: РІВЕНЬ {0}"),

    INTRO("Find the 10 crystals hidden across five realms. Tap FLY to jump, hold it to spread your cloak. PULSE shows the way.",
        "Знайди 10 кристалів у п'яти краях. Натисни ПОЛІТ, щоб стрибнути, утримуй — щоб розкрити плащ. КРИК покаже шлях."),
    WELCOME_BACK("Welcome back. Your flight continues.", "З поверненням. Політ триває."),
    FLIGHT_HINT("Flying: steer with the stick. Push forward to dive and gain speed, pull back to climb.",
        "У польоті керуй джойстиком: вперед — пікірувати й розганятися, на себе — набирати висоту."),
    SKIM_HINT("Keep holding FLY close to the ground to skim over the fields.",
        "Утримуй ПОЛІТ біля самої землі, щоб ширяти над полями."),
    CLIMB_HINT("Push against a rock or a column to climb it.", "Упрись у камінь чи колону, щоб залізти нагору."),
    NO_ENERGY("Not enough energy - fly through clouds or rings to recharge",
        "Бракує енергії - пролети крізь хмари чи кільця, щоб зарядитися"),
    SEA_RETURN("The cloud sea carried you back", "Море хмар повернуло тебе назад"),
    STORM("Storm cloud! It drains your cloak - get out", "Грозова хмара! Вона висмоктує плащ - тікай"),
    WIND_CHAIN("Wind chain x{0}", "Ланцюг вітру x{0}"),
    CLOAK_UP("Your cloak grows stronger - level {0} (+1 dash)", "Плащ міцнішає - рівень {0} (+1 ривок)"),
    CRYSTAL_FOUND("Crystal {0} / {1}", "Кристал {0} / {1}"),
    PORTAL_OPEN("All crystals found! A portal of light has opened above the Dawn Meadows.",
        "Усі кристали знайдено! Над Світанковими луками відкрився портал світла."),
    WIN("The sky is open.\nTime {0}   Sparks {1}/{2}   Rings {3}\nTap to fly again",
        "Небо відкрите.\nЧас {0}   Іскри {1}/{2}   Кільця {3}\nТоркнися, щоб полетіти знову"),
    RECORD_CRYSTALS("All crystals in {0}", "Усі кристали за {0}"),
    RECORD_SPARKS("All sparks in {0}", "Усі іскри за {0}"),
    RECORD_ALL("Everything collected in {0}", "Усе зібрано за {0}"),
    RECORD_PLACE(" - place #{0} in the table!", " - місце №{0} у таблиці!"),

    REALM_MEADOW("Dawn Meadows", "Світанкові луки"),
    REALM_SKYFIELD("Azure Highlands", "Лазурові висоти"),
    REALM_GROVE("Mistwood", "Імлистий ліс"),
    REALM_EMBER("Ember Ruins", "Бурштинові руїни"),
    REALM_NIGHT("Starfall Crags", "Зоряні скелі"),

    TITLE("AETHERIS", "AETHERIS"),
    RESUME("Resume", "Продовжити"),
    LANGUAGE("Language", "Мова"),
    LANG_UK("Українська", "Українська"),
    LANG_EN("English", "English"),
    SOUND_ON("Sound: on", "Звук: увімкнено"),
    SOUND_OFF("Sound: off", "Звук: вимкнено"),
    LEADERBOARD("Leaderboard", "Таблиця рекордів"),
    NEW_RUN("New run", "Нова гра"),
    CONFIRM_NEW("Tap again - this run will be erased", "Натисни ще раз - поточну гру буде стерто"),
    BACK("Back", "Назад"),
    COL_CRYSTALS("All crystals", "Усі кристали"),
    COL_SPARKS("All sparks", "Усі іскри"),
    COL_ALL("Everything", "Усе разом"),
    LB_HINT("Best times on this device", "Найкращі часи на цьому пристрої"),
    CURRENT_RUN("This run: {0}   crystals {1}/{2}   sparks {3}/{4}",
        "Поточна гра: {0}   кристали {1}/{2}   іскри {3}/{4}"),
    EMPTY_ROW("-", "-");

    public enum Lang {EN, UK}

    /** Поточна мова інтерфейсу. */
    public static Lang lang = Lang.EN;

    private final String en, uk;

    Text(String en, String uk) {
        this.en = en;
        this.uk = uk;
    }

    public String get() {
        return lang == Lang.UK ? uk : en;
    }

    public String get(Object... args) {
        String s = get();
        for (int i = 0; i < args.length; i++) s = s.replace("{" + i + "}", String.valueOf(args[i]));
        return s;
    }

    /** Назва краю за номером біома. */
    public static Text realm(int biome) {
        switch (biome) {
            case Island.SKYFIELD: return REALM_SKYFIELD;
            case Island.GROVE: return REALM_GROVE;
            case Island.EMBER: return REALM_EMBER;
            case Island.NIGHT: return REALM_NIGHT;
            default: return REALM_MEADOW;
        }
    }
}
