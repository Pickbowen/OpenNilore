package tech.nilore.ui.panel.render;

/**
 * Minimal font metrics used by the Zen-style panel layout. Only the cap height is required by
 * the ported components (they vertically centre labels with {@code centerY - capHeight / 2}).
 */
public record GlyphMetrics(float capHeight) {
}
