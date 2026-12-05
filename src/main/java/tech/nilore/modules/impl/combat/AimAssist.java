package tech.nilore.modules.impl.combat;

import java.util.Comparator;
import java.util.List;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventKey;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.misc.Teams;
import tech.nilore.modules.impl.move.AutoMLG;
import tech.nilore.utils.FriendManager;
import tech.nilore.utils.rotation.MoveFixMode;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationSmoother;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

/**
 * Port of OpenMyau's {@code AimAssist} (60124808866/OpenMyau, GPL-3.0).
 *
 * <p>Reference behaviour, kept line for line:</p>
 * <ul>
 *   <li>runs on the tick POST event with no screen open;</li>
 *   <li>requires a weapon (an item carrying Unbreaking) unless {@code weapons-only} is off, or
 *       {@code allow-tools} is on and the held item is a tool;</li>
 *   <li>does nothing while the attack key is held <em>and</em> the crosshair is on a block;</li>
 *   <li>while not attacking it only fires once 350 ms have passed since the last attack press;</li>
 *   <li>candidates are players only, range/fov/visibility/friend/team/bot filtered, sorted by
 *       distance, and narrowed to the reach when at least one target is inside it;</li>
 *   <li>the rotation is not applied directly: the current view is moved towards the target by
 *       {@code 0.1 * speed} of the remaining delta, which is what produces the gradual assist.</li>
 * </ul>
 *
 * <p>Adaptations forced by 1.21.11: the reference reads {@code mc.thePlayer.rotationYaw} and calls
 * {@code rotationManager.setRotation(yaw, pitch, 0, false)}; here the view is written with
 * {@code setYRot}/{@code setXRot}, and the resulting pitch is clamped to ±90 so the move packet never
 * carries an illegal angle. The reference's two-layer smoothing (box sampling + per-tick step) is
 * folded into one factor.</p>
 */
@ModuleInfo(
   name = "AimAssist",
   description = "Smooth aim assist for players",
   category = Category.COMBAT
)
public class AimAssist extends Module {
   public final FloatValue hSpeed = ValueBuilder.create(this, "Horizontal Speed")
      .setDefaultFloatValue(3.0F)
      .setFloatStep(0.1F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10.0F)
      .build()
      .getFloatValue();
   public final FloatValue vSpeed = ValueBuilder.create(this, "Vertical Speed")
      .setDefaultFloatValue(0.0F)
      .setFloatStep(0.1F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10.0F)
      .build()
      .getFloatValue();
   public final FloatValue smoothing = ValueBuilder.create(this, "Smoothing")
      .setDefaultFloatValue(50.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(100.0F)
      .build()
      .getFloatValue();
   public final FloatValue range = ValueBuilder.create(this, "Range")
      .setDefaultFloatValue(4.5F)
      .setFloatStep(0.1F)
      .setMinFloatValue(3.0F)
      .setMaxFloatValue(8.0F)
      .build()
      .getFloatValue();
   public final FloatValue fov = ValueBuilder.create(this, "FoV")
      .setDefaultFloatValue(90.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(30.0F)
      .setMaxFloatValue(360.0F)
      .build()
      .getFloatValue();
   public final BooleanValue weaponOnly = ValueBuilder.create(this, "Weapons Only").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue allowTools = ValueBuilder.create(this, "Allow Tools").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue botChecks = ValueBuilder.create(this, "Bot Check").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue team = ValueBuilder.create(this, "Teams").setDefaultBooleanValue(true).build().getBooleanValue();
   /** Only assist while the attack key is held down; releasing it stops the assist immediately. */
   public final BooleanValue clickOnly = ValueBuilder.create(this, "Click Only").setDefaultBooleanValue(false).build().getBooleanValue();

   /** Reference {@code TimerUtil}: reset when the attack key is pressed and AutoClicker is off. */
   private long timerMs;
   private boolean timerPrimed;
   private final RotationSmoother smoother = new RotationSmoother(new java.util.Random());
   private AbstractClientPlayer lastTarget;

   /**
    * Camera interpolation endpoints for the current tick.
    *
    * <p>{@code LocalPlayer.getViewYRot} and {@code getViewXRot} return the raw tick values instead of
    * lerping {@code yRotO}/{@code xRotO} like {@code Entity} does, so the first-person camera takes
    * whatever the tick last wrote with no interpolation at all. Writing a per-tick step straight into
    * the player therefore always looks like a small snap per tick, no matter how the step is shaped.
    * The endpoints are published here and blended across render frames by
    * {@link #onCameraAngles}.</p>
    */
   private boolean cameraActive;
   private float cameraFromYaw;
   private float cameraFromPitch;
   private float cameraToYaw;
   private float cameraToPitch;

   @Override
   public void onEnable() {
      this.cameraActive = false;
      NeoForge.EVENT_BUS.register(this);
   }

   @Override
   public void onDisable() {
      NeoForge.EVENT_BUS.unregister(this);
      this.cameraActive = false;
      this.smoother.reset();
      this.lastTarget = null;
   }

   /**
    * Blends the tick endpoints across render frames.
    *
    * <p>{@code ViewportEvent.ComputeCameraAngles} is the only point where the first-person camera
    * angle can be replaced, and it runs once per rendered frame with the frame's partial tick. Doing
    * the blend here keeps the tick value (used for targeting, the interact packet and the move
    * packet) untouched while the camera glides to it.</p>
    */
   @SubscribeEvent
   public void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
      if (!this.cameraActive) {
         return;
      }

      float partial = (float) event.getPartialTick();
      event.setYaw(Mth.rotLerp(partial, this.cameraFromYaw, this.cameraToYaw));
      event.setPitch(Mth.lerp(partial, this.cameraFromPitch, this.cameraToPitch));
   }

   /**
    * Runs on the motion pre event, i.e. inside {@code LocalPlayer.sendPosition}, after
    * {@code LivingEntity.baseTick} has already copied the view into {@code yRotO}.
    *
    * <p>That ordering is what makes the assist look smooth. The camera reads
    * {@code Mth.rotLerp(partialTick, yRotO, getYRot())}, so writing the new angle after {@code yRotO}
    * was captured leaves two different endpoints to interpolate between. Writing from the head of
    * {@code Minecraft.tick} instead put the write before {@code baseTick}, which then set
    * {@code yRotO} to the value just written — both endpoints equal, and the view could only snap
    * once per tick, in visible steps.</p>
    */
   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() != EventType.PRE) {
         return;
      }
      // Cleared up front: any early return below means the assist is not moving the view this tick,
      // and the camera must fall back to the raw tick value instead of blending stale endpoints.
      this.cameraActive = false;

