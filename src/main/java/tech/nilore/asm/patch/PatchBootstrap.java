package tech.nilore.asm.patch;

import java.lang.instrument.Instrumentation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.impl.AbstractClientPlayerPatch;
import tech.nilore.asm.patch.impl.BiomePatch;
import tech.nilore.asm.patch.impl.CameraPatch;
import tech.nilore.asm.patch.impl.ChatComponentPatch;
import tech.nilore.asm.patch.impl.ChatScreenPatch;
import tech.nilore.asm.patch.impl.ClientLevelPatch;
import tech.nilore.asm.patch.impl.ClientPacketListenerPatch;
import tech.nilore.asm.patch.impl.CommandSuggestionsPatch;
import tech.nilore.asm.patch.impl.ConnectionPatch;
import tech.nilore.asm.patch.impl.DamageVisualPatch;
import tech.nilore.asm.patch.impl.EntityPatch;
import tech.nilore.asm.patch.impl.EntityRendererPatch;
import tech.nilore.asm.patch.impl.FontPatch;
import tech.nilore.asm.patch.impl.GameRendererPatch;
import tech.nilore.asm.patch.impl.GuiGraphicsPatch;
import tech.nilore.asm.patch.impl.GuiPatch;
import tech.nilore.asm.patch.impl.HandContoursPatch;
import tech.nilore.asm.patch.impl.HandOrbitPatch;
import tech.nilore.asm.patch.impl.ItemInHandRendererPatch;
import tech.nilore.asm.patch.impl.ItemPatch;
import tech.nilore.asm.patch.impl.KeyboardHandlerPatch;
import tech.nilore.asm.patch.impl.KeyboardInputPatch;
import tech.nilore.asm.patch.impl.LevelRendererPatch;
import tech.nilore.asm.patch.impl.LivingEntityPatch;
import tech.nilore.asm.patch.impl.LivingEntityRendererPatch;
import tech.nilore.asm.patch.impl.LocalPlayerPatch;
import tech.nilore.asm.patch.impl.MinecraftPatch;
import tech.nilore.asm.patch.impl.MobEffectFogEnvironmentPatch;
import tech.nilore.asm.patch.impl.MouseHandlerPatch;
import tech.nilore.asm.patch.impl.MultiPlayerGameModePatch;
import tech.nilore.asm.patch.impl.PacketUtilsPatch;
import tech.nilore.asm.patch.impl.PlayerPatch;
import tech.nilore.asm.patch.impl.PlayerTabOverlayPatch;
import tech.nilore.asm.patch.impl.ProjectileUtilPatch;
import tech.nilore.asm.patch.impl.TimerPatch;
import tech.nilore.asm.patch.impl.WeatherEffectRendererPatch;
import tech.nilore.asm.patch.loader.PatchAgent;
import tech.nilore.asm.patch.loader.PatchClassFileTransformer;
import tech.nilore.asm.patch.loader.PatchRegistry;
import tech.nilore.asm.patch.loader.PatchRewriter;

public final class PatchBootstrap {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/Patch");

    private static volatile boolean installedLegacy;
    private static volatile boolean installedJvmti;
    private static volatile PatchRewriter transformer;

    private PatchBootstrap() {
    }

    public static synchronized void registerAll() {
        PatchRegistry.register(AbstractClientPlayerPatch.class);
        PatchRegistry.register(BiomePatch.class);
        PatchRegistry.register(CameraPatch.class);
        PatchRegistry.register(ChatComponentPatch.class);
        PatchRegistry.register(ChatScreenPatch.class);
        PatchRegistry.register(CommandSuggestionsPatch.class);
        PatchRegistry.register(ClientLevelPatch.class);
        PatchRegistry.register(ClientPacketListenerPatch.class);
        PatchRegistry.register(ConnectionPatch.class);
        PatchRegistry.register(DamageVisualPatch.class);
        PatchRegistry.register(EntityPatch.class);
        PatchRegistry.register(EntityRendererPatch.class);
        PatchRegistry.register(FontPatch.class);
        PatchRegistry.register(GameRendererPatch.class);
        PatchRegistry.register(GuiGraphicsPatch.class);
        PatchRegistry.register(GuiPatch.class);
        PatchRegistry.register(HandContoursPatch.class);
        PatchRegistry.register(HandOrbitPatch.class);
        PatchRegistry.register(ItemInHandRendererPatch.class);
        PatchRegistry.register(ItemPatch.class);
        PatchRegistry.register(KeyboardHandlerPatch.class);
        PatchRegistry.register(KeyboardInputPatch.class);
        PatchRegistry.register(LevelRendererPatch.class);
        PatchRegistry.register(LivingEntityPatch.class);
        PatchRegistry.register(LivingEntityRendererPatch.class);
        PatchRegistry.register(LocalPlayerPatch.class);
        PatchRegistry.register(MinecraftPatch.class);
        PatchRegistry.register(MobEffectFogEnvironmentPatch.class);
        PatchRegistry.register(MouseHandlerPatch.class);
        PatchRegistry.register(MultiPlayerGameModePatch.class);
        PatchRegistry.register(PacketUtilsPatch.class);
        PatchRegistry.register(PlayerPatch.class);
        PatchRegistry.register(PlayerTabOverlayPatch.class);
        PatchRegistry.register(ProjectileUtilPatch.class);
        PatchRegistry.register(TimerPatch.class);
        PatchRegistry.register(WeatherEffectRendererPatch.class);
    }

