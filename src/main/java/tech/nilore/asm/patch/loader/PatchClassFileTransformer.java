package tech.nilore.asm.patch.loader;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.security.ProtectionDomain;

/**
 * Legacy agent-side adapter.
 *
 * <p>Only the {@code java.lang.instrument} bootstrap uses this class: it exists solely to satisfy
 * {@code Instrumentation.addTransformer}, which demands a {@link ClassFileTransformer}. The work
 * lives in {@link PatchRewriter}, which the JVMTI path drives directly — that is what keeps
 * {@code java.instrument} out of the clean startup path.</p>
 *
 * <p>Set {@code -Dnilore.patch.dump=<dir>} to write every rewritten class to disk for inspection
 * with {@code javap -v}.</p>
 */
public final class PatchClassFileTransformer extends PatchRewriter implements ClassFileTransformer {

    public PatchClassFileTransformer() {
        super();
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classfileBuffer)
            throws IllegalClassFormatException {
        return rewrite(loader, className, classfileBuffer);
    }
}
