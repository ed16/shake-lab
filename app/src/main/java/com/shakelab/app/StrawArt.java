package com.shakelab.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** The carousel and the actual straw share the same rounded, striped pipe artwork. */
public final class StrawArt extends Drawable {
    private GlassDecorations.Straw style;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final float[] point = new float[2], tangent = new float[2];
    private static final int[] RAINBOW = {0xFFF18AA0, 0xFFF5C55F, 0xFF9BCC80, 0xFF79C4DF, 0xFFB698DC};
    public StrawArt(GlassDecorations.Straw style) { this.style = style; }
    public void setStyle(GlassDecorations.Straw style) { this.style = style; }
    @Override public void draw(Canvas c) {
        c.save(); c.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        float scale = Math.min(getBounds().width(), getBounds().height()) / 100f;
        c.scale(scale, scale);
        if (style == GlassDecorations.Straw.NONE) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5); paint.setColor(0xFFC4AEA0);
            c.drawCircle(0, 0, 31, paint); c.drawLine(-22, 22, 22, -22, paint);
        } else drawPipe(c, -6, 43, -43, 8, 255);
        c.restore();
    }
    public void drawPipe(Canvas c, float x, float bottom, float top, float width, int alpha) {
        if (style == GlassDecorations.Straw.NONE || alpha <= 0) return;
        path.reset(); path.moveTo(x, bottom);
        if (style == GlassDecorations.Straw.BLUE || style == GlassDecorations.Straw.GREEN) {
            float side = style == GlassDecorations.Straw.GREEN ? -1 : 1;
            path.lineTo(x, top + width * 3);
            path.quadTo(x, top, x + side * width * 3, top);
            path.lineTo(x + side * width * 5, top);
        } else if (style == GlassDecorations.Straw.SPIRAL) {
            float loop = Math.min(width * 4, (bottom - top) * .20f);
            path.lineTo(x, top + loop * 2);
            path.cubicTo(x - loop * 2, top + loop * 2, x - loop * 2, top + loop, x, top + loop);
            path.cubicTo(x + loop * 2, top + loop, x + loop * 2, top + loop * 2, x, top + loop * 2);
            path.lineTo(x, top);
        } else path.lineTo(x - width * 2, top);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(withAlpha(0xFF826C76, alpha)); paint.setStrokeWidth(width + 2); c.drawPath(path, paint);
        paint.setColor(withAlpha(style.color, alpha)); paint.setStrokeWidth(width); c.drawPath(path, paint);
        measure.setPath(path, false);
        float length = measure.getLength();
        for (float d = width; d < length; d += width * 2.1f) {
            measure.getPosTan(d, point, tangent);
            paint.setColor(withAlpha(style == GlassDecorations.Straw.RAINBOW
                    ? RAINBOW[(int) (d / (width * 2.1f)) % RAINBOW.length] : 0xFFFFF7E9, alpha));
            paint.setStrokeWidth(width * .60f);
            c.drawLine(point[0] - tangent[1] * width * .16f, point[1] + tangent[0] * width * .16f,
                    point[0] + tangent[1] * width * .16f, point[1] - tangent[0] * width * .16f, paint);
        }
        paint.setAlpha(255);
    }
    private static int withAlpha(int color, int alpha) { return (color & 0xFFFFFF) | (alpha << 24); }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