    public static synchronized boolean install() {
        if (installedLegacy) {
            return true;
        }
        registerAll();
        Instrumentation instrumentation = PatchAgent.getInstrumentation();
        if (instrumentation == null) {
            LOGGER.warn("No java agent attached — bytecode patches are inactive. "
                    + "Launch through the patched run configuration (-javaagent).");
            return false;
        }
        if (!instrumentation.isRetransformClassesSupported()) {
            LOGGER.error("Agent does not support class retransformation — patches will only apply to "
                    + "classes loaded after this point");
        }

        PatchClassFileTransformer local = new PatchClassFileTransformer();
        instrumentation.addTransformer(local, true);
        transformer = local;

        Map<String, Class<?>> loaded = new HashMap<>();
        for (Class<?> candidate : instrumentation.getAllLoadedClasses()) {
            loaded.put(candidate.getName(), candidate);
        }

        List<String> pending = new ArrayList<>();
        int applied = 0;
        int failed = 0;
        for (Class<?> patch : PatchRegistry.getPatches()) {
            String targetName = PatchRegistry.targetOf(patch).replace('/', '.');
            Class<?> target = loaded.get(targetName);
            if (target == null) {
                pending.add(targetName);
                continue;
            }
            if (!instrumentation.isModifiableClass(target)) {
                LOGGER.warn("Target {} is not modifiable — patch {} stays inactive", targetName, patch.getSimpleName());
                failed++;
                continue;
            }
            try {
                instrumentation.retransformClasses(target);
                applied++;
            } catch (Throwable throwable) {
                failed++;
                LOGGER.error("Retransform of {} failed for patch {}", targetName, patch.getSimpleName(), throwable);
            }
        }
        installedLegacy = true;
        LOGGER.info("Patch framework ready: {} patch class(es), {} retransformed now, {} waiting for class load, {} failed",                PatchRegistry.getPatches().size(), applied, pending.size(), failed);
        if (!pending.isEmpty()) {
            LOGGER.info("Patches waiting for class load: {}", pending);
        }
        if (local.skippedCount() > 0) {
            LOGGER.error("{} handler(s) were skipped during retransformation — see the errors above; those hooks do not exist in this session",
                    local.skippedCount());
        }
        return true;
    }

    public static boolean isInstalled() {
        return installedLegacy || installedJvmti;
    }

    public static synchronized boolean installJvmti() {
        if (installedJvmti) {
            return true;
        }
        registerAll();
        prewarm();
        transformer = new PatchRewriter();
        installedJvmti = true;
        LOGGER.info("Patch framework ready (JVMTI-driven): {} patch class(es), {} target(s)",
                PatchRegistry.getPatches().size(), transformer.targetNames().size());
        return true;
    }

    private static void prewarm() {
        Class<?>[] pipeline = {
                org.objectweb.asm.ClassReader.class,
                org.objectweb.asm.ClassWriter.class,
                org.objectweb.asm.Type.class,
                org.objectweb.asm.tree.ClassNode.class,
                org.objectweb.asm.tree.MethodNode.class,
                org.objectweb.asm.tree.InsnList.class,
                org.objectweb.asm.tree.AbstractInsnNode.class,
                org.objectweb.asm.tree.InsnNode.class,
                org.objectweb.asm.tree.VarInsnNode.class,
                org.objectweb.asm.tree.FieldInsnNode.class,
                org.objectweb.asm.tree.MethodInsnNode.class,
                org.objectweb.asm.tree.JumpInsnNode.class,
                org.objectweb.asm.tree.LabelNode.class,
                org.objectweb.asm.tree.LdcInsnNode.class,
                org.objectweb.asm.tree.TypeInsnNode.class,
                org.objectweb.asm.tree.IntInsnNode.class,
                org.objectweb.asm.tree.FrameNode.class,
                org.objectweb.asm.tree.TryCatchBlockNode.class,
                org.objectweb.asm.Handle.class,
                org.objectweb.asm.ConstantDynamic.class,
                tech.nilore.asm.patch.loader.PatchTransformer.class,
                tech.nilore.asm.patch.loader.PatchReport.class,
                tech.nilore.asm.patch.loader.PatchClassWriter.class,
        };
        for (Class<?> type : pipeline) {
            try {
                Class.forName(type.getName(), true, type.getClassLoader());
            } catch (Throwable ignored) {
            }
        }
    }

    public static byte[] transform(String internalName, byte[] bytes) {
        PatchRewriter local = transformer;
        if (local == null) {
            return null;
        }
        return local.rewrite(PatchBootstrap.class.getClassLoader(), internalName, bytes);
    }

    public static String[] targetInternalNames() {
        List<String> names = new ArrayList<>(PatchRegistry.byTarget().keySet());
        return names.toArray(new String[0]);
    }

    public static PatchRewriter transformer() {
        return transformer;
    }

    public static List<String> targetNames() {
        List<String> names = new ArrayList<>();
        for (Class<?> patch : PatchRegistry.getPatches()) {
            Patch annotation = patch.getAnnotation(Patch.class);
            names.add(annotation == null ? patch.getName() : PatchRegistry.targetOf(patch));
        }
        return names;
    }
}
