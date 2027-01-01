package com.shakelab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class FluidMathTest {
    private static final float WIDTH = 420, HEIGHT = 940;
    private static final float[] VESSEL = {
            -WIDTH / 2, -HEIGHT / 2, WIDTH / 2, -HEIGHT / 2,
            WIDTH / 2, HEIGHT / 2, -WIDTH / 2, HEIGHT / 2
    };

    private static float offset(float fill, float nx, float ny, float[] scratch) {
        return FluidMath.offsetInVessel(VESSEL, 4, fill, nx, ny, scratch);
    }

    @Test public void rightwardPhoneTiltPoursThroughUpperRightCorner() {
        float nx = FluidMath.screenHorizontalGravity(-9.81f);
        float[] polygon = new float[12];
        float offset = offset(.4f, nx, 0, polygon);
        assertTrue("Upper right corner is covered by liquid", nx * WIDTH / 2 >= offset);
        assertFalse("Upper left corner stays dry", nx * -WIDTH / 2 >= offset);
        int count = FluidMath.clipVessel(VESSEL, 4, nx, 0, offset, polygon);
        for (int i = 0; i < count; i++) assertTrue("Liquid stays on the right", polygon[i * 2] > 0);
    }

    @Test public void leftwardPhoneTiltMirrorsTheLiquidSurface() {
        float nx = FluidMath.screenHorizontalGravity(9.81f);
        float offset = offset(.4f, nx, 0, new float[12]);
        assertTrue(nx * -WIDTH / 2 >= offset);
        assertFalse(nx * WIDTH / 2 >= offset);
    }

    @Test public void liquidAreaIsConservedAtEveryAngle() {
        float[] polygon = new float[12];
        for (int degrees : new int[]{-180, -120, -90, -55, 0, 35, 55, 80, 90, 130, 180}) {
            float nx = (float) Math.sin(Math.toRadians(degrees));
            float ny = (float) Math.cos(Math.toRadians(degrees));
            for (float fill : new float[]{0, .01f, .1f, .4f, .75f, .96f, 1}) {
                float offset = offset(fill, nx, ny, polygon);
                int count = FluidMath.clipVessel(VESSEL, 4, nx, ny, offset, polygon);
                assertEquals("angle=" + degrees + ", fill=" + fill,
                        WIDTH * HEIGHT * fill, FluidMath.area(polygon, count), WIDTH * HEIGHT * .00001f);
            }
        }
    }

    @Test public void uprightGlassCannotPourThroughItsOpening() {
        float offset = offset(.96f, 0, 1, new float[12]);
        assertFalse(FluidMath.touchesOpening(WIDTH, HEIGHT, 0, 1, offset));
    }

    @Test public void fullGlassReachesUpperCornerWhenTilted() {
        float nx = (float) Math.sin(Math.toRadians(60)), ny = .5f;
        float[] scratch = new float[12];
        float offset = offset(.96f, nx, ny, scratch);
        assertTrue(FluidMath.touchesOpening(WIDTH, HEIGHT, nx, ny, offset));
        offset = offset(.08f, nx, ny, scratch);
        assertFalse(FluidMath.touchesOpening(WIDTH, HEIGHT, nx, ny, offset));
    }

    @Test public void sidewaysGlassCanEmptyToTheLastDropOnEitherSide() {
        float[] scratch = new float[12];
        for (float nx : new float[]{-1, 1}) {
            float offset = offset(.001f, nx, 0, scratch);
            assertTrue(FluidMath.touchesOpening(WIDTH, HEIGHT, nx, 0, offset));
        }
    }
}
