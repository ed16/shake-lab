package com.shakelab.app;

/** Platform-independent catalogue; color values use ARGB. */
public enum Ingredient {
    MILK("Молоко", "Нежная классика", "🥛", 0xFFF3E8D7, Group.BASE),
    OAT("Овсяное", "Лёгкая основа", "🌾", 0xFFE6CEA0, Group.BASE),
    COCONUT("Кокосовое", "Тропический вкус", "🥥", 0xFFEAE3CB, Group.BASE),
    ORANGE_JUICE("Апельсиновый сок", "Солнечная основа", "🍊", 0xFFFFBC42, Group.BASE),
    APPLE_JUICE("Яблочный сок", "Золотистая основа", "🍎", 0xFFF2CE76, Group.BASE),
    PINEAPPLE_JUICE("Ананасовый сок", "Тропическая основа", "🍍", 0xFFF4D363, Group.BASE),
    GRAPE_JUICE("Виноградный сок", "Ягодная основа", "🍇", 0xFFA37ABD, Group.BASE),
    CHERRY_JUICE("Вишнёвый сок", "Рубиновая основа", "🍒", 0xFFD96782, Group.BASE),
    MANGO_JUICE("Манговый сок", "Густое солнце", "🥭", 0xFFFFB24C, Group.BASE),
    BLUE_CURACAO("Блю кюрасао", "Синий безалкогольный сироп", "🔵", 0xFF36BCEB, Group.BASE),
    STRAWBERRY("Клубника", "Сочная и сладкая", "🍓", 0xFFEC8F9B, Group.FRUIT),
    BANANA("Банан", "Мягкий и сладкий", "🍌", 0xFFF1D17D, Group.FRUIT),
    MANGO("Манго", "Солнечный вкус", "🥭", 0xFFF5AF50, Group.FRUIT),
    BLUEBERRY("Черника", "Ягодная свежесть", "🫐", 0xFF9C91C8, Group.FRUIT),
    KIWI("Киви", "С лёгкой кислинкой", "🥝", 0xFFACCA78, Group.FRUIT),
    CHERRY("Вишня", "Яркий вкус", "🍒", 0xFFD46A7B, Group.FRUIT),
    PINEAPPLE("Ананас", "Тропическая сладость", "🍍", 0xFFF4CF68, Group.FRUIT),
    WATERMELON("Арбуз", "Летняя свежесть", "🍉", 0xFFED9197, Group.FRUIT),
    PEACH("Персик", "Сочный и нежный", "🍑", 0xFFF3B392, Group.FRUIT),
    ORANGE("Апельсин", "Солнечные дольки", "🍊", 0xFFF6A742, Group.FRUIT),
    LEMON("Лимон", "Жёлтые дольки", "🍋", 0xFFF2DB65, Group.FRUIT),
    LIME("Лайм", "Зелёные дольки", "🟢", 0xFF9BD365, Group.FRUIT),
    APPLE("Яблоко", "Хрустящий фрукт", "🍎", 0xFFE69983, Group.FRUIT),
    PEAR("Груша", "Сладкая и сочная", "🍐", 0xFFCFD488, Group.FRUIT),
    GRAPES("Виноград", "Сладкие ягодки", "🍇", 0xFFAD87C9, Group.FRUIT),
    MELON("Дыня", "Медовое лето", "🍈", 0xFFDDE2A4, Group.FRUIT),
    ICE_CREAM("Мороженое", "Больше нежности", "🍨", 0xFFF4DDAC, Group.EXTRA),
    CHOCOLATE("Шоколад", "Какао-настроение", "🍫", 0xFF997260, Group.EXTRA),
    HONEY("Мёд", "Капля сладости", "🍯", 0xFFE9B957, Group.EXTRA),
    MINT("Мята", "Свежий акцент", "🌿", 0xFF91B78B, Group.EXTRA),
    ICE("Лёд", "Приятная прохлада", "🧊", 0xFFB8DCE3, Group.EXTRA),
    SPRINKLES("Посыпка", "Маленький праздник", "🌈", 0xFFE8A8BB, Group.EXTRA),
    GUMMY_BEARS("Желатинки", "Упругие мишки", "🐻", 0xFFE8877D, Group.SWEET),
    MARSHMALLOW("Маршмеллоу", "Воздушные подушечки", "☁", 0xFFF3C9D8, Group.SWEET),
    COOKIE("Печенье", "Хрустящие кусочки", "🍪", 0xFFD8AF77, Group.SWEET),
    DONUT("Пончик", "Сладкая глазурь", "🍩", 0xFFE8A4BB, Group.SWEET),
    CANDY("Конфеты", "Яркие леденцы", "🍬", 0xFFCA9BD8, Group.SWEET),
    POPCORN("Попкорн", "Лёгкие облачка", "🍿", 0xFFF0DEB5, Group.SWEET),
    WAFFLE("Вафли", "Золотистые кусочки", "🧇", 0xFFE0BB7C, Group.SWEET),
    JELLY("Желе", "Дрожащие кубики", "🟪", 0xFFBCA0DD, Group.SWEET),
    CEREAL("Шоколадные шарики", "Весёлый хруст", "🥣", 0xFFAA8066, Group.SWEET);

    public enum Group { BASE, FRUIT, EXTRA, SWEET }
    public final String title, subtitle, emoji;
    public final int color;
    public final Group group;

    Ingredient(String title, String subtitle, String emoji, int color, Group group) {
        this.title = title;
        this.subtitle = subtitle;
        this.emoji = emoji;
        this.color = color;
        this.group = group;
    }

    public boolean customArt() { return group == Group.BASE || this == LIME || this == GUMMY_BEARS || this == MARSHMALLOW || this == JELLY || this == CEREAL; }
    public boolean soft() { return this == GUMMY_BEARS || this == MARSHMALLOW || this == JELLY; }
    public float density() {
        if (this == MARSHMALLOW || this == POPCORN) return .30f;
        if (this == ICE) return .60f;
        if (this == GUMMY_BEARS || this == JELLY || this == CANDY) return .94f;
        if (this == COOKIE || this == WAFFLE) return .68f;
        return .82f;
    }
}
