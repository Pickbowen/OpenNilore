package tech.nilore.asm.patch.loader;

import java.lang.instrument.Instrumentation;

/**
 * Java agent entry point, loaded by the system class loader when the game JVM is started with
 * {@code -javaagent:nilore.jar}.
 *
 * <p>This class is deliberately dependency free: the agent runs in the system class loader, before
 * NeoForge's transforming class loader exists, so it cannot reference ASM, Minecraft or the patch
 * classes. All it does is publish the {@link Instrumentation} handle through a system property;
 * {@link tech.nilore.asm.patch.PatchBootstrap} picks it up from the mod side, where the patch
 * classes are actually visible.</p>
 */
public final class PatchAgent {
    public static final String INSTRUMENTATION_KEY = "nilore.patch.instrumentation";

    private PatchAgent() {
    }

    public static void premain(String args, Instrumentation instrumentation) {
        install(instrumentation);
    }

    public static void agentmain(String args, Instrumentation instrumentation) {
        install(instrumentation);
    }

    public static synchronized void install(Instrumentation instrumentation) {
        System.getProperties().put(INSTRUMENTATION_KEY, instrumentation);
        System.out.println("[Nilore/Patch] agent attached, retransform supported = "
                + instrumentation.isRetransformClassesSupported());
    }

    public static Instrumentation getInstrumentation() {
        Object handle = System.getProperties().get(INSTRUMENTATION_KEY);
        return handle instanceof Instrumentation instrumentation ? instrumentation : null;
    }
}
