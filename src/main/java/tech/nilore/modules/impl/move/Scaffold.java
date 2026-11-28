package tech.nilore.modules.impl.move;

import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClick;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventStrafe;
import tech.nilore.events.impl.EventUpdateFoV;
import tech.nilore.events.impl.EventUpdateHeldItem;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.render.Render3DUtils;
import tech.nilore.utils.FallingPlayer;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.PlayerUtils;
import tech.nilore.utils.RayTraceUtils;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.network.ServerPacketManager;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.scaffold.BlockData;
import tech.nilore.utils.scaffold.ScaffoldMovementUtils;
import tech.nilore.utils.scaffold.ScaffoldPacketOrder;
import tech.nilore.utils.scaffold.ScaffoldRotationUtils;
import tech.nilore.utils.scaffold.SlotData;
import tech.nilore.utils.scaffold.SlotUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.FungusBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
   name = "Scaffold",
   description = "Auto scaffold",
   category = Category.MOVEMENT
)
public class Scaffold extends Module {
   private static final int MARK_SIDE_COLOR = 0x46FFFFFF;
   private static final int MARK_LINE_COLOR = 0x96FFFFFF;

   public final ModeValue mode = ValueBuilder.create(this, "Mode")
      .setModes("Telly", "Snap", "Normal")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   public final FloatValue placeTick = ValueBuilder.create(this, "PlaceTick")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(5.0F)
      .setVisibility(() -> this.mode.isCurrentMode("Telly"))
      .build()
      .getFloatValue();
   public final FloatValue rotTick = ValueBuilder.create(this, "RotationTick")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(5.0F)
      .build()
      .getFloatValue();
   public final FloatValue rotationSpeed = ValueBuilder.create(this, "Rotation Speed")
      .setDefaultFloatValue(180.0F)
      .setFloatStep(5.0F)
      .setMinFloatValue(5.0F)
      .setMaxFloatValue(360.0F)
      .build()
      .getFloatValue();
   public final BooleanValue spoofItem = ValueBuilder.create(this, "Spoof Item").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue noSwing = ValueBuilder.create(this, "No Swing").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue eagle = ValueBuilder.create(this, "Eagle").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue godBridge = ValueBuilder.create(this, "GodBridge")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.mode.isCurrentMode("Normal"))
      .build()
      .getBooleanValue();
   public final BooleanValue smoothed = ValueBuilder.create(this, "Heypixel UpTelly")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> this.mode.isCurrentMode("Telly"))
      .build()
      .getBooleanValue();
   public final BooleanValue randomSlow = ValueBuilder.create(this, "SlowUpTelly").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue snap = ValueBuilder.create(this, "Snap")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.mode.isCurrentMode("Telly"))
      .build()
      .getBooleanValue();
   public final BooleanValue noUpTelly = ValueBuilder.create(this, "No Uptelly")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> this.mode.isCurrentMode("Telly"))
      .build()
      .getBooleanValue();
   public final BooleanValue safeMode = ValueBuilder.create(this, "Safe Mode")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.mode.isCurrentMode("Telly") && this.smoothed.getCurrentValue())
      .build()
      .getBooleanValue();
   public final BooleanValue testOnGround = ValueBuilder.create(this, "Test OnGround")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.mode.isCurrentMode("Telly") && this.smoothed.getCurrentValue() && this.safeMode.getCurrentValue())
      .build()
      .getBooleanValue();
   public final ModeValue blockSlotMode = ValueBuilder.create(this, "Block Slot Mode")
      .setModes("Farthest", "Most Blocks")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   public final ModeValue jumpMode = ValueBuilder.create(this, "Jump Mode")
      .setModes("Parkour", "Normal", "None")
      .setDefaultModeIndex(1)
      .setVisibility(() -> this.mode.isCurrentMode("Telly"))
      .build()
      .getModeValue();
   public final FloatValue safeDistance = ValueBuilder.create(this, "Clutch Safe Distance")
      .setDefaultFloatValue(4.5F)
      .setFloatStep(0.25F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(5.0F)
      .build()
      .getFloatValue();
   public final FloatValue tellyEagleTick = ValueBuilder.create(this, "EagleTick")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(5.0F)
      .build()
      .getFloatValue();
   public final FloatValue keepEagleSneakTick = ValueBuilder.create(this, "KeepEagleTick")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(5.0F)
      .build()
      .getFloatValue();
   public final BooleanValue dbgV = ValueBuilder.create(this, "Debug").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue keepFoV = ValueBuilder.create(this, "Keep FoV").setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue fovValue = ValueBuilder.create(this, "Fov")
      .setDefaultFloatValue(1.1F)
      .setFloatStep(0.05F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(2.1F)
      .setVisibility(() -> this.keepFoV.getCurrentValue())
      .build()
      .getFloatValue();
   public final BooleanValue mark = ValueBuilder.create(this, "Mark").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue bps = ValueBuilder.create(this, "BPS")
      .setDefaultFloatValue(10.0F)
      .setFloatStep(0.1F)
      .setMinFloatValue(2.0F)
      .setMaxFloatValue(10.0F)
      .build()
      .getFloatValue();

   public static final List<Block> invalidBlocks = Arrays.asList(
      Blocks.ENCHANTING_TABLE,
      Blocks.OAK_SIGN,
      Blocks.CHEST,
      Blocks.ENDER_CHEST,
      Blocks.TRAPPED_CHEST,
      Blocks.ANVIL,
      Blocks.SAND,
      Blocks.COBWEB,
      Blocks.TORCH,
      Blocks.CRAFTING_TABLE,
      Blocks.FURNACE,
      Blocks.WATER_CAULDRON,
      Blocks.DISPENSER,
      Blocks.STONE_PRESSURE_PLATE,
      Blocks.BAMBOO_PRESSURE_PLATE,
      Blocks.NOTE_BLOCK,
      Blocks.DROPPER,
      Blocks.TNT,
      Blocks.REDSTONE_TORCH,
      Blocks.DAYLIGHT_DETECTOR,
      Blocks.OAK_SIGN,
      Blocks.BIRCH_SIGN,
      Blocks.SPRUCE_SIGN,
      Blocks.JUNGLE_SIGN,
      Blocks.ACACIA_SIGN,
      Blocks.DARK_OAK_SIGN,
      Blocks.MANGROVE_SIGN,
      Blocks.CHERRY_SIGN,
      Blocks.BAMBOO_SIGN,
      Blocks.CRIMSON_SIGN,
      Blocks.WARPED_SIGN,
      Blocks.OAK_HANGING_SIGN,
      Blocks.BIRCH_HANGING_SIGN,
      Blocks.SPRUCE_HANGING_SIGN,
      Blocks.JUNGLE_HANGING_SIGN,
      Blocks.ACACIA_HANGING_SIGN,
      Blocks.DARK_OAK_HANGING_SIGN,
      Blocks.MANGROVE_HANGING_SIGN,
      Blocks.CHERRY_HANGING_SIGN,
      Blocks.BAMBOO_HANGING_SIGN,
      Blocks.CRIMSON_HANGING_SIGN,
      Blocks.WARPED_HANGING_SIGN
   );

   public static final List<Block> blacklistedBlocks = Arrays.asList(
      Blocks.AIR,
      Blocks.WATER,
      Blocks.LAVA,
      Blocks.ENCHANTING_TABLE,
      Blocks.GLASS_PANE,
      Blocks.IRON_BARS,
      Blocks.SNOW,
      Blocks.COAL_ORE,
      Blocks.DIAMOND_ORE,
      Blocks.EMERALD_ORE,
      Blocks.CHEST,
      Blocks.TRAPPED_CHEST,
      Blocks.TORCH,
      Blocks.ANVIL,
      Blocks.NOTE_BLOCK,
      Blocks.JUKEBOX,
      Blocks.TNT,
      Blocks.GOLD_ORE,
      Blocks.IRON_ORE,
      Blocks.LAPIS_ORE,
      Blocks.STONE_PRESSURE_PLATE,
      Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE,
      Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE,
      Blocks.STONE_BUTTON,
      Blocks.LEVER,
      Blocks.TALL_GRASS,
      Blocks.TRIPWIRE,
      Blocks.TRIPWIRE_HOOK,
      Blocks.RAIL,
      Blocks.CORNFLOWER,
      Blocks.RED_MUSHROOM,
      Blocks.BROWN_MUSHROOM,
      Blocks.VINE,
      Blocks.SUNFLOWER,
      Blocks.LADDER,
      Blocks.FURNACE,
      Blocks.SAND,
      Blocks.CACTUS,
      Blocks.DISPENSER,
      Blocks.DROPPER,
      Blocks.CRAFTING_TABLE,
      Blocks.COBWEB,
      Blocks.PUMPKIN,
      Blocks.COBBLESTONE_WALL,
      Blocks.OAK_FENCE,
      Blocks.REDSTONE_TORCH,
      Blocks.FLOWER_POT
   );

   public Vector2f rots = new Vector2f();
   public Vector2f lastRots = new Vector2f();
   public Vector2f correctRotation = new Vector2f();

   private SlotData slot;
   private SlotData blockSlot;
   private boolean canPlace;
   private BlockData blockData;
   private BlockData lastBlockData;
   private int rotateCount = 0;
   private boolean holdingInput = false;
   private double posY;
   private BlockPos lastPlacePosition = null;
   private int tellyJumpTicks;
   private boolean waitingForEagleSneak;
   private Rotation lastRotation;
   private Rotation rot;
   private double boxExpand = 0.15;
   int oldSlot;
   int placeCount = 0;
   int ups = 0;

   private boolean hasRotation = false;
   private float serverYaw;
   private float serverPitch;
   private float cleanYaw;
   private float cleanPitch;
   private boolean serverRotationReady;
   private int onGroundTicks;
   private int offGroundTicks;
   private double lastPitchDiff = Double.MIN_VALUE;
   private double lastPlacePitchDiff = Double.MIN_VALUE;
   private String jumpDelayField = "noJumpDelay";

   public Scaffold() {
      super("Scaffold", "自动打撸", Category.MOVEMENT);
   }

   public static boolean isValidStack(ItemStack stack) {
      if (stack == null || !(stack.getItem() instanceof BlockItem) || stack.getCount() <= 1) {
         return false;
      } else if (!InventoryUtils.isItemValid(stack)) {
         return false;
      } else {
         String string = stack.getDisplayName().getString();
         if (string.contains("Click") || string.contains("点击")) {
            return false;
         } else {
            Block block = ((BlockItem)stack.getItem()).getBlock();
            if (block instanceof FlowerBlock) {
               return false;
            } else if (block instanceof BushBlock) {
               return false;
            } else if (block instanceof FungusBlock) {
               return false;
            } else if (block instanceof CropBlock) {
               return false;
            } else {
               return block instanceof SlabBlock ? false : !blacklistedBlocks.contains(block);
            }
         }
      }
   }

   public static Vec3 getFaceCenter(BlockPos pos, Direction direction) {
      return new Vec3(
         pos.getX() + 0.5 + direction.getStepX() * 0.5,
         pos.getY() + 0.5 + direction.getStepY() * 0.5,
         pos.getZ() + 0.5 + direction.getStepZ() * 0.5
      );
   }

   public static Vec3 getHitVec(BlockPos pos, Direction direction) {
      return getFaceCenter(pos, direction);
   }

   public static Vec3 getVec3(BlockPos pos, Direction face) {
      double x = pos.getX() + 0.5;
      double y = pos.getY() + 0.5;
      double z = pos.getZ() + 0.5;
      if (face != Direction.UP && face != Direction.DOWN) {
         y += ScaffoldRotationUtils.getRandomInRange(0.3, -0.3);
      } else {
         x += ScaffoldRotationUtils.getRandomInRange(0.3, -0.3);
         z += ScaffoldRotationUtils.getRandomInRange(0.3, -0.3);
      }

      if (face == Direction.WEST || face == Direction.EAST) {
         z += ScaffoldRotationUtils.getRandomInRange(0.3, -0.3);
      }

      if (face == Direction.SOUTH || face == Direction.NORTH) {
         x += ScaffoldRotationUtils.getRandomInRange(0.3, -0.3);
      }

      return new Vec3(x, y, z);
   }

   public static double getSpeed() {
      if (mc.player == null) {
         return 0.0;
      }

      Vec3 delta = mc.player.getDeltaMovement();
      return Math.sqrt(delta.x * delta.x + delta.z * delta.z);
   }

   @Override
   public void onEnable() {
      this.placeCount = 0;
      this.ups = 0;
      if (mc.player != null) {
         this.boxExpand = ScaffoldRotationUtils.nextDouble(0.1, 0.2);
         this.lastRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
         this.slot = new SlotData(mc.player.getInventory().getSelectedSlot(), InteractionHand.MAIN_HAND);
         this.oldSlot = mc.player.getInventory().getSelectedSlot();
         this.blockSlot = null;
         this.blockData = null;
         this.canPlace = true;
         this.lastPlacePosition = null;
         this.tellyJumpTicks = 0;
         this.waitingForEagleSneak = false;
         this.rot = null;
         this.hasRotation = false;
         this.rots = new Vector2f(mc.player.getYRot(), mc.player.getXRot());
         this.lastRots.set(this.rots.getX(), this.rots.getY());
         this.correctRotation.set(this.rots.getX(), this.rots.getY());
         this.serverYaw = mc.player.getYRot();
         this.serverPitch = mc.player.getXRot();
         this.serverRotationReady = true;
         this.onGroundTicks = 0;
         this.offGroundTicks = 0;
         this.lastPitchDiff = Double.MIN_VALUE;
         this.lastPlacePitchDiff = Double.MIN_VALUE;
         ScaffoldMovementUtils.reset();
      }

      ScaffoldPacketOrder.resetAllState();
      super.onEnable();
   }

   @Override
   public void onDisable() {
      if (mc.player != null) {
         if (this.slot != null) {
            mc.player.getInventory().setSelectedSlot(this.slot.slot());
         }
         mc.player.getInventory().setSelectedSlot(this.oldSlot);
         mc.options.keyShift.setDown(false);
         ScaffoldMovementUtils.resetMove();
         ScaffoldMovementUtils.reset();
      }

      ScaffoldPacketOrder.resetAllState();
      this.hasRotation = false;
      this.rots = null;
      this.serverRotationReady = false;
      super.onDisable();
   }

   @EventTarget
   public void onFoV(EventUpdateFoV event) {
      if (this.keepFoV.getCurrentValue() && MoveUtils.isMoving()) {
         event.setFov(this.fovValue.getCurrentValue() + PlayerUtils.getMoveSpeedEffectAmplifier() * 0.13F);
      }
   }

   @EventTarget
   public void onRender3D(EventRender event) {
      if (this.lastPlacePosition != null && this.mark.getCurrentValue()) {
         PoseStack stack = event.getPMatrixStack();
         stack.pushPose();
         Vec3 cameraPos = RenderUtils.getCameraPos();
         AABB box = new AABB(this.lastPlacePosition).move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
         Render3DUtils.filledBox(stack, box, argbRed(MARK_SIDE_COLOR), argbGreen(MARK_SIDE_COLOR), argbBlue(MARK_SIDE_COLOR), argbAlpha(MARK_SIDE_COLOR));
         Render3DUtils.outlinedBox(stack, box, argbRed(MARK_LINE_COLOR), argbGreen(MARK_LINE_COLOR), argbBlue(MARK_LINE_COLOR), argbAlpha(MARK_LINE_COLOR));
         stack.popPose();
      }
   }

   private static float argbAlpha(int argb) {
      return (argb >> 24 & 0xFF) / 255.0F;
   }

   private static float argbRed(int argb) {
      return (argb >> 16 & 0xFF) / 255.0F;
   }

   private static float argbGreen(int argb) {
      return (argb >> 8 & 0xFF) / 255.0F;
   }

   private static float argbBlue(int argb) {
      return (argb & 0xFF) / 255.0F;
   }

   @EventTarget
   public void onHeldItem(EventUpdateHeldItem event) {
      if (this.spoofItem.getCurrentValue() && event.getHand() == InteractionHand.MAIN_HAND && mc.player != null) {
         event.setItem(mc.player.getInventory().getItem(this.oldSlot));
      }
   }

   @EventTarget
   public void onStrafe(EventStrafe event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      this.setSuffix(this.mode.getCurrentMode());
      if (this.blockSlot != null && !this.blockSlot.check()) {
         if (this.onGroundTicks > 0
            && !mc.options.keyJump.isDown()
            && MoveUtils.isMoving()
            && this.mode.isCurrentMode("Telly")) {
            String var2 = this.jumpMode.getCurrentMode();
            switch (var2) {
               case "None":
               default:
                  break;
               case "Normal":
                  mc.player.jumpFromGround();
                  this.spoofJumpInput();
                  break;
               case "Parkour":
                  double yaw = Math.toRadians(mc.player.getYRot());
                  double forwardX = -Math.sin(yaw);
                  double forwardZ = Math.cos(yaw);
                  BlockPos frontPos1 = new BlockPos(
                     (int)(mc.player.getX() + forwardX), (int)(mc.player.getY() - 0.1), (int)(mc.player.getZ() + forwardZ)
                  );
                  BlockPos frontPos2 = new BlockPos(
                     (int)(mc.player.getX() + forwardX * 2.0),
                     (int)(mc.player.getY() - 0.1),
                     (int)(mc.player.getZ() + forwardZ * 2.0)
                  );
                  if (mc.level.getBlockState(frontPos1).getBlock() instanceof AirBlock
                     || mc.level.getBlockState(frontPos2).getBlock() instanceof AirBlock) {
                     mc.player.jumpFromGround();
                     this.spoofJumpInput();
                  }
            }

            if (this.eagle.getCurrentValue() && this.mode.isCurrentMode("Telly")) {
               this.waitingForEagleSneak = true;
               this.tellyJumpTicks = 0;
            }
         }
      }
   }

   private void applyJumpDelay(int ticks) {
      if (this.jumpDelayField == null || mc.player == null) {
         return;
      }

      try {
         Access.set(mc.player, this.jumpDelayField, ticks);
      } catch (RuntimeException e) {
         this.jumpDelayField = "noJumpDelay".equals(this.jumpDelayField) ? "jumpingCooldown" : null;
      }
   }

   private void spoofJumpInput() {
      if (mc.player != null) {
         Input current = mc.player.input.keyPresses;
         mc.player.input.keyPresses = new Input(
            current.forward(), current.backward(), current.left(), current.right(), true, current.shift(), current.sprint()
         );
      }
   }

   @EventTarget
   public void onMovementInput(EventMoveInput event) {
      if (mc.player == null) {
         return;
      }

      if (this.mode.isCurrentMode("Telly") && this.eagle.getCurrentValue()) {
         event.setSneak(this.placeCount % 4 == 0);
      }

   }

   @EventTarget(4)
   public void onMoveInput(EventMoveInput e) {
      double limit = this.bps.getCurrentValue();
      if (limit >= 10.0) {
         return;
      }

      if (getSpeed() > limit / 20.0) {
         e.setForward(0.0F);
         e.setStrafe(0.0F);
      }
   }

   private Rotation getBRot(boolean forceRotation) {
      Rotation rotation = this.blockData != null
         ? ScaffoldRotationUtils.getClosestToBlockFace(
            this.blockData.pos(), this.blockData.facing(), this.getServerRotation().getYaw(), this.getServerRotation().getPitch()
         )
         : null;
      if (rotation == null) {
         if (ScaffoldRotationUtils.normalizeYawDiff(mc.player.getYRot() + 100.0F, this.getServerRotation().getYaw())
            < ScaffoldRotationUtils.normalizeYawDiff(mc.player.getYRot() - 100.0F, this.getServerRotation().getYaw())) {
            rotation = new Rotation(mc.player.getYRot() + 100.0F, this.getServerRotation().getPitch());
         } else {
            rotation = new Rotation(mc.player.getYRot() - 100.0F, this.getServerRotation().getPitch());
         }
      }

      if (this.holdingInput || ScaffoldMovementUtils.cancelMove) {
         return this.blockData == null
            ? rotation
            : ScaffoldRotationUtils.getClosestToBlockFace(
               this.blockData.pos(), this.blockData.facing(), this.getServerRotation().getYaw(), this.getServerRotation().getPitch()
            );
      } else {
         double diff = ScaffoldRotationUtils.yawDiffDirectly(rotation.getYaw(), this.getServerRotation().getYaw());
         if (this.mode.isCurrentMode("Telly")) {
            if (mc.options.keyJump.isDown() && this.noUpTelly.getCurrentValue()) {
               return rotation;
            }

            if (mc.options.keyJump.isDown() && this.randomSlow.getCurrentValue()) {
               this.ups++;
               if (this.ups % 2 == 0) {
                  return rotation;
               }
            }

            if (!this.smoothed.getCurrentValue()
               || this.offGroundTicks >= this.rotTick.getCurrentValue() && !this.safeMode.getCurrentValue()) {
               if (this.snap.getCurrentValue() && mc.options.keyJump.isDown()) {
                  if (this.lastBlockData == null || this.offGroundTicks < this.rotTick.getCurrentValue()) {
                     return new Rotation(mc.player.getYRot(), 85.0F + (float)Math.random());
                  }
               } else if (this.offGroundTicks < this.rotTick.getCurrentValue()) {
                  return new Rotation(mc.player.getYRot(), 85.0F + (float)Math.random());
               }
            } else if (this.onGroundTicks > 0) {
               if (!this.safeMode.getCurrentValue()
                  || this.testOnGround.getCurrentValue() && !mc.options.keyJump.isDown()) {
                  return new Rotation(mc.player.getYRot(), 75.5F);
               }

               switch (this.onGroundTicks) {
                  case 1:
                     if (!forceRotation) {
                        rotation.setYaw(
                           this.getServerRotation().getYaw() + ScaffoldRotationUtils.smooth((float)diff, (float)(diff / 2.0))
                        );
                        rotation.setPitch(75.5F);
                     } else if (this.blockData != null) {
                        rotation = ScaffoldRotationUtils.getClosestToBlockFace(
                           this.blockData.pos(), this.blockData.facing(), mc.player.getYRot(), this.getServerRotation().getPitch()
                        );
                     }

                     this.applyJumpDelay(2);
                     break;
                  case 2:
                     return new Rotation(mc.player.getYRot(), 75.5F);
               }
            } else {
               float smooth = switch (this.offGroundTicks) {
                  case 1 -> 80.0F;
                  default -> 50.0F;
               };
               smooth -= ScaffoldRotationUtils.generateRandomFloat(0.001F, 0.005F);
               rotation.setYaw(this.getServerRotation().getYaw() + ScaffoldRotationUtils.smooth((float)diff, smooth));
            }
         }

         if (this.lastRotation != null
            && this.blockData != null
            && RayTraceUtils.didHitBlockFace(
               mc.player, this.lastRotation.getYaw(), this.lastRotation.getPitch(), this.blockData.pos(), this.blockData.facing(), true
            )) {
            return this.lastRotation;
         } else if (this.blockData != null
            && this.offGroundTicks >= this.rotTick.getCurrentValue()
            && !RayTraceUtils.didHitBlockFace(mc.player, rotation.getYaw(), rotation.getPitch(), this.blockData.pos(), this.blockData.facing(), true)
            && this.offGroundTicks >= this.rotTick.getCurrentValue()) {
            this.lastRotation.setYaw(this.lastRotation.getYaw() + (float)Math.random());
            return this.lastRotation;
         } else {
            this.lastRotation = rotation;
            return rotation;
         }
      }
   }

   private void place() {
      if (this.blockData != null && !ScaffoldPacketOrder.blinking) {
         if (!this.hasRotation) {
            return;
         }

         if (this.blockSlot == null) {
            return;
         }

         if (mc.gameMode == null) {
            return;
         }

         if (!this.canPlace) {
            return;
         }

         BlockHitResult block = RayTraceUtils.getFacedBlock(this.rots.getX(), this.rots.getY());
         if (!RayTraceUtils.didHitBlockFace(
            mc.player, this.rots.getX(), this.rots.getY(), this.blockData.pos(), this.blockData.facing(), true
         )) {
            return;
         }

         if (this.blockSlot.hand() == InteractionHand.MAIN_HAND) {
            mc.player.getInventory().setSelectedSlot(this.blockSlot.slot());
         }

         if (true && this.lastPitchDiff > 2.0) {
            double xDiff = Math.abs(this.lastPitchDiff - this.lastPlacePitchDiff);
            if (xDiff < 1.0E-4) {
               return;
            }
         }

         InteractionResult result = block == null
            ? InteractionResult.FAIL
            : mc.gameMode.useItemOn(mc.player, this.blockSlot.hand(), block);
         ScaffoldPacketOrder.rightClicking = true;
         if (result == InteractionResult.SUCCESS) {
            this.placeCount++;
            this.lastPlacePosition = this.blockData.pos().relative(this.blockData.facing());
            if (this.lastPitchDiff > 0.0) {
               this.lastPlacePitchDiff = this.lastPitchDiff;
            }

            if (this.noSwing.getCurrentValue()) {
               PacketUtils.sendPacket(new ServerboundSwingPacket(this.blockSlot.hand()));
            } else {
               mc.player.swing(this.blockSlot.hand());
            }
         }
      }
   }

   @EventTarget
   public void onPlace(EventClick event) {
      if (this.blockData != null && this.canPlace && this.hasRotation) {
         event.setCancelled(true);
      }
   }

   @EventTarget(4)
   public void onRotationApplied(EventRunTicks event) {
      if (event.getType() != EventType.PRE || mc.player == null || mc.level == null || mc.screen != null) {
         return;
      }

      if (!this.hasRotation || this.rots == null) {
         return;
      }

      this.lastPitchDiff = Math.abs(this.rots.getY() - this.serverPitch);
      this.rotationAbuse(30.0F, this.rots.getX());

      this.place();
      this.serverYaw = this.cleanYaw;
      this.serverPitch = this.cleanPitch;
   }

   @EventTarget(4)
   public void onPostTick(EventRunTicks event) {
      if (event.getType() == EventType.POST && mc.player != null) {
         if (!mc.player.onGround()) {
            this.offGroundTicks++;
            this.onGroundTicks = 0;
         } else {
            this.offGroundTicks = 0;
            this.onGroundTicks++;
         }

         if (false && ServerPacketManager.deSyncTick > 16) {
            ServerPacketManager.releaseTick(true);
         }
      }
   }

   private Rotation getServerRotation() {
      return new Rotation(this.serverYaw, this.serverPitch);
   }

   private Rotation limitRotation(Rotation from, Rotation to) {
      if (to == null) {
         return null;
      }

      if (from == null) {
         return to;
      }

      float speed = this.rotationSpeed.getCurrentValue();
      if (!(speed > 0.0F)) {
         return to;
      }

      float yaw = Rotation.updateRotation(from.getYaw(), to.getYaw(), speed);
      float pitch = Mth.clamp(Rotation.updateRotation(from.getPitch(), to.getPitch(), speed), -90.0F, 90.0F);
      if (Math.abs(Mth.wrapDegrees(to.getYaw() - yaw)) < 1.0E-3F && Math.abs(to.getPitch() - pitch) < 1.0E-3F) {
         yaw = to.getYaw();
         pitch = to.getPitch();
      }

      Rotation limited = new Rotation(yaw, pitch);
      limited.distanceSq = to.distanceSq;
      return limited;
   }

   @EventTarget(3)
   public void onRotation(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      this.hasRotation = false;
      this.rots = null;
      if (mc.player == null || mc.level == null || mc.screen != null) {
         return;
      }

      if (!this.serverRotationReady) {
         this.serverYaw = mc.player.getYRot();
         this.serverPitch = mc.player.getXRot();
         this.serverRotationReady = true;
         if (this.lastRotation == null) {
            this.lastRotation = new Rotation(this.serverYaw, this.serverPitch);
         }
      }

      RayTraceUtils.updateEyePos();
      ScaffoldMovementUtils.resetMove();
      this.blockSlot = null;
      if (SlotUtils.isFullBlock(mc.player.getOffhandItem()) && this.isValid(mc.player.getOffhandItem().getItem())) {
         this.blockSlot = new SlotData(SlotUtils.OFFHAND_INVENTORY, InteractionHand.OFF_HAND);
      }

      if (this.blockSlot == null
         && !this.blockSlotMode.isCurrentMode("Most Blocks")
         && SlotUtils.isFullBlock(mc.player.getMainHandItem())
         && this.isValid(mc.player.getMainHandItem().getItem())) {
         this.blockSlot = new SlotData(mc.player.getInventory().getSelectedSlot(), InteractionHand.MAIN_HAND);
      }

      if (this.blockSlot == null) {
         int hotbarSlot = this.getHotbarBlockSlot();
         if (hotbarSlot != -1) {
            this.blockSlot = new SlotData(hotbarSlot, InteractionHand.MAIN_HAND);
         }
      }

      if (this.blockSlot != null && !this.blockSlot.check()) {
         if (this.accepted(this.rotationPriority())) {
            if (mc.player.onGround()) {
               this.posY = Math.floor(mc.player.getY() - 1.0);
            }

            if (mc.options.keyJump.isDown()) {
               this.posY = mc.player.blockPosition().getY() - 1;
            }

            BlockData possible = RayTraceUtils.isIgnoredBlock(
               mc.level.getBlockState(new BlockPos(
                  (int)Math.floor(mc.player.getX()),
                  (int)Math.floor(mc.player.getY()),
                  (int)Math.floor(mc.player.getZ())
               ))
            )
               ? this.getBlockData(new BlockPos((int)Math.floor(mc.player.getX()), (int)this.posY, (int)Math.floor(mc.player.getZ())))
               : null;
            if (possible != null) {
               this.blockData = possible;
            }

            this.lastBlockData = possible;
            if (this.mode.isCurrentMode("Normal")) {
               this.canPlace = true;
            } else if (this.mode.isCurrentMode("Snap")) {
               this.canPlace = this.doesNotContainBlock(1);
            } else {
               this.canPlace = this.offGroundTicks >= this.placeTick.getCurrentValue();
               if (this.safeMode.getCurrentValue() && this.testOnGround.getCurrentValue()
                  && !this.canPlace && mc.options.keyJump.isDown()) {
                  this.canPlace = this.onGroundTicks == 1;
               }
            }

            if (this.blockSlot.hand() == InteractionHand.MAIN_HAND) {
               mc.player.getInventory().setSelectedSlot(this.blockSlot.slot());
            }

            FallingPlayer fallingPlayer = new FallingPlayer(mc.player);
            boolean reachable = true;
            fallingPlayer.calculate(1);
            Vec3 nextEyePos = fallingPlayer.getEyePos();
            fallingPlayer.calculate(1);
            BlockData placement = this.getBlockData(
               new BlockPos((int)Math.floor(mc.player.getX()), mc.player.blockPosition().getY() - 1, (int)Math.floor(mc.player.getZ()))
            );
            boolean forceRotation = false;
            if (placement != null) {
               if (this.safeMode.getCurrentValue() && this.testOnGround.getCurrentValue()
                  && this.onGroundTicks == 1 && mc.options.keyJump.isDown()) {
                  forceRotation = true;
               }

               double distance = nextEyePos.distanceTo(Vec3.atCenterOf(placement.pos()));
               if (distance >= this.safeDistance.getCurrentValue() || placement.pos().getY() > fallingPlayer.y) {
                  this.canPlace = true;
                  reachable = false;
                  this.blockData = this.lastBlockData = placement;
               }
            }

            if (this.blockData != null) {
               AABB box = new AABB(this.blockData.pos())
                  .setMinY(this.blockData.pos().getY() - 1)
                  .setMaxY(this.blockData.pos().getY() + 1);
               if (this.blockData.pos().getY() > fallingPlayer.y && !box.contains(mc.player.position())) {
                  this.canPlace = true;
                  reachable = false;
                  this.posY = mc.player.blockPosition().getY() - 1;
                  this.blockData = this.lastBlockData = this.getBlockData(
                     new BlockPos((int)Math.floor(mc.player.getX()), (int)Math.floor(this.posY), (int)Math.floor(mc.player.getZ()))
                  );
               }
            }

            if (!reachable && this.rotateCount < 8) {
               if (this.dbgV.getCurrentValue() && this.rotateCount == 1) {
                  tech.nilore.utils.ChatUtils.addChatMessage("working");
               }

               this.holdingInput = true;
               ScaffoldMovementUtils.cancelMove();
               ScaffoldMovementUtils.requestInputHold();
               ScaffoldMovementUtils.apply();
               this.rotateCount++;
            } else {
               this.holdingInput = false;
               this.rotateCount = 0;
            }

            if (this.blockData == null) {
               this.holdingInput = false;
               this.rotateCount = 0;
               ScaffoldMovementUtils.resetMove();
               return;
            }

            Rotation targetRotation = this.getBRot(forceRotation);
            if (targetRotation == null) {
               this.holdingInput = false;
               this.rotateCount = 0;
               ScaffoldMovementUtils.resetMove();
               return;
            }

            Rotation limited = this.limitRotation(this.getServerRotation(), targetRotation);
            float cleanYaw = limited.getYaw();
            float cleanPitch = limited.getPitch();
            this.cleanYaw = cleanYaw;
            this.cleanPitch = cleanPitch;

            Rotation committed = new Rotation(cleanYaw, cleanPitch);
            if (limited.getAngleTo(targetRotation) <= 1.0E-3) {
               committed.setPitch(committed.getPitch() - ScaffoldRotationUtils.generateRandomFloat(0.001F, 0.003F));
               committed.setYaw(committed.getYaw() - ScaffoldRotationUtils.generateRandomFloat(1.0E-4F, 3.0E-4F));

               do {
                  committed.setPitch(committed.getPitch() - ScaffoldRotationUtils.generateRandomFloat(0.001F, 0.003F));
               } while (committed.getPitch() > 90.0F);

               if (committed.getPitch() < -90.0F) {
                  committed.setPitch(-90.0F);
               }

               float sensitivity = ((Double)mc.options.sensitivity().get()).floatValue();
               committed.fixedSensitivity(sensitivity);
               if (this.blockData != null
                  && !RayTraceUtils.didHitBlockFace(committed, this.blockData.pos(), this.blockData.facing(), true)) {
                  Rotation quantized = new Rotation(cleanYaw, cleanPitch);
                  quantized.fixedSensitivity(sensitivity);
                  committed = RayTraceUtils.didHitBlockFace(quantized, this.blockData.pos(), this.blockData.facing(), true)
                     ? quantized
                     : new Rotation(cleanYaw, cleanPitch);
               }
            }

            this.rot = committed;
            if (this.blockData == null
               || !RayTraceUtils.didHitBlockFace(this.rot, this.blockData.pos(), this.blockData.facing(), true)) {
               this.holdingInput = false;
               this.rotateCount = 0;
               ScaffoldMovementUtils.resetMove();
            }

            this.rots = new Vector2f(this.rot.getYaw(), this.rot.getPitch());
            this.lastRots.set(this.rots.getX(), this.rots.getY());
            this.correctRotation.set(this.rot.getYaw(), this.rot.getPitch());
            this.hasRotation = true;
            if (this.blockData != null) {
               if (mc.player.isSpectator()) {
                  this.setEnabled(false);
               }

               if (!this.mode.isCurrentMode("Telly")) {
                  if (this.waitingForEagleSneak) {
                     this.tellyJumpTicks++;
                     if (this.tellyJumpTicks == this.tellyEagleTick.getCurrentValue() && !mc.options.keyShift.isDown()) {
                        mc.options.keyShift.setDown(true);
                     }

                     if (this.tellyJumpTicks == this.tellyEagleTick.getCurrentValue() + this.keepEagleSneakTick.getCurrentValue()) {
                        mc.options.keyShift.setDown(false);
                        this.waitingForEagleSneak = false;
                        this.tellyJumpTicks = 0;
                     }
                  }
               }
            }
         }
      }
   }

   public boolean doesNotContainBlock(int down) {
      BlockState state = mc.level.getBlockState(mc.player.blockPosition().offset(0, -down, 0));
      return RayTraceUtils.isIgnoredBlock(state);
   }

   public void getBlock(int switchSlot) {
      for (int i = 9; i < 41; i++) {
         if (mc.player.getInventory().getItem(i).isStackable() && mc.screen == null) {
            ItemStack is = mc.player.getInventory().getItem(i);
            if (is.getItem() instanceof BlockItem block && this.isValid(block)) {
               if (36 + switchSlot != i && mc.gameMode != null) {
                  mc.gameMode.handleInventoryMouseClick(
                     mc.player.inventoryMenu.containerId, i, switchSlot, net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player
                  );
               }
               break;
            }
         }
      }
   }

   public Rotation getRotation(Vec3 vec, Vec3 eyes) {
      return new Rotation(eyes, vec);
   }

   private boolean isValid(Item item) {
      return item instanceof BlockItem && !invalidBlocks.contains(((BlockItem)item).getBlock()) && SlotUtils.isGoodForBridging(item);
   }

   private int getHotbarBlockSlot() {
      if (this.blockSlotMode.isCurrentMode("Most Blocks")) {
         return this.getMostBlocksHotbarSlot();
      } else {
         int slot = -1;

         for (int i = 0; i <= 8; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (SlotUtils.isFullBlock(stack) && this.isValid(stack.getItem())) {
               slot = i;
            }
         }

         return slot;
      }
   }

   private int getMostBlocksHotbarSlot() {
      int selectedSlot = mc.player.getInventory().getSelectedSlot();
      int bestSlot = -1;
      int bestCount = -1;
      ItemStack selectedStack = mc.player.getInventory().getItem(selectedSlot);
      if (SlotUtils.isFullBlock(selectedStack) && this.isValid(selectedStack.getItem())) {
         bestSlot = selectedSlot;
         bestCount = selectedStack.getCount();
      }

      for (int i = 0; i <= 8; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (SlotUtils.isFullBlock(stack) && this.isValid(stack.getItem()) && stack.getCount() > bestCount) {
            bestSlot = i;
            bestCount = stack.getCount();
         }
      }

      return bestSlot;
   }

   private ItemStack getHeldBlockStack() {
      if (mc.player == null) {
         return ItemStack.EMPTY;
      } else {
         if (this.blockSlot != null) {
            ItemStack blockSlotStack;
            if (this.blockSlot.hand() == InteractionHand.OFF_HAND) {
               blockSlotStack = mc.player.getOffhandItem();
            } else {
               blockSlotStack = mc.player.getInventory().getItem(this.blockSlot.slot());
            }

            if (this.isDisplayBlock(blockSlotStack)) {
               return blockSlotStack;
            }
         }

         ItemStack main = mc.player.getMainHandItem();
         if (this.isDisplayBlock(main)) {
            return main;
         } else {
            ItemStack offhand = mc.player.getOffhandItem();
            if (this.isDisplayBlock(offhand)) {
               return offhand;
            } else {
               int hotbarSlot = this.getHotbarBlockSlot();
               return hotbarSlot != -1 ? mc.player.getInventory().getItem(hotbarSlot) : ItemStack.EMPTY;
            }
         }
      }
   }

   private boolean isDisplayBlock(ItemStack stack) {
      return stack != null && !stack.isEmpty() ? this.isValid(stack.getItem()) : false;
   }

   public int getBlockCountInventory() {
      int blockCount = 0;

      for (int i = 9; i < 41; i++) {
         if (mc.player == null) {
            return -1;
         }

         if (mc.player.getInventory().getItem(i).isStackable()) {
            ItemStack is = mc.player.getInventory().getItem(i);
            if (is.getItem() instanceof BlockItem block && this.isValid(block)) {
               blockCount += is.getCount();
            }
         }
      }

      return blockCount;
   }

   public int getBlockCountHotbar() {
      if (mc.player == null) {
         return 0;
      } else {
         int blockCount = 0;

         for (int i = 0; i <= 8; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && this.isValid(blockItem)) {
               blockCount += stack.getCount();
            }
         }

         ItemStack offhandStack = mc.player.getOffhandItem();
         if (!offhandStack.isEmpty() && offhandStack.getItem() instanceof BlockItem offhandBlock && this.isValid(offhandBlock)) {
            blockCount += offhandStack.getCount();
         }

         return blockCount;
      }
   }

   private BlockData getBlockData(BlockPos pos) {
      BlockData data;
      if (this.getPos(pos) == null) {
         BlockPos blockPos = this.getBlockPos();
         if (blockPos == null) {
            return null;
         }

         Direction direction = this.getPlaceSide(blockPos);
         if (direction == null) {
            return null;
         }

         data = new BlockData(blockPos, direction);
      } else {
         data = this.getPos(pos);
      }

      return RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(data.pos().relative(data.facing()))) ? data : null;
   }

   private Direction getPlaceSide(BlockPos blockPos) {
      List<BlockData> blockData = new ArrayList<>();
      BlockPos pos = new BlockPos(
         (int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ())
      );
      if (this.isAirBlock(blockPos.east()) && !blockPos.east().equals(pos)) {
         blockData.add(new BlockData(blockPos.east(), Direction.EAST));
      }

      if (this.isAirBlock(blockPos.north()) && !blockPos.north().equals(pos)) {
         blockData.add(new BlockData(blockPos.north(), Direction.NORTH));
      }

      if (this.isAirBlock(blockPos.south()) && !blockPos.south().equals(pos)) {
         blockData.add(new BlockData(blockPos.south(), Direction.SOUTH));
      }

      if (this.isAirBlock(blockPos.west()) && !blockPos.west().equals(pos)) {
         blockData.add(new BlockData(blockPos.west(), Direction.WEST));
      }

      if (blockData.isEmpty()) {
         return null;
      } else {
         blockData.sort(Comparator.comparingDouble(vec3 -> vec3.pos().distSqr(pos)));
         blockData.removeIf(blockData1 -> !RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(blockData1.pos().relative(blockData1.facing()))));
         return blockData.get(0).facing();
      }
   }

   private BlockPos getBlockPos() {
      BlockPos playerPos = new BlockPos(
         (int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ())
      );
      ArrayList<BlockPos> positions = new ArrayList<>();
      Map<BlockPos, Block> searchBlock = this.searchBlocks(5);

      for (Entry<BlockPos, Block> block : searchBlock.entrySet()) {
         if (this.isPosSolid(block.getKey())) {
            positions.add(block.getKey());
         }
      }

      positions.removeIf(pos -> pos.getY() >= playerPos.getY());
      if (positions.isEmpty()) {
         return null;
      } else {
         positions.sort(Comparator.comparingDouble(vec3 -> vec3.distSqr(playerPos)));
         return positions.get(0);
      }
   }

   public boolean isAirBlock(BlockPos blockPos) {
      return RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(blockPos));
   }

   public float distanceTo(Entity entity, BlockPos pos) {
      float f = (float)(entity.getX() - pos.getX());
      float g = (float)(entity.getY() - pos.getY());
      float h = (float)(entity.getZ() - pos.getZ());
      return Mth.sqrt(f * f + g * g + h * h);
   }

   public Block getBlock(BlockPos pos) {
      return mc.level.getBlockState(pos).getBlock();
   }

   public Map<BlockPos, Block> searchBlocks(int radius) {
      Map<BlockPos, Block> blocks = new HashMap<>();
      Player player = mc.player;
      if (player == null) {
         return blocks;
      } else {
         for (int x = radius; x >= -radius + 1; x--) {
            for (int y = radius; y >= -radius + 1; y--) {
               for (int z = radius; z >= -radius + 1; z--) {
                  BlockPos blockPos = new BlockPos(player.blockPosition().getX() + x, player.blockPosition().getY() + y, player.blockPosition().getZ() + z);
                  Block block = this.getBlock(blockPos);
                  if (block != null) {
                     blocks.put(blockPos, block);
                  }
               }
            }
         }

         return blocks;
      }
   }

   public BlockData getPos(BlockPos pos) {
      if (this.isPosSolid(pos.offset(-1, 0, 0))) {
         return new BlockData(pos.offset(-1, 0, 0), Direction.EAST);
      } else if (this.isPosSolid(pos.offset(1, 0, 0))) {
         return new BlockData(pos.offset(1, 0, 0), Direction.WEST);
      } else if (this.isPosSolid(pos.offset(0, 0, 1))) {
         return new BlockData(pos.offset(0, 0, 1), Direction.NORTH);
      } else if (this.isPosSolid(pos.offset(0, 0, -1))) {
         return new BlockData(pos.offset(0, 0, -1), Direction.SOUTH);
      } else {
         return this.isPosSolid(pos.offset(0, -1, 0)) ? new BlockData(pos.offset(0, -1, 0), Direction.UP) : null;
      }
   }

   public boolean isPosSolid(BlockPos pos) {
      Block block = mc.level.getBlockState(pos).getBlock();
      return !(block instanceof TrapDoorBlock) && !(block instanceof DoorBlock) && !(block instanceof FenceGateBlock)
         ? !Arrays.asList(
               Blocks.ANVIL,
               Blocks.AIR,
               Blocks.WATER,
               Blocks.FIRE,
               Blocks.LAVA,
               Blocks.SKELETON_SKULL,
               Blocks.OAK_SIGN,
               Blocks.TRAPPED_CHEST,
               Blocks.CHEST,
               Blocks.ENCHANTING_TABLE,
               Blocks.ENDER_CHEST,
               Blocks.CRAFTING_TABLE,
               Blocks.DAYLIGHT_DETECTOR,
               Blocks.COBWEB,
               Blocks.SHORT_GRASS,
               Blocks.FLOWER_POT,
               Blocks.CHORUS_FLOWER,
               Blocks.SUNFLOWER,
               Blocks.CORNFLOWER,
               Blocks.TORCHFLOWER,
               Blocks.OAK_BUTTON,
               Blocks.ACACIA_BUTTON,
               Blocks.BIRCH_BUTTON,
               Blocks.CRIMSON_BUTTON,
               Blocks.CHERRY_BUTTON,
               Blocks.DARK_OAK_BUTTON,
               Blocks.JUNGLE_BUTTON,
               Blocks.STONE_BUTTON,
               Blocks.WARPED_BUTTON,
               Blocks.SPRUCE_BUTTON,
               Blocks.NOTE_BLOCK,
               Blocks.PLAYER_HEAD
            )
            .contains(block)
            && !RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(pos))
         : false;
   }

   public void rotationAbuse(float step, float targetYaw) {
      double change = ScaffoldRotationUtils.yawDiffDirectly(this.getServerRotation().getYaw(), targetYaw);
      int times = (int)(Math.abs(change) / step);
      float currentYaw = this.getServerRotation().getYaw();

      for (int i = 0; i < times; i++) {
         float smooth = ScaffoldRotationUtils.smooth((float)change, step);
         currentYaw += smooth;
         this.rots.setX(currentYaw);
         if (mc.gameMode != null) {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
         }
         ScaffoldPacketOrder.rightClicking = true;
      }

      this.rots.setX(targetYaw);
   }

   private int rotationPriority() {
      return 5;
   }

   private boolean accepted(int priority) {
      return true;
   }

   @Override
   public String toString() {
      return "Scaffold(mode=" + this.mode.getCurrentMode() + ")";
   }
}
