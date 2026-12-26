package tech.nilore.modules.impl.move;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.combat.Velocity;
import tech.nilore.modules.impl.misc.Helper;
import tech.nilore.utils.MovementUtils;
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
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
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
   private boolean rotationPending;
   private boolean collectWaterPending;
   private boolean waitingForLanding;
   private int pendingActionTicks;
   private int previousSlot = -1;
   public boolean rotation = false;

   public boolean isValidEx() {
      return this.rotationPending || this.collectWaterPending;
   }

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

   @EventTarget(1)
   public void onTick(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      this.rotation = this.isValidEx();
      if (mc.player == null) {
         return;
      }

      if (this.coolDownTicks > 0) {
         --this.coolDownTicks;
      }
   }

   @EventTarget
   public void onDisableRotation(EventDisableRotation event) {
      if (mc.player == null || mc.level == null || MovementUtils.countPrimary < 3) {
         return;
      }
      if (mc.player.isCreative() || mc.player.isUsingItem() || mc.screen != null) {
         return;
      }

      if (!this.isValidEx()) {
         Helper helper = (Helper)Nilore.getInstance().getModuleManager().getModule(Helper.class);
         if (helper != null && helper.isEnabled() && helper.isBusy()) {
            return;
         }
      }

      if (this.waitingForLanding) {
         this.rotation = false;
         if (!this.isSafelyLanded()) {
            this.pendingActionTicks = 0;
            return;
         }

         this.waitingForLanding = false;
      }

      if (this.isValidEx()) {
         if (++this.pendingActionTicks > 20) {
            this.rotationPending = false;
            this.collectWaterPending = false;
            this.pendingActionTicks = 0;
            this.rotation = false;
            this.performActionImpl();
            return;
         }

         if (this.rotationPending) {
            return;
         }
      } else {
         this.pendingActionTicks = 0;
      }

      List<Entry> list = this.shouldMLG() ? collectItems() : List.of();
      boolean shouldAntiFire = this.fire.getCurrentValue()
         && mc.player.isOnFire()
         && !mc.player.hasEffect(MobEffects.FIRE_RESISTANCE)
         && !mc.player.isInWater()
         && !this.isAuraWorking()
         && this.coolDownTicks <= 0;
      if (!list.isEmpty() || shouldAntiFire) {
         int waterBucketSlot = this.getBucketSlot(Items.WATER_BUCKET);
         if (waterBucketSlot != -1) {
            if (list.isEmpty()) {
               list = collectItems();
            }

            if (!list.isEmpty()) {
               Entry entry = getEntry(list);
               Rotation requested = ScaffoldRotationHelper.getRotation(entry.position(), Direction.UP);
               if (requested != null) {
                  this.previousSlot = mc.player.getInventory().getSelectedSlot();
                  this.selectSlot(waterBucketSlot);
                  RotationManager.requestRotation(gcdQuantize(requested), RotationManager.PRIORITY_MLG);
                  this.rotationPending = true;
                  this.collectWaterPending = true;
                  this.rotation = true;
                  return;
               }
            }
         }
      }

      this.performActionAlt();
   }

   private void performActionAlt() {
      int emptyBucketSlot = this.getBucketSlot(Items.BUCKET);
      if (emptyBucketSlot == -1 || !this.collectWaterPending || !this.isSafelyLanded()) {
         return;
      }

      int reach = (int)Math.ceil(mc.player.blockInteractionRange());
      BlockPos origin = mc.player.blockPosition();
      ArrayList<BlockPos> candidates = new ArrayList<>();

      for (int x = -reach; x <= reach; ++x) {
         for (int y = -reach; y <= reach; ++y) {
            for (int z = -reach; z <= reach; ++z) {
               BlockPos pos = origin.offset(x, y, z);
               FluidState fluid = mc.level.getFluidState(pos);
               if (fluid.isSource() && fluid.getType() == Fluids.WATER) {
                  candidates.add(pos);
               }
            }
         }
      }

      candidates.removeIf(AutoMLG::isWaterBlocked);
      if (candidates.isEmpty()) {
         return;
      }

      BlockPos target = candidates.getFirst();
      Rotation requested = ScaffoldRotationHelper.getRotation(target, Direction.UP);
      if (requested == null) {
         return;
      }

      this.previousSlot = mc.player.getInventory().getSelectedSlot();
      this.selectSlot(emptyBucketSlot);
      RotationManager.requestRotation(gcdQuantize(requested), RotationManager.PRIORITY_MLG);
      this.rotationPending = true;
      this.collectWaterPending = false;
      this.rotation = true;
   }

   private static boolean isWaterBlocked(BlockPos pos) {
      Rotation rotation = ScaffoldRotationHelper.getRotation(pos, Direction.UP);
      if (rotation == null) {
         return true;
      }
      BlockHitResult hit = RayTraceUtils.getFacedBlock(rotation.getYaw(), rotation.getPitch(), AutoMLG::isValidBlock);
      return hit == null || !pos.equals(hit.getBlockPos());
   }

   private boolean shouldMLG() {
      if (!this.mlg.getCurrentValue() || mc.player.isInWater()) {
         return false;
      }

      float threshold = this.minDistance.getCurrentValue();
      MobEffectInstance jumpBoost = mc.player.getEffect(MobEffects.JUMP_BOOST);
      if (jumpBoost != null) {
         threshold += jumpBoost.getAmplifier() + 1;
      }

      return mc.player.fallDistance > threshold;
   }

   @EventTarget
   public void onClientTick(EventClientTick event) {
      Rotation current = RotationManager.getCurrentRotation();
      if (current == null || !this.rotationPending || mc.player == null || mc.gameMode == null) {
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

      if (mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()).getItem() == Items.BUCKET) {
         this.collectWaterPending = true;
         this.waitingForLanding = true;
      }

      this.performActionImpl();
   }

   private boolean isSafelyLanded() {
      return mc.player != null && mc.player.onGround() && !mc.player.isFallFlying();
   }

   private static List<Entry> collectItems() {
      ArrayList<Entry> list = new ArrayList<>();
      Vec3 velocity = mc.player.getDeltaMovement();
      int dx = (int)Math.ceil(velocity.x * velocity.x);
      int dy = (int)Math.ceil(velocity.y * velocity.y);
      int dz = (int)Math.ceil(velocity.z * velocity.z);
      BlockPos origin = mc.player.blockPosition();
      AABB playerBox = mc.player.getBoundingBox();

      for (int x = -dx; x <= dx; ++x) {
         for (int z = -dz; z <= dz; ++z) {
            for (int y = 0; y <= dy; ++y) {
               BlockPos pos = origin.offset(x, 0, z).below(y);
               BlockState state = mc.level.getBlockState(pos);
               AABB box = new AABB(pos).setMaxY(pos.getY() + 3);
               if (box.intersects(playerBox) && !state.isAir()) {
                  list.add(new Entry(pos, box));
               }
            }
         }
      }

      return list;
   }

   private static Entry getEntry(List<Entry> list) {
      list.sort(Comparator.comparingInt(entry -> entry.position().getY()));
      Collections.reverse(list);
      int topY = list.getFirst().position().getY();
      list.removeIf(entry -> entry.position().getY() != topY);

      AABB box = mc.player.getBoundingBox();
      Vec3 center = box.getCenter().with(Axis.Y, box.minY);
      list.sort(Comparator.comparingDouble(entry -> Vec3.atLowerCornerOf(entry.position()).distanceToSqr(center)));
      list.sort(Comparator.comparing(entry -> !entry.bounds().contains(mc.player.position())));
      return list.getFirst();
   }

   private static boolean isValidBlock(BlockState state) {
      Block block = state.getBlock();
      return block instanceof LiquidBlock
         ? false
         : block instanceof BushBlock || block instanceof SnowLayerBlock || block instanceof AirBlock || block instanceof TallGrassBlock;
   }

   private static float gcdStep() {
      float sensitivity = ((Double)mc.options.sensitivity().get()).floatValue();
      if (sensitivity == 0.5F) {
         sensitivity = 0.47887325F;
      }

      float f = sensitivity * 0.6F + 0.2F;
      return f * f * f * 1.2F;
   }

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
      this.waitingForLanding = false;
      this.pendingActionTicks = 0;
      this.performActionImpl();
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

   public int getMacePriority() {
      return this.macePriority.getCurrentValue()
            && mc.player != null
            && mc.player.getMainHandItem().getItem() instanceof net.minecraft.world.item.MaceItem
            && net.minecraft.world.item.MaceItem.canSmashAttack(mc.player)
         ? 1
         : 0;
   }

   private void selectSlot(int slot) {
      Inventory inventory = mc.player.getInventory();
      inventory.setSelectedSlot(slot);
      if (mc.getConnection() != null) {
         mc.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
      }
   }

   private record Entry(BlockPos position, AABB bounds) {
   }
}
