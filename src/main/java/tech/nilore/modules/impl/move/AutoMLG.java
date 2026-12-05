package tech.nilore.modules.impl.move;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventHandlePacket;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.combat.Velocity;
import tech.nilore.utils.RayTraceUtils;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.scaffold.ScaffoldRotationHelper;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
   name = "AutoMLG",
   description = "MLG water, anti-fire and water pickup",
   category = Category.MOVEMENT
)
public class AutoMLG extends Module {
   private final BooleanValue antiPause = ValueBuilder.create(this, "AntiPause").setDefaultBooleanValue(true).build().getBooleanValue();
   private final FloatValue minDistance = ValueBuilder.create(this, "MinDistance")
      .setDefaultFloatValue(3.0F)
      .setMinFloatValue(3.0F)
      .setMaxFloatValue(10.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   private final BooleanValue mlg = ValueBuilder.create(this, "AutoMLG").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue fire = ValueBuilder.create(this, "AntiFire").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue macePriority = ValueBuilder.create(this, "Mace Priority").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue fireballCooldown = ValueBuilder.create(this, "Fireball Cooldown").setDefaultBooleanValue(true).build().getBooleanValue();
   private int coolDownTicks = 0;
   /**
    * Reference {@code AutoBucket} state machine.
    *
    * <p>{@code rotationPending} means an angle was submitted this tick and is waiting for the client
    * tick hook to consume it. {@code collectWaterPending} means a water source has to be picked back
    * up after the landing. {@code pendingActionTicks} bounds both, so a failed attempt can never
    * leave the module stuck holding the bucket.</p>
    */
   private boolean rotationPending;
   private boolean collectWaterPending;
   private int pendingActionTicks;
   private int previousSlot = -1;
   private int ticksSinceTeleport = 100;
   private BlockPos placedWaterPos;
   /** True while this module owns the tick's rotation; read by AutoThrow and Helper to yield. */
   public boolean rotation = false;

   /** Reference {@code isValidEx}: a pass is in flight. */
   public boolean isValidEx() {
      return this.rotationPending || this.collectWaterPending;
   }

   /**
    * Reference {@code isValidAlt}: bounded lifetime for the pass.
    *
    * <p>Returns {@code false} once the pass is older than 20 ticks, dropping it and giving the slot
    * back instead of leaving the bucket in hand for the rest of the session.</p>
    */
   public boolean isValidAlt() {
      if (!this.isValidEx()) {
         this.pendingActionTicks = 0;
         return false;
      }

      if (++this.pendingActionTicks <= 20) {
         return true;
      }

      this.collectWaterPending = false;
      this.rotationPending = false;
      this.pendingActionTicks = 0;
      this.performActionImpl();
      return false;
   }

   /** Reference {@code performActionImpl}: gives the held slot back. */
   private void performActionImpl() {
      if (this.previousSlot != -1 && mc.player != null) {
         this.selectSlot(this.previousSlot);
         this.previousSlot = -1;
      }
   }

   private boolean isAuraWorking() {
      if (!this.antiPause.getCurrentValue()) {
         return false;
      }

      Aura aura = (Aura)Nilore.getInstance().getModuleManager().getModule(Aura.class);
      boolean killAuraBusy = aura.isEnabled() && Aura.target != null && mc.player.distanceTo(Aura.target) <= (double)aura.getAimRange();
      Velocity velocity = (Velocity)Nilore.getInstance().getModuleManager().getModule(Velocity.class);
      boolean velocityBusy = velocity.isEnabled() && Velocity.activeValue;
      return killAuraBusy || velocityBusy;
   }

   @EventTarget
   public void onItemUse(EventPositionItem event) {
      if (this.fireballCooldown.getCurrentValue()
         && !event.isCancelled()
         && event.getPacket() instanceof ServerboundUseItemPacket
         && mc.player != null
         && (mc.player.getOffhandItem().is(Items.FIRE_CHARGE) || mc.player.getMainHandItem().is(Items.FIRE_CHARGE))) {
         this.coolDownTicks = 10;
      }
   }

   @EventTarget
   public void onPacket(EventHandlePacket event) {
      if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.ticksSinceTeleport = 0;
      }
   }

