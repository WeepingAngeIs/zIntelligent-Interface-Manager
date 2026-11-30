package dev.anya.iim.core;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static dev.anya.iim.core.LayoutPlanner.*;
import static org.junit.jupiter.api.Assertions.*;

class LayoutPlannerTest {
    @Test void unknownScreensAlwaysKeepTheirContext() {
        Rect host = new Rect(230, 30, 176, 180);
        Plan p = plan(1000, 300, host, List.of(), Side.RIGHT, false, true, 240, 164, 180);
        assertEquals(Mode.SEPARATE, p.mode());
        assertEquals(host, p.host());
    }

    @Test void respectsPreferredSideAndCompactSpace() {
        Rect host = new Rect(184, 20, 176, 166);
        Plan p = plan(560, 240, host, List.of(), Side.RIGHT, true, false, 240, 164, 180);
        assertEquals(Mode.COMPACT, p.mode());
        assertEquals(Side.RIGHT, p.side());
        assertEquals(host, p.host());
    }

    @Test void occupiedSideIsNeverCovered() {
        Rect host = new Rect(300, 20, 176, 166);
        Rect otherViewer = new Rect(490, 0, 300, 300);
        Plan p = plan(800, 300, host, List.of(otherViewer), Side.RIGHT, true, false, 240, 164, 180);
        assertTrue(p.docked());
        assertEquals(Side.LEFT, p.side());
        assertFalse(p.panel().intersects(otherViewer));
    }

    @Test void shiftingRequiresExplicitWholePanelCapability() {
        Rect host = new Rect(172, 20, 176, 166);
        assertEquals(Mode.SEPARATE, plan(520, 240, host, List.of(), Side.RIGHT,
                true, false, 240, 180, 180).mode());
        Plan p = plan(520, 240, host, List.of(), Side.RIGHT, true, true, 240, 180, 180);
        assertEquals(Mode.FULL, p.mode());
        assertTrue(p.shiftX(host) < 0);
        assertFalse(p.panel().intersects(p.host()));
    }

    @Test void tinyViewportFallsBackWithoutNegativeGeometry() {
        for (int w = 0; w < 10; w++) for (int h = 0; h < 10; h++) {
            Plan p = plan(w, h, new Rect(0, 0, 176, 166), List.of(), Side.LEFT,
                    true, true, 240, 164, 180);
            assertEquals(Mode.SEPARATE, p.mode());
            assertTrue(p.panel().width() >= 0 && p.panel().height() >= 0);
            assertTrue(p.panel().right() <= w && p.panel().bottom() <= h);
        }
    }

    @Test void resizeAndScaleSequenceNeverProducesOverlaps() {
        Random random = new Random(861491L);
        for (int i = 0; i < 3000; i++) {
            int w = 200 + random.nextInt(1700), h = 180 + random.nextInt(900);
            Rect host = new Rect(Math.max(0, (w - 176) / 2), Math.max(0, (h - 166) / 2), 176, 166);
            Rect reserved = new Rect(random.nextInt(w), random.nextInt(h), 30 + random.nextInt(150), 40);
            boolean shift = random.nextBoolean();
            Plan p = plan(w, h, host, List.of(reserved), random.nextBoolean() ? Side.RIGHT : Side.LEFT,
                    true, shift, 240, 164, 180);
            if (p.docked()) {
                assertFalse(p.panel().intersects(p.host()));
                assertFalse(p.panel().intersects(reserved));
                assertTrue(p.panel().x() >= 0 && p.panel().right() <= w);
                assertTrue(p.panel().y() >= 0 && p.panel().bottom() <= h);
                if (!shift) assertEquals(host, p.host());
            }
        }
    }
}
