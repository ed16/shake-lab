package com.shakelab.app;

/** Convex vessel profiles, shared by the artwork, liquid area and particle collisions. */
public enum GlassShape {
    TALL("Высокий стакан", .46f, 1),
    ROUND("Круглый стакан", .78f, .88f),
    MUG("Кружка", .72f, .87f),
    GOBLET("Бокал", .82f, .73f);

    public final String title;
    public final float aspect, heightRatio;
    GlassShape(String title, float aspect, float heightRatio) {
        this.title = title; this.aspect = aspect; this.heightRatio = heightRatio;
    }
    public float halfWidthAt(float depth) {
        float t = Math.max(0, Math.min(1, depth));
        switch (this) {
            case ROUND: return .76f + .24f * (float) Math.sin(Math.PI * t);
            case MUG: return .94f - .04f * t * t;
            case GOBLET: return 1 - .78f * (float) Math.pow(t, 1.7);
            default: return 1 - .24f * t;
        }
    }
}