   @EventTarget(1)
   public void onTick(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      this.rotation = this.isValidEx();
      if (mc.player == null) {
         return;
      }

      ++this.ticksSinceTeleport;
      if (this.ticksSinceTeleport < 3) {
         return;
      }

      if (this.coolDownTicks > 0) {
         --this.coolDownTicks;
      }

      // Pick the placed water back up once the player is standing again.
      if (this.placedWaterPos != null && mc.player.onGround()) {
         this.retrievePlacedWater();
      }
   }

   /**
    * Reference {@code AutoBucket#onDisableRotation}: decides and submits the MLG angle from inside
    * the rotation veto event.
    *
    * <p>{@code RotationManager.updateRotations} dispatches that event before it collects requests,
    * so an angle submitted here is arbitrated and settled in this very tick — that is what lets the
    * whole pass run without ever writing the player's view.</p>
    */
   @EventTarget
   public void onDisableRotation(EventDisableRotation event) {
      if (mc.player == null || mc.level == null) {
         return;
      }
      if (this.ticksSinceTeleport < 3 || mc.player.isUsingItem() || mc.screen != null) {
         return;
      }

      // Bounded lifetime for a pass that never gets consumed. This must not gate the start of a pass:
      // isValidAlt() reports "a pass is in flight", so using it here rejected every first attempt.
      if (this.isValidEx()) {
         if (++this.pendingActionTicks > 20) {
            this.rotationPending = false;
            this.collectWaterPending = false;
            this.pendingActionTicks = 0;
            this.rotation = false;
            this.performActionImpl();
            return;
         }

         // Already submitted and waiting for the client tick hook. Re-running the decision would
         // re-select the bucket slot every tick and overwrite previousSlot with the bucket itself.
         if (this.rotationPending) {
            return;
         }
      } else {
         this.pendingActionTicks = 0;
      }

      boolean shouldMLG = this.shouldMLG();
      boolean shouldAntiFire = this.fire.getCurrentValue()
         && mc.player.isOnFire()
         && !mc.player.hasEffect(MobEffects.FIRE_RESISTANCE)
         && !mc.player.isInWater()
         && !this.isAuraWorking()
         && this.coolDownTicks <= 0;
      if (!shouldMLG && !shouldAntiFire) {
         return;
      }

      int waterBucketSlot = this.getBucketSlot(Items.WATER_BUCKET);
      if (waterBucketSlot == -1) {
         return;
      }

      BlockPos target = this.pickTarget();
      if (target == null) {
         return;
      }

      Rotation requested = ScaffoldRotationHelper.getRotation(target, Direction.UP);
      if (requested == null) {
         return;
      }

      // Snapping happens here, once, on the submitted angle. Everything downstream (the move packet
      // and the use packet) then carries the same grid-aligned value.
      this.previousSlot = mc.player.getInventory().getSelectedSlot();
      this.selectSlot(waterBucketSlot);
      RotationManager.requestRotation(gcdQuantize(requested), RotationManager.PRIORITY_MLG);
      this.rotationPending = true;
      this.placedWaterPos = target.above();
      this.rotation = true;
   }

   /**
    * Reference {@code AutoBucket#isValidImpl}: the fall is long enough to be worth catching.
    *
    * <p>Deliberately does not look at the ground. The scan lives in {@link #pickTarget()} and is a
    * separate step: while the player is still high up it returns nothing and this method keeps
    * returning true every tick, so the pass simply waits until the blocks under the player enter the
    * box. Folding the scan into this test (as an earlier version did) made the condition impossible
    * to satisfy — the scan only finds blocks once the player is already close, but the distance term
    * needed them to be found far earlier.</p>
    */
   private boolean shouldMLG() {
      if (!this.mlg.getCurrentValue() || mc.player.isInWater()) {
         return false;
      }

      // Jump boost stretches the fall, so the reference raises the bar by the amplifier.
      float threshold = this.minDistance.getCurrentValue();
      MobEffectInstance jumpBoost = mc.player.getEffect(MobEffects.JUMP_BOOST);
      if (jumpBoost != null) {
         threshold += jumpBoost.getAmplifier() + 1;
      }

      return mc.player.fallDistance > threshold;
   }

