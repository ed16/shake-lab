package com.shakelab.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** A miniature of the actual vessel profile used by a large picture button. */
public final class GlassIcon extends Drawable {
    private final GlassShape shape;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    public GlassIcon(GlassShape shape) { this.shape = shape; }
    @Override public void draw(Canvas c) {
        c.save(); c.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        float scale = Math.min(getBounds().width(), getBounds().height()) / 100f; c.scale(scale, scale);
        float h = 69 * shape.heightRatio, w = Math.min(63, h * shape.aspect), top = -37;
        paint.setColor(0xFFB7DED8); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(6); paint.setStrokeCap(Paint.Cap.ROUND);
        if (shape == GlassShape.MUG) c.drawOval(w / 2 - 4, top + 13, w / 2 + 22, top + h - 10, paint);
        if (shape == GlassShape.GOBLET) {
            c.drawLine(0, top + h, 0, 35, paint); c.drawLine(-23, 38, 23, 38, paint);
        }
        path.reset();
        for (int i = 0; i <= 20; i++) {
            float t = i / 20f, x = w * shape.halfWidthAt(t) / 2;
            if (i == 0) path.moveTo(x, top); else path.lineTo(x, top + t * h);
        }
        for (int i = 20; i >= 0; i--) path.lineTo(-w * shape.halfWidthAt(i / 20f) / 2, top + i / 20f * h);
        path.close();
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFFFFCF2); c.drawPath(path, paint);
        c.save(); c.clipPath(path); paint.setColor(0xFFEFA3B3); c.drawRect(-45, top + h * .36f, 45, top + h, paint); c.restore();
        paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF77AAA1); paint.setStrokeWidth(3); c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF6F6555);
        c.drawCircle(-8, top + h * .64f, 2.5f, paint); c.drawCircle(8, top + h * .64f, 2.5f, paint);
        c.restore();
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
