package tech.nilore.utils;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventSprinting;
import tech.nilore.events.impl.EventRunTicks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public class MovementUtils  {
   public static int count = 0;
   public static int countValue = 0;
   public static int countData = 0;
   public static int countRef = 0;
   public static int countPrimary = 0;
   public static int countSecondary = 0;
   public static double value = Double.MIN_VALUE;
   public static double valueValue = Double.MIN_VALUE;
   public static boolean active = false;
   public static Vec3 vector = new Vec3(0.0, 0.0, 0.0);
   public static boolean activeValue = false;
   private static int[] values;
   private static boolean registered;

   public static boolean isValid() {
      return IMinecraft.mc.player != null && (IMinecraft.mc.player.xxa != 0.0F || IMinecraft.mc.player.zza != 0.0F);
   }

   public static int computeInt() {
      return IMinecraft.mc.player != null && IMinecraft.mc.player.hasEffect(MobEffects.SPEED) ? IMinecraft.mc.player.getEffect(MobEffects.SPEED).getAmplifier() + 1 : 0;
   }

   public static Block getBlock(double x, double y, double z) {
      return IMinecraft.mc.level.getBlockState(IMinecraft.mc.player.blockPosition().offset((int)x, (int)y, (int)z)).getBlock();
   }

   public static boolean isValidEx() {
      return IMinecraft.mc.options.keyUp.isDown() && !IMinecraft.mc.options.keyDown.isDown();
   }

   public static float computeFloat(float x, float y) {
      float yaw = Minecraft.getInstance().player.getYRot();
      boolean flag = x > 0.0F;
      boolean flag2 = x < 0.0F;
      boolean flag3 = y > 0.0F;
      boolean flag4 = y < 0.0F;
      boolean flag5 = flag3 || flag4;
      boolean flag6 = flag || flag2;
      if (x != 0.0F || y != 0.0F) {
         if (flag2 && !flag5) {
            return yaw + 180.0F;
         }

         if (flag && flag4) {
            return yaw + 45.0F;
         }

         if (flag && flag3) {
            return yaw - 45.0F;
         }

         if (!flag6 && flag4) {
            return yaw + 90.0F;
         }

         if (!flag6 && flag3) {
            return yaw - 90.0F;
         }

         if (flag2 && flag4) {
            return yaw + 135.0F;
         }

         if (flag2) {
            return yaw - 135.0F;
         }
      }

      return yaw;
   }

   @EventTarget(127)
   public void onSprinting(EventSprinting sprintingEvent) {
      if (!sprintingEvent.isSprinting()) {
         countSecondary = 0;
      } else {
         countSecondary++;
      }
   }

   public static boolean isValidAlt() {
      if (IMinecraft.mc.player == null) {
         return false;
      }

      PlayerMoveSimulator playerMoveSimulator = new PlayerMoveSimulator(IMinecraft.mc.player);
      playerMoveSimulator.onKeyTyped(1);
      BlockPos pos = new BlockPos((int)playerMoveSimulator.getX(), (int)(IMinecraft.mc.player.getY() - 0.1), (int)playerMoveSimulator.getZ());
      return IMinecraft.mc.level.getBlockState(pos).getBlock() instanceof AirBlock && playerMoveSimulator.getMotion().y < 0.0;
   }

   public static Vec3 getVector() {
      return vector;
   }

   public static float evaluate(float f) {
      float f2 = f % 360.0F;
      if (f2 >= 180.0F) {
         f2 -= 360.0F;
      }

      if (f2 < -180.0F) {
         f2 += 360.0F;
      }

      return f2;
   }

   public static double[] getDoubleList(double d) {
      float movementForward = IMinecraft.mc.player.input.getMoveVector().y;
      float movementSideways = IMinecraft.mc.player.input.getMoveVector().x;
      float yaw = IMinecraft.mc.player.getYRot();
      if (movementForward != 0.0F) {
         if (movementSideways > 0.0F) {
            yaw += movementForward > 0.0F ? -45.0F : 45.0F;
         } else if (movementSideways < 0.0F) {
            yaw += movementForward > 0.0F ? 45.0F : -45.0F;
         }

         movementSideways = 0.0F;
         if (movementForward > 0.0F) {
            movementForward = 1.0F;
         } else if (movementForward < 0.0F) {
            movementForward = -1.0F;
         }
      }

      double d2 = Math.sin(Math.toRadians(yaw + 90.0F));
      double d3 = Math.cos(Math.toRadians(yaw + 90.0F));
      double d4 = movementForward * d * d3 + movementSideways * d * d2;
      double d5 = movementForward * d * d2 - movementSideways * d * d3;
      return new double[]{d4, d5};
   }

   public static boolean isValid(Entity entity, double d) {
      if (d >= 360.0) {
         return true;
      }

      Vec3 cameraPosVec = IMinecraft.mc.player.getEyePosition(1.0F);
      Vec3 center = entity.getBoundingBox().getCenter();
      Vec3 delta = center.subtract(cameraPosVec);
      double horizDist = Mth.length(delta.x, delta.z);
      float f = (float)(Mth.atan2(delta.z, delta.x) * (180.0 / Math.PI)) - 90.0F;
      float f2 = (float)(-(Mth.atan2(delta.y, horizDist) * (180.0 / Math.PI)));
      Rotation rotation = new Rotation(f, f2);
      double d2 = Mth.degreesDifferenceAbs(rotation.getYaw(), IMinecraft.mc.player.getYRot());
      double d3 = Mth.degreesDifferenceAbs(rotation.getPitch(), IMinecraft.mc.player.getXRot());
      double horizDist2 = Math.hypot(d2, d3);
      return horizDist2 <= d;
   }

   public static boolean isValid(double d) {
      for (byte i = 0; i < d; i += 2) {
         AABB box = IMinecraft.mc.player.getBoundingBox().move(0.0, -i, 0.0);
         if (!IMinecraft.mc.level.collidesWithSuffocatingBlock(IMinecraft.mc.player, box)) {
            return true;
         }
      }

      return false;
   }

   public static void performAction(double d) {
      LocalPlayer player = IMinecraft.mc.player;
      if (player != null && isValid()) {
         float movementSideways = IMinecraft.mc.player.input.getMoveVector().x;
         float movementForward = IMinecraft.mc.player.input.getMoveVector().y;
         double d2 = Math.toRadians(computeFloat(movementForward, movementSideways));
         double d3 = -Mth.sin((float)d2) * d;
         double d4 = Mth.cos((float)d2) * d;
         player.push(d3, 0.0, d4);
      }
   }

   public static float computeFloat(Player player) {
      return player != null && IMinecraft.mc.level != null
         ? (float)Math.sqrt(player.getDeltaMovement().x * player.getDeltaMovement().x + player.getDeltaMovement().z * player.getDeltaMovement().z)
         : 0.0F;
   }

   public static boolean isValidImpl() {
      if (IMinecraft.mc.player == null) {
         return false;
      }

      if (IMinecraft.mc.player.getY() < 0.0) {
         return true;
      }

      for (int i = (int)(IMinecraft.mc.player.getY() - 1.0); i >= 1; i--) {
         if (!IMinecraft.mc.level.getBlockState(BlockPos.containing(IMinecraft.mc.player.getX(), i, IMinecraft.mc.player.getZ())).isAir()) {
            return false;
         }
      }

      return !IMinecraft.mc.player.onGround();
   }

   public static void setCount(int n) {
      count = n;
   }

   public static float getProgress() {
      if (IMinecraft.mc.player == null) {
         return 0.0F;
      }

      float yaw = IMinecraft.mc.player.getYRot();
      float f = 45.0F;
      ClientInput input = IMinecraft.mc.player.input;
      if (input.getMoveVector().y < 0.0F) {
         f = -45.0F;
         yaw += 180.0F;
      }

      if (input.keyPresses.left()) {
         yaw -= f;
         if (input.getMoveVector().y == 0.0F) {
            yaw -= 45.0F;
         }
      } else if (input.keyPresses.right()) {
         yaw += f;
         if (input.getMoveVector().y == 0.0F) {
            yaw += 45.0F;
         }
      }

      return (yaw % 360.0F + 360.0F) % 360.0F;
   }

   public static void performAction() {
      if (IMinecraft.mc.player != null) {
         IMinecraft.mc.player.setDeltaMovement(0.0, IMinecraft.mc.player.getDeltaMovement().y, 0.0);
         tech.nilore.asm.patch.access.Access.setMoveVector(IMinecraft.mc.player.input, Vec2.ZERO);
      }
   }

   public void performActionEx() {
      if (!registered) {
         registered = true;
         Nilore.getInstance().getEventManager().register(this);
      }
   }

   public static void performActionAlt() {
      if (IMinecraft.mc.level != null) {
         for (Entity entity : IMinecraft.mc.level.entitiesForRendering()) {
            entity.setPos(entity.position());
         }
      }
   }

   public static void setActiveValue(boolean flag) {
      activeValue = flag;
   }

   public static boolean isValidDirect() {
      BlockState blockState = IMinecraft.mc.level.getBlockState(IMinecraft.mc.player.blockPosition());
      return blockState.is(BlockTags.CLIMBABLE) || !IMinecraft.mc.player.onGround() && IMinecraft.mc.player.getDeltaMovement().y < 0.0 && blockState.getBlock() instanceof LadderBlock;
   }

   @EventTarget
   public void onDirection(EventGlobalPacket directionEvent) {
      if (directionEvent.getType() == EventType.RECEIVE && directionEvent.getPacket() instanceof ClientboundPlayerPositionPacket) {
         countPrimary = 0;
      }
   }

   @EventTarget
   public void onState(EventRunTicks stateEvent) {
      if (stateEvent.getType() == EventType.POST && IMinecraft.mc.player != null) {
         vector = IMinecraft.mc.player.getDeltaMovement();
      }
   }

   public static boolean isBlockVisible(Entity entity) {
      Vec3 eye = new Vec3(IMinecraft.mc.player.getX(),
              IMinecraft.mc.player.getY() + IMinecraft.mc.player.getEyeHeight(),
              IMinecraft.mc.player.getZ());
      Vec3 feet = new Vec3(entity.getX(), entity.getY(), entity.getZ());
      boolean flag = IMinecraft.mc.level.clip(new ClipContext(eye, feet, net.minecraft.world.level.ClipContext.Block.COLLIDER, Fluid.NONE, IMinecraft.mc.player)).getType() == Type.MISS;
      Vec3 head = new Vec3(entity.getX(), entity.getY() + entity.getEyeHeight(), entity.getZ());
      boolean flag2 = IMinecraft.mc.level.clip(new ClipContext(eye, head, net.minecraft.world.level.ClipContext.Block.COLLIDER, Fluid.NONE, IMinecraft.mc.player)).getType() == Type.MISS;
      return flag || flag2;
   }

   public static boolean isValidSafe() {
      if (IMinecraft.mc.player.isUnderWater()) {
         return true;
      }

      boolean flag = false;
      int minY = (int)IMinecraft.mc.player.getBoundingBox().minY;

      for (int i = Mth.floor(IMinecraft.mc.player.getBoundingBox().minX); i < Mth.floor(IMinecraft.mc.player.getBoundingBox().maxX) + 1; i++) {
         for (int j = Mth.floor(IMinecraft.mc.player.getBoundingBox().minZ); j < Mth.floor(IMinecraft.mc.player.getBoundingBox().maxZ) + 1; j++) {
            BlockPos pos = new BlockPos(i, minY, j);
            BlockState blockState = IMinecraft.mc.level.getBlockState(pos);
            Block block = blockState.getBlock();
            if (block != Blocks.AIR) {
               if (!(block instanceof LiquidBlock)) {
                  return false;
               }

               flag = true;
            }
         }
      }

      return flag;
   }

   static {
      setValues(null);
   }

   public static void setValues(int[] values2) {
      values = values2;
   }
}
