package tech.nilore.asm.patch.impl;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.events.impl.EventKey;

/** Raw key press hook, formerly {@code tech.mixin.MixinKeyboardHandler}. */
@Patch(KeyboardHandler.class)
public final class KeyboardHandlerPatch {
    private KeyboardHandlerPatch() {
    }

    @Inject(method = "keyPress", desc = "(JILnet/minecraft/client/input/KeyEvent;)V", at = @At(At.Type.HEAD))
    public static void onKeyPress(KeyboardHandler handler, long windowPointer, int action, KeyEvent event,
                                  CallbackInfo callbackInfo) {
        int key = event.key();
        if (key == -1 || Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventKey(key, action != 0));
    }
}
