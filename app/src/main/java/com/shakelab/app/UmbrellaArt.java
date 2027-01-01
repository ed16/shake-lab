package com.shakelab.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Paper cocktail umbrella, shared by the carousel and the glass. */
final class UmbrellaArt extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path canopy = new Path();
    private final Path panel = new Path();
    private int drawableAlpha = 255;

    UmbrellaArt() {
        canopy.moveTo(-38, -40);
        canopy.quadTo(-28, -59, 0, -66);
        canopy.quadTo(28, -59, 38, -40);
        canopy.quadTo(25, -46, 13, -38);
        canopy.quadTo(0, -44, -13, -38);
        canopy.quadTo(-25, -46, -38, -40);
        canopy.close();
        panel.moveTo(0, -66);
        panel.quadTo(10, -56, 13, -38);
        panel.quadTo(0, -44, -13, -38);
        panel.quadTo(-10, -56, 0, -66);
        panel.close();
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override public void draw(Canvas canvas) {
        drawAtRim(canvas, getBounds().exactCenterX(),
                getBounds().exactCenterY() + getBounds().height() * .22f,
                Math.min(getBounds().width(), getBounds().height()) / 100f, drawableAlpha);
    }

    void drawAtRim(Canvas canvas, float x, float y, float scale, int alpha) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(scale, scale);
        canvas.rotate(-16);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5);
        color(0xFFA36E55, alpha);
        canvas.drawLine(0, 16, 0, -67, paint);
        paint.setStyle(Paint.Style.FILL);
        color(0xFFDE739F, alpha);
        canvas.drawPath(canopy, paint);
        color(0xFFFFC56C, alpha);
        canvas.drawPath(panel, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        color(0xFF995071, alpha);
        canvas.drawPath(canopy, paint);
        canvas.restore();
    }

    private void color(int rgb, int alpha) {
        paint.setColor((rgb & 0xFFFFFF) | (alpha << 24));
    }

    @Override public void setAlpha(int alpha) { drawableAlpha = alpha; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
