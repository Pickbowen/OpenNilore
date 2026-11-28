package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.events.impl.EventMoveInput;

/**
 * Movement input rewrite, formerly {@code tech.mixin.MixinKeyboardInput}.
 *
 * <p>The key state is rebuilt from the key mappings every tick, the same way the reference
 * client does it, so remapped keys are picked up immediately. {@code keyPresses} and
 * {@code moveVector} live on {@code ClientInput} and are written back through {@link Access}
 * because a patch handler has no visibility into the target's fields.</p>
 */
@Patch(KeyboardInput.class)
public final class KeyboardInputPatch {
    private KeyboardInputPatch() {
    }

    @Inject(method = "tick", desc = "()V", at = @At(At.Type.TAIL))
    public static void onTick(KeyboardInput input, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean up = mc.options.keyUp.isDown();
        boolean down = mc.options.keyDown.isDown();
        boolean left = mc.options.keyLeft.isDown();
        boolean right = mc.options.keyRight.isDown();
        boolean jump = mc.options.keyJump.isDown();
        boolean sneak = mc.options.keyShift.isDown();
        boolean sprint = mc.options.keySprint.isDown();

        float forward = movementMultiplier(up, down);
        float strafe = movementMultiplier(left, right);

        EventMoveInput event = new EventMoveInput(forward, strafe, jump, sneak, 0.3);
        Nilore.getInstance().getEventManager().call(event);
        forward = event.getForward();
        strafe = event.getStrafe();

        Access.set(input, "keyPresses", new Input(
                forward > 0.0F,
                forward < 0.0F,
                strafe > 0.0F,
                strafe < 0.0F,
                event.isJump(),
                event.isSneak(),
                sprint));

        Vec2 movement = new Vec2(strafe, forward);
        if (movement.lengthSquared() > 1.0F) {
            movement = movement.normalized();
        }
        Access.set(input, "moveVector", movement);
    }

    private static float movementMultiplier(boolean positive, boolean negative) {
        if (positive == negative) {
            return 0.0F;
        }

        return positive ? 1.0F : -1.0F;
    }
}
