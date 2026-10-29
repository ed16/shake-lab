package com.shakelab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class LiquidLayersTest {
    @Test public void portionsPreserveOrderAndIndividualColors() {
        LiquidLayers layers = new LiquidLayers();
        layers.add(Ingredient.MILK); layers.add(Ingredient.ORANGE_JUICE); layers.add(Ingredient.BLUE_CURACAO);
        assertEquals(3, layers.portions().size());
        assertEquals(Ingredient.MILK, layers.portions().get(0).ingredient);
        assertEquals(Ingredient.ORANGE_JUICE, layers.portions().get(1).ingredient);
        assertEquals(Ingredient.BLUE_CURACAO, layers.portions().get(2).ingredient);
        assertEquals(.17f, layers.portions().get(0).amount(), .0001f);
        assertEquals(.17f, layers.portions().get(2).amount(), .0001f);
        assertEquals(.51f, layers.total(), .0001f);
    }
    @Test public void pouringInSmallStepsMatchesOnePortion() {
        LiquidLayers layers = new LiquidLayers(); layers.add(Ingredient.MILK);
        for (int i = 0; i < 100; i++) layers.pour(Ingredient.CHERRY_JUICE, .0017f);
        assertEquals(2, layers.portions().size());
        assertEquals(.17f, layers.portions().get(1).amount(), .0001f);
    }
    @Test public void newPortionRemainsVisibleEvenInAFullGlass() {
        LiquidLayers layers = new LiquidLayers();
        for (int i = 0; i < 100; i++) layers.add(i % 2 == 0 ? Ingredient.MILK : Ingredient.ORANGE_JUICE);
        assertTrue(layers.total() <= LiquidLayers.CAPACITY + .0001f);
        assertTrue(layers.portions().size() < 30);
        layers.add(Ingredient.BLUE_CURACAO);
        LiquidLayers.Portion top = layers.portions().get(layers.portions().size() - 1);
        assertEquals(Ingredient.BLUE_CURACAO, top.ingredient);
        assertEquals(.17f, top.amount(), .0001f);
    }
    @Test public void copyCanAnimateWithoutMutatingRecipe() {
        LiquidLayers recipe = new LiquidLayers(); recipe.add(Ingredient.MILK);
        LiquidLayers visual = new LiquidLayers(); visual.copyFrom(recipe);
        visual.add(Ingredient.BLUE_CURACAO);
        assertEquals(1, recipe.portions().size());
        assertEquals(2, visual.portions().size());
        visual.pour(Ingredient.MILK, Float.NaN); visual.pour(Ingredient.MANGO, 1);
        assertEquals(2, visual.portions().size());
    }
    @Test public void repeatingALiquidChangesTheFinalMixedColor() {
        ShakeState state = new ShakeState(); state.loadRecipe("MILK");
        state.add(Ingredient.BLUE_CURACAO);
        int first = state.color();
        state.add(Ingredient.BLUE_CURACAO);
        assertNotEquals(first, state.color());
        assertTrue(state.contains(Ingredient.MILK));
        assertTrue(state.contains(Ingredient.BLUE_CURACAO));
    }
}
