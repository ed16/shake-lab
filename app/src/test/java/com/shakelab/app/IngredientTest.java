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
        assertEquals(1 + java.util.Arrays.stream(Ingredient.values()).filter(i -> i.group != Ingredient.Group.BASE).count(), state.ingredients().size());
        assertTrue(state.contains(Ingredient.GUMMY_BEARS));
        assertTrue(state.contains(Ingredient.MARSHMALLOW));
        assertTrue(state.startMixing());
    }
    @Test public void allLiquidTypesCoexistWithoutRemovingFruit() {
        ShakeState state = new ShakeState(); state.loadRecipe("MILK,STRAWBERRY");
        for (Ingredient liquid : Ingredient.values()) if (liquid.group == Ingredient.Group.BASE) {
            if (!state.contains(liquid)) assertTrue(state.toggle(liquid));
            assertTrue(state.contains(liquid));
            assertTrue(state.contains(Ingredient.STRAWBERRY));
            assertTrue(state.contains(Ingredient.MILK));
        }
    }
}
