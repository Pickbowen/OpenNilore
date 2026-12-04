package tech.nilore.modules.impl.move;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventHandlePacket;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.combat.Velocity;
import tech.nilore.utils.RayTraceUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationSmoother;
import java.util.Random;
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
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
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
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
   name = "AutoMLG",
   description = "MLG water, anti-fire and water pickup (ported from Southside AutoBucket)",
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
   public boolean interactRequired = false;
   public Vector2f rots;
   private static final double AIM_SPEED = 150.0;
   private static final double AIM_SPEED_URGENT = 400.0;
   private final RotationSmoother rotationSmoother = new RotationSmoother(new Random());
   public boolean rotation = false;
   int oldSlot = -1;
   private BlockPos placedWaterPos;
   public boolean shouldReceive = false;
   private int busyTicks = 0;
   private int ticksSinceTeleport = 100;

   public boolean isBusy() {
      if (this.interactRequired || this.shouldReceive) {
         ++this.busyTicks;
         if (this.busyTicks > 20) {
            this.shouldReceive = false;
            this.interactRequired = false;
            this.busyTicks = 0;
            if (this.oldSlot != -1) {
               this.selectSlot(this.oldSlot);
               this.oldSlot = -1;
            }

            return false;
         } else {
            return true;
         }
      } else {
         this.busyTicks = 0;
         return false;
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

   @EventTarget(3)
   public void onTick(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      this.rots = null;
      this.rotation = false;
      if (mc.player == null) {
         return;
      }

      ++this.ticksSinceTeleport;
      if (this.ticksSinceTeleport < 3) {
         return;
      }

      this.isBusy();
      if (this.coolDownTicks > 0) {
         --this.coolDownTicks;
      }

      if (mc.player.isUsingItem() || mc.screen != null) {
         return;
      }

      BlockPos ground = this.findGroundBelow();
      boolean shouldMLG = false;
      if (this.mlg.getCurrentValue() && ground != null && !mc.player.isInWater()) {
         double distanceToGround = mc.player.getY() - (double)(ground.getY() + 1);
         shouldMLG = mc.player.getDeltaMovement().y < -0.05
            && distanceToGround > 0.0
            && distanceToGround <= 4.0
            && mc.player.fallDistance + distanceToGround > (double)this.minDistance.getCurrentValue();
      }

      boolean shouldAntiFire = this.fire.getCurrentValue()
         && mc.player.isOnFire()
         && !mc.player.hasEffect(MobEffects.FIRE_RESISTANCE)
         && !mc.player.isInWater()
         && !this.isAuraWorking()
         && this.coolDownTicks <= 0;
      boolean shouldPlaceWater = shouldMLG || shouldAntiFire;
      if (shouldPlaceWater) {
         int waterBucketSlot = this.getBucketSlot(Items.WATER_BUCKET);
         if (waterBucketSlot == -1) {
            shouldPlaceWater = false;
         } else {
            this.placeWaterBucket(waterBucketSlot, ground);
         }
      }

            if (this.placedWaterPos != null && mc.player.onGround()) {
         this.retrievePlacedWater();
      }
   }

   @EventTarget(4)
   public void onRotationApplied(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      if (this.rots == null) {
         return;
      }

      RotationManager.active = true;

      if (this.interactRequired) {
         BlockHitResult result = RayTraceUtils.getFacedBlock(this.rots.x, this.rots.y, blockState -> {
            if (blockState.getBlock() instanceof LiquidBlock) {
               return false;
            }

            return RayTraceUtils.isIgnoredBlock(blockState);
         });
         if (result == null) {
            if (mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()).getItem().equals(Items.BUCKET)) {
               this.shouldReceive = true;
            }

            if (this.oldSlot != -1) {
               this.selectSlot(this.oldSlot);
               this.oldSlot = -1;
            }

            return;
         }

         this.interactRequired = false;
         mc.hitResult = result;
                  if (mc.getConnection() != null && mc.player != null) {
            mc.getConnection()
               .send(
                  new ServerboundMovePlayerPacket.Rot(
                     this.rots.x, this.rots.y, mc.player.onGround(), mc.player.horizontalCollision
                  )
               );
         }
         InteractionResult res = mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
         if (res.consumesAction()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
         }

         if (mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()).getItem().equals(Items.BUCKET)) {
            this.shouldReceive = true;
         }

         if (this.oldSlot != -1) {
            this.selectSlot(this.oldSlot);
            this.oldSlot = -1;
         }
      }
   }

   @Override
   public void onDisable() {
      this.rots = null;
      this.rotation = false;
      this.interactRequired = false;
      this.shouldReceive = false;
      if (this.oldSlot != -1 && mc.player != null) {
         this.selectSlot(this.oldSlot);
         this.oldSlot = -1;
      }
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

   private BlockPos findGroundBelow() {
      BlockPos.MutableBlockPos pos = mc.player.blockPosition().mutable();
      for (int i = 0; i <= 32; i++) {
         pos.move(0, -1, 0);
         BlockState state = mc.level.getBlockState(pos);
         if (!state.isAir() && state.getFluidState().isEmpty() && state.isFaceSturdy(mc.level, pos, Direction.UP)) {
            return pos.immutable();
         }
      }

      return null;
   }

   private void placeWaterBucket(int waterBucketSlot, BlockPos target) {
      if (waterBucketSlot == -1) {
         return;
      }
      if (target == null) {
         target = this.findGroundBelow();
         if (target == null) {
            return;
         }
      }

      this.oldSlot = mc.player.getInventory().getSelectedSlot();
            Rotation r = new Rotation(
         mc.player.getEyePosition(), new Vec3((double)target.getX() + 0.5, (double)target.getY() + 1.0, (double)target.getZ() + 0.5)
      );
      this.selectSlot(waterBucketSlot);
      this.interactItem(r);
      this.placedWaterPos = target.above();
   }

   private void retrievePlacedWater() {
      BlockPos pos = this.placedWaterPos;
      this.placedWaterPos = null;
      if (pos == null || mc.level == null || this.oldSlot != -1) {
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

      this.oldSlot = mc.player.getInventory().getSelectedSlot();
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
      this.oldSlot = mc.player.getInventory().getSelectedSlot();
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
      this.shouldReceive = false;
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

   public void interactItem(Rotation rotation) {
      this.rots = new Vector2f(rotation.getYaw(), rotation.getPitch());
      this.rotation = true;
      this.interactRequired = true;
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

