package com.shakelab.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/** Recipe, state transitions and drinking physics, independent of Android UI. */
public final class ShakeState {
    public enum Stage { CREATE, MIXING, READY, EMPTY }
    private final EnumSet<Ingredient> ingredients = EnumSet.noneOf(Ingredient.class);
    private Stage stage = Stage.CREATE;
    private float remaining = 1f;
    private float mixElapsed;
    public static final float MIX_SECONDS = 2.4f;
    public static final float DRINK_THRESHOLD_DEGREES = 55f;
    public static final int MAX_INGREDIENTS = Ingredient.values().length - 2;

    public ShakeState() {
        ingredients.add(Ingredient.MILK);
        ingredients.add(Ingredient.STRAWBERRY);
        ingredients.add(Ingredient.ICE_CREAM);
    }

    public List<Ingredient> ingredients() {
        return Collections.unmodifiableList(new ArrayList<>(ingredients));
    }

    public boolean contains(Ingredient ingredient) { return ingredients.contains(ingredient); }
    public Stage stage() { return stage; }
    public float remaining() { return remaining; }
    public int remainingMl() { return Math.round(remaining * 400); }
    public float mixProgress() { return Math.min(1, mixElapsed / MIX_SECONDS); }

    public boolean toggle(Ingredient ingredient) {
        if (stage != Stage.CREATE) return false;
        if (ingredients.contains(ingredient)) {
            if (ingredient.group == Ingredient.Group.BASE) return false;
            ingredients.remove(ingredient);
            return true;
        }
        if (ingredient.group == Ingredient.Group.BASE) {
            ingredients.removeIf(i -> i.group == Ingredient.Group.BASE);
        } else if (ingredients.size() >= MAX_INGREDIENTS) return false;
        ingredients.add(ingredient);
        return true;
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
            if (mixElapsed >= MIX_SECONDS) stage = Stage.READY;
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
    }

    public int color() {
        float red = 0, green = 0, blue = 0, total = 0;
        for (Ingredient i : ingredients) {
            float weight = i.group == Ingredient.Group.FRUIT ? 3 : 1;
            red += ((i.color >> 16) & 255) * weight;
            green += ((i.color >> 8) & 255) * weight;
            blue += (i.color & 255) * weight;
            total += weight;
        }
        if (total == 0) return 0xFFF3E8D7;
        return 0xFF000000 | ((int) (red / total) << 16) | ((int) (green / total) << 8) | (int) (blue / total);
    }

    public String title() {
        long fruitCount = ingredients.stream().filter(i -> i.group == Ingredient.Group.FRUIT).count();
        if (fruitCount > 1) return "Фруктовый микс";
        if (contains(Ingredient.STRAWBERRY)) return "Клубничное облако";
        if (contains(Ingredient.BANANA)) return "Банановый бархат";
        if (contains(Ingredient.MANGO)) return "Манговое солнце";
        if (contains(Ingredient.BLUEBERRY)) return "Черничная мечта";
        if (contains(Ingredient.KIWI)) return "Зелёное настроение";
        if (contains(Ingredient.CHERRY)) return "Вишнёвый закат";
        if (contains(Ingredient.CHOCOLATE)) return "Шоколадная история";
        return "Ванильная нежность";
    }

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
        Ingredient base = Ingredient.MILK;
        for (Ingredient i : loaded) if (i.group == Ingredient.Group.BASE) base = i;
        loaded.removeIf(i -> i.group == Ingredient.Group.BASE);
        ingredients.clear();
        ingredients.add(base);
        for (Ingredient i : loaded) if (ingredients.size() < MAX_INGREDIENTS) ingredients.add(i);
        edit();
    }

    public void restore(String recipe, String savedStage, float savedRemaining, float savedMixElapsed) {
        loadRecipe(recipe);
        try { stage = Stage.valueOf(savedStage); } catch (RuntimeException ignored) { stage = Stage.CREATE; }
        remaining = Float.isFinite(savedRemaining) ? Math.max(0, Math.min(1, savedRemaining)) : 1;
        mixElapsed = Float.isFinite(savedMixElapsed) ? Math.max(0, Math.min(MIX_SECONDS, savedMixElapsed)) : 0;
        if (stage == Stage.EMPTY) remaining = 0;
        if (stage == Stage.READY && remaining == 0) stage = Stage.EMPTY;
    }
}
