package com.shakelab.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/** Recipe, state transitions and drinking physics, independent of Android UI. */
public final class ShakeState {
    public enum Stage { CREATE, MIXING, READY, EMPTY }
    private final EnumSet<Ingredient> ingredients = EnumSet.noneOf(Ingredient.class);
    private final LiquidLayers liquidLayers = new LiquidLayers();
    private Stage stage = Stage.CREATE;
    private float remaining = 1f;
    private float mixElapsed;
    private String cocktailName = "";
    public static final float MIX_SECONDS = 2.4f;
    public static final float DRINK_THRESHOLD_DEGREES = 55f;
    public static final int MAX_INGREDIENTS = Ingredient.values().length;

    public ShakeState() {
        ingredients.add(Ingredient.MILK);
        liquidLayers.add(Ingredient.MILK);
        ingredients.add(Ingredient.STRAWBERRY);
        ingredients.add(Ingredient.ICE_CREAM);
    }

    public List<Ingredient> ingredients() {
        return Collections.unmodifiableList(new ArrayList<>(ingredients));
    }

    public LiquidLayers liquidLayers() { return liquidLayers; }

    public boolean contains(Ingredient ingredient) { return ingredients.contains(ingredient); }
    public Stage stage() { return stage; }
    public float remaining() { return remaining; }
    public String cocktailName() { return stage == Stage.READY ? cocktailName : ""; }
    public int remainingMl() { return Math.round(remaining * 400); }
    public float mixProgress() { return Math.min(1, mixElapsed / MIX_SECONDS); }

    /** Every tap adds a portion; selected ingredients remain in the recipe. */
    public boolean add(Ingredient ingredient) {
        if (stage != Stage.CREATE) return false;
        if (ingredient.group == Ingredient.Group.BASE) liquidLayers.add(ingredient);
        ingredients.add(ingredient);
        return true;
    }

    public boolean toggle(Ingredient ingredient) {
        if (stage != Stage.CREATE) return false;
        if (ingredients.contains(ingredient)) {
            if (ingredient.group == Ingredient.Group.BASE
                    && ingredients.stream().filter(i -> i.group == Ingredient.Group.BASE).count() == 1) return false;
            ingredients.remove(ingredient);
            if (ingredient.group == Ingredient.Group.BASE) liquidLayers.remove(ingredient);
            return true;
        }
        return add(ingredient);
    }

    public boolean startMixing() {
        if (stage != Stage.CREATE || ingredients.size() < 2) return false;
        stage = Stage.MIXING;
        remaining = 1;
        mixElapsed = 0;
        return true;
    }

    /** Elapsed time is capped so returning from the background cannot empty a glass. */
    public boolean tick(float deltaSeconds, float tiltDegrees) {
        if (!Float.isFinite(deltaSeconds) || deltaSeconds <= 0) return false;
        float dt = Math.min(deltaSeconds, 0.1f);
        if (stage == Stage.MIXING) {
            mixElapsed += dt;
            if (mixElapsed >= MIX_SECONDS) {
                cocktailName = CocktailName.create(ingredients);
                stage = Stage.READY;
            }
            return true;
        }
        if (stage != Stage.READY || !Float.isFinite(tiltDegrees)) return false;
        float tilt = Math.max(0, Math.min(180, tiltDegrees));
        if (tilt <= DRINK_THRESHOLD_DEGREES) return false;
        float rate = 0.09f + 0.22f * Math.min(1, (tilt - DRINK_THRESHOLD_DEGREES) / 65f);
        remaining = Math.max(0, remaining - rate * dt);
        if (remaining < 0.001f) {
            remaining = 0;
            stage = Stage.EMPTY;
        }
        return true;
    }

    /** Upright portrait = 0°, horizontal = 90°, upside-down = 180°. */
    public static float tiltFromGravity(float x, float y, float z) {
        double length = Math.sqrt(x * x + y * y + z * z);
        if (!Double.isFinite(length) || length < 0.01) return 0;
        return (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, y / length))));
    }

    public void refill() {
        if (stage == Stage.EMPTY || stage == Stage.READY) {
            remaining = 1;
            stage = Stage.READY;
        }
    }

    public void edit() {
        stage = Stage.CREATE;
        remaining = 1;
        mixElapsed = 0;
        cocktailName = "";
    }

    public int color() {
        float red = 0, green = 0, blue = 0, total = 0;
        for (LiquidLayers.Portion portion : liquidLayers.portions()) {
            int color = portion.ingredient.color;
            float weight = portion.amount() * 10;
            red += ((color >> 16) & 255) * weight;
            green += ((color >> 8) & 255) * weight;
            blue += (color & 255) * weight;
            total += weight;
        }
        for (Ingredient i : ingredients) if (i.group != Ingredient.Group.BASE) {
            float weight = i.group == Ingredient.Group.FRUIT ? 1 : .25f;
            red += ((i.color >> 16) & 255) * weight;
            green += ((i.color >> 8) & 255) * weight;
            blue += (i.color & 255) * weight;
            total += weight;
        }
        if (total == 0) return 0xFFF3E8D7;
        return 0xFF000000 | ((int) (red / total) << 16) | ((int) (green / total) << 8) | (int) (blue / total);
    }

    public String title() { return CocktailName.create(ingredients); }

    public String recipe() {
        StringBuilder result = new StringBuilder();
        for (Ingredient i : ingredients) {
            if (result.length() > 0) result.append(',');
            result.append(i.name());
        }
        return result.toString();
    }

    public void loadRecipe(String recipe) {
        EnumSet<Ingredient> loaded = EnumSet.noneOf(Ingredient.class);
        if (recipe != null) for (String name : recipe.split(",")) {
            try { loaded.add(Ingredient.valueOf(name)); } catch (IllegalArgumentException ignored) { }
        }
        if (loaded.stream().noneMatch(i -> i.group == Ingredient.Group.BASE)) loaded.add(Ingredient.MILK);
        ingredients.clear(); ingredients.addAll(loaded);
        liquidLayers.clear();
        for (Ingredient ingredient : ingredients) if (ingredient.group == Ingredient.Group.BASE) liquidLayers.add(ingredient);
        edit();
    }

    public void restore(String recipe, String savedStage, float savedRemaining, float savedMixElapsed) {
        loadRecipe(recipe);
        try { stage = Stage.valueOf(savedStage); } catch (RuntimeException ignored) { stage = Stage.CREATE; }
        remaining = Float.isFinite(savedRemaining) ? Math.max(0, Math.min(1, savedRemaining)) : 1;
        mixElapsed = Float.isFinite(savedMixElapsed) ? Math.max(0, Math.min(MIX_SECONDS, savedMixElapsed)) : 0;
        if (stage == Stage.READY || stage == Stage.EMPTY) cocktailName = CocktailName.create(ingredients);
        if (stage == Stage.EMPTY) remaining = 0;
        if (stage == Stage.READY && remaining == 0) stage = Stage.EMPTY;
    }
}
