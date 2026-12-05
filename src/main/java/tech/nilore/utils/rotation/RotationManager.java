package tech.nilore.utils.rotation;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventAttackYaw;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventFallFlying;
import tech.nilore.events.impl.EventJump;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventRayTrace;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.events.impl.EventRotationAnimation;
import tech.nilore.events.impl.EventStrafe;
import tech.nilore.events.impl.EventUseItemRayTrace;
import tech.nilore.modules.Module;
import tech.nilore.modules.impl.combat.AttackCrystal;import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.combat.AutoThrow;
import tech.nilore.modules.impl.misc.Helper;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.utils.Vector2f;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Silent rotation state for one tick.
 *
 * <p>Three angles are tracked: the one this tick aims at ({@link #currentRotation}), the one applied
 * last tick ({@link #prevRotation}) and the one the server acknowledged ({@link #serverRotation}).
 * Only the first reaches the outgoing move packet; modules that compare "what I asked for" against
 * "what actually left the client" read the pair above.</p>
 */
public class RotationManager {
   private static final Minecraft mc = Minecraft.getInstance();
   public static Rotation currentRotation;
   public static Rotation prevRotation;
   public static Rotation serverRotation;
   public static boolean active;
   public static MoveFixMode moveFixMode = MoveFixMode.Silent;
   public static final List<RotationRequest> rotationRequests = new ArrayList<>();
   public static Vector2f rotations;
   public static Vector2f lastRotations;
   public static Vector2f animationRotation;
   public static Vector2f lastAnimationRotation;
   private static final EventDisableRotation disableRotationEvent = new EventDisableRotation();
   /**
    * Landing water owns the tick's angle.
    *
    * <p>The reference grants AutoBucket {@code getHeightAlt()} (≈497) for exactly this reason: the
    * bucket has to point at the landing face before the player touches it, and every other module —
    * Scaffold included — has to lose the arbitration for that tick.</p>
    */
   public static final int PRIORITY_MLG = 1000;
   private static final int PRIORITY_SCAFFOLD = 5;
   private static final int PRIORITY_AURA = 1;
   private static final int PRIORITY_AUX = 0;
   private static final int PRIORITY_CRYSTAL = -1335;

   public record RotationRequest(Rotation rotation, int priority) {
   }

   public static void requestRotation(Rotation rotation, int priority) {
      // A NaN or infinite angle leaves the client as an invalid rotation packet and is rejected as a
      // bad packet, so it never enters the queue in the first place.
      if (rotation == null || !Float.isFinite(rotation.getYaw()) || !Float.isFinite(rotation.getPitch())) {
         return;
      }

      // Requests are built from module fields that may accumulate over several turns. Wrapping here
      // keeps every consumer on the same turn of the circle; an unwrapped value leaves as a ±360 jump
      // in the move packet and reads as an instant snap to yaw-based checks.
      // Sensitivity quantization is a scaffold-side concern (it keeps placed faces stable); applying
      // it to every request would erase the sub-visual noise the aim path adds.
      Rotation normalized = new Rotation(Mth.wrapDegrees(rotation.getYaw()), Mth.clamp(rotation.getPitch(), -90.0F, 90.0F));
      rotationRequests.add(new RotationRequest(normalized, priority));
   }

   /** Sensitivity grid the client can actually produce, used to keep synthetic angles on it. */
   public static float currentSensitivity() {
      return mc.options == null ? 0.5F : mc.options.sensitivity().get().floatValue();
   }

   public static void requestRotation(Vector2f rotation, int priority) {
      requestRotation(new Rotation(rotation.x, rotation.y), priority);
   }

   /** Mirrors the reference entry point: the request carries the mode it wants applied this tick. */
   public static void requestRotationWithMoveFix(Rotation rotation, int priority, MoveFixMode mode) {
      requestRotation(rotation, priority);
      moveFixMode = mode;
   }

   public static boolean canOverridePriority(int priority) {
      return priority >= rotationRequests.stream().mapToInt(RotationRequest::priority).max().orElse(Integer.MIN_VALUE);
   }

   /** Direction between two points, with the reference's optional gaussian spread. */
   public static Rotation computeRotation(net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to, boolean spread) {
      net.minecraft.world.phys.Vec3 delta = to.subtract(from);
      float yaw = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0F);
      float pitch = Mth.wrapDegrees((float)(-Math.toDegrees(Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z)))));
      float yawSpread = spread ? (float)ThreadLocalRandom.current().nextGaussian() * 5.0F : 0.0F;
      float pitchSpread = spread ? (float)ThreadLocalRandom.current().nextGaussian() * 2.0F : 0.0F;
      return new Rotation(yaw + yawSpread, pitch + pitchSpread);
   }

   public static Rotation getActiveRotation() {
      if (currentRotation != null) {
         return currentRotation;
      }
      return mc.player == null ? new Rotation(0.0F, 0.0F) : new Rotation(mc.player.getYRot(), mc.player.getXRot());
   }

   public static Rotation getCurrentRotation() {
      return currentRotation;
   }

   public static Rotation getServerRotation() {
      return serverRotation;
   }

   /** Records the angle that actually left the client, which is what the server now tracks. */
   public static void recordServerRotation(float yaw, float pitch) {
      serverRotation = new Rotation(yaw, pitch);
   }

   /**
    * The yaw the client last put on the wire, which is the frame {@code sendPosition} normalises
    * against. Falls back to the cached server rotation and finally to the caller's own value, so a
    * fresh respawn (where both caches are cleared) still produces a finite reference.
    */
   public static float lastSentYaw(float fallback) {
      if (mc.player != null) {
         Object last = tech.nilore.asm.patch.access.Access.get(mc.player, "yRotLast");
         if (last instanceof Float value && Float.isFinite(value)) {
            return value;
         }
      }
      if (serverRotation != null && Float.isFinite(serverRotation.getYaw())) {
         return serverRotation.getYaw();
      }
      return fallback;
   }

   public static void reset() {
      currentRotation = null;
      prevRotation = null;
      serverRotation = null;
      rotations = null;
      lastRotations = null;
      active = false;
      rotationRequests.clear();
   }

   /**
    * A world swap invalidates every angle the previous level saw: {@code serverRotation} is the
    * acknowledgement of a connection that no longer exists.
    */
   @EventTarget
   public void onClientWorld(EventClientWorld event) {
      reset();
   }

   /**
    * Respawn keeps its own reset on top of the world hook: a death and respawn does not swap the
    * {@code ClientLevel}, yet the player's stored angles are still stale afterwards.
    */
   @EventTarget
   public void onRespawn(EventRespawn event) {
      reset();
   }

   /**
    * Single rotation pass for the tick, driven from {@code Minecraft.tick} right before
    * {@code GameRenderer.pick(1.0F)}.
    *
    * <p>Reference parity ({@code CoreHooks#beforePick}): the angle has to be settled before the
    * crosshair ray is cast, so {@code hitResult} and the interact packet of this tick describe the
    * same view. It used to run on {@code EventRunTicks(PRE)}, i.e. at the very head of
    * {@code Minecraft.tick}; the collecting modules all publish on that same head event and still run
    * first, so moving the pass later keeps their writes in scope.</p>
    */
   public static void updateRotations() {
      if (mc.player == null || Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
         return;
      }

      if (prevRotation == null) {
         prevRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
      }
      if (serverRotation == null) {
         serverRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
      }

      disableRotationEvent.setDisableRotation(false);
      Nilore.getInstance().getEventManager().call(disableRotationEvent);

      collectRequests();
      // Reference seeds an empty list with a priority-0 null request (`setRotation(null)`). Its only
      // job is arbitration: without it a negative-priority request wins by being the sole candidate
      // and an angle nobody actually asked for reaches the move packet.
      if (rotationRequests.isEmpty()) {
         rotationRequests.add(new RotationRequest(null, 0));
      }
      currentRotation = disableRotationEvent.isDisableRotation() ? null : computeRotation(rotationRequests);
      rotationRequests.clear();

      rotations = currentRotation == null ? null : currentRotation.toVec2f();
      active = currentRotation != null;
   }

   private static void collectRequests() {
      AttackCrystal attackCrystal = (AttackCrystal) Nilore.getInstance().getModuleManager().getModule(AttackCrystal.class);
      if (attackCrystal != null && attackCrystal.isEnabled() && AttackCrystal.rotations != null) {
         requestRotation(new Rotation(AttackCrystal.rotations.x, AttackCrystal.rotations.y), PRIORITY_CRYSTAL);
      }

      Helper helper = (Helper) Nilore.getInstance().getModuleManager().getModule(Helper.class);
      if (helper != null && helper.isEnabled() && helper.rotation != null) {
         requestRotation(new Rotation(helper.rotation.x, helper.rotation.y), PRIORITY_AUX);
      }

      AutoThrow autoThrow = (AutoThrow) Nilore.getInstance().getModuleManager().getModule(AutoThrow.class);
      if (autoThrow != null && autoThrow.isEnabled() && autoThrow.rotation != null) {
         requestRotation(new Rotation(autoThrow.rotation.getX(), autoThrow.rotation.getY()), PRIORITY_AUX);
      }

      Aura aura = (Aura) Nilore.getInstance().getModuleManager().getModule(Aura.class);
      if (aura != null && aura.isEnabled() && Aura.target != null && Aura.rotation != null) {
         requestRotation(new Rotation(Aura.rotation.x, Aura.rotation.y), PRIORITY_AURA);
      }
   }

   private static Rotation computeRotation(List<RotationRequest> requests) {
      int max = requests.stream().mapToInt(RotationRequest::priority).max().orElse(Integer.MIN_VALUE);
      List<RotationRequest> top = requests.stream().filter(request -> request.priority == max).toList();
      if (top.isEmpty()) {
         return null;
      }

      return top.size() > 1
         ? top.get(ThreadLocalRandom.current().nextInt(top.size())).rotation
         : top.get(0).rotation;
   }

   @EventTarget
   public void onAnimation(EventRotationAnimation event) {
      if (animationRotation != null && lastAnimationRotation != null) {
         event.setYaw(animationRotation.x);
         event.setLastYaw(lastAnimationRotation.x);
         event.setPitch(animationRotation.y);
         event.setLastPitch(lastAnimationRotation.y);
      }
   }

   @EventTarget(Priority.LOWEST)
   public void onPre(EventMotion event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      lastAnimationRotation = animationRotation;
      if (prevRotation == null) {
         prevRotation = new Rotation(event.getYaw(), event.getPitch());
      }

      if (currentRotation != null && !Float.isNaN(currentRotation.getYaw()) && !Float.isNaN(currentRotation.getPitch())) {
         // The raw angle is handed over here; the send path rewraps it against the last angle the
         // server acknowledged, which is also what prevRotation is updated to below.
         event.setYaw(currentRotation.getYaw());
         event.setPitch(Mth.clamp(currentRotation.getPitch(), -90.0F, 90.0F));
      }

      animationRotation = new Vector2f(event.getYaw(), event.getPitch());
      lastRotations = animationRotation;
      prevRotation = new Rotation(event.getYaw(), event.getPitch());
   }

   @EventTarget
   public void onRayTrace(EventRayTrace event) {
      if (currentRotation != null && event.entity == mc.player) {
         event.setYaw(currentRotation.getYaw());
         event.setPitch(currentRotation.getPitch());
      }
   }

   @EventTarget
   public void onItemRayTrace(EventUseItemRayTrace event) {
      if (currentRotation != null) {
         event.setYaw(currentRotation.getYaw());
         event.setPitch(currentRotation.getPitch());
      }
   }

   @EventTarget
   public void onStrafe(EventStrafe event) {
      if (currentRotation != null && moveFixMode != MoveFixMode.Off) {
         event.setYaw(currentRotation.getYaw());
      }
   }

   @EventTarget
   public void onJump(EventJump event) {
      if (currentRotation != null && moveFixMode != MoveFixMode.Off) {
         event.setYaw(currentRotation.getYaw());
      }
   }

   @EventTarget
   public void onFallFlying(EventFallFlying event) {
      if (currentRotation != null) {
         event.setPitch(currentRotation.getPitch());
      }
   }

   @EventTarget
   public void onAttack(EventAttackYaw event) {
      if (currentRotation != null) {
         event.setYaw(currentRotation.getYaw());
      }
   }
}
