package tech.nilore.modules.impl.move;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClick;
import tech.nilore.events.impl.EventKey;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventSlowdown;
import tech.nilore.events.impl.EventUpdateFoV;
import tech.nilore.events.impl.EventUpdateHeldItem;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.modules.impl.render.Render3DUtils;
import tech.nilore.modules.impl.render.watermark.NavenStyle;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.FallingPlayer;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.PlayerUtils;

import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.PlayerMoveSimulator;
import tech.nilore.utils.RayTraceUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.ItemScoreUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.utils.scaffold.InteractionStateFlags;
import tech.nilore.utils.network.ServerPacketManager;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.scaffold.BlockData;
import tech.nilore.utils.scaffold.BlockLookUtils;
import tech.nilore.utils.scaffold.FaceSolver;
import tech.nilore.utils.scaffold.ScaffoldRotationHelper;
import tech.nilore.utils.scaffold.ScaffoldRotationUtils;
import tech.nilore.utils.scaffold.SlotData;
import tech.nilore.utils.scaffold.SlotUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;

@ModuleInfo(
   name = "Scaffold",
   description = "Auto scaffold",
   category = Category.MOVEMENT
)
public class Scaffold extends Module {
   private static final int PRIORITY_SCAFFOLD = 5;
   private static final int MARK_SIDE_COLOR = 0x46FFFFFF;
   private static final int MARK_LINE_COLOR = 0x96FFFFFF;

