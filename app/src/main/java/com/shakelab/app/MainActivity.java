package com.shakelab.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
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
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import java.util.EnumMap;

/** A picture-first toy: choose a picture, watch it pour, blend, then tip the screen. */
public final class MainActivity extends Activity implements SensorEventListener, Choreographer.FrameCallback {
    private final ShakeState state = new ShakeState();
    private final EnumMap<Ingredient, Button> ingredientButtons = new EnumMap<>(Ingredient.class);
    private FrameLayout root, controls;
    private PlayView world;
    private SensorManager sensors;
    private Sensor sensor;
    private enum Tray {
        GLASS("🥤", "Выбрать стакан", null), BASE("🧃", "Жидкости и соки", Ingredient.Group.BASE),
        FRUIT("🍓", "Фрукты и ягоды", Ingredient.Group.FRUIT), EXTRA("🍨", "Мороженое и добавки", Ingredient.Group.EXTRA),
        SWEET("🍬", "Сладости", Ingredient.Group.SWEET), STRAW("", "Трубочки и зонтик", null),
        STICKER("⭐", "Наклейки на стакан", null);
        final String icon, description;
        final Ingredient.Group group;
        Tray(String icon, String description, Ingredient.Group group) {
            this.icon = icon; this.description = description; this.group = group;
        }
    }
    private Tray tray = Tray.FRUIT;
    private final GlassDecorations decorations = new GlassDecorations();
    private final EnumMap<Tray, Integer> scrollPositions = new EnumMap<>(Tray.class);
    private final EnumMap<GlassShape, Button> glassButtons = new EnumMap<>(GlassShape.class);
    private final EnumMap<GlassDecorations.Straw, Button> strawButtons = new EnumMap<>(GlassDecorations.Straw.class);
    private final EnumMap<GlassDecorations.Sticker, Button> stickerButtons = new EnumMap<>(GlassDecorations.Sticker.class);
    private HorizontalScrollView carousel;
    private Button mixButton, clearStickers, umbrellaButton;
    private GlassShape selectedGlass = GlassShape.TALL;
    private boolean mixRequested;
    private ShakeState.Stage shownStage;
    private boolean resumed, hasGravity, uprightSeen, demoControls;
    private float gx, gy = 9.81f, gz, tilt, demoTilt;
    private long lastFrame;
    private int safeTop, safeBottom;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        state.clear();
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        sensor = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (sensor == null) sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        demoControls = sensor == null || Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFFFFF6E8);
        world = new PlayView(this, state, decorations);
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
        ingredientButtons.clear(); glassButtons.clear(); strawButtons.clear(); stickerButtons.clear();
        clearStickers = null; umbrellaButton = null; mixButton = null; carousel = null;
        if (shownStage == ShakeState.Stage.CREATE || shownStage == ShakeState.Stage.MIXING) builderControls();
        else drinkingControls();
    }

    private void builderControls() {
        boolean mixing = state.stage() == ShakeState.Stage.MIXING || mixRequested;
        FrameLayout stage = new FrameLayout(this);
        FrameLayout.LayoutParams stageParams = new FrameLayout.LayoutParams(-1, -1);
        stageParams.bottomMargin = dp(214);
        controls.addView(stage, stageParams);
        LinearLayout rail = new LinearLayout(this); rail.setOrientation(LinearLayout.VERTICAL);
        rail.setContentDescription("Категории карусели");
        stage.addView(rail, new FrameLayout.LayoutParams(dp(70), -2, Gravity.START | Gravity.CENTER_VERTICAL));
        for (Tray category : Tray.values()) {
            boolean selected = category == tray;
            Button button = picture(category.icon, category.description, 31,
                    selected ? 0xFFFFDE8B : 0xFFFFFCF5, selected ? 0xFFE7B44E : 0xFFE9DCC8);
            if (category == Tray.GLASS) applyArt(button, new GlassIcon(selectedGlass), 55,
                    selected ? 0xFFFFDE8B : 0xFFFFFCF5, 0xFFE9DCC8);
            if (category == Tray.STRAW) applyArt(button, new StrawArt(GlassDecorations.Straw.RAINBOW), 53,
                    selected ? 0xFFFFDE8B : 0xFFFFFCF5, 0xFFE9DCC8);
            button.setSelected(selected); button.setEnabled(!mixing);
            if (category == Tray.GLASS && FamilyUpdates.supported(this)) {
                button.setOnLongClickListener(view -> {
                    FamilyUpdates.authenticate(this);
                    return true;
                });
            }
            button.setOnClickListener(v -> {
                if (category == tray) { bounce(v); return; }
                if (carousel != null) scrollPositions.put(tray, carousel.getScrollX());
                tray = category; feedback(); renderControls();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(60));
            p.setMargins(dp(2), dp(3), dp(2), dp(3)); rail.addView(button, p);
        }
        rail.setAlpha(mixing ? .45f : 1);

        LinearLayout dock = new LinearLayout(this); dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(dp(6), dp(8), dp(6), dp(6));
        GradientDrawable dockBackground = new GradientDrawable();
        dockBackground.setColor(0xF5FFF6E8); dockBackground.setCornerRadius(dp(28));
        dockBackground.setStroke(dp(1), 0xFFE9DCC8); dock.setBackground(dockBackground);
        controls.addView(dock, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        carousel = scroller;
        scroller.setContentDescription("Карусель: " + tray.description);
        scroller.setHorizontalScrollBarEnabled(false); scroller.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroller.setHorizontalFadingEdgeEnabled(true); scroller.setFadingEdgeLength(dp(14));
        LinearLayout choices = row(); choices.setPadding(dp(2), 0, dp(10), 0);
        scroller.addView(choices, new FrameLayout.LayoutParams(-2, -1));
        dock.addView(scroller, new LinearLayout.LayoutParams(-1, dp(104)));
        populateCarousel(choices, mixing);
        final Tray displayedTray = tray;
        int scroll = scrollPositions.getOrDefault(tray, 0);
        scroller.post(() -> scroller.scrollTo(scroll, 0));
        scroller.setOnScrollChangeListener((v, x, y, oldX, oldY) -> scrollPositions.put(displayedTray, x));
        scroller.setAlpha(mixing ? .45f : 1);

        LinearLayout actions = row();
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, dp(78));
        actionParams.topMargin = dp(6); dock.addView(actions, actionParams);
        Button reset = picture("↺", "Начать заново", 36, 0xFFFFFCF5, 0xFFE9DCC8);
        reset.setEnabled(!mixing); reset.setOnClickListener(v -> reset());
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(dp(64), dp(70));
        resetParams.setMargins(dp(4), 0, dp(10), 0); actions.addView(reset, resetParams);
        Button mix = picture("", mixRequested ? "Доливаем жидкости" : mixing ? "Смешиваем" : "Смешать и пить", 0, 0xFF83C5AF, 0xFF5DA38D);
        mixButton = mix;
        applyArt(mix, getDrawable(R.drawable.ic_blender), 64, 0xFF83C5AF, 0xFF5DA38D);
        mix.setEnabled(!mixing && state.canMix()); mix.setAlpha(mix.isEnabled() || mixing ? 1 : .40f);
        mix.setOnClickListener(v -> {
            if (!state.canMix()) return;
            uprightSeen = false; demoTilt = 0;
            if (world.hasLiquidPours()) mixRequested = true;
            else { state.startMixing(); world.syncColor(); }
            feedback(); renderControls();
        });
        actions.addView(mix, new LinearLayout.LayoutParams(0, dp(72), 1));
        if (state.stage() == ShakeState.Stage.MIXING) mix.animate().rotationBy(1080).setDuration(2400).start();
        controls.post(() -> world.setMakerBounds(safeTop + dp(64), safeBottom + dp(220), dp(98)));
        refreshSelections();
    }

    private void populateCarousel(LinearLayout choices, boolean disabled) {
        if (tray == Tray.GLASS) {
            for (GlassShape shape : GlassShape.values()) {
                Button button = picture("", "Форма: " + shape.title, 0, 0xFFFFFEFA, 0xFFE9DCC8);
                glassButtons.put(shape, button); addCarouselCard(choices, button, disabled);
                button.setOnClickListener(v -> {
                    selectedGlass = shape; world.setGlassShape(shape); refreshSelections(); bounce(v); feedback();
                });
            }
        } else if (tray == Tray.STRAW) {
            umbrellaButton = picture("", "Добавить зонтик", 0, 0xFFF4E9FA, 0xFFCAB2D6);
            addCarouselCard(choices, umbrellaButton, disabled);
            LinearLayout.LayoutParams umbrellaParams = (LinearLayout.LayoutParams) umbrellaButton.getLayoutParams();
            umbrellaParams.setMarginEnd(dp(14));
            umbrellaButton.setLayoutParams(umbrellaParams);
            umbrellaButton.setOnClickListener(v -> {
                decorations.toggleUmbrella(); world.decorationsChanged(); refreshSelections(); bounce(v); feedback();
            });
            for (GlassDecorations.Straw straw : GlassDecorations.Straw.values()) {
                Button button = picture("", "Трубочка: " + straw.title, 0, 0xFFFFFEFA, 0xFFE9DCC8);
                strawButtons.put(straw, button); addCarouselCard(choices, button, disabled);
                button.setOnClickListener(v -> {
                    decorations.setStraw(straw); world.decorationsChanged(); refreshSelections(); bounce(v); feedback();
                });
            }
        } else if (tray == Tray.STICKER) {
            clearStickers = picture("🧽", "Убрать наклейки", 44, 0xFFFFFEFA, 0xFFE9DCC8);
            addCarouselCard(choices, clearStickers, disabled);
            clearStickers.setOnClickListener(v -> {
                decorations.clearStickers(); world.decorationsChanged(); refreshSelections(); bounce(v); feedback();
            });
            for (GlassDecorations.Sticker sticker : GlassDecorations.Sticker.values()) {
                Button button = picture(sticker.emoji, "Наклейка: " + sticker.title, 44, 0xFFFFFEFA, 0xFFE9DCC8);
                stickerButtons.put(sticker, button); addCarouselCard(choices, button, disabled);
                button.setOnClickListener(v -> {
                    decorations.toggle(sticker); world.decorationsChanged(); refreshSelections(); bounce(v); feedback();
                });
            }
        } else {
            for (Ingredient ingredient : Ingredient.values()) if (ingredient.group == tray.group) {
                Button button = picture(ingredient.emoji, "Добавить: " + ingredient.title, 43, 0xFFFFFEFA, 0xFFE9DCC8);
                ingredientButtons.put(ingredient, button); addCarouselCard(choices, button, disabled);
                button.setOnClickListener(v -> addIngredient(ingredient, v));
            }
        }
    }

    private void addCarouselCard(LinearLayout row, Button button, boolean disabled) {
        button.setEnabled(!disabled);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(88), dp(92));
        p.setMargins(dp(4), dp(4), dp(4), dp(4)); row.addView(button, p);
    }

    private void refreshSelections() {
        for (Ingredient ingredient : ingredientButtons.keySet()) styleIngredient(ingredientButtons.get(ingredient), ingredient);
        for (GlassShape shape : glassButtons.keySet()) {
            Button button = glassButtons.get(shape); button.setSelected(shape == selectedGlass);
            applyArt(button, new GlassIcon(shape), 75, shape == selectedGlass ? 0xFFFFDE8B : 0xFFFFFEFA, 0xFFE9DCC8);
        }
        for (GlassDecorations.Straw straw : strawButtons.keySet()) {
            Button button = strawButtons.get(straw); button.setSelected(straw == decorations.straw());
            applyArt(button, new StrawArt(straw), 73, straw == decorations.straw() ? 0xFFFFDE8B : 0xFFFFFEFA, 0xFFE9DCC8);
        }
        if (umbrellaButton != null) {
            boolean selected = decorations.hasUmbrella();
            umbrellaButton.setSelected(selected);
            umbrellaButton.setContentDescription(selected ? "Убрать зонтик" : "Добавить зонтик");
            applyArt(umbrellaButton, new UmbrellaArt(), 73, selected ? 0xFFFFDE8B : 0xFFF4E9FA,
                    selected ? 0xFFE7B44E : 0xFFCAB2D6);
        }
        for (GlassDecorations.Sticker sticker : stickerButtons.keySet()) {
            Button button = stickerButtons.get(sticker); boolean selected = decorations.stickers().contains(sticker);
            button.setSelected(selected); button.setBackground(ripple(selected ? 0xFFFFDE8B : 0xFFFFFEFA, 0xFFE9DCC8, 24));
        }
        if (clearStickers != null) clearStickers.setSelected(decorations.stickers().isEmpty());
        if (mixButton != null && state.stage() == ShakeState.Stage.CREATE && !mixRequested) {
            mixButton.setEnabled(state.canMix()); mixButton.setAlpha(state.canMix() ? 1 : .40f);
        }
    }

    private void addIngredient(Ingredient ingredient, View view) {
        if (mixRequested || !state.add(ingredient)) return;
        int[] location = new int[2], origin = new int[2];
        view.getLocationInWindow(location); world.getLocationInWindow(origin);
        world.add(ingredient, location[0] - origin[0] + view.getWidth() / 2f,
                location[1] - origin[1] + view.getHeight() / 2f);
        refreshSelections(); bounce(view); feedback();
    }

    private void drinkingControls() {
        Button home = picture("🍓", "Вернуться к ингредиентам", 32, 0xCCFFFCF5, 0x66FFFFFF);
        FrameLayout.LayoutParams homeParams = new FrameLayout.LayoutParams(dp(66), dp(66), Gravity.TOP | Gravity.START);
        homeParams.setMargins(dp(3), dp(4), 0, 0);
        controls.addView(home, homeParams);
        home.setOnClickListener(v -> reset());
        if (state.stage() == ShakeState.Stage.READY) {
            TextView name = new TextView(this);
            name.setText(state.cocktailName()); name.setTextSize(24);
            name.setTypeface(Typeface.create("sans-serif-rounded", Typeface.BOLD));
            name.setTextColor(0xFF55463D); name.setGravity(Gravity.CENTER);
            name.setPadding(dp(12), dp(12), dp(12), dp(12));
            name.setMaxLines(3);
            name.setContentDescription("Название коктейля: " + state.cocktailName());
            GradientDrawable card = new GradientDrawable();
            card.setColor(0xEFFFFCF5); card.setCornerRadius(dp(24));
            name.setBackground(card);
            FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.END);
            titleParams.leftMargin = dp(82); titleParams.rightMargin = dp(4); titleParams.topMargin = dp(4);
            controls.addView(name, titleParams);
            name.setAlpha(0); name.setTranslationY(-dp(16));
            name.animate().alpha(1).translationY(0).setDuration(450).start();
        }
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
        state.clear(); tray = Tray.FRUIT; scrollPositions.clear(); mixRequested = false;
        demoTilt = 0; uprightSeen = false;
        world.reset(); feedback(); renderControls();
    }

    @Override protected void onResume() {
        super.onResume(); resumed = true; lastFrame = 0; uprightSeen = false; hasGravity = false;
        if (sensor != null) sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        if (FamilyUpdates.enabled(this)) FamilyUpdates.schedule(this);
        Choreographer.getInstance().postFrameCallback(this);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FamilyUpdates.CREDENTIAL_REQUEST && resultCode == RESULT_OK) {
            FamilyUpdates.showSettings(this);
        }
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
            if (mixRequested && !world.hasLiquidPours()) {
                mixRequested = false; state.startMixing(); world.syncColor();
            }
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
    // API 33 and later use the OnBackInvokedDispatcher callback registered in onCreate.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { goBack(); }
    private void goBack() {
        if (mixRequested || state.stage() != ShakeState.Stage.CREATE) reset();
        else finish();
    }
    private void feedback() { root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); }
    private void bounce(View view) {
        view.animate().cancel(); view.setScaleX(.82f); view.setScaleY(.82f);
        view.animate().scaleX(1).scaleY(1).setDuration(350).setInterpolator(new OvershootInterpolator(3)).start();
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void styleIngredient(Button button, Ingredient ingredient) {
        button.setSelected(state.contains(ingredient));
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
