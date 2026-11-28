package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Replaces a method body with a single call to the handler.
 *
 * <p>Handler shape: {@code static R h(TargetType self, <args>)} — no {@code CallbackInfo}. The
 * original instructions stay in the class as unreachable code.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Overwrite {
    String method();

    String desc();
}
