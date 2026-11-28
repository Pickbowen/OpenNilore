package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Describes one bytecode anchor inside the target method.
 *
 * <p>{@link Type#HEAD} and {@link Type#TAIL} need no further data. The two invoke anchors need
 * {@link #method()} as {@code owner/name} (internal, slash separated) plus {@link #desc()} and are
 * matched against {@code MethodInsnNode} entries whose owner, name and descriptor all agree.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE_USE)
public @interface At {
    Type value() default Type.HEAD;

    /** {@code owner/name} of the invoke anchor, e.g. {@code net/minecraft/client/Minecraft/tick}. */
    String method() default "";

    /** Descriptor of the invoke anchor. */
    String desc() default "";

    enum Type {
        HEAD,
        TAIL,
        BEFORE_INVOKE,
        AFTER_INVOKE
    }
}
