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

    SPIRITS("SPIRITS {0} / {1}", "ДУХИ {0} / {1}"),
    SPIRIT_FOUND("A lost spirit joins you ({0}/{1})", "Загублений дух приєднався до тебе ({0}/{1})"),
    REALM_AWAKE("{0} awakens", "{0}: край пробудився"),
    REALM_STIRS("{0} stirs - one more crystal will wake it", "{0}: край оживає - ще один кристал його пробудить"),
    ABILITY_CLIMB("New ability: Swift Climb - you climb more than twice as fast",
        "Нова здібність: Спритне лазіння - ти лізеш удвічі швидше"),
    ABILITY_DASH("New ability: Double Dash - two dashes in a row before the cloak needs a breath",
        "Нова здібність: Подвійний ривок - два ривки поспіль, перш ніж плащ перепочине"),
    ABILITY_HOVER("New ability: Hover - pull the stick back while gliding slowly to hang in the air",
        "Нова здібність: Зависання - потягни джойстик на себе на малій швидкості, щоб зависнути в повітрі"),
    RAY_HINT("Fly beside the sky rays - their stream carries you and fills your cloak",
        "Лети поруч із небесними скатами - їхній потік несе тебе й наповнює плащ"),

    TITLE("AETHERIS", "AETHERIS"),
    PORTAL_NEW("NEW GAME", "НОВА ГРА"),
    PORTAL_CONTINUE("CONTINUE", "ПРОДОВЖИТИ"),
    PORTAL_SAVED("{0}   crystals {1}/{2}", "{0}   кристали {1}/{2}"),
    PORTAL_SANDBOX("SANDBOX", "ПІСОЧНИЦЯ"),
    PORTAL_SANDBOX_NOTE("full cloak, long flights", "повний плащ, довгий політ"),
    PORTAL_EXIT("EXIT", "ВИХІД"),
    PORTAL_LAND("GREAT LAND", "ВЕЛИКА ЗЕМЛЯ"),
    PORTAL_LAND_NOTE("a vast open country   beacons {0}/{1}", "величезна відкрита країна   маяки {0}/{1}"),
    LAND_NAME("The Great Land", "Велика земля"),
    LAND_HINT("A vast, living country. Roads lead to towns, sinkholes hide crystal caves. Find the {0} beacons - PULSE points to the nearest.",
        "Величезна жива країна. Дороги ведуть до містечок, у проваллях ховаються печери з кристалами. Знайди {0} маяків - КРИК покаже найближчі."),
    TOWNS("TOWNS {0} / {1}", "МІСТЕЧКА {0} / {1}"),
    CAVE_HINT("The cave breathes: open your cloak and the wind will carry you out through the sinkhole.",
        "Печера дихає: розкрий плащ - і вітер винесе тебе крізь провалля."),
    TOWN_FOUND("{0} - a new town on your map: {1} / {2}", "{0} - нове містечко на твоїй мапі: {1} / {2}"),
    BEACONS("BEACONS {0} / {1}", "МАЯКИ {0} / {1}"),
    BEACON_FOUND("Beacon lit: {0} / {1}", "Маяк запалено: {0} / {1}"),
    BEACONS_ALL("Every beacon is lit - the Great Land is yours.", "Усі маяки горять - Велика земля твоя."),
    HUB_NAME("Portal Isle", "Острів порталів"),
    HUB_HINT("Walk or fly into a portal to begin. Language and sound are in the menu.",
        "Зайди або залети в портал, щоб почати. Мова і звук - у меню."),
    SANDBOX("Sandbox", "Пісочниця"),
    SANDBOX_HINT("Sandbox: a full cloak, every ability and long flights. Nothing is saved or recorded.",
        "Пісочниця: повний плащ, усі здібності й довгий політ. Нічого не зберігається й не йде в рекорди."),
    MAIN_MENU("Back to Portal Isle", "На Острів порталів"),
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
