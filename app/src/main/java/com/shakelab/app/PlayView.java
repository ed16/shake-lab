package com.shakelab.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import java.util.ArrayList;
import java.util.Random;
import java.util.EnumMap;

/** The toy's physical world: ballistic ingredients, floating bodies, splashes and a free liquid surface. */
public final class PlayView extends View {
    private static final int DROP = 0, FOOD = 1, SPLASH = 2, BUBBLE = 3, CONFETTI = 4;
    private static final int[] PARTY = {0xFFFFBE55, 0xFFEF7EA0, 0xFF72BCAB, 0xFFA598E0, 0xFF83C9E0};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path container = new Path(), liquid = new Path(), foam = new Path(), line = new Path();
    private final RectF jar = new RectF(), scratch = new RectF();
    private static final int PROFILE_STEPS = 20, VERTICES = (PROFILE_STEPS + 1) * 2;
    private final float[] polygon = new float[(VERTICES + 2) * 2], vessel = new float[VERTICES * 2];
    private final float[] profile = new float[PROFILE_STEPS + 1], oldProfile = new float[PROFILE_STEPS + 1];
    private GlassShape glassShape = GlassShape.TALL;
    private float shapeAspect = GlassShape.TALL.aspect, shapeHeight = 1, mugVisibility, stemVisibility;
    private final ArrayList<Particle> particles = new ArrayList<>();
    private final ArrayList<Pour> pours = new ArrayList<>();
    private final EnumMap<Ingredient, Bitmap> sprites = new EnumMap<>(Ingredient.class);
    private final Random random = new Random(716);
    private final ShakeState state;
    private final GlassDecorations decorations;
    private final StrawArt strawArt = new StrawArt(GlassDecorations.Straw.NONE);
    private final UmbrellaArt umbrellaArt = new UmbrellaArt();
    private final EnumMap<GlassDecorations.Sticker, Bitmap> stickerSprites = new EnumMap<>(GlassDecorations.Sticker.class);
    private float decorationPulse;
    private int lastDecorationRevision = -1, lastLiquidPercent = -1;
    private final LiquidLayers visualLiquids = new LiquidLayers();
    private float makerTop, makerBottom, makerLeft, unit = 1, time, fill, targetFill;
    private float nx, ny = 1, angle, targetAngle, offset, waveEnergy, fullScreen, bubbleClock, celebration;
    private float filteredVelocity, previousAngle, lastSide = 1, previousFullScreen;
    private int color = 0xFFF0E5CC, targetColor = color;
    private int accessibilityState = -1;
    private int shaderColor, shaderHeight;
    private boolean inputArmed;
    private LinearGradient shader;
    private ShakeState.Stage lastStage = ShakeState.Stage.CREATE;

    private static final class Particle {
        int kind, color;
        float x, y, vx, vy, radius, rotation, spin, life, age, squash = 1, squashVelocity;
        Ingredient ingredient;
        String emoji;
        boolean entered, wet;
    }
    private static final class Pour {
        Ingredient ingredient;
        float startX, startY, age, emission, poured;
        int side;
    }

    public PlayView(Context context) { this(context, new ShakeState()); }

    public PlayView(Context context, ShakeState state) { this(context, state, new GlassDecorations()); }

    public PlayView(Context context, ShakeState state, GlassDecorations decorations) {
        super(context);
        this.state = state; this.decorations = decorations;
        visualLiquids.copyFrom(state.liquidLayers());
        for (int i = 0; i <= PROFILE_STEPS; i++) profile[i] = glassShape.halfWidthAt(i / (float) PROFILE_STEPS);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        refreshColor();
    }

    public void setMakerBounds(float top, float bottom, float left) { makerTop = top; makerBottom = bottom; makerLeft = left; }
    public void syncColor() { targetColor = state.color(); }
    public void setArmed(boolean armed) { inputArmed = armed; }
    public void setGlassShape(GlassShape shape) { glassShape = shape; waveEnergy += 9 * unit; }

    public void reset() {
        particles.clear(); pours.clear(); visualLiquids.copyFrom(state.liquidLayers());
        fill = targetFill = 0;
        fullScreen = 0; angle = targetAngle = 0; nx = 0; ny = 1;
        lastSide = 1;
        color = targetColor = state.color();
        waveEnergy = 0; celebration = 0; lastStage = ShakeState.Stage.CREATE;
        refreshColor();
    }

    public void add(Ingredient ingredient, float x, float y) {
        if (pours.size() >= 12) {
            Pour oldest = pours.remove(0);
            if (oldest.ingredient.group == Ingredient.Group.BASE)
                visualLiquids.pour(oldest.ingredient, LiquidLayers.POUR_PORTION - oldest.poured);
        }
        Pour pour = new Pour();
        pour.ingredient = ingredient;
        if (ingredient.group == Ingredient.Group.BASE) {
            float delay = 0;
            for (Pour previous : pours) if (previous.ingredient.group == Ingredient.Group.BASE)
                delay = Math.max(delay, 1.8f - previous.age);
            pour.age = -delay;
        }
        pour.startX = x; pour.startY = y;
        pour.side = x < getWidth() / 2f ? -1 : 1;
        pours.add(pour);
        if (ingredient.group != Ingredient.Group.BASE && visualLiquids.total() > 0) targetFill = Math.min(.88f, targetFill + .06f);
        targetColor = state.color();
        waveEnergy = Math.min(26 * unit, waveEnergy + 4 * unit);
    }

    public boolean hasLiquidPours() {
        for (Pour pour : pours) if (pour.ingredient.group == Ingredient.Group.BASE) return true;
        return false;
    }

