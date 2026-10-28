package com.shakelab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class IngredientTest {
    @Test public void marshmallowFloatsHigherThanGummies() {
        assertTrue(Ingredient.MARSHMALLOW.density() < Ingredient.GUMMY_BEARS.density());
        assertTrue(Ingredient.MARSHMALLOW.soft());
        assertTrue(Ingredient.GUMMY_BEARS.soft());
    }
    @Test public void catalogueCanMixAllNewSweetsWithOneBase() {
        ShakeState state = new ShakeState();
        state.loadRecipe("MILK");
        for (Ingredient ingredient : Ingredient.values()) if (ingredient.group != Ingredient.Group.BASE) assertTrue(state.toggle(ingredient));
        assertEquals(25, state.ingredients().size());
        assertTrue(state.contains(Ingredient.GUMMY_BEARS));
        assertTrue(state.contains(Ingredient.MARSHMALLOW));
        assertTrue(state.startMixing());
    }
}