   /**
    * Reference {@code AutoBucket#onMinecraftClient}: consumes the settled angle.
    *
    * <p>Runs on the client tick hook, after {@code updateRotations} has settled the angle and before
    * {@code handleKeybinds}, which is the same slot the reference uses. The use call gets its angle
    * from {@code ItemUseDispatcher}'s cut-in window (installed on {@code MultiPlayerGameMode.useItem}),
    * so nothing here touches {@code setYRot}/{@code setXRot}.</p>
    */
   @EventTarget
   public void onClientTick(EventClientTick event) {
      if (!this.rotationPending || mc.player == null || mc.gameMode == null) {
         return;
      }

      Rotation current = RotationManager.getCurrentRotation();
      if (current == null) {
         // The pass was vetoed this tick; stay pending until pendingActionTicks expires.
         return;
      }

      BlockHitResult hit = RayTraceUtils.getFacedBlock(current.getYaw(), current.getPitch(), AutoMLG::isValidBlock);
      this.rotationPending = false;
      if (hit != null) {
         mc.hitResult = hit;
         InteractionResult result = mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
         if (result.consumesAction()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
         }
      }

      if (mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()).getItem().equals(Items.BUCKET)) {
         this.collectWaterPending = true;
      }

      this.performActionImpl();
   }

   /** Reference {@code collectItems} + {@code getEntry}: highest reachable layer, nearest first. */
   private BlockPos pickTarget() {
      if (mc.level == null || mc.player == null) {
         return null;
      }

      Vec3 velocity = mc.player.getDeltaMovement();
      int dx = (int)Math.ceil(velocity.x * velocity.x);
      int dy = (int)Math.ceil(velocity.y * velocity.y);
      int dz = (int)Math.ceil(velocity.z * velocity.z);
      BlockPos origin = mc.player.blockPosition();
      AABB playerBox = mc.player.getBoundingBox();
      ArrayList<Entry> found = new ArrayList<>();

      for (int i = -dx; i <= dx; i++) {
         for (int j = -dz; j <= dz; j++) {
            for (int k = 0; k <= dy; k++) {
               BlockPos pos = origin.offset(i, 0, j).below(k);
               BlockState state = mc.level.getBlockState(pos);
               AABB box = new AABB(pos).setMaxY((double)(pos.getY() + 3));
               if (box.intersects(playerBox) && !state.isAir()) {
                  found.add(new Entry(pos, box));
               }
            }
         }
      }

      if (found.isEmpty()) {
         return null;
      }

      found.sort(Comparator.comparingInt(entry -> entry.position().getY()));
      Collections.reverse(found);
      int topY = found.getFirst().position().getY();
      found.removeIf(entry -> entry.position().getY() != topY);

      AABB box = mc.player.getBoundingBox();
      Vec3 center = box.getCenter().with(Direction.Axis.Y, box.minY);
      found.sort(Comparator.comparingDouble(entry -> Vec3.atLowerCornerOf(entry.position()).distanceToSqr(center)));
      found.sort(Comparator.comparing(entry -> !entry.bounds().contains(mc.player.position())));
      return found.getFirst().position();
   }

   private record Entry(BlockPos position, AABB bounds) {
   }

   /**
    * Reference {@code AutoBucket#isValidBlock(BlockState)}: the "soft" blocks a ray passes through.
    *
    * <p>Used as the skip predicate of {@code RayTraceUtils.getFacedBlock}, which accepts a block only
    * when the predicate returns {@code false}. Air, plants and snow layers therefore do not stop the
    * ray — it keeps going until it reaches the solid face the water will actually land on. Liquids
    * return {@code false} so the pass never treats open water as the placement face.</p>
    */
   private static boolean isValidBlock(BlockState state) {
      Block block = state.getBlock();
      return block instanceof LiquidBlock
         ? false
         : block instanceof BushBlock || block instanceof SnowLayerBlock || block instanceof AirBlock || block instanceof TallGrassBlock;
   }

   /** Sensitivity grid the client can actually produce; angles off this grid read as synthetic. */
   private static float gcdStep() {
      float sensitivity = ((Double)mc.options.sensitivity().get()).floatValue();
      if (sensitivity == 0.5F) {
         // 1.20.5+ remaps the default sensitivity slightly below 0.5.
         sensitivity = 0.47887325F;
      }

      float f = sensitivity * 0.6F + 0.2F;
      return f * f * f * 1.2F;
   }

   /** Snaps an angle pair onto the sensitivity grid the mouse itself would produce. */
   private static float[] gcdQuantize(float yaw, float pitch) {
      float step = gcdStep();
      return new float[]{yaw - yaw % step, pitch - pitch % step};
   }

   private static Rotation gcdQuantize(Rotation rotation) {
      float[] snapped = gcdQuantize(rotation.getYaw(), rotation.getPitch());
      return new Rotation(snapped[0], snapped[1]);
   }

   @Override
   public void onDisable() {
      this.rotation = false;
      this.rotationPending = false;
      this.collectWaterPending = false;
      this.pendingActionTicks = 0;
      this.performActionImpl();
   }

   private boolean hasEmptyBucket() {
      for (int i = 0; i < 9; ++i) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack == null || stack.getItem() != Items.BUCKET) {
            continue;
         }

         return true;
      }

      return false;
   }

   private PlaceData findBestPlacePos() {
      ArrayList<PlaceData> possibleBoxes = new ArrayList<>();
      AABB originalBox = mc.player.getBoundingBox();
      AABB playerBox = originalBox.move(mc.player.getDeltaMovement());

      for (int x = -getXMotion(); x <= getXMotion(); ++x) {
         for (int z = -getZMotion(); z <= getZMotion(); ++z) {
            for (int y = 0; y <= getYMotion(); ++y) {
               BlockPos pos = mc.player.blockPosition().offset(x, 0, z).below(y);
               BlockState state = mc.level.getBlockState(pos);
               AABB bb = new AABB(pos).setMaxY((double)(pos.getY() + 3));
               if (!bb.intersects(playerBox) || state.isAir()) {
                  continue;
               }

               possibleBoxes.add(new PlaceData(pos, bb, new AtomicBoolean(false)));
            }
         }
      }

      possibleBoxes.sort(Comparator.comparingDouble(p -> p.pos().getY()));
      Collections.reverse(possibleBoxes);
      PlaceData best = possibleBoxes.getFirst();
      possibleBoxes.removeIf(p -> p.pos().getY() != best.pos().getY());
      possibleBoxes.sort(
         Comparator.comparingDouble(p -> Vec3.atLowerCornerOf(p.pos()).distanceToSqr(playerBox.getCenter().with(Direction.Axis.Y, playerBox.minY)))
      );
      possibleBoxes.sort(Comparator.comparing(p -> !p.bb().contains(mc.player.position())));
      return possibleBoxes.getFirst();
   }

   private void retrievePlacedWater() {
      BlockPos pos = this.placedWaterPos;
      this.placedWaterPos = null;
      if (pos == null || mc.level == null || this.previousSlot != -1) {
         return;
      }

      BlockState state = mc.level.getBlockState(pos);
      if (!state.getFluidState().isSource() || state.getFluidState().getType() != Fluids.WATER) {
         return;
      }

      int bucketSlot = this.getBucketSlot(Items.BUCKET);
      if (bucketSlot == -1) {
         return;
      }

      if (this.previousSlot == -1) {
         this.previousSlot = mc.player.getInventory().getSelectedSlot();
      }
      Rotation r = new Rotation(
         mc.player.getEyePosition(), new Vec3((double)pos.getX() + 0.5, (double)pos.getY() + 0.5, (double)pos.getZ() + 0.5)
      );
      this.selectSlot(bucketSlot);
      this.interactItem(r);
   }

   public static boolean isAirBlocksBelow(int high) {
      ArrayList<PlaceData> possibleBoxes = new ArrayList<>();

      for (int x = -getXMotion(); x <= getXMotion(); ++x) {
         for (int z = -getZMotion(); z <= getZMotion(); ++z) {
            for (int y = 0; y <= high; ++y) {
               BlockPos pos = mc.player.blockPosition().offset(x, 0, z).below(y);
               BlockState state = mc.level.getBlockState(pos);
               AABB bb = new AABB(pos).setMaxY((double)(pos.getY() + 3));
               if (!bb.intersects(mc.player.getBoundingBox()) || state.isAir()) {
                  continue;
               }

               possibleBoxes.add(new PlaceData(pos, bb, new AtomicBoolean(false)));
            }
         }
      }

      return possibleBoxes.isEmpty();
   }

   private static int getYMotion() {
      return (int)Math.ceil(mc.player.getDeltaMovement().y * mc.player.getDeltaMovement().y);
   }

   private static int getXMotion() {
      return (int)Math.ceil(mc.player.getDeltaMovement().x * mc.player.getDeltaMovement().x);
   }

   private static int getZMotion() {
      return (int)Math.ceil(mc.player.getDeltaMovement().z * mc.player.getDeltaMovement().z);
   }

   private static boolean nextTickWillLanding() {
      return isAirBlocksBelow(getYMotion());
   }

   private void retrieveWaterBlock() {
      if (this.previousSlot == -1) {
         this.previousSlot = mc.player.getInventory().getSelectedSlot();
      }
      int emptyBucketSlot = this.getBucketSlot(Items.BUCKET);
      if (emptyBucketSlot == -1) {
         return;
      }

      BlockPos pos = findScoopableWaterBlock();
      if (pos == null) {
         return;
      }

      Rotation r = getLookAtWaterBlock(pos);
      this.selectSlot(emptyBucketSlot);
      this.interactItem(r);
      this.collectWaterPending = false;
   }

   private int getBucketSlot(Item item) {
      for (int i = 0; i < 9; ++i) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack == null || stack.getItem() != item) {
            continue;
         }

         return i;
      }

      return -1;
   }

   private static Rotation getLookAtWaterBlock(BlockPos targetPos) {
      if (mc.player == null || targetPos == null) {
         return new Rotation(0.0F, 0.0F);
      }

      Rotation rotation = ScaffoldRotationHelper.getRotation(targetPos, Direction.UP);
      return rotation == null ? new Rotation(mc.player.getYRot(), mc.player.getXRot()) : rotation;
   }

   /**
    * Submits a silent interaction angle for the slot that is already selected.
    *
    * <p>Used by the water pickup path, which picks its own target instead of going through the
    * falling-player scan. The angle still travels the same route as the MLG pass: snapped to the
    * sensitivity grid, queued with the module's priority, consumed by {@link #onClientTick}.</p>
    */
   public void interactItem(Rotation rotation) {
      RotationManager.requestRotation(gcdQuantize(rotation), RotationManager.PRIORITY_MLG);
      this.rotationPending = true;
      this.rotation = true;
   }

   public static BlockPos findScoopableWaterBlock() {
      Level world = mc.level;
      BlockPos playerBlockPos = mc.player.blockPosition();
      double maxReachDistance = mc.player.blockInteractionRange();
      int reach = (int)Math.ceil(maxReachDistance);
      ArrayList<BlockPos> possible = new ArrayList<>();

      for (int x = -reach; x <= reach; ++x) {
         for (int y = -reach; y <= reach; ++y) {
            for (int z = -reach; z <= reach; ++z) {
               BlockPos currentPos = playerBlockPos.offset(x, y, z);
               FluidState fluidState = world.getFluidState(currentPos);
               if (!fluidState.isSource() || fluidState.getType() != Fluids.WATER) {
                  continue;
               }

               possible.add(currentPos);
            }
         }
      }

      possible.removeIf(blockPos -> {
         Rotation rotation = getLookAtWaterBlock(blockPos);
         return !RayTraceUtils.didHitBlockFace(mc.player, rotation.getYaw(), rotation.getPitch(), blockPos, Direction.UP, false, blockState -> {
            if (blockState.getBlock() instanceof LiquidBlock) {
               return false;
            }

            return RayTraceUtils.isIgnoredBlock(blockState);
         });
      });
      if (possible.isEmpty()) {
         return null;
      }

      return possible.getFirst();
   }

   private boolean willTakeFallDamage() {
      float safeDistance = this.minDistance.getCurrentValue();
      if (mc.player.hasEffect(MobEffects.JUMP_BOOST)) {
         MobEffectInstance effect = mc.player.getEffect(MobEffects.JUMP_BOOST);
         if (effect != null) {
            int jumpBoostLevel = effect.getAmplifier() + 1;
            safeDistance += (float)jumpBoostLevel;
         }
      }

      return mc.player.fallDistance > (double)safeDistance;
   }

   private void selectSlot(int slot) {
      Inventory inventory = mc.player.getInventory();
      inventory.setSelectedSlot(slot);
      if (mc.getConnection() != null) {
         mc.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
      }
   }

   record PlaceData(BlockPos pos, AABB bb, AtomicBoolean pitchOnly) {
   }
}

