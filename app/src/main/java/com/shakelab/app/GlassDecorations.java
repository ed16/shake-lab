package com.shakelab.app;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Decorations stay on the vessel rather than becoming ingredients in the drink. */
public final class GlassDecorations {
    public enum Straw {
        NONE("Без трубочки", 0), PINK("Розовая", 0xFFE784A4), BLUE("Голубая", 0xFF65BADA),
        GREEN("Зелёная", 0xFF84BD79), RAINBOW("Радужная", 0xFFEFB45C), SPIRAL("Спираль", 0xFFAD8CD5);
        public final String title;
        public final int color;
        Straw(String title, int color) { this.title = title; this.color = color; }
    }
    public enum Sticker {
        STAR("Звезда", "⭐", -.43f, .23f), HEART("Сердечко", "💖", .43f, .23f),
        RAINBOW("Радуга", "🌈", -.43f, .40f), CAT("Котик", "🐱", .43f, .40f),
        UNICORN("Единорог", "🦄", -.43f, .77f), ROCKET("Ракета", "🚀", .43f, .77f),
        FLOWER("Цветочек", "🌸", -.43f, .91f), BUTTERFLY("Бабочка", "🦋", .43f, .91f);
        public final String title, emoji;
        public final float x, depth;
        Sticker(String title, String emoji, float x, float depth) {
            this.title = title; this.emoji = emoji; this.x = x; this.depth = depth;
        }
    }
    private Straw straw = Straw.NONE;
    private boolean umbrella;
    private final EnumSet<Sticker> stickers = EnumSet.noneOf(Sticker.class);
    private final Set<Sticker> view = Collections.unmodifiableSet(stickers);
    private int revision;
    public Straw straw() { return straw; }
    public boolean hasUmbrella() { return umbrella; }
    public Set<Sticker> stickers() { return view; }
    public int revision() { return revision; }
    public void setStraw(Straw value) { if (value != straw) { straw = value; revision++; } }
    public void toggleUmbrella() { umbrella = !umbrella; revision++; }
    public void toggle(Sticker sticker) { if (!stickers.remove(sticker)) stickers.add(sticker); revision++; }
    public void clearStickers() { if (!stickers.isEmpty()) { stickers.clear(); revision++; } }
}
