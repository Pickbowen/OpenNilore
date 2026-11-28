package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects a static handler into an existing method.
 *
 * <p>Handler shape: {@code static void h(TargetType self, <method args>, [@Local ...], CallbackInfo ci)}.
 * Returning early is done with {@link tech.nilore.asm.patch.runtime.CallbackInfo#cancel()}; the value
 * handed back to the caller is {@link tech.nilore.asm.patch.runtime.CallbackInfo#result} (for
 * {@link At.Type#TAIL} it starts out as the method's own return value).</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Inject {
    String method();

    String desc();

    At at() default @At(At.Type.HEAD);

    Slice slice() default @Slice;
}
