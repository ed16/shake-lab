package com.shakelab.app;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.util.EnumMap;
import java.util.ArrayList;

/** A picture-first toy: choose a picture, watch it pour, blend, then tip the screen. */
public final class MainActivity extends Activity implements SensorEventListener, Choreographer.FrameCallback {
    private final ShakeState state = new ShakeState();
    private final EnumMap<Ingredient, Button> ingredientButtons = new EnumMap<>(Ingredient.class);
    private FrameLayout root, controls;
    private PlayView world;
    private SensorManager sensors;
    private Sensor sensor;
    private Ingredient.Group group = Ingredient.Group.FRUIT;
    private GlassShape selectedGlass = GlassShape.TALL;
    private int ingredientPage;
    private ShakeState.Stage shownStage;
    private boolean resumed, hasGravity, uprightSeen, demoControls;
    private float gx, gy = 9.81f, gz, tilt, demoTilt;
    private long lastFrame;
    private int safeTop, safeBottom;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        state.loadRecipe("MILK");
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        sensor = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (sensor == null) sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        demoControls = sensor == null || Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFFFFF6E8);
        world = new PlayView(this, state);
        root.addView(world, new FrameLayout.LayoutParams(-1, -1));
        controls = new FrameLayout(this);
        root.addView(controls, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets cutout = insets.getInsets(WindowInsets.Type.displayCutout());
                safeTop = Math.max(dp(18), cutout.top);
                safeBottom = Math.max(dp(12), cutout.bottom);
                controls.setPadding(Math.max(dp(12), cutout.left), safeTop,
                        Math.max(dp(12), cutout.right), safeBottom);
                return insets;
            });
        } else {
            safeTop = dp(20); safeBottom = dp(12);
            controls.setPadding(dp(12), safeTop, dp(12), safeBottom);
        }
        hideSystemBars();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        renderControls();
    }

    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            controller.hide(WindowInsets.Type.systemBars());
            controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) hideSystemBars();
    }

    private void renderControls() {
        shownStage = state.stage();
        controls.removeAllViews();
        ingredientButtons.clear();
        if (shownStage == ShakeState.Stage.CREATE || shownStage == ShakeState.Stage.MIXING) builderControls();
        else drinkingControls();
    }

    private void builderControls() {
        boolean mixing = state.stage() == ShakeState.Stage.MIXING;
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        controls.addView(layout, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout tabs = row();
        tabs.setGravity(Gravity.CENTER);
        for (Ingredient.Group category : Ingredient.Group.values()) {
            String icon = category == Ingredient.Group.BASE ? "🥛" : category == Ingredient.Group.FRUIT ? "🍓" : category == Ingredient.Group.SWEET ? "🍬" : "🍨";
            String description = category == Ingredient.Group.BASE ? "Молоко и основы" : category == Ingredient.Group.FRUIT ? "Фрукты и ягоды" : category == Ingredient.Group.SWEET ? "Сладости" : "Мороженое и добавки";
            Button button = picture(icon, description, 34, category == group ? 0xFFFFDE8B : 0xFFFFFCF5, category == group ? 0xFFE7B44E : 0xFFE9DCC8);
            button.setSelected(category == group);
            button.setEnabled(!mixing);
            button.setOnClickListener(v -> { group = category; ingredientPage = 0; feedback(); renderControls(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(74), 1);
            p.setMargins(dp(4), dp(5), dp(4), 0);
            tabs.addView(button, p);
        }
        layout.addView(tabs);
        View space = new View(this);
        layout.addView(space, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        layout.addView(bottom);
        LinearLayout glassChoices = row();
        for (GlassShape shape : GlassShape.values()) {
            Button choice = picture("", "Форма: " + shape.title, 0, 0xFFFFFEFA, 0xFFE9DCC8);
            applyArt(choice, new GlassIcon(shape), 55, shape == selectedGlass ? 0xFFFFDE8B : 0xFFFFFEFA, 0xFFE9DCC8);
            choice.setSelected(shape == selectedGlass); choice.setEnabled(!mixing);
            choice.setOnClickListener(v -> {
                selectedGlass = shape; world.setGlassShape(shape); feedback(); renderControls();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(62), 1);
            p.setMargins(dp(4), 0, dp(4), dp(5));
            glassChoices.addView(choice, p);
        }
        bottom.addView(glassChoices);
        ArrayList<Ingredient> choices = new ArrayList<>();
        for (Ingredient i : Ingredient.values()) if (i.group == group) choices.add(i);
        int pages = (choices.size() + 5) / 6;
        ingredientPage %= pages;
        int start = ingredientPage * 6, end = Math.min(choices.size(), start + 6);
        LinearLayout currentRow = null;
        int column = 0;
        for (int index = start; index < end; index++) {
            Ingredient ingredient = choices.get(index);
            if (column % 3 == 0) {
                currentRow = row();
                bottom.addView(currentRow, new LinearLayout.LayoutParams(-1, dp(end - start <= 3 ? 178 : 89)));
            }
            Button button = picture(ingredient.emoji, "Добавить: " + ingredient.title, group == Ingredient.Group.BASE ? 57 : 43,
                    state.contains(ingredient) ? 0xFFFFECC2 : 0xFFFFFEFA, 0xFFE9DCC8);
            button.setEnabled(!mixing);
            styleIngredient(button, ingredient);
            button.setOnClickListener(v -> {
                if (state.stage() != ShakeState.Stage.CREATE) return;
                if (!state.contains(ingredient)) state.toggle(ingredient);
                int[] location = new int[2], origin = new int[2];
                v.getLocationInWindow(location); world.getLocationInWindow(origin);
                world.add(ingredient, location[0] - origin[0] + v.getWidth() / 2f,
                        location[1] - origin[1] + v.getHeight() / 2f);
                for (Ingredient i : ingredientButtons.keySet()) {
                    styleIngredient(ingredientButtons.get(i), i);
                }
                bounce(v); feedback();
            });
            ingredientButtons.put(ingredient, button);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            p.setMargins(dp(5), dp(4), dp(5), dp(4));
            currentRow.addView(button, p);
            column++;
        }
        while (column % 3 != 0 && currentRow != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            p.setMargins(dp(5), dp(4), dp(5), dp(4));
            currentRow.addView(new View(this), p); column++;
        }
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER);
        Button reset = picture("↺", "Начать заново", 40, 0xFFFFFCF5, 0xFFE9DCC8);
        reset.setEnabled(!mixing);
        reset.setOnClickListener(v -> reset());
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(dp(70), dp(70));
        resetParams.setMargins(dp(6), dp(12), dp(14), dp(3));
        actions.addView(reset, resetParams);
        Button mix = picture("🌀", mixing ? "Смешиваем" : "Смешать и пить", 43, 0xFF83C5AF, 0xFF5DA38D);
        mix.setText("");
        android.graphics.drawable.LayerDrawable mixArt = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{ripple(0xFF83C5AF, 0xFF5DA38D, 26), getDrawable(R.drawable.ic_blender)});
        mixArt.setLayerGravity(1, Gravity.CENTER);
        mixArt.setLayerSize(1, dp(68), dp(68));
        mix.setBackground(mixArt);
        mix.setEnabled(!mixing);
        mix.setOnClickListener(v -> {
            if (state.ingredients().size() < 2) state.toggle(Ingredient.ICE_CREAM);
            if (state.startMixing()) {
                world.syncColor(); uprightSeen = false; demoTilt = 0;
                feedback(); renderControls();
            }
        });
        LinearLayout.LayoutParams mixParams = new LinearLayout.LayoutParams(0, dp(76), 1);
        mixParams.setMargins(0, dp(12), dp(6), dp(3));
        actions.addView(mix, mixParams);
        if (pages > 1) {
            Button more = picture(ingredientPage == 0 ? "➜\n● ○" : "➜\n○ ●",
                    group == Ingredient.Group.FRUIT ? "Ещё фрукты" : "Ещё сладости", 22, 0xFFFFDE8B, 0xFFE7B44E);
            more.setEnabled(!mixing);
            more.setOnClickListener(v -> { ingredientPage = (ingredientPage + 1) % pages; feedback(); renderControls(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(66), dp(76));
            p.setMargins(dp(5), dp(12), dp(5), dp(3));
            actions.addView(more, p);
        }
        bottom.addView(actions);
        if (mixing) mix.animate().rotationBy(1080).setDuration(2400).start();
        bottom.setAlpha(mixing ? .45f : 1);
        layout.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, h) ->
                world.setMakerBounds(safeTop + tabs.getHeight(), safeBottom + bottom.getHeight() + dp(12)));
        layout.post(() -> world.setMakerBounds(safeTop + tabs.getHeight(), safeBottom + bottom.getHeight() + dp(12)));
    }

    private void drinkingControls() {
        Button home = picture("🍓", "Вернуться к ингредиентам", 32, 0xCCFFFCF5, 0x66FFFFFF);
        FrameLayout.LayoutParams homeParams = new FrameLayout.LayoutParams(dp(66), dp(66), Gravity.TOP | Gravity.START);
        homeParams.setMargins(dp(3), dp(4), 0, 0);
        controls.addView(home, homeParams);
        home.setOnClickListener(v -> reset());
        if (state.stage() == ShakeState.Stage.EMPTY) {
            Button again = picture("🥤", "Ещё стакан", 69, 0xFFFFDE8B, 0xFFE7B44E);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(142), dp(126), Gravity.CENTER);
            p.topMargin = dp(85);
            controls.addView(again, p);
            again.setOnClickListener(v -> {
                state.refill(); uprightSeen = false; demoTilt = 0; feedback(); renderControls();
            });
            again.setScaleX(.6f); again.setScaleY(.6f);
            again.animate().scaleX(1).scaleY(1).setInterpolator(new OvershootInterpolator()).setDuration(450).start();
        } else if (demoControls) {
            addDemoButton(-1); addDemoButton(1);
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // Button handles performClick; touch-up calls it, accessibility clicks use a timed tilt.
    private void addDemoButton(int side) {
        Button button = picture(side < 0 ? "↶" : "↷", side < 0 ? "Удерживать: наклон влево" : "Удерживать: наклон вправо", 33, 0x77FFFFFF, 0x55FFFFFF);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM | (side < 0 ? Gravity.START : Gravity.END));
        p.setMargins(dp(7), 0, dp(7), dp(7));
        controls.addView(button, p);
        boolean[] touchClick = {false};
        button.setOnClickListener(v -> {
            if (!touchClick[0]) {
                demoTilt = side * 108;
                button.postDelayed(() -> demoTilt = 0, 1000);
            }
        });
        button.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                demoTilt = side * 108; bounce(v); return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                demoTilt = 0; touchClick[0] = true; v.performClick(); touchClick[0] = false; return true;
            }
            return true;
        });
    }

    private void reset() {
        state.loadRecipe("MILK"); group = Ingredient.Group.FRUIT; ingredientPage = 0;
        demoTilt = 0; uprightSeen = false;
        world.reset(); feedback(); renderControls();
    }

    @Override protected void onResume() {
        super.onResume(); resumed = true; lastFrame = 0; uprightSeen = false; hasGravity = false;
        if (sensor != null) sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        Choreographer.getInstance().postFrameCallback(this);
    }
    @Override protected void onPause() {
        resumed = false; demoTilt = 0; sensors.unregisterListener(this);
        Choreographer.getInstance().removeFrameCallback(this); super.onPause();
    }
    @Override public void doFrame(long nanos) {
        if (!resumed) return;
        float elapsed = lastFrame == 0 ? 0 : Math.min(.25f, (nanos - lastFrame) / 1_000_000_000f);
        lastFrame = nanos;
        if (state.stage() == ShakeState.Stage.READY && hasGravity && tilt < 25) uprightSeen = true;
        boolean manual = demoControls && demoTilt != 0;
        float visualTilt = manual ? Math.abs(demoTilt) : hasGravity ? tilt : 0;
        float side = manual ? Math.signum(demoTilt) : FluidMath.screenHorizontalGravity(gx);
        world.setArmed(manual || uprightSeen);
        // Small steps keep collisions stable and drinking speed consistent when a frame is slow.
        while (elapsed > 0) {
            float dt = Math.min(.02f, elapsed);
            world.step(dt, visualTilt, side);
            float drinkingTilt = (manual || uprightSeen) && world.canSpill() ? visualTilt : 0;
            state.tick(dt, drinkingTilt);
            elapsed -= dt;
        }
        if (state.stage() != shownStage) {
            if (state.stage() == ShakeState.Stage.READY) uprightSeen = false;
            feedback(); renderControls();
        }
        Choreographer.getInstance().postFrameCallback(this);
    }
    @Override public void onSensorChanged(SensorEvent event) {
        float alpha = sensor.getType() == Sensor.TYPE_ACCELEROMETER && hasGravity ? .86f : 0;
        gx = alpha * gx + (1 - alpha) * event.values[0];
        gy = alpha * gy + (1 - alpha) * event.values[1];
        gz = alpha * gz + (1 - alpha) * event.values[2];
        tilt = ShakeState.tiltFromGravity(gx, gy, gz); hasGravity = true;
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
    @Override public void onBackPressed() { goBack(); }
    private void goBack() {
        if (state.stage() != ShakeState.Stage.CREATE) reset(); else finish();
    }
    private void feedback() { root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); }
    private void bounce(View view) {
        view.animate().cancel(); view.setScaleX(.82f); view.setScaleY(.82f);
        view.animate().scaleX(1).scaleY(1).setDuration(350).setInterpolator(new OvershootInterpolator(3)).start();
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void styleIngredient(Button button, Ingredient ingredient) {
        int color = state.contains(ingredient) ? 0xFFFFECC2 : 0xFFFFFEFA;
        if (ingredient.customArt()) applyArt(button, new IngredientArt(ingredient), 64, color, 0xFFE9DCC8);
        else button.setBackground(ripple(color, 0xFFE9DCC8, 24));
    }
    private void applyArt(Button button, android.graphics.drawable.Drawable art, int size, int color, int border) {
        button.setText("");
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{ripple(color, border, 23), art});
        layers.setLayerGravity(1, Gravity.CENTER); layers.setLayerSize(1, dp(size), dp(size));
        button.setBackground(layers);
    }
    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); return row;
    }
    private Button picture(String emoji, String description, int size, int color, int border) {
        Button button = new Button(this);
        button.setText(emoji); button.setTextSize(size); button.setAllCaps(false);
        button.setContentDescription(description); button.setTextColor(0xFF655044);
        button.setPadding(0, 0, 0, 0); button.setMinWidth(0); button.setMinimumWidth(0);
        button.setMinHeight(0); button.setMinimumHeight(0); button.setStateListAnimator(null);
        button.setBackground(ripple(color, border, 26));
        return button;
    }
    private RippleDrawable ripple(int color, int border, int radius) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(2), border);
        return new RippleDrawable(ColorStateList.valueOf(0x44FFD46F), shape, null);
    }
}
