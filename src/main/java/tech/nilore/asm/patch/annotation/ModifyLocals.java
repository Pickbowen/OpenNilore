package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Exposes selected local variable slots to a handler and writes the (possibly changed) values back.
 *
 * <p>Handler shape: {@code static void h(ILocals locals)} reading with
 * {@link tech.nilore.asm.patch.runtime.ILocals#get(int)} and writing with
 * {@link tech.nilore.asm.patch.runtime.ILocals#set(int, Object)}. Behaviour matches Mixin's
 * {@code @ModifyVariable} when anchored at {@link At.Type#HEAD} with parameter slots.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ModifyLocals {
    String method();

    String desc();

    int[] indexes();

    Class<?>[] types();

    At at() default @At(At.Type.HEAD);
}