      // AutoMLG owns the tick's rotation while a landing pass is in flight (reference isValidEx:
      // rotation pending or water pickup pending). AimAssist overwrites currentRotation directly,
      // which would replace the MLG angle mid-fall and drop the water on the wrong face.
      Module autoMLG = tech.nilore.Nilore.getInstance().getModuleManager().getModule(AutoMLG.class);
      if (autoMLG instanceof AutoMLG mlg && mlg.isValidEx()) {
         return;
      }

      if (mc.player == null || mc.level == null || mc.screen != null) {
         return;
      }
      if (!this.weaponAllowed()) {
         return;
      }
      if (this.clickOnly.getCurrentValue() && !mc.options.keyAttack.isDown()) {
         return;
      }

      boolean attacking = mc.options.keyAttack.isDown();
      if (attacking && this.isLookingAtBlock()) {
         return;
      }
      if (!attacking && !this.timerElapsed(350L)) {
         return;
      }

      Vec3 eye = mc.player.getEyePosition();
      List<AbstractClientPlayer> inRange = mc.level
         .players()
         .stream()
         .filter(this::isValidTarget)
         .sorted(Comparator.comparingDouble(player -> this.distanceTo(player, eye)))
         .collect(java.util.stream.Collectors.toList());
      if (inRange.isEmpty()) {
         this.lastTarget = null;
         this.smoother.reset();
         return;
      }

      if (inRange.stream().anyMatch(player -> this.isInReach(player, eye))) {
         inRange.removeIf(player -> !this.isInReach(player, eye));
      }

      AbstractClientPlayer target = inRange.get(0);
      double distance = this.distanceTo(target, eye);
      if (distance <= 0.0) {
         return;
      }

      AABB box = target.getBoundingBox();
      Rotation wanted = RotationUtils.getRotations(eye, RotationUtils.getClosestPoint(eye, box));

      // Southside-style speed model instead of a fixed per-tick ratio: RotationSmoother ramps the
      // angular velocity up (0.8 response), slows down on arrival (0.4 response, soft zone) and adds
      // a small wobble, so the assist sweeps to the target instead of crawling exponentially.
      if (this.lastTarget != target) {
         this.lastTarget = target;
         this.smoother.reset();
      }

