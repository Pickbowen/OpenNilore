package tech.nilore.asm.patch.runtime;

import java.util.List;
import java.util.concurrent.Callable;

/**
 * Handle to the {@code INVOKE} that a {@code @WrapInvoke} patch replaced.
 *
 * @param <T> receiver type of the wrapped method ({@link Object} for static targets)
 * @param <R> return type of the wrapped method
 */
public interface Invocation<T, R> extends Callable<R> {
    /** Arguments captured at the wrapped call site, in declaration order. Mutable. */
    List<Object> args();

    /** Receiver of the wrapped call. Throws for static targets. */
    T instance();
}
