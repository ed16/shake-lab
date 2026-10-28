package com.shakelab.app;

/** Hydrostatic free surface: clip a rectangle by a plane while preserving liquid area. */
public final class FluidMath {
    private FluidMath() { }

    /** Sensor X points opposite to apparent gravity along the screen's X axis. */
    public static float screenHorizontalGravity(float sensorX) {
        return Float.isFinite(sensorX) ? Math.max(-1, Math.min(1, -sensorX / 9.81f)) : 0;
    }

    public static float offset(float width, float height, float fill, float nx, float ny) {
        float extent = Math.abs(nx) * width + Math.abs(ny) * height + 1;
        float low = -extent, high = extent;
        float target = width * height * Math.max(0, Math.min(1, fill));
        float[] polygon = new float[12];
        for (int iteration = 0; iteration < 25; iteration++) {
            float middle = (low + high) / 2;
            int count = polygon(width, height, nx, ny, middle, polygon);
            if (area(polygon, count) > target) low = middle; else high = middle;
        }
        return (low + high) / 2;
    }

    /** Result coordinates are centered on the rectangle. Returns the vertex count. */
    public static int polygon(float width, float height, float nx, float ny, float offset, float[] out) {
        int count = 0;
        float ax = -width / 2, ay = -height / 2;
        for (int edge = 0; edge < 4; edge++) {
            float bx = edge == 0 || edge == 1 ? width / 2 : -width / 2;
            float by = edge == 0 || edge == 3 ? -height / 2 : height / 2;
            float da = nx * ax + ny * ay - offset;
            float db = nx * bx + ny * by - offset;
            if ((da >= 0) != (db >= 0)) {
                float t = da / (da - db);
                out[count * 2] = ax + (bx - ax) * t;
                out[count * 2 + 1] = ay + (by - ay) * t;
                count++;
            }
            if (db >= 0) {
                out[count * 2] = bx;
                out[count * 2 + 1] = by;
                count++;
            }
            ax = bx; ay = by;
        }
        return count;
    }

    public static float area(float[] polygon, int count) {
        float sum = 0;
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            sum += polygon[i * 2] * polygon[j * 2 + 1] - polygon[j * 2] * polygon[i * 2 + 1];
        }
        return Math.abs(sum) / 2;
    }

    public static float offsetInVessel(float[] vessel, int count, float fill, float nx, float ny, float[] scratch) {
        float low = Float.POSITIVE_INFINITY, high = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            float d = nx * vessel[i * 2] + ny * vessel[i * 2 + 1];
            low = Math.min(low, d); high = Math.max(high, d);
        }
        float target = area(vessel, count) * Math.max(0, Math.min(1, fill));
        low -= 1; high += 1;
        for (int iteration = 0; iteration < 25; iteration++) {
            float middle = (low + high) / 2;
            int clipped = clipVessel(vessel, count, nx, ny, middle, scratch);
            if (area(scratch, clipped) > target) low = middle; else high = middle;
        }
        return (low + high) / 2;
    }

    public static int clipVessel(float[] vessel, int count, float nx, float ny, float offset, float[] out) {
        int result = 0;
        if (count == 0) return 0;
        float ax = vessel[(count - 1) * 2], ay = vessel[(count - 1) * 2 + 1];
        for (int i = 0; i < count; i++) {
            float bx = vessel[i * 2], by = vessel[i * 2 + 1];
            float da = nx * ax + ny * ay - offset, db = nx * bx + ny * by - offset;
            if ((da >= 0) != (db >= 0)) {
                float t = da / (da - db);
                out[result * 2] = ax + (bx - ax) * t;
                out[result * 2 + 1] = ay + (by - ay) * t;
                result++;
            }
            if (db >= 0) { out[result * 2] = bx; out[result * 2 + 1] = by; result++; }
            ax = bx; ay = by;
        }
        return result;
    }

    public static boolean touchesOpening(float width, float height, float nx, float ny, float offset) {
        return Math.abs(nx) * width / 2 - ny * height / 2 >= offset - 1;
    }
}
