package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a class as a patch container for one target class.
 *
 * <p>Handler methods inside the class are static and carry one of
 * {@link Inject}, {@link Overwrite}, {@link WrapInvoke}, {@link ModifyLocals} or {@link Transform}.
 * The patch is applied to the target's {@code ClassNode} by
 * {@code tech.nilore.asm.patch.loader.PatchTransformer}.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Patch {
    /** Target class, referenced directly when it is on the compile classpath. */
    Class<?> value() default void.class;

    /**
     * Alternative to {@link #value()} for targets that must not be resolved at compile time
     * (optional mods). Takes precedence when non-empty. Fully qualified JVM name.
     */
    String className() default "";
}
