package dev.anya.iim.core;

import java.util.List;
import java.util.Objects;

/** Pure geometry: an untrusted screen can never be moved or docked over. */
public final class LayoutPlanner {
    public static final int MARGIN = 4;
    public static final int GAP = 6;
    private LayoutPlanner() {}

    public enum Side { LEFT, RIGHT }
    public enum Mode { FULL, COMPACT, SEPARATE }

    public record Rect(int x, int y, int width, int height) {
        public Rect {
            if (width < 0 || height < 0) throw new IllegalArgumentException("Negative rectangle size");
        }
        public int right() { return x + width; }
        public int bottom() { return y + height; }
        public boolean contains(double px, double py) {
            return px >= x && py >= y && px < right() && py < bottom();
        }
        public boolean intersects(Rect other) {
            return width > 0 && height > 0 && other.width > 0 && other.height > 0
                    && x < other.right() && right() > other.x && y < other.bottom() && bottom() > other.y;
        }
        public Rect translate(int dx, int dy) { return new Rect(x + dx, y + dy, width, height); }
    }

    public record Plan(Mode mode, Side side, Rect panel, Rect host) {
        public boolean docked() { return mode != Mode.SEPARATE; }
        public int shiftX(Rect original) { return host.x - original.x; }
    }

    /**
     * reserved contains absolute fixed rectangles belonging to other interfaces.
     * host must include every control owned by the host, not just its texture.
     * canShift is true only for an adapter that commits the same translation to
     * rendering, widgets, slots, tooltips and input, and can restore it later.
     */
    public static Plan plan(int viewportWidth, int viewportHeight, Rect host,
                            List<Rect> reserved, Side preferred, boolean trustedHost,
                            boolean canShift, int fullWidth, int compactWidth, int minHeight) {
        Objects.requireNonNull(host);
        Objects.requireNonNull(reserved);
        Objects.requireNonNull(preferred);
        if (viewportWidth < 0 || viewportHeight < 0 || compactWidth <= 0
                || fullWidth < compactWidth || minHeight <= 0) {
            throw new IllegalArgumentException("Invalid layout requirements");
        }
        int margin = Math.min(MARGIN, Math.min(viewportWidth, viewportHeight) / 2);
        Rect fallback = new Rect(margin, margin, Math.max(0, viewportWidth - margin * 2),
                Math.max(0, viewportHeight - margin * 2));
        if (!trustedHost || host.width == 0 || host.height == 0
                || viewportHeight - 2 * MARGIN < minHeight || !inside(host, viewportWidth, viewportHeight)) {
            return new Plan(Mode.SEPARATE, preferred, fallback, host);
        }
        Side other = preferred == Side.RIGHT ? Side.LEFT : Side.RIGHT;
        Side[] order = {preferred, other};
        int[] widths = {fullWidth, compactWidth};
        // Preserve the host position whenever a usable drawer already fits.
        for (int width : widths) {
            for (Side side : order) {
                Plan result = candidate(viewportWidth, viewportHeight, host, reserved, side, width, fullWidth);
                if (result != null) return result;
            }
        }
        if (canShift) {
            for (int width : widths) {
                for (Side side : order) {
                    int newX = side == Side.RIGHT
                            ? Math.min(host.x, viewportWidth - MARGIN - width - GAP - host.width)
                            : Math.max(host.x, MARGIN + width + GAP);
                    Rect moved = host.translate(newX - host.x, 0);
                    if (moved.x < MARGIN || moved.right() > viewportWidth - MARGIN
                            || reserved.stream().anyMatch(moved::intersects)) continue;
                    Plan result = candidate(viewportWidth, viewportHeight, moved, reserved, side, width, fullWidth);
                    if (result != null) return result;
                }
            }
        }
        return new Plan(Mode.SEPARATE, preferred, fallback, host);
    }

    private static Plan candidate(int width, int height, Rect host, List<Rect> reserved,
                                  Side side, int panelWidth, int fullWidth) {
        int x = side == Side.RIGHT ? host.right() + GAP : host.x - GAP - panelWidth;
        Rect panel = new Rect(x, MARGIN, panelWidth, height - MARGIN * 2);
        if (panel.x < MARGIN || panel.right() > width - MARGIN || panel.intersects(host)
                || reserved.stream().anyMatch(panel::intersects)) return null;
        return new Plan(panelWidth == fullWidth ? Mode.FULL : Mode.COMPACT, side, panel, host);
    }

    private static boolean inside(Rect rect, int width, int height) {
        return rect.x >= 0 && rect.y >= 0 && rect.right() <= width && rect.bottom() <= height;
    }
}
