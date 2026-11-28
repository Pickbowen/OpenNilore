package tech.nilore.asm.patch.runtime;

/**
 * Per-invocation carrier shared between injected bytecode and a patch handler.
 *
 * <p>The transformer creates one instance at every injection site. {@link #result} holds the
 * value the target method should return and is pre-filled with the method's own return value at
 * {@code TAIL} anchors, or with the type's default value at {@code HEAD} anchors, so calling
 * {@link #cancel()} without assigning a result never produces a null unboxing.</p>
 */
public final class CallbackInfo {
    public Object result;
    public boolean cancelled;

    public CallbackInfo(Object result, boolean cancelled) {
        this.result = result;
        this.cancelled = cancelled;
    }

    public static CallbackInfo create(Object result) {
        return new CallbackInfo(result, false);
    }

    /** Aborts the target method and returns {@link #result}. */
    public void cancel() {
        this.cancelled = true;
    }

    public boolean isCancelled() {
        return cancelled;
    }
}
