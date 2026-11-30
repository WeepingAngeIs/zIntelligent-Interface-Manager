package dev.anya.iim.guide;

import java.util.Objects;

/** A description of server evidence, never a promise that a random drop will occur. */
public record GuideSource(String kind, String sourceId, String title, String detail, String certainty) {
    public GuideSource {
        kind = bounded(kind, 32);
        sourceId = bounded(sourceId, 256);
        title = bounded(title, 256);
        detail = bounded(detail, 512);
        certainty = bounded(certainty, 96);
    }

    private static String bounded(String value, int maximum) {
        Objects.requireNonNull(value);
        return value.length() <= maximum ? value : value.substring(0, maximum - 1) + "…";
    }
}
