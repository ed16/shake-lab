package com.shakelab.app;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CocktailNameTest {
    @Test public void fruitAndSweetnessDescribeTheRecipe() {
        assertEquals("Клубнично-банановое облако", CocktailName.create(Arrays.asList(
                Ingredient.MILK, Ingredient.BANANA, Ingredient.STRAWBERRY, Ingredient.MARSHMALLOW)));
        assertEquals("Лаймовое море", CocktailName.create(Arrays.asList(Ingredient.BLUE_CURACAO, Ingredient.LIME)));
        assertEquals("Яблочное приключение", CocktailName.create(Arrays.asList(Ingredient.APPLE_JUICE, Ingredient.GUMMY_BEARS)));
    }
    @Test public void namesAreIndependentOfIngredientTapOrder() {
        assertEquals(CocktailName.create(Arrays.asList(Ingredient.BANANA, Ingredient.STRAWBERRY, Ingredient.MILK)),
                CocktailName.create(Arrays.asList(Ingredient.MILK, Ingredient.STRAWBERRY, Ingredient.BANANA)));
    }
    @Test public void manyFruitsHaveARainbowName() {
        assertEquals("Радужное море", CocktailName.create(Arrays.asList(
                Ingredient.BLUE_CURACAO, Ingredient.GRAPES, Ingredient.APPLE, Ingredient.PEAR)));
    }
    @Test public void everyNewFruitAndJuiceHasItsOwnFlavor() {
        for (Ingredient ingredient : Ingredient.values()) if (ingredient.group == Ingredient.Group.FRUIT || ingredient.group == Ingredient.Group.BASE) {
            String name = CocktailName.create(Arrays.asList(ingredient));
            assertFalse(name.isEmpty());
            if (ingredient != Ingredient.MILK) assertFalse(ingredient.name(), name.startsWith("Молочное"));
        }
    }
    @Test public void nameAppearsOnlyAfterMixingAndStaysUntilEmpty() {
        ShakeState state = new ShakeState();
        state.loadRecipe("BLUE_CURACAO,LIME,MARSHMALLOW");
        assertEquals("", state.cocktailName());
        assertTrue(state.startMixing());
        for (int i = 0; i < 10; i++) state.tick(.1f, 0);
        assertEquals("", state.cocktailName());
        for (int i = 0; i < 16; i++) state.tick(.1f, 0);
        assertEquals("Лаймовое море", state.cocktailName());
        for (int i = 0; i < 12; i++) state.tick(.1f, 100);
        assertTrue(state.remaining() > 0 && state.remaining() < 1);
        assertEquals("Лаймовое море", state.cocktailName());
        for (int i = 0; i < 100; i++) state.tick(.1f, 120);
        assertEquals(ShakeState.Stage.EMPTY, state.stage());
        assertEquals("", state.cocktailName());
        state.refill();
        assertEquals("Лаймовое море", state.cocktailName());
        state.edit();
        assertEquals("", state.cocktailName());
    }
    @Test public void restoredDrinkKeepsItsName() {
        ShakeState state = new ShakeState();
        state.restore("GRAPE_JUICE,PEAR,CHOCOLATE", "READY", .4f, 2.4f);
        assertEquals("Грушевое сокровище", state.cocktailName());
        state.loadRecipe("MILK,STRAWBERRY");
        assertEquals("", state.cocktailName());
    }
}
