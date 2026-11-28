package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Escape hatch: hands the raw {@code MethodNode} to the handler for hand written ASM.
 *
 * <p>Handler shape: {@code static void h(MethodNode method)}.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Transform {
    String method();

    String desc();
}
