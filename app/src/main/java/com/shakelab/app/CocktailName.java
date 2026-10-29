package com.shakelab.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** Local names derived from the recipe. No network, randomness or saved recipes required. */
public final class CocktailName {
    private CocktailName() { }

    public static String create(Collection<Ingredient> ingredients) {
        List<Ingredient> fruits = new ArrayList<>();
        Ingredient base = Ingredient.MILK;
        // Catalogue order makes identical recipes produce the same name, independent of tap order.
        for (Ingredient ingredient : Ingredient.values()) if (ingredients.contains(ingredient)) {
            if (ingredient.group == Ingredient.Group.FRUIT) fruits.add(ingredient);
            if (ingredient.group == Ingredient.Group.BASE) base = ingredient;
        }
        String flavor;
        if (fruits.size() > 2) flavor = "радужное";
        else if (fruits.size() == 2) flavor = stem(fruits.get(0)) + "о-" + stem(fruits.get(1)) + "ое";
        else if (fruits.size() == 1) flavor = stem(fruits.get(0)) + "ое";
        else flavor = stem(base) + "ое";

        String image;
        if (base == Ingredient.BLUE_CURACAO) image = "море";
        else if (ingredients.contains(Ingredient.MARSHMALLOW)) image = "облако";
        else if (ingredients.contains(Ingredient.GUMMY_BEARS)) image = "приключение";
        else if (ingredients.contains(Ingredient.CHOCOLATE) || ingredients.contains(Ingredient.CEREAL)) image = "сокровище";
        else if (ingredients.contains(Ingredient.HONEY)) image = "солнце";
        else if (ingredients.contains(Ingredient.ICE_CREAM)) image = "облако";
        else if (base != Ingredient.MILK && base != Ingredient.OAT && base != Ingredient.COCONUT) image = "сияние";
        else image = "чудо";
        return flavor.substring(0, 1).toUpperCase(Locale.ROOT) + flavor.substring(1) + " " + image;
    }

    private static String stem(Ingredient ingredient) {
        switch (ingredient) {
            case STRAWBERRY: return "клубничн";
            case BANANA: return "бананов";
            case MANGO: case MANGO_JUICE: return "мангов";
            case BLUEBERRY: return "черничн";
            case KIWI: return "изумрудн";
            case CHERRY: case CHERRY_JUICE: return "вишнёв";
            case PINEAPPLE: case PINEAPPLE_JUICE: return "ананасов";
            case WATERMELON: return "арбузн";
            case PEACH: return "персиков";
            case ORANGE: case ORANGE_JUICE: return "апельсинов";
            case LEMON: return "лимонн";
            case LIME: return "лаймов";
            case APPLE: case APPLE_JUICE: return "яблочн";
            case PEAR: return "грушев";
            case GRAPES: case GRAPE_JUICE: return "виноградн";
            case MELON: return "дынн";
            case OAT: return "овсян";
            case COCONUT: return "кокосов";
            case BLUE_CURACAO: return "голуб";
            default: return "молочн";
        }
    }
}
