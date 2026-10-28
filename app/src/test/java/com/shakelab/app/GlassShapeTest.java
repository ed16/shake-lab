package com.shakelab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class GlassShapeTest {
    private float[] vessel(GlassShape shape) {
        float[] points = new float[84];
        int vertex = 0;
        for (int i = 0; i <= 20; i++) {
            points[vertex * 2] = 160 * shape.halfWidthAt(i / 20f);
            points[vertex * 2 + 1] = (i / 20f - .5f) * 500;
            vertex++;
        }
        for (int i = 20; i >= 0; i--) {
            points[vertex * 2] = -160 * shape.halfWidthAt(i / 20f);
            points[vertex * 2 + 1] = (i / 20f - .5f) * 500;
            vertex++;
        }
        return points;
    }

    @Test public void liquidVolumeIsConservedInsideEveryGlassProfile() {
        float[] scratch = new float[88];
        for (GlassShape shape : GlassShape.values()) {
            float[] body = vessel(shape);
            float capacity = FluidMath.area(body, 42);
            assertTrue(capacity > 0);
            for (int degrees : new int[]{-100, -55, 0, 55, 100, 180}) {
                float nx = (float) Math.sin(Math.toRadians(degrees)), ny = (float) Math.cos(Math.toRadians(degrees));
                for (float fill : new float[]{0, .05f, .28f, .7f, 1}) {
                    float offset = FluidMath.offsetInVessel(body, 42, fill, nx, ny, scratch);
                    int count = FluidMath.clipVessel(body, 42, nx, ny, offset, scratch);
                    assertEquals(shape.name() + " at " + degrees, capacity * fill,
                            FluidMath.area(scratch, count), capacity * .00002f);
                }
            }
        }
    }

    @Test public void cupProfilesHaveAnOpenRimAndDistinctBodies() {
        assertTrue(GlassShape.ROUND.halfWidthAt(.5f) > GlassShape.ROUND.halfWidthAt(0));
        assertTrue(GlassShape.GOBLET.halfWidthAt(1) < GlassShape.TALL.halfWidthAt(1));
        for (GlassShape shape : GlassShape.values()) {
            assertTrue(shape.halfWidthAt(0) > .5f);
            for (int i = 0; i <= 20; i++) {
                float width = shape.halfWidthAt(i / 20f);
                assertTrue(width > 0 && width <= 1.001f);
            }
        }
    }
}
