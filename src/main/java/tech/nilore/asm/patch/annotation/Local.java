package tech.nilore.asm.patch.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Binds a handler parameter to a target method local variable slot.
 *
 * <p>Only valid for {@link At.Type#TAIL}, the two invoke anchors and {@link WrapInvoke}: at
 * {@link At.Type#HEAD} the targeted slots are not necessarily initialised yet.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface Local {
    int value();
}
