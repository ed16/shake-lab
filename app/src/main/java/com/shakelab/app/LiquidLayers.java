package com.shakelab.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Ordered portions, bottom to top. Pouring preserves boundaries until the mixer is used. */
public final class LiquidLayers {
    public static final float INITIAL_PORTION = .17f, POUR_PORTION = .17f, CAPACITY = .88f;
    public static final class Portion {
        public final Ingredient ingredient;
        private float amount;
        private Portion(Ingredient ingredient, float amount) { this.ingredient = ingredient; this.amount = amount; }
        public float amount() { return amount; }
    }
    private final ArrayList<Portion> portions = new ArrayList<>();
    private final List<Portion> view = Collections.unmodifiableList(portions);
    public List<Portion> portions() { return view; }
    public float total() {
        float result = 0;
        for (Portion portion : portions) result += portion.amount;
        return result;
    }
    public void clear() { portions.clear(); }
    public void copyFrom(LiquidLayers source) {
        portions.clear();
        for (Portion portion : source.portions) portions.add(new Portion(portion.ingredient, portion.amount));
    }
    public void add(Ingredient ingredient) {
        pour(ingredient, portions.isEmpty() ? INITIAL_PORTION : POUR_PORTION);
    }
    public void pour(Ingredient ingredient, float amount) {
        if (ingredient.group != Ingredient.Group.BASE || !Float.isFinite(amount) || amount <= 0) return;
        amount = Math.min(CAPACITY, amount);
        float total = total();
        // A full toy glass makes room for a new portion while preserving the order of existing layers.
        if (total + amount > CAPACITY && total > 0) {
            float scale = (CAPACITY - amount) / total;
            for (Portion portion : portions) portion.amount *= scale;
            portions.removeIf(portion -> portion.amount < .002f);
        }
        if (!portions.isEmpty() && portions.get(portions.size() - 1).ingredient == ingredient)
            portions.get(portions.size() - 1).amount += amount;
        else portions.add(new Portion(ingredient, amount));
    }
    public void remove(Ingredient ingredient) { portions.removeIf(portion -> portion.ingredient == ingredient); }
}