      float smoothingScale = this.smoothing.getCurrentValue() / 100.0F;
      float yawSpeed = Math.max(1.0F, Math.abs(this.hSpeed.getCurrentValue()) * 12.0F) * smoothingScale;
      float pitchSpeed = Math.abs(this.vSpeed.getCurrentValue()) * 12.0F * smoothingScale;

      Rotation from = new Rotation(mc.player.getYRot(), mc.player.getXRot());
      Rotation next = this.smoother.tick(from, wanted, yawSpeed, 1.0, pitchSpeed / Math.max(yawSpeed, 1.0F));

      float toPitch = Mth.clamp(next.getPitch(), -90.0F, 90.0F);
      mc.player.setYRot(next.getYaw());
      mc.player.setXRot(toPitch);

      // Publish the endpoints for the viewport hook: the tick holds the target angle, the camera is
      // blended from the previous angle to it across this tick's frames.
      this.cameraFromYaw = from.getYaw();
      this.cameraFromPitch = from.getPitch();
      this.cameraToYaw = next.getYaw();
      this.cameraToPitch = toPitch;
      this.cameraActive = true;

      // Hand the angle to the rotation manager directly instead of queueing a request: a queued
      // request is only consumed by the next tick's pass, which would then apply the previous tick's
      // angle on top of the write above. RotationManager.onPre runs after this handler (it is
      // Priority.LOWEST, the annotation default here is MEDIUM) and copies currentRotation onto the
      // outgoing packet, so packet and view stay one angle.
      RotationManager.currentRotation = next;
      RotationManager.active = true;
      RotationManager.moveFixMode = MoveFixMode.Silent;
   }

   /** Reference {@code onPress}: the assist may fire immediately after a real click. */
   @EventTarget
   public void onPress(EventKey event) {
      if (!event.isState()) {
         return;
      }
      if (mc.options == null || event.getKey() != mc.options.keyAttack.getKey().getValue()) {
         return;
      }
      Module autoClicker = tech.nilore.Nilore.getInstance().getModuleManager().getModule(AutoClicker.class);
      if (autoClicker == null || !autoClicker.isEnabled()) {
         this.timerMs = System.currentTimeMillis();
         this.timerPrimed = true;
      }
   }

   private boolean timerElapsed(long ms) {
      if (!this.timerPrimed) {
         return true;
      }
      return System.currentTimeMillis() - this.timerMs >= ms;
   }

   private boolean weaponAllowed() {
      if (!this.weaponOnly.getCurrentValue()) {
         return true;
      }
      ItemStack held = mc.player.getMainHandItem();
      if (held.isDamageableItem()) {
         return true;
      }
      return this.allowTools.getCurrentValue() && isHoldingTool(held);
   }

   private static boolean isHoldingTool(ItemStack stack) {
      return stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES);
   }

   private boolean isValidTarget(AbstractClientPlayer player) {
      if (player == mc.player || player == mc.player.getVehicle()) {
         return false;
      }
      if (player.isRemoved() || player.isDeadOrDying() || player.isSpectator()) {
         return false;
      }

      Vec3 eye = mc.player.getEyePosition();
      if (this.distanceTo(player, eye) > (double)this.range.getCurrentValue()) {
         return false;
      }
      if (this.angleTo(player) > this.fov.getCurrentValue()) {
         return false;
      }
      // Reference: a non-null ray trace means a block is in the way.
      if (!mc.player.hasLineOfSight(player)) {
         return false;
      }
      if (FriendManager.isFriend(player)) {
         return false;
      }
      if (this.team.getCurrentValue() && Teams.isSameTeam(player)) {
         return false;
      }
      return !this.botChecks.getCurrentValue() || !AntiBots.isBot(player);
   }

   private boolean isInReach(AbstractClientPlayer player, Vec3 eye) {
      return this.distanceTo(player, eye) <= 3.0;
   }

   private boolean isLookingAtBlock() {
      return mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
   }

   private double distanceTo(AbstractClientPlayer player, Vec3 eye) {
      return RotationUtils.getClosestPoint(eye, player.getBoundingBox()).distanceTo(eye);
   }

   private float angleTo(AbstractClientPlayer player) {
      return Math.abs(RotationUtils.getDistanceBetweenAngles(
         mc.player.getYRot(), RotationUtils.getRotations(player).x));
   }
}
