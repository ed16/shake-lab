package com.shakelab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class GlassDecorationsTest {
    @Test public void newGlassHasNoStrawOrStickers() {
        GlassDecorations decorations = new GlassDecorations();
        assertEquals(GlassDecorations.Straw.NONE, decorations.straw());
        assertTrue(decorations.stickers().isEmpty());
    }
    @Test public void stickersCanBeCombinedAndRemovedIndividually() {
        GlassDecorations decorations = new GlassDecorations();
        decorations.toggle(GlassDecorations.Sticker.STAR);
        decorations.toggle(GlassDecorations.Sticker.HEART);
        assertEquals(2, decorations.stickers().size());
        decorations.toggle(GlassDecorations.Sticker.STAR);
        assertFalse(decorations.stickers().contains(GlassDecorations.Sticker.STAR));
        assertTrue(decorations.stickers().contains(GlassDecorations.Sticker.HEART));
    }
    @Test public void replacingStrawOrClearingStickersPreservesTheOtherDecoration() {
        GlassDecorations decorations = new GlassDecorations();
        decorations.toggle(GlassDecorations.Sticker.CAT);
        decorations.setStraw(GlassDecorations.Straw.RAINBOW);
        decorations.setStraw(GlassDecorations.Straw.SPIRAL);
        assertTrue(decorations.stickers().contains(GlassDecorations.Sticker.CAT));
        decorations.clearStickers();
        assertEquals(GlassDecorations.Straw.SPIRAL, decorations.straw());
        assertTrue(decorations.stickers().isEmpty());
    }
}
