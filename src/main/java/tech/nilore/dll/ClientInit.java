package tech.nilore.dll;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.asm.patch.PatchBootstrap;

/**
 * Final hand-off on the DLL injection path.
 *
 * <p>By the time this runs, {@link ModuleInit} has re-defined every class of the jar on the game
 * class loader, so this class and the 31 patch classes share Minecraft's loader and the
 * {@code INVOKESTATIC} references injected into Minecraft resolve.</p>
 *
 * <p>This entry point deliberately does not construct the client: installing the patches
 * retransforms {@code Minecraft.tick}, and that prologue lazily bootstraps the client on the next
 * tick — the same path the mod loader takes, so both startup routes converge.</p>
 */
public final class ClientInit {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/DllBridge");

    private static volatile boolean started;

    private ClientInit() {
    }

    public static synchronized void start(String jarPath) {
        if (started) {
            LOGGER.info("ClientInit.start ignored (already started)");
            return;
        }
        started = true;
        try {
            // The native bootstrap attaches with AttachCurrentThreadAsDaemon, and such a thread
            // has NO context class loader (Thread.getContextClassLoader() == null). NeoForge's
            // Mixin service resolves classes through the context loader while it parses
            // annotations, so installing patches from this thread used to die with
            // NullPointerException inside getResource() -> MixinTransformerError, leaving the
            // client completely unloaded. Point the context loader at the game loader first.
            Thread current = Thread.currentThread();
            if (current.getContextClassLoader() == null) {
                current.setContextClassLoader(ClientInit.class.getClassLoader());
            }

            LOGGER.info("ClientInit.start jar={}", jarPath);
            LOGGER.info("ClientInit loader   = {}", ClientInit.class.getClassLoader());
            LOGGER.info("Minecraft loader    = {}", net.minecraft.client.Minecraft.class.getClassLoader());
            LOGGER.info("Instrumentation     = {}", tech.nilore.asm.patch.loader.PatchAgent.getInstrumentation());

            if (!PatchBootstrap.install()) {
                LOGGER.error("Patch framework is not installed — the client will not receive any hooks");
                return;
            }
            LOGGER.info("ClientInit done; the client bootstraps on the next Minecraft.tick");
        } catch (Throwable failure) {
            LOGGER.error("ClientInit.start failed", failure);
        }
    }
}
