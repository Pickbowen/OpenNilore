package tech.nilore.asm.patch.runtime;

/** Mutable view over the local variable slots handed to a {@code @ModifyLocals} handler. */
public interface ILocals {
    Object get(int index);

    ILocals set(int index, Object value);
}
