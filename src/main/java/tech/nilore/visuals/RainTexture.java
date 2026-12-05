package tech.nilore.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import tech.nilore.utils.Resources;

/**
 * The replacement rain sprite, registered straight into the {@link TextureManager}.
 *
 * <p>The injection path never exposes this jar as a resource pack, so a {@code SimpleTexture} under
 * {@code nilore:} would not resolve. Instead the PNG is read through {@link Resources} (which falls
 * back to the directory {@code ModuleInit} extracted the non-class entries into), decoded into a
 * {@link NativeImage} and uploaded as a {@link DynamicTexture} the manager owns.</p>
 *
 * <p>Lifecycle mirrors {@link AmbientMotes}: {@link #register()} runs on the render thread at client
 * init and after every resource reload, {@link #release()} on that thread before renderer shutdown
 * or the next reload. Registration is best effort — when the sprite cannot be read, {@link #available()}
 * stays false and the weather hook keeps the vanilla texture.</p>
 */
public final class RainTexture {
    /** Same identifier shape the vanilla constant uses, so the sampler/blur metadata semantics match. */
    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("nilore", "textures/environment/rain.png");

    private static final String RESOURCE = "/assets/nilore/textures/environment/rain.png";
    /** Vanilla rain.png geometry: the drop sheet is 64 wide and 256 tall. */
    private static final int WIDTH = 64, HEIGHT = 256;

    private static TextureManager owner;
    private static DynamicTexture sprite;

    private RainTexture() {}

    public static boolean available() {
        return sprite != null;
    }

    public static void register() {
        TextureManager manager = Minecraft.getInstance().getTextureManager();
        if (manager == null) return;
        NativeImage pixels;
        try {
            pixels = read();
        } catch (IOException unreadable) {
            // No sprite: the hook keeps rendering the vanilla sheet.
            if (owner != null && owner != manager) release();
            return;
        }
        Sprite fresh;
        try {
            fresh = new Sprite(pixels); // The constructor creates and uploads the texture.
        } catch (RuntimeException | Error failure) {
            pixels.close();
            throw failure;
        }
        if (owner != null && owner != manager) release();
        manager.register(TEXTURE, fresh); // Replacing an entry closes the previous texture here.
        owner = manager;
        sprite = fresh;
    }

    private static NativeImage read() throws IOException {
        NativeImage pixels;
        try (InputStream in = Resources.open(RESOURCE)) {
            if (in == null) throw new IOException("Missing rain texture resource " + RESOURCE);
            pixels = NativeImage.read(in);
        }
        if (pixels.format() != NativeImage.Format.RGBA || pixels.getWidth() != WIDTH || pixels.getHeight() != HEIGHT) {
            int width = pixels.getWidth(), height = pixels.getHeight();
            NativeImage.Format format = pixels.format();
            pixels.close();
            throw new IOException("rain.png is " + width + "x" + height + " " + format
                    + ", expected " + WIDTH + "x" + HEIGHT + " RGBA");
        }
        return pixels;
    }

    public static void release() {
        if (owner != null) owner.release(TEXTURE);
        owner = null;
        sprite = null;
    }

    /**
     * A {@link DynamicTexture} using the sampler the vanilla sheet's metadata asks for
     * ({@code blur: true}, {@code clamp: false}): LINEAR filtering, REPEAT addressing.
     */
    private static final class Sprite extends DynamicTexture {
        Sprite(NativeImage pixels) {
            super(() -> "nilore rain", pixels);
            this.sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
        }
    }
}
