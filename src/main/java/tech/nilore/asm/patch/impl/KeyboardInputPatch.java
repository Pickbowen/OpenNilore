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
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.rotation.MoveFixMode;
import tech.nilore.utils.rotation.RotationManager;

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
        boolean sprintStopped = Aura.sprintStopTicks > 0;
        boolean sprint = mc.options.keySprint.isDown() && !sprintStopped;

        float forward = movementMultiplier(up, down);
        float strafe = movementMultiplier(left, right);

        EventMoveInput event = new EventMoveInput(forward, strafe, jump, sneak, 0.3);
        event.setSprint(sprint);
        Nilore.getInstance().getEventManager().call(event);
        boolean modified = event.isModified() || event.getForward() != forward || event.getStrafe() != strafe;
        forward = event.getForward();
        strafe = event.getStrafe();

        // Second half of the silent move fix. The packet yaw is replaced with the aimed angle, so the
        // raw key vector would be read in the wrong frame and a forward press walks sideways. Expressing
        // the same world direction inside that frame cancels the rotation for movement while leaving the
        // aim untouched. Only in Silent mode and only when no other module already rewrote the keys.
        if (!modified
                && RotationManager.moveFixMode == MoveFixMode.Silent
                && RotationManager.currentRotation != null) {
            MoveUtils.fixMovement(event, RotationManager.currentRotation.getYaw());
            forward = event.getForward();
            strafe = event.getStrafe();
        }

        Access.set(input, "keyPresses", new Input(
                forward > 0.0F,
                forward < 0.0F,
                strafe > 0.0F,
                strafe < 0.0F,
                event.isJump(),
                event.isSneak(),
                event.isSprint() && !sprintStopped));

        Vec2 movement = new Vec2(strafe, forward);
        if (movement.lengthSquared() > 1.0F) {
            movement = movement.normalized();
        }
        Access.setMoveVector(input, movement);
    }

    private static float movementMultiplier(boolean positive, boolean negative) {
        if (positive == negative) {
            return 0.0F;
        }

        return positive ? 1.0F : -1.0F;
    }
}
