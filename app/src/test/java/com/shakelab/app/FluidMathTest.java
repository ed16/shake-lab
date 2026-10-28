package com.shakelab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class FluidMathTest {
    @Test public void rightwardPhoneTiltPoursThroughUpperRightCorner() {
        float nx = FluidMath.screenHorizontalGravity(-9.81f);
        float width = 420, height = 940;
        float offset = FluidMath.offset(width, height, .4f, nx, 0);
        assertTrue("Upper right corner is covered by liquid", nx * width / 2 >= offset);
        assertFalse("Upper left corner stays dry", nx * -width / 2 >= offset);
        float[] polygon = new float[12];
        int count = FluidMath.polygon(width, height, nx, 0, offset, polygon);
        for (int i = 0; i < count; i++) assertTrue("Liquid stays on the right", polygon[i * 2] > 0);
    }

    @Test public void leftwardPhoneTiltMirrorsTheLiquidSurface() {
        float nx = FluidMath.screenHorizontalGravity(9.81f);
        float offset = FluidMath.offset(420, 940, .4f, nx, 0);
        assertTrue(nx * -210 >= offset);
        assertFalse(nx * 210 >= offset);
    }

    @Test public void liquidAreaIsConservedAtEveryAngle() {
        float width = 420, height = 940;
        float[] polygon = new float[12];
        for (int degrees : new int[]{-180, -120, -90, -55, 0, 35, 55, 80, 90, 130, 180}) {
            float nx = (float) Math.sin(Math.toRadians(degrees));
            float ny = (float) Math.cos(Math.toRadians(degrees));
            for (float fill : new float[]{0, .01f, .1f, .4f, .75f, .96f, 1}) {
                float offset = FluidMath.offset(width, height, fill, nx, ny);
                int count = FluidMath.polygon(width, height, nx, ny, offset, polygon);
                assertEquals("angle=" + degrees + ", fill=" + fill,
                        width * height * fill, FluidMath.area(polygon, count), width * height * .00001f);
            }
        }
    }

    @Test public void uprightGlassCannotPourThroughItsOpening() {
        float offset = FluidMath.offset(420, 940, .96f, 0, 1);
        assertFalse(FluidMath.touchesOpening(420, 940, 0, 1, offset));
    }

    @Test public void fullGlassReachesUpperCornerWhenTilted() {
        float nx = (float) Math.sin(Math.toRadians(60)), ny = .5f;
        float offset = FluidMath.offset(420, 940, .96f, nx, ny);
        assertTrue(FluidMath.touchesOpening(420, 940, nx, ny, offset));
        offset = FluidMath.offset(420, 940, .08f, nx, ny);
        assertFalse(FluidMath.touchesOpening(420, 940, nx, ny, offset));
    }

    @Test public void sidewaysGlassCanEmptyToTheLastDropOnEitherSide() {
        for (float nx : new float[]{-1, 1}) {
            float offset = FluidMath.offset(420, 940, .001f, nx, 0);
            assertTrue(FluidMath.touchesOpening(420, 940, nx, 0, offset));
        }
    }
}
