package com.shakelab.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Native picture icons: liquid bottles, lime slices and soft sweets. */
public final class IngredientArt extends Drawable {
    private final Ingredient ingredient;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    public IngredientArt(Ingredient ingredient) { this.ingredient = ingredient; }
    @Override public void draw(Canvas canvas) {
        draw(canvas, paint, ingredient, getBounds().exactCenterX(), getBounds().exactCenterY(),
                Math.min(getBounds().width(), getBounds().height()), 0);
    }
    public static void draw(Canvas c, Paint p, Ingredient ingredient, float x, float y, float size, float rotation) {
        c.save(); c.translate(x, y); c.rotate(rotation); c.scale(size / 100, size / 100);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        if (ingredient.group == Ingredient.Group.BASE) {
            p.setColor(0xFFDEE9E6); c.drawRoundRect(-13, -45, 13, -20, 5, 5, p);
            p.setColor(0xFF78ADA5); c.drawRoundRect(-17, -48, 17, -36, 4, 4, p);
            p.setColor(0xFFE3EBE5); c.drawRoundRect(-31, -24, 31, 47, 13, 13, p);
            p.setColor(ingredient.color); c.drawRoundRect(-27, -17, 27, 43, 10, 10, p);
            p.setColor(0xEEFFFCF5); c.drawRoundRect(-25, -4, 25, 28, 7, 7, p);
            if (ingredient == Ingredient.BLUE_CURACAO) {
                p.setColor(0xFF1687CE); c.drawCircle(0, 11, 11, p);
                p.setColor(0xFFBFEFFF); c.drawCircle(-3, 7, 4, p);
            } else {
                p.setTextAlign(Paint.Align.CENTER); p.setTextSize(27);
                c.drawText(ingredient.emoji, 0, 21, p);
            }
            p.setColor(0x99FFFFFF); c.drawRoundRect(-22, -17, -15, 37, 4, 4, p);
        } else if (ingredient == Ingredient.LIME) {
            p.setColor(0xFF78B845); c.drawCircle(0, 0, 43, p);
            p.setColor(0xFFFFF3CC); c.drawCircle(0, 0, 36, p);
            p.setColor(0xFFB6DC6C);
            for (int i = 0; i < 8; i++) c.drawArc(-31, -31, 31, 31, i * 45 + 4, 37, true, p);
            p.setColor(0xFFFFF3CC); c.drawCircle(0, 0, 5, p);
        } else if (ingredient == Ingredient.GUMMY_BEARS) {
            p.setColor(0xFFE9876F);
            c.drawCircle(-17, -31, 12, p); c.drawCircle(17, -31, 12, p);
            c.drawOval(-27, -34, 27, 9, p);
            c.drawOval(-25, -2, 25, 42, p);
            c.drawOval(-40, 0, -15, 23, p); c.drawOval(15, 0, 40, 23, p);
            c.drawOval(-28, 28, -3, 48, p); c.drawOval(3, 28, 28, 48, p);
            p.setColor(0xFFFFC6A0); c.drawOval(-13, -9, 13, 8, p);
            p.setColor(0xFF8F4C42); c.drawCircle(-10, -15, 3, p); c.drawCircle(10, -15, 3, p); c.drawCircle(0, -3, 3, p);
            p.setColor(0x99FFFFFF); c.drawOval(-19, -27, -11, -13, p); c.drawOval(-16, 9, -8, 27, p);
        } else if (ingredient == Ingredient.MARSHMALLOW) {
            c.save(); c.rotate(-22); pillow(c, p, -41, -30, 7, 26, 0xFFF6C4D6); c.restore();
            c.save(); c.rotate(19); pillow(c, p, -2, -26, 43, 31, 0xFFD5C9EE); c.restore();
            pillow(c, p, -23, -1, 25, 47, 0xFFFFF6E9);
        } else if (ingredient == Ingredient.JELLY) {
            cube(c, p, -40, -25, 2, 20, 0xFFB995DE);
            cube(c, p, -1, -37, 41, 8, 0xFFEF94B1);
            cube(c, p, -16, 4, 27, 47, 0xFF91C4A0);
        } else {
            p.setColor(0xFF78B5BF); c.drawOval(-44, -3, 44, 45, p);
            p.setColor(0xFFFFFBEE); c.drawOval(-44, -9, 44, 17, p);
            for (int i = 0; i < 9; i++) {
                float bx = (i % 3 - 1) * 24, by = (i / 3) * 13 - 27;
                p.setColor(i % 2 == 0 ? 0xFFA8754F : 0xFF805A45); c.drawCircle(bx, by, 11, p);
                p.setColor(0xFFDFB28A); c.drawCircle(bx - 3, by - 4, 3, p);
            }
        }
        c.restore();
    }
    private static void pillow(Canvas c, Paint p, float l, float t, float r, float b, int color) {
        p.setColor(0xFFE6D2CA); c.drawRoundRect(l, t + 3, r, b + 3, 13, 13, p);
        p.setColor(color); c.drawRoundRect(l, t, r, b, 13, 13, p);
        p.setColor(0x99FFFFFF); c.drawRoundRect(l + 5, t + 4, r - 5, t + 12, 5, 5, p);
    }
    public static void drawPiece(Canvas c, Paint p, Ingredient ingredient, float x, float y, float size) {
        if (ingredient == Ingredient.GUMMY_BEARS || ingredient == Ingredient.LIME) { draw(c, p, ingredient, x, y, size, 0); return; }
        c.save(); c.translate(x, y); c.scale(size / 100, size / 100);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        if (ingredient == Ingredient.MARSHMALLOW) pillow(c, p, -32, -39, 32, 39, 0xFFFFF1F3);
        else if (ingredient == Ingredient.JELLY) cube(c, p, -36, -36, 36, 36, 0xFFBEA0DE);
        else {
            p.setColor(0xFF936546); c.drawCircle(0, 0, 36, p);
            p.setColor(0xFFC6956B); c.drawCircle(-10, -12, 12, p);
            p.setColor(0xFFDDB48C); c.drawCircle(-13, -16, 5, p);
            p.setColor(0xFF79513D); c.drawCircle(14, 15, 6, p); c.drawCircle(-15, 14, 4, p);
        }
        c.restore();
    }
    private static void cube(Canvas c, Paint p, float l, float t, float r, float b, int color) {
        p.setColor(color); c.drawRoundRect(l, t, r, b, 9, 9, p);
        p.setColor(0x77FFFFFF); c.drawRoundRect(l + 4, t + 4, r - 4, t + 13, 5, 5, p);
        p.setColor(0x44FFFFFF); c.drawRoundRect(l + 5, t + 8, l + 11, b - 6, 3, 3, p);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
