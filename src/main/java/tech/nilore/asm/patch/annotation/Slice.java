package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Narrows the set of injection points inside a target method.
 *
 * <p>When {@link #startIndex()} or {@link #endIndex()} is set the matching instructions are counted
 * (1 based, end exclusive-inclusive per JVM ordinal semantics) and only that window is patched.
 * {@code startIndex = 1, endIndex = 1} selects the first match — the equivalent of
 * {@code @At(ordinal = 0)}.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE_USE)
public @interface Slice {
    At start() default @At(At.Type.HEAD);

    At end() default @At(At.Type.TAIL);

    int startIndex() default -1;

    int endIndex() default -1;
}