    public boolean canSpill() {
        return fullScreen > .85f && Math.abs(nx) * jar.width() * widthAt(0, profile) / 2 - ny * jar.height() / 2 >= offset - 1;
    }

    public void step(float dt, float tilt, float side) {
        dt = Math.min(.04f, Math.max(0, dt));
        time += dt;
        decorationPulse *= (float) Math.exp(-7 * dt);
        unit = Math.max(1, getWidth()) / 420f;
        System.arraycopy(profile, 0, oldProfile, 0, profile.length);
        float shapeEase = 1 - (float) Math.exp(-9 * dt);
        for (int i = 0; i <= PROFILE_STEPS; i++) profile[i] = lerp(profile[i], glassShape.halfWidthAt(i / (float) PROFILE_STEPS), shapeEase);
        shapeAspect = lerp(shapeAspect, glassShape.aspect, shapeEase);
        shapeHeight = lerp(shapeHeight, glassShape.heightRatio, shapeEase);
        mugVisibility = lerp(mugVisibility, glassShape == GlassShape.MUG ? 1 : 0, shapeEase);
        stemVisibility = lerp(stemVisibility, glassShape == GlassShape.GOBLET ? 1 : 0, shapeEase);
        if (Math.abs(side) > .09f) lastSide = Math.signum(side);
        targetAngle = state.stage() == ShakeState.Stage.READY ? (float) Math.toRadians(tilt) * lastSide : 0;
        angle += (targetAngle - angle) * (1 - (float) Math.exp(-7 * dt));
        nx = (float) Math.sin(angle); ny = (float) Math.cos(angle);
        filteredVelocity += ((angle - previousAngle) / Math.max(.001f, dt) - filteredVelocity) * .18f;
        previousAngle = angle;
        waveEnergy += Math.min(3 * unit, Math.abs(filteredVelocity) * dt * 18 * unit);
        waveEnergy *= (float) Math.exp(-2.5f * dt);
        waveEnergy = Math.min(waveEnergy, 25 * unit);

        boolean drinking = state.stage() == ShakeState.Stage.READY || state.stage() == ShakeState.Stage.EMPTY;
        previousFullScreen = fullScreen;
        fullScreen += ((drinking ? 1 : 0) - fullScreen) * (1 - (float) Math.exp(-8 * dt));
        if (state.stage() != lastStage) {
            if (state.stage() == ShakeState.Stage.READY) {
                particles.removeIf(p -> p.kind != FOOD);
                pours.clear(); waveEnergy += 13 * unit;
            }
            if (state.stage() == ShakeState.Stage.EMPTY) { particles.clear(); celebrate(); }
            lastStage = state.stage();
        }
        float oldLeft = jar.left, oldTop = jar.top, oldWidth = jar.width(), oldHeight = jar.height();
        updateJar();
        if (oldWidth > 0 && oldHeight > 0) remapFood(oldLeft, oldTop, oldWidth, oldHeight);
        updateVessel();
        fill += (targetFill - fill) * (1 - (float) Math.exp(-1.8f * dt));
        color = blend(color, targetColor, 1 - (float) Math.exp(-4 * dt));
        refreshColor();
        float liquidFill = drinking ? state.remaining() * .96f : fill;
        offset = FluidMath.offsetInVessel(vessel, VERTICES, liquidFill, nx, ny, polygon);
        if (state.stage() == ShakeState.Stage.READY && foodCount() == 0 && state.remaining() > .99f) seedIngredients();

        for (int i = pours.size() - 1; i >= 0; i--) {
            Pour pour = pours.get(i);
            pour.age += dt;
            if (pour.ingredient.group == Ingredient.Group.BASE) {
                float delivered = LiquidLayers.POUR_PORTION * Math.max(0, Math.min(1, (pour.age - .32f) / 1.03f));
                float addition = delivered - pour.poured;
                visualLiquids.pour(pour.ingredient, addition);
                targetFill = Math.min(.88f, targetFill + addition);
                pour.poured = delivered;
            }
            if (pour.age > .32f && pour.age < 1.35f) {
                pour.emission += dt;
                float interval = pour.ingredient.group == Ingredient.Group.BASE ? .025f : pour.ingredient.group == Ingredient.Group.SWEET ? .16f : .10f;
                while (pour.emission > interval) { pour.emission -= interval; emit(pour); }
            }
            if (pour.age > 1.8f) pours.remove(i);
        }
        if (drinking && state.remaining() > 0) {
            bubbleClock += dt;
            if (bubbleClock > .11f) { bubbleClock = 0; bubble(); }
        }
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.age += dt;
            if (p.age > p.life || p.radius < .6f || p.x < -140 * unit || p.x > getWidth() + 140 * unit || p.y > getHeight() + 100 * unit) {
                particles.remove(i); continue;
            }
            if (p.kind == CONFETTI) {
                p.vy += 420 * unit * dt;
            } else if (p.kind == BUBBLE) {
                p.vx += (-nx * 75 * unit - p.vx) * dt * 2;
                p.vy += (-ny * 75 * unit - p.vy) * dt * 2;
                if (depth(p.x, p.y) < p.radius) { particles.remove(i); continue; }
            } else if (p.kind == FOOD) {
                bodyPhysics(p, dt);
            } else {
                p.vy += 1450 * unit * dt;
                if (insideX(p.x, p.y) && p.y >= jar.top && depth(p.x, p.y) >= -p.radius) {
                    if (!p.entered && p.kind == DROP) {
                        p.entered = true;
                        splash(p.x, p.y, p.color, Math.min(12, (int) (p.vy / (90 * unit))));
                        waveEnergy = Math.min(24 * unit, waveEnergy + Math.abs(p.vy) * .008f);
                    }
                    particles.remove(i); continue;
                }
            }
            p.x += p.vx * dt; p.y += p.vy * dt; p.rotation += p.spin * dt;
        }
        collideFoods();
        if (celebration > 0) celebration -= dt;
        int percent = Math.round(state.remaining() * 10) * 10;
        int food = foodCount();
        int descriptionKey = (state.stage().ordinal() * 1000 + percent) * 1000 + food;
        // Announce the selected portions once; continuous pour frames should not spam accessibility.
        int liquidPercent = Math.round(state.liquidLayers().total() * 100);
        if (descriptionKey != accessibilityState || lastDecorationRevision != decorations.revision() || lastLiquidPercent != liquidPercent) {
            lastDecorationRevision = decorations.revision(); lastLiquidPercent = liquidPercent;
            accessibilityState = descriptionKey;
            String description = state.stage() == ShakeState.Stage.CREATE ? (liquidPercent == 0 && food == 0 ? "Пустой стакан для коктейля" : "Стакан для коктейля")
                    : state.stage() == ShakeState.Stage.MIXING ? "Смешиваем коктейль"
                    : state.stage() == ShakeState.Stage.EMPTY ? "Стакан пуст"
                    : "Коктейль готов, осталось " + percent + " процентов";
            setContentDescription(description + (state.stage() == ShakeState.Stage.EMPTY ? "" : "; плавающих кусочков: " + food
                    + "; жидкости: " + liquidPercent + " процентов; трубочка: " + decorations.straw().title
                    + (decorations.hasUmbrella() ? "; зонтик: есть" : "; зонтик: нет")
                    + "; наклеек: " + decorations.stickers().size()));
        }
        invalidate();
    }

    private void updateJar() {
        float available = Math.max(150 * unit, getHeight() - makerTop - makerBottom);
        float availableWidth = Math.max(100 * unit, getWidth() - makerLeft - 18 * unit);
        float totalHeight = Math.min(Math.min(520 * unit, available * .90f),
                availableWidth * .78f / (shapeAspect * shapeHeight));
        float h = totalHeight * shapeHeight;
        float w = h * shapeAspect;
        float top = makerTop + (available - totalHeight) * .38f;
        float center = makerLeft + availableWidth / 2;
        jar.set(lerp(center - w / 2, 0, fullScreen), lerp(top, 0, fullScreen),
                lerp(center + w / 2, getWidth(), fullScreen), lerp(top + h, getHeight(), fullScreen));
    }

    private float widthAt(float depth, float[] widths) {
        return widthAt(depth, widths, fullScreen);
    }
    private float widthAt(float depth, float[] widths, float screen) {
        float t = Math.max(0, Math.min(1, depth)) * PROFILE_STEPS;
        int i = Math.min(PROFILE_STEPS - 1, (int) t);
        return lerp(lerp(widths[i], widths[i + 1], t - i), 1, screen);
    }

    private void updateVessel() {
        container.reset();
        int vertex = 0;
        for (int i = 0; i <= PROFILE_STEPS; i++) {
            float t = i / (float) PROFILE_STEPS;
            vessel[vertex * 2] = jar.width() * widthAt(t, profile) / 2;
            vessel[vertex * 2 + 1] = (t - .5f) * jar.height();
            vertex++;
        }
        for (int i = PROFILE_STEPS; i >= 0; i--) {
            float t = i / (float) PROFILE_STEPS;
            vessel[vertex * 2] = -jar.width() * widthAt(t, profile) / 2;
            vessel[vertex * 2 + 1] = (t - .5f) * jar.height();
            vertex++;
        }
        for (int i = 0; i < VERTICES; i++) {
            float x = vessel[i * 2] + jar.centerX(), y = vessel[i * 2 + 1] + jar.centerY();
            if (i == 0) container.moveTo(x, y); else container.lineTo(x, y);
        }
        container.close();
    }

    private void remapFood(float left, float top, float width, float height) {
        for (Particle p : particles) if (p.kind == FOOD && p.entered) {
            float t = (p.y - top) / height;
            float oldHalf = width * widthAt(t, oldProfile, previousFullScreen) / 2;
            float newHalf = jar.width() * widthAt(t, profile) / 2;
            p.x = jar.centerX() + (p.x - left - width / 2) / Math.max(1, oldHalf) * newHalf;
            p.y = jar.top + t * jar.height();
            p.vx *= newHalf / Math.max(1, oldHalf); p.vy *= jar.height() / height;
            if (fullScreen > .01f) p.radius = Math.min(30 * unit, p.radius * (float) Math.sqrt(jar.width() * jar.height() / (width * height)));
        }
    }

    private int foodCount() {
        int count = 0;
        for (Particle p : particles) if (p.kind == FOOD) count++;
        return count;
    }

    private void seedIngredients() {
        for (Ingredient i : state.ingredients()) if (i.group != Ingredient.Group.BASE) {
            for (int j = 0; j < 3; j++) {
                Particle p = create(FOOD);
                p.ingredient = i; p.emoji = i.emoji; p.color = i.color;
                prepareSprite(i);
                p.x = jar.centerX() + (random.nextFloat() - .5f) * jar.width() * .5f;
                p.y = jar.centerY() + jar.height() * .2f;
                p.radius = (15 + random.nextFloat() * 7) * unit;
                p.life = Float.POSITIVE_INFINITY; p.entered = true; p.wet = true;
            }
        }
    }

    private void bodyPhysics(Particle p, float dt) {
        float d = depth(p.x, p.y);
        float submerged = visualLiquids.total() > 0 || state.stage() == ShakeState.Stage.READY
                ? Math.max(0, Math.min(1, (d + p.radius) / (2 * p.radius))) : 0;
        if (!p.entered && p.y >= jar.top + p.radius && insideX(p.x, p.y)) p.entered = true;
        float gx = nx * 1050 * unit, gy = ny * 1050 * unit;
        float density = p.ingredient == null ? .82f : p.ingredient.density();
        p.vx += gx * (1 - submerged / density) * dt;
        p.vy += gy * (1 - submerged / density) * dt;
        float drag = (float) Math.exp(-submerged * 4.5f * dt);
        p.vx *= drag; p.vy *= drag; p.spin *= (float) Math.exp(-submerged * dt);
        if (submerged > .05f && !p.wet) {
            p.wet = true; p.entered = true;
            if (p.ingredient != null && p.ingredient.soft()) p.squash = .65f;
            splash(p.x, p.y, p.color, 9);
            waveEnergy = Math.min(25 * unit, waveEnergy + 13 * unit);
        }
        if (state.stage() == ShakeState.Stage.MIXING) {
            float cx = jar.centerX(), cy = jar.centerY();
            p.vx += (-(p.y - cy) * 14 - p.vx) * Math.min(1, dt * 5);
            p.vy += ((p.x - cx) * 14 - p.vy) * Math.min(1, dt * 5);
            p.spin += dt * 700;
        }
        p.squashVelocity += (1 - p.squash) * 80 * dt;
        p.squashVelocity *= (float) Math.exp(-6 * dt);
        p.squash = Math.max(.55f, Math.min(1.35f, p.squash + p.squashVelocity * dt));
        if (state.stage() == ShakeState.Stage.READY && inputArmed && canSpill() && Math.abs(angle) > Math.toRadians(55)) {
            float outletX = nx >= 0 ? jar.right : jar.left;
            p.vx += (outletX - p.x) * 1.6f * dt;
            p.vy += (jar.top - p.y) * 1.6f * dt;
            if (p.y < jar.top - 3 * p.radius) p.life = 0;
        }
        if (p.entered) {
            float t = Math.max(0, Math.min(1, (p.y - jar.top) / jar.height()));
            float halfWidth = jar.width() * widthAt(t, profile) / 2;
            while (halfWidth < p.radius + unit && t > 0) {
                t = Math.max(0, t - .025f); halfWidth = jar.width() * widthAt(t, profile) / 2;
                p.y = Math.min(p.y, jar.top + t * jar.height());
            }
            float left = jar.centerX() - halfWidth + p.radius, right = jar.centerX() + halfWidth - p.radius;
            if (p.x < left) { p.x = left; p.vx = Math.abs(p.vx) * .45f; }
            if (p.x > right) { p.x = right; p.vx = -Math.abs(p.vx) * .45f; }
            if (p.y > jar.bottom - p.radius) { p.y = jar.bottom - p.radius; p.vy = -Math.abs(p.vy) * .35f; }
            if (state.stage() != ShakeState.Stage.READY && p.y < jar.top + p.radius) { p.y = jar.top + p.radius; p.vy = Math.abs(p.vy) * .4f; }
        }
    }

    private void collideFoods() {
        for (int i = 0; i < particles.size(); i++) {
            Particle a = particles.get(i);
            if (a.kind != FOOD) continue;
            for (int j = i + 1; j < particles.size(); j++) {
                Particle b = particles.get(j);
                if (b.kind != FOOD) continue;
                float dx = b.x - a.x, dy = b.y - a.y, distance = (float) Math.sqrt(dx * dx + dy * dy);
                float radius = (a.radius + b.radius) * .8f;
                if (distance > .01f && distance < radius) {
                    float ux = dx / distance, uy = dy / distance, correction = (radius - distance) * .5f;
                    a.x -= ux * correction; a.y -= uy * correction;
                    b.x += ux * correction; b.y += uy * correction;
                    float impulse = ((b.vx - a.vx) * ux + (b.vy - a.vy) * uy) * .65f;
                    if (impulse < 0) {
                        a.vx += impulse * ux; a.vy += impulse * uy;
                        b.vx -= impulse * ux; b.vy -= impulse * uy;
                    }
                }
            }
        }
    }

    private void emit(Pour pour) {
        Particle p = create(pour.ingredient.group == Ingredient.Group.BASE ? DROP : FOOD);
        p.x = jar.centerX() + pour.side * jar.width() * widthAt(0, profile) * .45f;
        p.y = jar.top - 18 * unit;
        p.vx = -pour.side * (35 + random.nextFloat() * 100) * unit;
        p.vy = (100 + random.nextFloat() * 50) * unit;
        p.radius = (p.kind == DROP ? 5 + random.nextFloat() * 4 : 10 + random.nextFloat() * 9) * unit;
        p.color = pour.ingredient.color;
        p.emoji = pour.ingredient.emoji;
        p.ingredient = pour.ingredient;
        if (p.kind == FOOD) prepareSprite(p.ingredient);
        p.spin = (random.nextFloat() - .5f) * 360;
        p.life = p.kind == FOOD ? Float.POSITIVE_INFINITY : 3;
    }

    private void splash(float x, float y, int color, int count) {
        for (int i = 0; i < count; i++) {
            Particle p = create(SPLASH);
            p.x = x; p.y = y - 6 * unit;
            p.vx = (random.nextFloat() - .5f) * 400 * unit;
            p.vy = -(120 + random.nextFloat() * 280) * unit;
            p.radius = (2 + random.nextFloat() * 4) * unit;
            p.color = blend(color, Color.WHITE, .25f);
            p.life = 1.3f;
        }
    }

    private void bubble() {
        for (int attempt = 0; attempt < 8; attempt++) {
            float x = jar.left + random.nextFloat() * jar.width(), y = jar.top + random.nextFloat() * jar.height();
            if (depth(x, y) > 15 * unit) {
                Particle p = create(BUBBLE);
                p.x = x; p.y = y; p.radius = (2 + random.nextFloat() * 7) * unit;
                p.color = 0x66FFFFFF; p.life = 9;
                break;
            }
        }
    }

    public void celebrate() {
        celebration = 2.4f;
        for (int i = 0; i < 65; i++) {
            Particle p = create(CONFETTI);
            p.x = getWidth() / 2f; p.y = getHeight() * .43f;
            float a = random.nextFloat() * (float) Math.PI * 2;
            float speed = (160 + random.nextFloat() * 350) * unit;
            p.vx = (float) Math.cos(a) * speed; p.vy = (float) Math.sin(a) * speed - 200 * unit;
            p.radius = (3 + random.nextFloat() * 5) * unit;
            p.spin = random.nextFloat() * 300; p.color = PARTY[i % PARTY.length]; p.life = 3;
        }
    }

    private Particle create(int kind) {
        if (particles.size() >= 320) {
            int oldest = 0;
            for (int i = 0; i < particles.size(); i++) if (particles.get(i).kind != FOOD) { oldest = i; break; }
            particles.remove(oldest);
        }
        Particle p = new Particle(); p.kind = kind; particles.add(p); return p;
    }
    private void prepareSprite(Ingredient ingredient) {
        if (sprites.containsKey(ingredient)) return;
        Bitmap bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        Canvas target = new Canvas(bitmap);
        Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (ingredient.customArt()) IngredientArt.drawPiece(target, brush, ingredient, 96, 96, 178);
        else {
            brush.setColor(Color.WHITE); brush.setTextSize(178); brush.setTextAlign(Paint.Align.CENTER);
            target.drawText(ingredient.emoji, 96, 96 - (brush.ascent() + brush.descent()) / 2, brush);
        }
        sprites.put(ingredient, bitmap);
    }
    private float depth(float x, float y) { return nx * (x - jar.centerX()) + ny * (y - jar.centerY()) - offset; }
    private boolean insideX(float x, float y) {
        float half = jar.width() * widthAt((y - jar.top) / Math.max(1, jar.height()), profile) / 2;
        return x > jar.centerX() - half && x < jar.centerX() + half && y < jar.bottom;
    }

    private void refreshColor() {
        if (shader != null && shaderColor == color && shaderHeight == getHeight()) return;
        shaderColor = color; shaderHeight = getHeight();
        shader = new LinearGradient(0, 0, 0, Math.max(1, getHeight()),
                blend(color, Color.WHITE, .18f), blend(color, 0xFF714D42, .13f), Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(0xFFFFF6E8);
        if (getWidth() == 0 || jar.height() <= 0) return;
        if (fullScreen < .99f) background(canvas);
        drawAccessories(canvas);
        fillPaint(alpha(0xFFFFFFFF, (int) (170 * (1 - fullScreen))));
        canvas.drawPath(container, paint);
        buildLiquidPath();
        canvas.save();
        canvas.clipPath(container);
        if (state.stage() != ShakeState.Stage.EMPTY) {
            boolean layered = state.stage() == ShakeState.Stage.CREATE || state.stage() == ShakeState.Stage.MIXING;
            if (layered) drawLayeredLiquid(canvas);
            float mixing = state.stage() == ShakeState.Stage.MIXING ? state.mixProgress() : layered ? 0 : 1;
            if (mixing > 0) {
                float opacity = mixing * mixing * (3 - 2 * mixing);
                paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE); paint.setShader(shader);
                paint.setAlpha(Math.round(255 * opacity)); canvas.drawPath(liquid, paint);
                paint.setShader(null); paint.setAlpha(255);
            }
            canvas.save(); canvas.clipPath(liquid);
            drawBubbles(canvas);
            if (state.stage() == ShakeState.Stage.MIXING) drawVortex(canvas);
            canvas.restore();
            strokePaint(0xBBFFFFFF, (5 + waveEnergy / unit * .12f) * unit);
            canvas.drawPath(foam, paint);
        }
        canvas.restore();
        if (fullScreen < .99f) {
            int decorationAlpha = (int) (255 * (1 - fullScreen));
            if (decorations.hasUmbrella()) {
                float rimHalf = jar.width() * widthAt(0, profile) / 2;
                umbrellaArt.drawAtRim(canvas, jar.centerX() - rimHalf * .58f, jar.top, unit, decorationAlpha);
            }
            strawArt.setStyle(decorations.straw());
            strawArt.drawPipe(canvas, jar.centerX() + jar.width() * .22f, jar.top + jar.height() * .78f,
                    jar.top - 66 * unit, 8 * unit, decorationAlpha);
            drawGlass(canvas);
        }
        drawParticles(canvas);
        if (fullScreen < .99f) drawStickers(canvas);
        for (Pour pour : pours) if (pour.age >= 0) drawPour(canvas, pour);
        if (fullScreen > .8f && state.stage() == ShakeState.Stage.READY) {
            if (inputArmed && canSpill() && Math.abs(angle) > Math.toRadians(55)) drawSpill(canvas);
            else drawTiltHint(canvas);
        }
        if (state.stage() == ShakeState.Stage.EMPTY) {
            emoji(canvas, "😋", getWidth() / 2f, getHeight() * .34f, 105 * unit, 0);
        }
    }

    public void decorationsChanged() {
        decorationPulse = 1;
        for (GlassDecorations.Sticker sticker : decorations.stickers()) if (!stickerSprites.containsKey(sticker)) {
            Bitmap bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
            Canvas target = new Canvas(bitmap);
            Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
            brush.setColor(Color.WHITE); brush.setTextAlign(Paint.Align.CENTER); brush.setTextSize(165);
            target.drawText(sticker.emoji, 96, 96 - (brush.ascent() + brush.descent()) / 2, brush);
            stickerSprites.put(sticker, bitmap);
        }
        invalidate();
    }

    private void drawStickers(Canvas canvas) {
        canvas.save(); canvas.clipPath(container);
        float size = Math.min(62 * unit, Math.min(jar.width() * .28f, jar.height() * .12f));
        size *= 1 + decorationPulse * .16f;
        for (GlassDecorations.Sticker sticker : decorations.stickers()) {
            Bitmap bitmap = stickerSprites.get(sticker);
            if (bitmap == null) continue;
            float x = jar.centerX() + sticker.x * jar.width() * widthAt(sticker.depth, profile) / 2;
            float y = jar.top + sticker.depth * jar.height();
            fillPaint(alpha(Color.WHITE, (int) (255 * (1 - fullScreen)))); paint.setFilterBitmap(true);
            scratch.set(x - size / 2, y - size / 2, x + size / 2, y + size / 2);
            canvas.drawBitmap(bitmap, null, scratch, paint);
        }
        canvas.restore();
    }

    private void drawLayeredLiquid(Canvas canvas) {
        java.util.List<LiquidLayers.Portion> layers = visualLiquids.portions();
        float total = visualLiquids.total();
        if (total <= 0) return;
        canvas.save(); canvas.clipPath(liquid);
        float cumulative = 0, bottom = jar.bottom + 10 * unit;
        float mixing = state.stage() == ShakeState.Stage.MIXING ? state.mixProgress() : 0;
        for (int i = 0; i < layers.size(); i++) {
            LiquidLayers.Portion layer = layers.get(i);
            cumulative += layer.amount();
            float top = i == layers.size() - 1 ? jar.top - 40 * unit
                    : jar.centerY() + FluidMath.offsetInVessel(vessel, VERTICES,
                    fill * cumulative / total, 0, 1, polygon);
            fillPaint(layer.ingredient.color);
            canvas.drawRect(jar.left, top, jar.right, bottom, paint);
            bottom = top;
        }
        // Narrow, gently rippling interfaces give a little diffusion without losing the layers.
        cumulative = 0;
        for (int i = 0; i < layers.size() - 1; i++) {
            LiquidLayers.Portion lower = layers.get(i), upper = layers.get(i + 1);
            cumulative += lower.amount();
            float y = jar.centerY() + FluidMath.offsetInVessel(vessel, VERTICES,
                    fill * cumulative / total, 0, 1, polygon);
            float band = (6 + mixing * 42) * unit;
            float ripple = Math.min(4 * unit, waveEnergy * .25f);
            line.reset();
            for (int j = 0; j <= 24; j++) {
                float x = jar.left + jar.width() * j / 24f;
                float edge = y - band + (float) Math.sin(j * .35f + time * 2) * ripple;
                if (j == 0) line.moveTo(x, edge); else line.lineTo(x, edge);
            }
            for (int j = 24; j >= 0; j--) {
                float x = jar.left + jar.width() * j / 24f;
                line.lineTo(x, y + band + (float) Math.sin(j * .35f + time * 2) * ripple);
            }
            line.close();
            fillPaint(Color.WHITE);
            paint.setShader(new LinearGradient(0, y - band, 0, y + band,
                    upper.ingredient.color, lower.ingredient.color, Shader.TileMode.CLAMP));
            canvas.drawPath(line, paint); paint.setShader(null);
        }
        canvas.restore();
    }

    private void background(Canvas canvas) {
        fillPaint(0xFFF5DFBE);
        canvas.drawOval(jar.left - 65 * unit, jar.top - 30 * unit, jar.right + 65 * unit, jar.bottom + 20 * unit, paint);
        for (int i = 0; i < 9; i++) {
            float x = getWidth() * (.08f + (i % 4) * .28f);
            float y = makerTop + 18 * unit + (i / 4) * (jar.height() * .39f) + (float) Math.sin(time * .8 + i) * 9 * unit;
            fillPaint(alpha(PARTY[i % PARTY.length], 100));
            canvas.drawCircle(x, y, (i % 3 + 3) * unit, paint);
        }
        fillPaint(0x1A967954);
        canvas.drawOval(jar.left - 15 * unit, jar.bottom + 8 * unit, jar.right + 15 * unit, jar.bottom + 27 * unit, paint);
    }

    private void buildLiquidPath() {
        liquid.reset(); foam.reset();
        int count = FluidMath.clipVessel(vessel, VERTICES, nx, ny, offset, polygon);
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            float ax = polygon[i * 2], ay = polygon[i * 2 + 1];
            float bx = polygon[j * 2], by = polygon[j * 2 + 1];
            if (i == 0) liquid.moveTo(ax + jar.centerX(), ay + jar.centerY());
            boolean surface = Math.abs(nx * ax + ny * ay - offset) < 2 && Math.abs(nx * bx + ny * by - offset) < 2;
            if (surface) {
                for (int s = 0; s <= 40; s++) {
                    float t = s / 40f;
                    float wobble = (float) Math.sin(t * Math.PI * 4 + time * 3.8) * (2 * unit + waveEnergy)
                            * (float) Math.sin(t * Math.PI);
                    float x = lerp(ax, bx, t) + jar.centerX() + nx * wobble;
                    float y = lerp(ay, by, t) + jar.centerY() + ny * wobble;
                    liquid.lineTo(x, y);
                    if (s == 0) foam.moveTo(x, y); else foam.lineTo(x, y);
                }
            } else liquid.lineTo(bx + jar.centerX(), by + jar.centerY());
        }
        liquid.close();
    }

    private void drawGlass(Canvas canvas) {
        float opacity = 1 - fullScreen;
        strokePaint(alpha(Color.WHITE, (int) (230 * opacity)), 5 * unit);
        canvas.drawPath(container, paint);
        strokePaint(alpha(0xFFB79E81, (int) (130 * opacity)), 1.5f * unit);
        canvas.drawPath(container, paint);
        strokePaint(alpha(Color.WHITE, (int) (230 * opacity)), 5 * unit);
        float rimHalf = jar.width() * widthAt(0, profile) / 2;
        canvas.drawOval(jar.centerX() - rimHalf, jar.top - 4 * unit, jar.centerX() + rimHalf, jar.top + 6 * unit, paint);
        strokePaint(alpha(Color.WHITE, (int) (100 * opacity)), 10 * unit);
        paint.setStrokeCap(Paint.Cap.ROUND);
        line.reset();
        for (int i = 2; i <= 18; i++) {
            float t = i / 20f, x = jar.centerX() - jar.width() * widthAt(t, profile) / 2 + 12 * unit;
            float y = jar.top + t * jar.height();
            if (i == 2) line.moveTo(x, y); else line.lineTo(x, y);
        }
        canvas.drawPath(line, paint);
        float cx = jar.centerX(), cy = jar.top + jar.height() * .65f;
        fillPaint(alpha(0xFF725347, (int) (210 * opacity)));
        canvas.drawCircle(cx - 23 * unit, cy, 4.3f * unit, paint);
        canvas.drawCircle(cx + 23 * unit, cy, 4.3f * unit, paint);
        strokePaint(alpha(0xFF725347, (int) (210 * opacity)), 3.5f * unit);
        scratch.set(cx - 11 * unit, cy + 4 * unit, cx + 11 * unit, cy + 20 * unit);
        canvas.drawArc(scratch, 5, 170, false, paint);
        fillPaint(alpha(0xFFED9A9E, (int) (140 * opacity)));
        canvas.drawOval(cx - 39 * unit, cy + 6 * unit, cx - 23 * unit, cy + 14 * unit, paint);
        canvas.drawOval(cx + 23 * unit, cy + 6 * unit, cx + 39 * unit, cy + 14 * unit, paint);
    }

    private void drawAccessories(Canvas canvas) {
        float mugAlpha = mugVisibility * (1 - fullScreen), stemAlpha = stemVisibility * (1 - fullScreen);
        if (mugAlpha > .01f) {
            scratch.set(jar.right - 9 * unit, jar.top + jar.height() * .20f,
                    jar.right + 48 * unit, jar.top + jar.height() * .74f);
            strokePaint(alpha(Color.WHITE, (int) (230 * mugAlpha)), 10 * unit); canvas.drawOval(scratch, paint);
            strokePaint(alpha(0xFFB79E81, (int) (150 * mugAlpha)), 2 * unit); canvas.drawOval(scratch, paint);
        }
        if (stemAlpha > .01f) {
            float end = jar.bottom + 59 * unit * (1 - fullScreen);
            strokePaint(alpha(Color.WHITE, (int) (235 * stemAlpha)), 8 * unit);
            canvas.drawLine(jar.centerX(), jar.bottom, jar.centerX(), end, paint);
            canvas.drawOval(jar.centerX() - jar.width() * .35f, end - 3 * unit,
                    jar.centerX() + jar.width() * .35f, end + 7 * unit, paint);
            strokePaint(alpha(0xFFB79E81, (int) (140 * stemAlpha)), 1.5f * unit);
            canvas.drawLine(jar.centerX(), jar.bottom, jar.centerX(), end, paint);
        }
    }

    private void drawBubbles(Canvas canvas) {
        for (Particle p : particles) if (p.kind == BUBBLE) {
            strokePaint(0x66FFFFFF, 1.3f * unit);
            canvas.drawCircle(p.x, p.y, p.radius, paint);
            fillPaint(0x88FFFFFF);
            canvas.drawCircle(p.x - p.radius * .25f, p.y - p.radius * .3f, p.radius * .22f, paint);
        }
    }

    private void drawParticles(Canvas canvas) {
        for (Particle p : particles) {
            if (p.kind == BUBBLE) continue;
            if (p.kind == FOOD) {
                canvas.save(); canvas.translate(p.x, p.y); canvas.rotate(p.rotation);
                canvas.scale(1 / (float) Math.sqrt(p.squash), p.squash);
                Bitmap sprite = sprites.get(p.ingredient);
                if (sprite != null) {
                    fillPaint(Color.WHITE); paint.setFilterBitmap(true);
                    float half = p.radius * 1.2f;
                    scratch.set(-half, -half, half, half);
                    canvas.drawBitmap(sprite, null, scratch, paint);
                }
                canvas.restore();
            } else if (p.kind == CONFETTI) {
                canvas.save(); canvas.translate(p.x, p.y); canvas.rotate(p.rotation);
                fillPaint(alpha(p.color, (int) (255 * Math.min(1, (p.life - p.age) * 2))));
                scratch.set(-p.radius, -p.radius * .5f, p.radius, p.radius * .5f);
                canvas.drawRoundRect(scratch, 2 * unit, 2 * unit, paint); canvas.restore();
            } else {
                fillPaint(p.color);
                canvas.drawOval(p.x - p.radius, p.y - p.radius * 1.4f, p.x + p.radius, p.y + p.radius * 1.4f, paint);
                fillPaint(0x77FFFFFF);
                canvas.drawCircle(p.x - p.radius * .2f, p.y - p.radius * .4f, p.radius * .25f, paint);
            }
        }
    }

    private void drawPour(Canvas canvas, Pour pour) {
        float tx = jar.centerX() + pour.side * jar.width() * .68f;
        float ty = jar.top - 51 * unit;
        float t = Math.min(1, pour.age / .32f), ease = t * t * (3 - 2 * t);
        float x = lerp(pour.startX, tx, ease);
        float y = lerp(pour.startY, ty, ease) - (float) Math.sin(t * Math.PI) * 80 * unit;
        float fade = Math.min(1, (1.8f - pour.age) / .35f);
        float rotation = -pour.side * Math.min(1, Math.max(0, (pour.age - .22f) * 5)) * 62;
        if (pour.age > .32f && pour.age < 1.35f && pour.ingredient.group == Ingredient.Group.BASE) {
            float mouthX = jar.centerX() + pour.side * jar.width() * widthAt(0, profile) * .45f;
            float endX = mouthX - pour.side * jar.width() * .10f;
            float endY = jar.centerY() + offset;
            line.reset(); line.moveTo(mouthX, jar.top - 24 * unit);
            line.cubicTo(mouthX - pour.side * 10 * unit, jar.top + 10 * unit,
                    endX + (float) Math.sin(time * 16) * 4 * unit, endY - 25 * unit, endX, endY);
            strokePaint(pour.ingredient.color, 12 * unit); canvas.drawPath(line, paint);
            strokePaint(0x99FFFFFF, 3 * unit); canvas.drawPath(line, paint);
        }
        canvas.save(); canvas.translate(x, y); canvas.rotate(rotation); canvas.scale(fade, fade);
        if (pour.ingredient.group == Ingredient.Group.BASE) {
            IngredientArt.draw(canvas, paint, pour.ingredient, 0, 0, 84 * unit, 0);
        } else {
            fillPaint(0xFFFDFDF9); scratch.set(-34 * unit, -23 * unit, 34 * unit, 27 * unit);
            canvas.drawRoundRect(scratch, 18 * unit, 18 * unit, paint);
            strokePaint(0xFFE0CDB4, 2 * unit); canvas.drawRoundRect(scratch, 18 * unit, 18 * unit, paint);
            if (pour.ingredient.customArt()) IngredientArt.draw(canvas, paint, pour.ingredient, 0, 0, 48 * unit, 0);
            else emoji(canvas, pour.ingredient.emoji, 0, 0, 39 * unit, 0);
        }
        canvas.restore();
    }

    private void drawVortex(Canvas canvas) {
        strokePaint(0x55FFFFFF, 7 * unit);
        for (int i = 0; i < 5; i++) {
            float radius = (22 + i * 21) * unit;
            scratch.set(jar.centerX() - radius, jar.centerY() - radius * .35f,
                    jar.centerX() + radius, jar.centerY() + radius * .35f);
            canvas.drawArc(scratch, time * 480 + i * 50, 215, false, paint);
        }
    }

    private void drawSpill(Canvas canvas) {
        float side = Math.signum(nx);
        if (side == 0) side = lastSide;
        float x = side > 0 ? getWidth() : 0;
        strokePaint(blend(color, Color.WHITE, .15f), 31 * unit);
        line.reset(); line.moveTo(x - side * 12 * unit, 62 * unit);
        line.cubicTo(x - side * 30 * unit, 24 * unit, x + side * 16 * unit, 5 * unit, x + side * 45 * unit, -35 * unit);
        canvas.drawPath(line, paint);
        strokePaint(0x99FFFFFF, 5 * unit); canvas.drawPath(line, paint);
        for (int i = 0; i < 8; i++) {
            float t = (time * 1.7f + i * .13f) % 1;
            fillPaint(blend(color, Color.WHITE, .25f));
            canvas.drawCircle(x - side * 44 * unit + side * t * 90 * unit,
                    72 * unit - t * 130 * unit + t * t * 40 * unit, (3 + i % 3) * unit, paint);
        }
    }

    private void drawTiltHint(Canvas canvas) {
        // A moving phone demonstrates the action without requiring reading.
        if (state.remaining() < .98f) return;
        canvas.save(); canvas.translate(getWidth() / 2f, getHeight() * .21f);
        canvas.rotate((float) Math.sin(time * 2) * 33);
        strokePaint(0x99715D50, 4 * unit); scratch.set(-21 * unit, -37 * unit, 21 * unit, 37 * unit);
        canvas.drawRoundRect(scratch, 9 * unit, 9 * unit, paint);
        fillPaint(0x99715D50); canvas.drawCircle(0, 28 * unit, 3 * unit, paint);
        canvas.restore();
    }

    private void emoji(Canvas canvas, String emoji, float x, float y, float size, float rotation) {
        canvas.save(); canvas.translate(x, y); canvas.rotate(rotation);
        fillPaint(Color.WHITE); paint.setTextSize(size); paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(emoji, 0, -(paint.ascent() + paint.descent()) / 2, paint); canvas.restore();
    }
    private void fillPaint(int color) { paint.setShader(null); paint.setColor(color); paint.setStyle(Paint.Style.FILL); }
    private void strokePaint(int color, float width) {
        fillPaint(color); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(width); paint.setStrokeCap(Paint.Cap.ROUND);
    }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static int alpha(int color, int alpha) { return (color & 0xFFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24); }
    private static int blend(int a, int b, float t) {
        return Color.rgb(Math.round(lerp(Color.red(a), Color.red(b), t)), Math.round(lerp(Color.green(a), Color.green(b), t)), Math.round(lerp(Color.blue(a), Color.blue(b), t)));
    }
}
