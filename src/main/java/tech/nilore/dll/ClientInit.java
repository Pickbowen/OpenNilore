package tech.nilore.dll;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.asm.patch.PatchBootstrap;

public final class ClientInit {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/DllBridge");

    private static volatile boolean started;

    private ClientInit() {
    }

    public static synchronized void startJvmti(String jarPath) {
        if (started) {
            LOGGER.info("ClientInit.startJvmti ignored (already started)");
            return;
        }
        try {
            Thread current = Thread.currentThread();
            if (current.getContextClassLoader() == null) {
                current.setContextClassLoader(ClientInit.class.getClassLoader());
            }

            LOGGER.info("ClientInit.startJvmti jar={}", jarPath);
            LOGGER.info("ClientInit loader   = {}", ClientInit.class.getClassLoader());

            if (!PatchBootstrap.installJvmti()) {
                LOGGER.error("JVMTI patch framework is not installed — no hooks will be applied");
                return;
            }
            started = true;
            LOGGER.info("ClientInit startup complete; the client bootstraps on the next Minecraft.tick");
        } catch (Throwable failure) {
            LOGGER.error("ClientInit.startJvmti failed", failure);
        }
    }

    public static synchronized void start(String jarPath) {
        if (started) {
            LOGGER.info("ClientInit.start ignored (already started)");
            return;
        }
        started = true;
        try {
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
