package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Replaces one {@code INVOKE} instruction with a call to the handler.
 *
 * <p>Handler shape: {@code static R h(TargetType self, <enclosing method args>, [@Local ...],
 * Invocation<Recv, R> inv)}. The handler decides what the call site observes: return
 * {@code inv.call()} for the untouched call, rewrite {@code inv.args()} first to modify arguments,
 * or return a substitute value to drop the call entirely. This single primitive covers the
 * Mixin {@code @Redirect}, {@code @ModifyArg} and {@code @ModifyExpressionValue} behaviours.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface WrapInvoke {
    String method();

    String desc();

    /** {@code owner/name} of the wrapped invoke, internal slash form. */
    String target();

    String targetDesc();

    Slice slice() default @Slice;
}