   public final ModeValue mode = ValueBuilder.create(this, "Mode").setModes("Telly", "Snap", "Normal").setDefaultModeIndex(0).build().getModeValue();
   public final BooleanValue alwaysUpdateRot = ValueBuilder.create(this, "Always Update Rotation").setDefaultBooleanValue(false).build().getBooleanValue();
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
   public final BooleanValue spoofItem = ValueBuilder.create(this, "Spoof Item").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue noSwing = ValueBuilder.create(this, "No Swing").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue eagle = ValueBuilder.create(this, "Eagle").setDefaultBooleanValue(false).build().getBooleanValue();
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
   public final BooleanValue safeMode = ValueBuilder.create(this, "Safe Mode").setDefaultBooleanValue(false).setVisibility(this.smoothed::getCurrentValue).build().getBooleanValue();
   public final BooleanValue testOnGround = ValueBuilder.create(this, "Test OnGround").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue randomSlow = ValueBuilder.create(this, "SlowUpTelly")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.mode.isCurrentMode("Telly"))
      .build()
      .getBooleanValue();
   public final BooleanValue blockFly = ValueBuilder.create(this, "Block Fly").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue abuseRotation = ValueBuilder.create(this, "Abuse Rotation").setDefaultBooleanValue(false).build().getBooleanValue();
   public final ModeValue blockSlotMode = ValueBuilder.create(this, "Block Slot Mode").setModes("Farthest", "Most Blocks").setDefaultModeIndex(0).build().getModeValue();
   public final ModeValue jumpMode = ValueBuilder.create(this, "Jump Mode")
      .setModes("Parkour", "Normal", "None")
      .setDefaultModeIndex(0)
      .setVisibility(() -> this.mode.isCurrentMode("Telly"))
      .build()
      .getModeValue();
   public final FloatValue safeDistance = ValueBuilder.create(this, "Clutch Safe Distance")
      .setDefaultFloatValue(1.6F)
      .setFloatStep(0.1F)
      .setMinFloatValue(0.1F)
      .setMaxFloatValue(5.0F)
      .build()
      .getFloatValue();
   public final FloatValue tellyEagleTick = ValueBuilder.create(this, "EagleTick")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(10.0F)
      .setVisibility(this.eagle::getCurrentValue)
      .build()
      .getFloatValue();
   public final FloatValue keepEagleSneakTick = ValueBuilder.create(this, "KeepEagleTick")
      .setDefaultFloatValue(2.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(10.0F)
      .setVisibility(this.eagle::getCurrentValue)
      .build()
      .getFloatValue();
   public final BooleanValue dbgV = ValueBuilder.create(this, "Debug").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue keepFoV = ValueBuilder.create(this, "Keep FoV").setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue fovValue = ValueBuilder.create(this, "Fov")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(0.1F)
      .setMinFloatValue(0.5F)
      .setMaxFloatValue(1.5F)
      .setVisibility(this.keepFoV::getCurrentValue)
      .build()
      .getFloatValue();
   public final BooleanValue mark = ValueBuilder.create(this, "Mark").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue duplicateRotPlace = ValueBuilder.create(this, "DuplicateRotPlace").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue interactItem = ValueBuilder.create(this, "Interact Item Before Place").setDefaultBooleanValue(false).build().getBooleanValue();

   public static final List<Block> invalidBlocks = Arrays.asList(
      Blocks.AIR,
      Blocks.WATER,
      Blocks.LAVA,
      Blocks.FIRE,
      Blocks.COBWEB,
      Blocks.SHORT_GRASS,
      Blocks.TALL_GRASS,
      Blocks.FERN,
      Blocks.LARGE_FERN,
      Blocks.DEAD_BUSH,
      Blocks.SNOW,
      Blocks.CHEST,
      Blocks.TRAPPED_CHEST,
      Blocks.ENDER_CHEST,
      Blocks.ENCHANTING_TABLE,
      Blocks.CRAFTING_TABLE,
      Blocks.ANVIL,
      Blocks.CHIPPED_ANVIL,
      Blocks.DAMAGED_ANVIL,
      Blocks.SCAFFOLDING,
      Blocks.LADDER,
      Blocks.TORCH,
      Blocks.WALL_TORCH,
      Blocks.SOUL_TORCH,
      Blocks.SOUL_WALL_TORCH,
      Blocks.NOTE_BLOCK,
      Blocks.PLAYER_HEAD,
      Blocks.SKELETON_SKULL,
      Blocks.DAYLIGHT_DETECTOR
   );

   public Vector2f rots = new Vector2f();

   private SlotData slot;
   private SlotData blockSlot;
   public int count;
   public int lastCount;
   private int startHotbarCount = 1;
   private boolean canPlace;
   private BlockData blockData;
   private BlockData lastBlockData;
   private int rotateCount;
   private double posY;
   private BlockPos lastPlacePosition;
   private int tellyJumpTicks;
   private boolean waitingForEagleSneak;
   private Rotation lastRotation;
   private Rotation rot;
   private double boxExpand = 0.15;
   public int oldSlot;
   public int placeCount;
   public int ups;

   private float serverYaw;
   private float serverPitch;
   private float cleanYaw;
   private float cleanPitch;
   private boolean serverRotationReady;
   private int onGroundTicks;
   private int offGroundTicks;
   private double lastPitchDiff = Double.MIN_VALUE;
   private double lastPlacePitchDiff = Double.MIN_VALUE;

   @Override
   public void onEnable() {
      this.placeCount = 0;
      this.ups = 0;
      if (mc.player == null) {
         return;
      }

      if (this.blockFly.getCurrentValue()) {
         ServerPacketManager.setActive(true);
      }

      this.boxExpand = ScaffoldRotationUtils.nextDouble(0.1, 0.2);
      this.lastRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
      this.slot = new SlotData(mc.player.getInventory().getSelectedSlot(), InteractionHand.MAIN_HAND);
      this.oldSlot = mc.player.getInventory().getSelectedSlot();
      this.blockSlot = null;
      this.startHotbarCount = Math.max(1, this.getBlockCountHotbar());
      this.blockData = null;
      this.canPlace = true;
      this.lastPlacePosition = null;
      this.tellyJumpTicks = 0;
      this.waitingForEagleSneak = false;
      this.rot = null;
      this.rots = new Vector2f(mc.player.getYRot(), mc.player.getXRot());
      this.serverYaw = mc.player.getYRot();
      this.serverPitch = mc.player.getXRot();
      this.serverRotationReady = true;
      this.onGroundTicks = 0;
      this.offGroundTicks = 0;
      this.lastPitchDiff = Double.MIN_VALUE;
      this.lastPlacePitchDiff = Double.MIN_VALUE;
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
         MovementFreezeManager.performActionEx();
      }

      this.rots = null;
      this.serverRotationReady = false;
      super.onDisable();
   }

   @EventTarget
   public void onFoV(EventUpdateFoV event) {
      // Reference gate: forward without backward. Matching it keeps the FoV sweep identical to the
      // angle the module actually claims, instead of also firing while strafing or backing up.
      boolean forwardOnly = mc.options.keyUp.isDown() && !mc.options.keyDown.isDown();
      if (this.keepFoV.getCurrentValue() && forwardOnly) {
         event.setFov(this.fovValue.getCurrentValue() + PlayerUtils.getMoveSpeedEffectAmplifier() * 0.13F);
      }
   }

   @EventTarget
   public void onRender3D(EventRender event) {
      if (this.lastPlacePosition == null || !this.mark.getCurrentValue()) {
         return;
      }

      PoseStack stack = event.getPMatrixStack();
      stack.pushPose();
      Vec3 cameraPos = RenderUtils.getCameraPos();
      AABB box = new AABB(this.lastPlacePosition).move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
      Render3DUtils.filledBox(stack, box, argbRed(MARK_SIDE_COLOR), argbGreen(MARK_SIDE_COLOR), argbBlue(MARK_SIDE_COLOR), argbAlpha(MARK_SIDE_COLOR));
      Render3DUtils.outlinedBox(stack, box, argbRed(MARK_LINE_COLOR), argbGreen(MARK_LINE_COLOR), argbBlue(MARK_LINE_COLOR), argbAlpha(MARK_LINE_COLOR));
      stack.popPose();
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
   public void onRender2D(EventRender2D event) {
      if (mc.player == null) {
         return;
      }

      int blocks = Math.max(0, this.getBlockCountHotbar());
      if (blocks > this.startHotbarCount) {
         this.startHotbarCount = blocks;
      }

      this.lastCount = blocks;
      this.count = blocks;
      CustomTextRenderer font = Fonts.opensans;
      double textScale = 0.4;
      String text = blocks + " Blocks";
      float paddingX = 6.0F;
      float paddingY = 4.0F;
      float header = 2.0F;
      float radius = 4.0F;
      float width = (float)font.getWidth(text, textScale) + paddingX * 2.0F;
      float height = (float)font.getHeight(true, textScale) + paddingY * 2.0F;
      float left = (mc.getWindow().getGuiScaledWidth() - width) / 2.0F;
      float top = mc.getWindow().getGuiScaledHeight() / 2.0F + 15.0F;
      GuiGraphics graphics = event.getGuiGraphics();
      int right = Mth.ceil(left + width + 1.0F);
      int headerBottom = Mth.ceil(top + header);
      int bottom = Mth.ceil(top + height + 1.0F);
      graphics.enableScissor(Mth.floor(left) - 1, Mth.floor(top) - 1, right, headerBottom);

      try {
         RenderUtils.drawGradientRoundedRect(graphics, left, top, width, height, radius, NavenStyle.HEADER_LIGHT, HUD.headerColor);
      } finally {
         graphics.disableScissor();
      }

      graphics.enableScissor(Mth.floor(left) - 1, headerBottom, right, bottom);

      try {
         RenderUtils.drawRoundedRect(graphics, left, top, width, height, radius, HUD.bodyColor);
      } finally {
         graphics.disableScissor();
      }

      font.render(graphics, text, left + paddingX, top + paddingY, java.awt.Color.WHITE, true, textScale);
   }

   @EventTarget
   public void onHeldItem(EventUpdateHeldItem event) {
      if (this.spoofItem.getCurrentValue() && event.getHand() == InteractionHand.MAIN_HAND && mc.player != null) {
         event.setItem(mc.player.getInventory().getItem(this.oldSlot));
      }
   }

   @EventTarget
   public void onMovementInput(EventMoveInput event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      this.setSuffix(this.mode.getCurrentMode());
      float rawForward = event.getForward();
      float rawStrafe = event.getStrafe();
      boolean directional = (rawForward > 0.0F) != (rawForward < 0.0F) || (rawStrafe > 0.0F) != (rawStrafe < 0.0F);
      int threshold = this.smoothed.getCurrentValue() && this.safeMode.getCurrentValue() && !this.testOnGround.getCurrentValue() ? 1 : 0;
      if (this.blockSlot != null
         && !this.blockSlot.check()
         && mc.player.onGround()
         && !mc.player.isPassenger()
         && !mc.player.getAbilities().flying
         && !mc.player.isInWater()
         && !mc.player.isInLava()
         && !event.isJump()
         && this.mode.isCurrentMode("Telly")
         && directional
         && tech.nilore.utils.MovementUtils.countData > threshold) {
         switch (this.jumpMode.getCurrentMode()) {
            case "None" -> {
            }
            case "Normal" -> event.setJump(true);
            case "Parkour" -> {
               double yaw = Math.toRadians((double)mc.player.getYRot());
               double forwardX = -Math.sin(yaw);
               double forwardZ = Math.cos(yaw);
               BlockPos front1 = BlockPos.containing(mc.player.getX() + forwardX, mc.player.getY() - 0.1, mc.player.getZ() + forwardZ);
               BlockPos front2 = BlockPos.containing(mc.player.getX() + forwardX * 2.0, mc.player.getY() - 0.1, mc.player.getZ() + forwardZ * 2.0);
               if (mc.level.getBlockState(front1).isAir() || mc.level.getBlockState(front2).isAir()) {
                  event.setJump(true);
               }
            }
            default -> {
            }
         }

         if (event.isJump() && this.eagle.getCurrentValue()) {
            this.waitingForEagleSneak = true;
            this.tellyJumpTicks = 0;
         }
      }

      if (this.mode.isCurrentMode("Telly") && this.eagle.getCurrentValue()) {
         event.setSneak(this.placeCount % 4 == 0);
      }
   }

   @EventTarget
   public void onSlowdown(EventSlowdown event) {
      if (this.onGroundTicks != 1
         || !this.testOnGround.getCurrentValue()
         || !this.smoothed.getCurrentValue()
         || this.noUpTelly.getCurrentValue()
         || !this.safeMode.getCurrentValue()
         || mc.player == null
         || !mc.options.keyJump.isDown()) {
         return;
      }

      Vec2 vector = Access.getMoveVector(mc.player.input);
      if (vector != null) {
         Access.setMoveVector(mc.player.input, vector.scale(0.2F));
      }
   }

   private Rotation getBRot(boolean forceRotation) {
      // Seed with the angle applied on the previous tick. Re-reading an acknowledgement-derived angle
      // here makes the candidate jump between sides whenever a movement packet advances that baseline.
      Rotation anchor = this.getSteeringAnchor();
      float baseYaw = anchor.getYaw();
      float basePitch = anchor.getPitch();
      Rotation rotation = this.blockData != null
         ? FaceSolver.computeRotation(this.blockData.pos(), this.blockData.facing(), baseYaw, basePitch)
         : null;
      if (rotation == null) {
         float plus = mc.player.getYRot() + 100.0F;
         float minus = mc.player.getYRot() - 100.0F;
         rotation = ScaffoldRotationUtils.normalizeYawDiff(plus, baseYaw) < ScaffoldRotationUtils.normalizeYawDiff(minus, baseYaw)
            ? new Rotation(plus, basePitch)
            : new Rotation(minus, basePitch);
      }

      if (MovementFreezeManager.active) {
         return this.blockData == null
            ? rotation
            : FaceSolver.computeRotation(this.blockData.pos(), this.blockData.facing(), baseYaw, basePitch);
      }

      double diff = ScaffoldRotationUtils.yawDiffDirectly(rotation.getYaw(), baseYaw);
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

         if (!this.smoothed.getCurrentValue() || this.offGroundTicks >= this.rotTick.getCurrentValue() && !this.safeMode.getCurrentValue()) {
            if (this.snap.getCurrentValue() && mc.options.keyJump.isDown()) {
               if (this.lastBlockData == null || this.offGroundTicks < this.rotTick.getCurrentValue()) {
                  return new Rotation(mc.player.getYRot(), 85.0F + (float)Math.random());
               }
            } else if (this.offGroundTicks < this.rotTick.getCurrentValue()) {
               return new Rotation(mc.player.getYRot(), 85.0F + (float)Math.random());
            }
         } else if (this.onGroundTicks > 0) {
            if (!this.safeMode.getCurrentValue() || this.testOnGround.getCurrentValue() && !mc.options.keyJump.isDown()) {
               return new Rotation(mc.player.getYRot(), 75.5F);
            }

            switch (this.onGroundTicks) {
               case 1:
                  if (!forceRotation) {
                     rotation.setYaw(baseYaw + ScaffoldRotationUtils.smooth((float)diff, (float)(diff / 2.0)));
                     rotation.setPitch(75.5F);
                  } else if (this.blockData != null) {
                     rotation = ScaffoldRotationUtils.getClosestToBlockFace(this.blockData.pos(), this.blockData.facing(), mc.player.getYRot(), basePitch);
                  }

                  this.applyJumpDelay(2);
                  break;
               case 2:
                  return new Rotation(mc.player.getYRot(), 75.5F);
               default:
                  break;
            }
         } else {
            float smooth = switch (this.offGroundTicks) {
               case 1 -> 80.0F;
               default -> 50.0F;
            };
            smooth -= ScaffoldRotationUtils.generateRandomFloat(0.001F, 0.005F);
            rotation.setYaw(baseYaw + ScaffoldRotationUtils.smooth((float)diff, smooth));
         }
      }

      if (this.lastRotation != null
         && this.blockData != null
         && RayTraceUtils.didHitBlockFace(mc.player, this.lastRotation.getYaw(), this.lastRotation.getPitch(), this.blockData.pos(), this.blockData.facing(), true)) {
         return new Rotation(this.lastRotation.getYaw(), this.lastRotation.getPitch());
      }

      this.lastRotation = new Rotation(rotation.getYaw(), rotation.getPitch());
      return rotation;
   }

   private void place() {
      if (this.blockData == null) {
         return;
      }

      // Place with the angle the move packet will carry. Using this module's own target angle puts the
      // use-item packet on a rotation the server never receives whenever another module wins the pass.
      // Reference keeps the angle this module asked for; the arbitration pass normally hands it back
      // unchanged, and only another module winning the pass can replace it.
      Rotation active = RotationManager.getCurrentRotation();
      if (active == null) {
         return;
      }

      if (mc.gameMode == null || !this.canPlace || this.blockSlot == null) {
         return;
      }

      BlockHitResult hitResult = BlockLookUtils.raycastHit(active.getYaw(), active.getPitch());
      if (!BlockLookUtils.isValid(mc.player, active.getYaw(), active.getPitch(),
              this.blockData.pos(), this.blockData.facing(), true)) {
         return;
      }

      if (this.blockSlot.hand() == InteractionHand.MAIN_HAND) {
         mc.player.getInventory().setSelectedSlot(this.blockSlot.slot());
      }

      if (this.duplicateRotPlace.getCurrentValue() && this.lastPitchDiff > 2.0) {
         if (Math.abs(this.lastPitchDiff - this.lastPlacePitchDiff) < 1.0E-4) {
            return;
         }
      }

      if (this.blockFly.getCurrentValue()) {
         if (!ServerPacketManager.active) {
            ServerPacketManager.performAction();
         }

         if (this.placeCount == 0) {
            PacketUtils.sendPacket(new ServerboundPlayerActionPacket(
               ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
            // Reference marks the swap so the rest of the tick knows the offhand now holds the block.
            InteractionStateFlags.activeValue = true;
         }
      }

      if (this.interactItem.getCurrentValue()) {
         mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
      }

      InteractionResult result = hitResult == null
         ? InteractionResult.FAIL
         : mc.gameMode.useItemOn(mc.player, this.blockSlot.hand(), hitResult);
      InteractionStateFlags.active = true;
      if (result == InteractionResult.SUCCESS) {
         this.placeCount++;
         this.lastPlacePosition = this.blockData.pos().relative(this.blockData.facing());
         this.lastRotation = null;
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

   @EventTarget
   public void onPlace(EventClick event) {
      event.setCancelled(true);
   }

   /**
    * Reference behaviour: pressing a hotbar key while holding no block silently swaps the first
    * usable block of the inventory into that slot, so the hotbar can stay on a weapon and the
    * scaffold still has material.
    */
   @EventTarget
   public void onKey(EventKey event) {
      if (!event.isState() || mc.player == null || mc.screen != null) {
         return;
      }

      int slot = event.getKey() - 49 + 1;
      if (slot < 1 || slot > 9) {
         return;
      }

      for (int index = 9; index < 45; index++) {
         ItemStack stack = mc.player.getInventory().getItem(index);
         if (!stack.isStackable() || !(stack.getItem() instanceof BlockItem blockItem) || !this.isValid(blockItem)) {
            continue;
         }
         if (36 + slot != index) {
            ItemScoreUtils.clickSlot(index, slot);
         }
         return;
      }
   }

   /**
    * Placement runs here, exactly where the reference runs {@code performActionAlt}: the event is
    * dispatched before {@code handleKeybinds}, so the tick's rotation and the block target decided in
    * {@code onDisableRotation} are already final.
    */
   @EventTarget
   public void onClientTick(EventClientTick event) {
      if (mc.player == null || mc.level == null || mc.screen != null || this.rots == null) {
         return;
      }

      if (this.abuseRotation.getCurrentValue() && RotationManager.getCurrentRotation() != null) {
         this.rotationAbuse(30.0F, RotationManager.getCurrentRotation().getYaw());
      }

      this.lastPitchDiff = Math.abs(this.rots.getY() - this.getServerRotation().getPitch());
      this.place();
   }

   @EventTarget(0)
   public void onPostTick(EventRunTicks event) {
      if (event.getType() != EventType.POST) {
         return;
      }

      if (this.blockFly.getCurrentValue() && ServerPacketManager.count > 16) {
         ServerPacketManager.setActiveEx(true);
      }

      if (mc.player != null) {
         if (!mc.player.onGround()) {
            this.offGroundTicks++;
            this.onGroundTicks = 0;
         } else {
            this.offGroundTicks = 0;
            this.onGroundTicks++;
         }
      }

      InteractionStateFlags.active = false;
      InteractionStateFlags.activeValue = false;
   }

   private Rotation getServerRotation() {
      // The angle the server actually holds, not this module's own last target: self-anchoring here
      // made the baseline drift away from the player's view and every placement chased it.
      Rotation sent = RotationManager.getServerRotation();
      return sent == null ? new Rotation(mc.player.getYRot(), mc.player.getXRot()) : sent;
   }

   private Rotation getSteeringAnchor() {
      Rotation previous = RotationManager.getPrevRotation();
      if (previous != null && Float.isFinite(previous.getYaw()) && Float.isFinite(previous.getPitch())) {
         return previous;
      }

      return new Rotation(mc.player.getYRot(), mc.player.getXRot());
   }

   /**
    * Sensitivity belongs to the movement made this tick. Rounding the absolute angle instead made
    * negative angles and tiny increments alternate around the target.
    */
   private Rotation quantizeRotationStep(Rotation anchor, Rotation target, float sensitivity) {
      float f = sensitivity * 0.6F + 0.2F;
      float grid = f * f * f * 1.2F;
      float yawDelta = Mth.wrapDegrees(target.getYaw() - anchor.getYaw());
      float pitchDelta = target.getPitch() - anchor.getPitch();
      float yawStep = quantizeDelta(yawDelta, grid);
      float pitchStep = quantizeDelta(pitchDelta, grid);
      Rotation primary = quantizedRotation(anchor, yawStep, pitchStep);
      if (this.blockData == null || this.hitsBlockFace(primary)) {
         return primary;
      }

      // A quantized step can land just outside the face even though the unquantized solution hits.
      // Try one more mouse grid toward the target (and independent yaw/pitch combinations) before
      // giving up. This never changes the selected block face.
      Rotation best = null;
      double bestDistance = Double.MAX_VALUE;
      float yawForward = yawStep + (Math.abs(yawDelta) > 1.0E-6F ? Math.copySign(grid, yawDelta) : 0.0F);
      float pitchForward = pitchStep + (Math.abs(pitchDelta) > 1.0E-6F ? Math.copySign(grid, pitchDelta) : 0.0F);
      float[] yawCandidates = {yawForward, yawStep};
      float[] pitchCandidates = {pitchForward, pitchStep};
      for (int yawIndex = 0; yawIndex < yawCandidates.length; yawIndex++) {
         for (int pitchIndex = 0; pitchIndex < pitchCandidates.length; pitchIndex++) {
            if (yawIndex == 1 && pitchIndex == 1) {
               continue;
            }

            Rotation candidate = this.quantizedRotation(anchor, yawCandidates[yawIndex], pitchCandidates[pitchIndex]);
            if (!this.hitsBlockFace(candidate)) {
               continue;
            }

            double yawError = Math.abs(Mth.wrapDegrees(target.getYaw() - candidate.getYaw()));
            double pitchError = Math.abs(target.getPitch() - candidate.getPitch());
            double distance = yawError * yawError + pitchError * pitchError;
            if (distance < bestDistance) {
               bestDistance = distance;
               best = candidate;
            }
         }
      }

      if (best != null) {
         return best;
      }

      boolean almostThere = Math.abs(yawDelta) <= Math.max(grid * 2.0F, 0.05F)
         && Math.abs(pitchDelta) <= Math.max(grid * 2.0F, 0.05F);
      return almostThere ? new Rotation(anchor.getYaw(), anchor.getPitch()) : primary;
   }

   private Rotation quantizedRotation(Rotation anchor, float yawStep, float pitchStep) {
      return new Rotation(
         Mth.wrapDegrees(anchor.getYaw() + yawStep),
         Mth.clamp(anchor.getPitch() + pitchStep, -90.0F, 90.0F)
      );
   }

   private boolean hitsBlockFace(Rotation rotation) {
      return this.blockData == null
         || RayTraceUtils.didHitBlockFace(mc.player, rotation.getYaw(), rotation.getPitch(),
            this.blockData.pos(), this.blockData.facing(), true);
   }

   private static float quantizeDelta(float delta, float grid) {
      if (grid <= 0.0F || !Float.isFinite(grid) || Math.abs(delta) < grid) {
         return 0.0F;
      }

      return delta - delta % grid;
   }

   /**
    * Reference {@code onDisableRotation}: the angle and the block target are computed inside
    * {@code RotationManager.updateRotations()}, before the arbitration collects its requests, so the
    * angle this module asks for is part of the same tick's {@code currentRotation}.
    */
   @EventTarget
   public void onDisableRotation(EventDisableRotation event) {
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

      // Another module may already own the rotation for this tick. Running the placement anyway would
      // switch the held slot and fire a use-item on an angle the server is not holding.
      if (!RotationManager.canOverridePriority(PRIORITY_SCAFFOLD)) {
         return;
      }

      BlockLookUtils.performAction();
      RayTraceUtils.updateEyePos();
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

      if (this.blockSlot == null || this.blockSlot.check()) {
         return;
      }

      if (mc.player.onGround()) {
         this.posY = Math.floor(mc.player.getY() - 1.0);
      }

      if (mc.options.keyJump.isDown()) {
         this.posY = mc.player.blockPosition().getY() - 1;
      }

      BlockData possible = RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(
            new BlockPos((int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ()))))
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
         this.canPlace = tech.nilore.utils.MovementUtils.countValue >= this.placeTick.getCurrentValue();
         if (this.safeMode.getCurrentValue() && this.testOnGround.getCurrentValue() && !this.canPlace && mc.options.keyJump.isDown()) {
            this.canPlace = tech.nilore.utils.MovementUtils.countData == 1;
         }
      }

      if (this.blockSlot.hand() == InteractionHand.MAIN_HAND) {
         mc.player.getInventory().setSelectedSlot(this.blockSlot.slot());
      }

      PlayerMoveSimulator simulator = new PlayerMoveSimulator(mc.player);
      boolean reachable = true;
      simulator.onKeyTyped(1);
      Vec3 nextEyePos = simulator.computePosition();
      simulator.onKeyTyped(1);
      BlockData placement = this.getBlockData(
         new BlockPos((int)Math.floor(mc.player.getX()), mc.player.blockPosition().getY() - 1, (int)Math.floor(mc.player.getZ())));
      boolean forceRotation = false;
      if (placement != null) {
         if (this.safeMode.getCurrentValue() && this.testOnGround.getCurrentValue() && this.onGroundTicks == 1 && mc.options.keyJump.isDown()) {
            forceRotation = true;
         }

         double distance = nextEyePos.distanceTo(Vec3.atCenterOf(placement.pos()));
         if (distance >= (double)this.safeDistance.getCurrentValue() || placement.pos().getY() > simulator.getY()) {
            this.canPlace = true;
            reachable = false;
            this.blockData = this.lastBlockData = placement;
         }
      }

      if (this.blockData != null) {
         AABB box = new AABB(this.blockData.pos()).setMinY(this.blockData.pos().getY() - 1).setMaxY(this.blockData.pos().getY() + 1);
         if (this.blockData.pos().getY() > simulator.getY() && !box.contains(mc.player.position())) {
            this.canPlace = true;
            reachable = false;
            this.posY = mc.player.blockPosition().getY() - 1;
            this.blockData = this.lastBlockData = this.getBlockData(
               new BlockPos((int)Math.floor(mc.player.getX()), (int)Math.floor(this.posY), (int)Math.floor(mc.player.getZ())));
         }
      }

      if (!reachable && this.rotateCount < 8) {
         if (this.dbgV.getCurrentValue() && this.rotateCount == 1) {
            ChatUtils.addChatMessage("working");
         }

         MovementFreezeManager.performAction();
         this.rotateCount++;
      } else {
         this.rotateCount = 0;
      }

      Rotation steeringAnchor = this.getSteeringAnchor();
      Rotation targetRotation = this.getBRot(forceRotation);
      if (targetRotation == null) {
         this.rotateCount = 0;
         MovementFreezeManager.performActionEx();
         return;
      }

      this.cleanYaw = targetRotation.getYaw();
      this.cleanPitch = targetRotation.getPitch();
      Rotation committed = new Rotation(this.cleanYaw, this.cleanPitch);
      if (this.duplicateRotPlace.getCurrentValue()) {
         committed.setPitch(committed.getPitch() - ScaffoldRotationUtils.generateRandomFloat(0.001F, 0.003F));
         committed.setYaw(committed.getYaw() - ScaffoldRotationUtils.generateRandomFloat(1.0E-4F, 3.0E-4F));

         do {
            committed.setPitch(committed.getPitch() - ScaffoldRotationUtils.generateRandomFloat(0.001F, 0.003F));
         } while (committed.getPitch() > 90.0F);

         if (committed.getPitch() < -90.0F) {
            committed.setPitch(-90.0F);
         }
      }

      float sensitivity = ((Double)mc.options.sensitivity().get()).floatValue();
      this.rot = this.quantizeRotationStep(steeringAnchor, committed, sensitivity);
      if (this.blockData != null) {
         if (this.hitsBlockFace(this.rot)) {
            this.lastRotation = new Rotation(this.rot.getYaw(), this.rot.getPitch());
         } else {
            this.rotateCount = 0;
            MovementFreezeManager.performActionEx();
         }
      }

      this.rots = new Vector2f(this.rot.getYaw(), this.rot.getPitch());
      RotationManager.requestRotationWithMoveFix(this.rot, PRIORITY_SCAFFOLD, tech.nilore.utils.rotation.MoveFixMode.Silent);
      if (this.blockData == null) {
         return;
      }
      if (mc.player.isSpectator()) {
         this.setEnabled(false);
      }

      if (!this.mode.isCurrentMode("Telly") && this.waitingForEagleSneak) {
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

   public static boolean isValidStack(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof BlockItem block && !invalidBlocks.contains(block.getBlock()) && SlotUtils.isGoodForBridging(block);
   }

   public static Vec3 getFaceCenter(BlockPos pos, Direction face) {
      return Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
   }

   public boolean doesNotContainBlock(int down) {
      return mc.level.getBlockState(mc.player.blockPosition().below(down)).propagatesSkylightDown();
   }

   public void getBlock(int switchSlot) {
      for (int i = 9; i < 41; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack.isStackable() && mc.screen == null) {
            if (stack.getItem() instanceof BlockItem block && this.isValid(block)) {
               if (36 + switchSlot != i && mc.gameMode != null) {
                  mc.gameMode.handleInventoryMouseClick(
                     mc.player.inventoryMenu.containerId, i, switchSlot, net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player);
               }
               break;
            }
         }
      }
   }

   private boolean isValid(Item item) {
      return item instanceof BlockItem block && !invalidBlocks.contains(block.getBlock()) && SlotUtils.isGoodForBridging(item);
   }

   private int getHotbarBlockSlot() {
      if (this.blockSlotMode.isCurrentMode("Most Blocks")) {
         return this.getMostBlocksHotbarSlot();
      }

      int slot = -1;
      for (int i = 0; i <= 8; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (SlotUtils.isFullBlock(stack) && this.isValid(stack.getItem())) {
            slot = i;
         }
      }

      return slot;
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
      }

      if (this.blockSlot != null) {
         ItemStack blockSlotStack = this.blockSlot.hand() == InteractionHand.OFF_HAND
            ? mc.player.getOffhandItem()
            : mc.player.getInventory().getItem(this.blockSlot.slot());
         if (this.isDisplayBlock(blockSlotStack)) {
            return blockSlotStack;
         }
      }

      if (this.isDisplayBlock(mc.player.getMainHandItem())) {
         return mc.player.getMainHandItem();
      }

      if (this.isDisplayBlock(mc.player.getOffhandItem())) {
         return mc.player.getOffhandItem();
      }

      int hotbarSlot = this.getHotbarBlockSlot();
      return hotbarSlot != -1 ? mc.player.getInventory().getItem(hotbarSlot) : ItemStack.EMPTY;
   }

   private boolean isDisplayBlock(ItemStack stack) {
      return stack != null && !stack.isEmpty() && this.isValid(stack.getItem());
   }

   public int getBlockCountInventory() {
      int blockCount = 0;
      if (mc.player == null) {
         return -1;
      }

      for (int i = 9; i < 41; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack.isStackable() && stack.getItem() instanceof BlockItem block && this.isValid(block)) {
            blockCount += stack.getCount();
         }
      }

      return blockCount;
   }

   public int getBlockCountHotbar() {
      if (mc.player == null) {
         return 0;
      }

      int blockCount = 0;
      for (int i = 0; i <= 8; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && this.isValid(blockItem)) {
            blockCount += stack.getCount();
         }
      }

      ItemStack offhand = mc.player.getOffhandItem();
      if (!offhand.isEmpty() && offhand.getItem() instanceof BlockItem offhandBlock && this.isValid(offhandBlock)) {
         blockCount += offhand.getCount();
      }

      return blockCount;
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
      List<BlockData> candidates = new ArrayList<>();
      BlockPos pos = new BlockPos((int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ()));
      if (this.isAirBlock(blockPos.east()) && !blockPos.east().equals(pos)) {
         candidates.add(new BlockData(blockPos.east(), Direction.EAST));
      }

      if (this.isAirBlock(blockPos.north()) && !blockPos.north().equals(pos)) {
         candidates.add(new BlockData(blockPos.north(), Direction.NORTH));
      }

      if (this.isAirBlock(blockPos.south()) && !blockPos.south().equals(pos)) {
         candidates.add(new BlockData(blockPos.south(), Direction.SOUTH));
      }

      if (this.isAirBlock(blockPos.west()) && !blockPos.west().equals(pos)) {
         candidates.add(new BlockData(blockPos.west(), Direction.WEST));
      }

      if (candidates.isEmpty()) {
         return null;
      }

      candidates.sort(Comparator.comparingDouble(data -> data.pos().distSqr(pos)));
      candidates.removeIf(data -> !RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(data.pos().relative(data.facing()))));
      return candidates.get(0).facing();
   }

   private BlockPos getBlockPos() {
      BlockPos playerPos = new BlockPos((int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ()));
      List<BlockPos> positions = new ArrayList<>();

      for (Map.Entry<BlockPos, Block> entry : this.searchBlocks(5).entrySet()) {
         if (this.isPosSolid(entry.getKey())) {
            positions.add(entry.getKey());
         }
      }

      positions.removeIf(pos -> pos.getY() >= playerPos.getY());
      if (positions.isEmpty()) {
         return null;
      }

      positions.sort(Comparator.comparingDouble(pos -> pos.distSqr(playerPos)));
      return positions.get(0);
   }

   public boolean isAirBlock(BlockPos blockPos) {
      return RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(blockPos));
   }

   public Block getBlock(BlockPos pos) {
      return mc.level.getBlockState(pos).getBlock();
   }

   public Map<BlockPos, Block> searchBlocks(int radius) {
      Map<BlockPos, Block> blocks = new HashMap<>();
      Player player = mc.player;
      if (player == null) {
         return blocks;
      }

      for (int x = radius; x >= -radius + 1; x--) {
         for (int y = radius; y >= -radius + 1; y--) {
            for (int z = radius; z >= -radius + 1; z--) {
               BlockPos pos = new BlockPos(player.blockPosition().getX() + x, player.blockPosition().getY() + y, player.blockPosition().getZ() + z);
               Block block = this.getBlock(pos);
               if (block != null) {
                  blocks.put(pos, block);
               }
            }
         }
      }

      return blocks;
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
         ? !invalidBlocks.contains(block) && !(block instanceof AirBlock) && !RayTraceUtils.isIgnoredBlock(mc.level.getBlockState(pos))
         : false;
   }

   public void rotationAbuse(float step, float targetYaw) {
      double change = ScaffoldRotationUtils.yawDiffDirectly(this.getServerRotation().getYaw(), targetYaw);
      int times = (int)(Math.abs(change) / step);
      float currentYaw = this.getServerRotation().getYaw();

      for (int i = 0; i < times; i++) {
         currentYaw += ScaffoldRotationUtils.smooth((float)change, step);
         this.rots.setX(currentYaw);
         if (RotationManager.currentRotation != null) {
            RotationManager.currentRotation.setYaw(currentYaw);
         }
         if (mc.gameMode != null) {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
         }
      }

      this.rots.setX(targetYaw);
   }

   private void applyJumpDelay(int ticks) {
      if (mc.player == null) {
         return;
      }

      Access.setNoJumpDelay(mc.player, ticks);
   }
}
