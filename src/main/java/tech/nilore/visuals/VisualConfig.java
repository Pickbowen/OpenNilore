package tech.nilore.visuals;

/**
 * Client-only switches, mirroring the module panel.
 *
 * <p>The renderer never reads a module directly: the modules copy their state into these fields, and
 * {@link #enabled} is recomputed from them here so switching the last effect off really stops the
 * pass. RGB channels are in [0, 1]; a particle multiplier of 1 is normal density.</p>
 */
public final class VisualConfig {
    public static volatile boolean enabled = true;
    public static volatile boolean auroraEnabled = true;
    public static volatile boolean wetGroundEnabled = true;
    public static volatile boolean particlesEnabled = true;
    public static volatile float particleMultiplier = 1.0f;
    public static volatile boolean trailsEnabled = true;
    public static volatile boolean entityLightsEnabled = true;
    public static volatile boolean realisticRainEnabled = true;
    public static volatile boolean handOrbitEnabled = true;
    public static volatile float handOrbitBrightness = 1.0f;
    public static volatile boolean handContoursEnabled = true;

    private VisualConfig() {}

    /** Recomputes the master switch from the individual effects. */
    public static void refresh() {
        enabled = wetGroundEnabled || entityLightsEnabled
                || auroraEnabled
                || trailsEnabled
                || realisticRainEnabled || handOrbitEnabled || handContoursEnabled
                || (particlesEnabled && particleMultiplier > 0.0f);
    }
}
