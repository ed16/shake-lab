package com.shakelab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class ShakeStateTest {
    @Test public void ciFailure() { fail("intentional CI failure"); }
    private ShakeState ready() {
        ShakeState state = new ShakeState();
        state.loadRecipe("MILK,STRAWBERRY,ICE_CREAM");
        assertTrue(state.startMixing());
        for (int i = 0; i < 26; i++) state.tick(.1f, 0);
        assertEquals(ShakeState.Stage.READY, state.stage());
        return state;
    }

    @Test public void liquidsCanBeLayeredAndLastBaseCannotBeRemoved() {
        ShakeState state = new ShakeState(); state.add(Ingredient.MILK);
        assertTrue(state.toggle(Ingredient.OAT));
        assertTrue(state.contains(Ingredient.MILK));
        assertTrue(state.contains(Ingredient.OAT));
        assertTrue(state.toggle(Ingredient.OAT));
        assertFalse(state.toggle(Ingredient.MILK));
        assertEquals(1, state.ingredients().stream().filter(i -> i.group == Ingredient.Group.BASE).count());
    }

    @Test public void fruitNeedsLiquidBeforeItCanBeMixed() {
        ShakeState state = new ShakeState();
        state.add(Ingredient.MANGO);
        assertFalse(state.canMix()); assertFalse(state.startMixing());
        state.add(Ingredient.MILK);
        assertTrue(state.startMixing());
        assertFalse(state.add(Ingredient.BANANA));
        assertFalse(state.startMixing());
    }

    @Test public void startupAndResetHaveNoAutomaticIngredients() {
        ShakeState state = new ShakeState();
        assertTrue(state.ingredients().isEmpty()); assertEquals(0, state.liquidLayers().total(), 0);
        assertFalse(state.canMix()); assertFalse(state.startMixing());
        state.add(Ingredient.MILK); state.add(Ingredient.STRAWBERRY); state.startMixing();
        state.clear();
        assertEquals(ShakeState.Stage.CREATE, state.stage()); assertTrue(state.ingredients().isEmpty());
        assertEquals(0, state.liquidLayers().total(), 0); assertEquals("", state.cocktailName());
    }

    @Test public void aSingleLiquidCanBeMixedWithoutAddingAnythingElse() {
        ShakeState state = new ShakeState(); state.add(Ingredient.BLUE_CURACAO);
        assertTrue(state.canMix()); assertTrue(state.startMixing());
        for (int i = 0; i < 26; i++) state.tick(.1f, 0);
        assertEquals("BLUE_CURACAO", state.recipe());
        assertEquals("Голубое море", state.cocktailName());
    }

    @Test public void ingredientsCannotExceedLimitEvenAfterBaseReplacement() {
        ShakeState state = new ShakeState();
        for (Ingredient i : Ingredient.values()) state.toggle(i);
        assertTrue(state.ingredients().size() <= ShakeState.MAX_INGREDIENTS);
        assertTrue(state.toggle(Ingredient.MILK));
        assertTrue(state.ingredients().size() <= ShakeState.MAX_INGREDIENTS);
        assertTrue(state.ingredients().stream().filter(i -> i.group == Ingredient.Group.BASE).count() > 1);
    }

    @Test public void mixingDoesNotDrinkEvenWhenTilted() {
        ShakeState state = new ShakeState(); state.add(Ingredient.MILK);
        state.startMixing();
        for (int i = 0; i < 15; i++) state.tick(.1f, 120);
        assertEquals(ShakeState.Stage.MIXING, state.stage());
        assertEquals(400, state.remainingMl());
    }

    @Test public void uprightAndThresholdNeverDrainGlass() {
        ShakeState state = ready();
        for (int i = 0; i < 200; i++) state.tick(.1f, i % 2 == 0 ? 0 : 55);
        assertEquals(400, state.remainingMl());
    }

    @Test public void greaterTiltDrinksFasterAndReturningUprightPauses() {
        ShakeState slow = ready(), fast = ready();
        for (int i = 0; i < 10; i++) { slow.tick(.1f, 60); fast.tick(.1f, 110); }
        assertTrue(fast.remaining() < slow.remaining());
        float amount = fast.remaining();
        for (int i = 0; i < 10; i++) fast.tick(.1f, 0);
        assertEquals(amount, fast.remaining(), 0);
    }

    @Test public void emptyGlassStaysEmptyAndRefillPreservesRecipe() {
        ShakeState state = ready();
        String recipe = state.recipe();
        for (int i = 0; i < 300; i++) state.tick(.1f, 130);
        assertEquals(ShakeState.Stage.EMPTY, state.stage());
        assertEquals(0, state.remainingMl());
        assertFalse(state.tick(.1f, 130));
        state.refill();
        assertEquals(400, state.remainingMl());
        assertEquals(ShakeState.Stage.READY, state.stage());
        assertEquals(recipe, state.recipe());
    }

    @Test public void backgroundTimeCannotEmptyGlassOnResume() {
        ShakeState state = ready();
        state.tick(3600, 120);
        assertTrue(state.remaining() > .95f);
    }

    @Test public void invalidInputsDoNotPoisonSimulation() {
        ShakeState state = ready();
        state.tick(Float.NaN, 120);
        state.tick(-1, 120);
        state.tick(.1f, Float.POSITIVE_INFINITY);
        assertEquals(400, state.remainingMl());
        assertEquals(0, ShakeState.tiltFromGravity(0, 0, 0), .01f);
        assertEquals(0, ShakeState.tiltFromGravity(Float.NaN, 0, 0), .01f);
    }

    @Test public void gravityAnglesMatchPhysicalPhoneOrientation() {
        assertEquals(0, ShakeState.tiltFromGravity(0, 9.81f, 0), .01f);
        assertEquals(90, ShakeState.tiltFromGravity(0, 0, 9.81f), .01f);
        assertEquals(90, ShakeState.tiltFromGravity(9.81f, 0, 0), .01f);
        assertEquals(180, ShakeState.tiltFromGravity(0, -9.81f, 0), .01f);
        assertEquals(45, ShakeState.tiltFromGravity(0, 6.9367f, 6.9367f), .01f);
    }

    @Test public void malformedRecipesKeepAllLiquidsAndEnforceLimit() {
        ShakeState state = new ShakeState();
        StringBuilder all = new StringBuilder("UNKNOWN");
        for (Ingredient ingredient : Ingredient.values()) all.append(',').append(ingredient.name());
        state.loadRecipe(all.toString());
        assertEquals(10, state.ingredients().stream().filter(i -> i.group == Ingredient.Group.BASE).count());
        assertEquals(ShakeState.MAX_INGREDIENTS, state.ingredients().size());
        state.loadRecipe(null);
        assertEquals("", state.recipe());
    }

    @Test public void restorePreservesPartlyDrunkGlass() {
        ShakeState state = ready();
        for (int i = 0; i < 10; i++) state.tick(.1f, 100);
        ShakeState restored = new ShakeState();
        restored.restore(state.recipe(), state.stage().name(), state.remaining(), 2.4f);
        assertEquals(state.recipe(), restored.recipe());
        assertEquals(state.remaining(), restored.remaining(), 0);
        assertEquals(ShakeState.Stage.READY, restored.stage());
        restored.restore("MILK", "BOGUS", Float.NaN, Float.NaN);
        assertEquals(ShakeState.Stage.CREATE, restored.stage());
        assertEquals(400, restored.remainingMl());
    }

    @Test public void titleAndColorRespondToFruitSelection() {
        ShakeState state = new ShakeState(); state.loadRecipe("MILK,STRAWBERRY,ICE_CREAM");
        int pink = state.color();
        state.toggle(Ingredient.STRAWBERRY);
        state.toggle(Ingredient.MANGO);
        assertNotEquals(pink, state.color());
        assertEquals("Манговое облако", state.title());
        state.toggle(Ingredient.BANANA);
        assertEquals("Бананово-манговое облако", state.title());
        assertEquals(state.color(), state.color() | 0xFF000000);
    }
}
