package tech.nilore.modules.impl.move;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.AirBlock;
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
import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.render.Render3DUtils;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.PlayerMoveSimulator;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.utils.rotation.RayCastUtil;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.utils.scaffold.BlockData;
import tech.nilore.utils.scaffold.BlockLookUtils;
import tech.nilore.utils.renderer.Fonts;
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
   private static final List<Block> BLACKLISTED_BLOCKS = List.of(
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
   public static final List<Block> invalidBlocks = BLACKLISTED_BLOCKS;
   private final BooleanValue telly = ValueBuilder.create(this, "Telly").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue esp = ValueBuilder.create(this, "ESP").setDefaultBooleanValue(true).build().getBooleanValue();
   private final FloatValue espRed = ValueBuilder.create(this, "ESP Red")
      .setDefaultFloatValue(150.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setFloatStep(1.0F)
      .setVisibility(this.esp::getCurrentValue)
      .build()
      .getFloatValue();
   private final FloatValue espGreen = ValueBuilder.create(this, "ESP Green")
      .setDefaultFloatValue(0.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setFloatStep(1.0F)
      .setVisibility(this.esp::getCurrentValue)
      .build()
      .getFloatValue();
   private final FloatValue espBlue = ValueBuilder.create(this, "ESP Blue")
      .setDefaultFloatValue(0.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setFloatStep(1.0F)
      .setVisibility(this.esp::getCurrentValue)
      .build()
      .getFloatValue();
   private final FloatValue espAlpha = ValueBuilder.create(this, "ESP Alpha")
      .setDefaultFloatValue(180.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setFloatStep(1.0F)
      .setVisibility(this.esp::getCurrentValue)
      .build()
      .getFloatValue();
   private final BooleanValue espFill = ValueBuilder.create(this, "ESP Fill")
      .setDefaultBooleanValue(true)
      .setVisibility(this.esp::getCurrentValue)
      .build()
      .getBooleanValue();
   private final BooleanValue espOutline = ValueBuilder.create(this, "ESP Outline")
      .setDefaultBooleanValue(true)
      .setVisibility(this.esp::getCurrentValue)
      .build()
      .getBooleanValue();
   private final FloatValue espCount = ValueBuilder.create(this, "ESP Count")
      .setDefaultFloatValue(5.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(10.0F)
      .setFloatStep(1.0F)
      .setVisibility(this.esp::getCurrentValue)
      .build()
      .getFloatValue();
   private static final int ESP_LIFE = 14;
   private final List<EspBox> espTrail = new ArrayList<>();
   private final BooleanValue snap = ValueBuilder.create(this, "Snap")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> !this.telly.getCurrentValue())
      .build()
      .getBooleanValue();
   private final FloatValue snapDist = ValueBuilder.create(this, "Snap Dist")
      .setDefaultFloatValue(0.1F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(1.0F)
      .setFloatStep(0.01F)
      .setVisibility(this.snap::getCurrentValue)
      .build()
      .getFloatValue();
   private final BooleanValue degrees45 = ValueBuilder.create(this, "45 Degrees").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue swing = ValueBuilder.create(this, "Swing").setDefaultBooleanValue(true).build().getBooleanValue();
   private final ModeValue rotMod = ValueBuilder.create(this, "RotationMode")
      .setModes("Rise", "Heypixel")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   private final ModeValue rayCast = ValueBuilder.create(this, "RayCast")
      .setModes("Normal", "Strict")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   private final FloatValue rotateSpeed = ValueBuilder.create(this, "RotSpeed")
      .setDefaultFloatValue(127.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(180.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   private final FloatValue rotateSpeed2 = ValueBuilder.create(this, "RotSpeed2")
      .setDefaultFloatValue(36.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(180.0F)
      .setFloatStep(1.0F)
      .setVisibility(() -> this.rotMod.isCurrentMode("Heypixel"))
      .build()
      .getFloatValue();
   private final FloatValue rotateBackSpeed = ValueBuilder.create(this, "BackSpeed")
      .setDefaultFloatValue(180.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(180.0F)
      .setFloatStep(1.0F)
      .setVisibility(this.telly::getCurrentValue)
      .build()
      .getFloatValue();
   private final FloatValue tellyTick = ValueBuilder.create(this, "TellyTicks")
      .setDefaultFloatValue(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(6.0F)
      .setFloatStep(1.0F)
      .setVisibility(this.telly::getCurrentValue)
      .build()
      .getFloatValue();
   public final BooleanValue safeWalk = ValueBuilder.create(this, "SafeWalk")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> !this.telly.getCurrentValue())
      .build()
      .getBooleanValue();
   private final FloatValue edgeDist = ValueBuilder.create(this, "Edge Dist")
      .setDefaultFloatValue(0.1F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(1.0F)
      .setFloatStep(0.01F)
      .setVisibility(() -> this.safeWalk.getCurrentValue() && !this.telly.getCurrentValue())
      .build()
      .getFloatValue();
   private final BooleanValue clutch = ValueBuilder.create(this, "Clutch").setDefaultBooleanValue(true).build().getBooleanValue();
   private final FloatValue safeDistance = ValueBuilder.create(this, "Clutch Safe Distance")
      .setDefaultFloatValue(4.5F)
      .setFloatStep(0.25F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(5.0F)
      .setVisibility(this.clutch::getCurrentValue)
      .build()
      .getFloatValue();
   private final ModeValue counter = ValueBuilder.create(this, "Counter")
      .setModes("None", "Southside")
      .setDefaultModeIndex(1)
      .build()
      .getModeValue();
   private int startHotbarCount = 1;
   private double posY;
   private int airTick;
   private int yLevel;
   private BlockPos blockPos;
   private Direction enumFacing;
   private int oldSlot = -1;
   private Rotation rotation;
   private int rotateCount;
   private float forwardInput;
   private float strafeInput;
   private float inputYaw;
   private float rawInputYaw;
   private double lengthSqr = 4.5 * 4.5;

   public Scaffold() {
   }

   private static float randomRange(float min, float max) {
      return min >= max ? min : new Random().nextFloat() * (max - min) + min;
   }

   public static Vec3 getVec3(BlockPos pos, Direction face) {
      double x = pos.getX() + 0.5;
      double y = pos.getY() + 0.5;
      double z = pos.getZ() + 0.5;
      if (face != Direction.UP && face != Direction.DOWN) {
         y += 0.08;
      } else {
         x += randomRange(-0.3F, 0.3F);
         z += randomRange(-0.3F, 0.3F);
      }

      if (face == Direction.WEST || face == Direction.EAST) {
         z += randomRange(-0.3F, 0.3F);
      }

      if (face == Direction.SOUTH || face == Direction.NORTH) {
         x += randomRange(-0.3F, 0.3F);
      }

      return new Vec3(x, y, z);
   }

   public static Vec3 getFaceCenter(BlockPos pos, Direction face) {
      return new Vec3(
         pos.getX() + 0.5 + face.getStepX() * 0.5,
         pos.getY() + 0.5 + face.getStepY() * 0.5,
         pos.getZ() + 0.5 + face.getStepZ() * 0.5
      );
   }

   public static boolean isValidStack(ItemStack stack) {
      if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem)) {
         return false;
      }

      String name = stack.getDisplayName().getString();
      if (name.contains("Click") || name.contains("点击")) {
         return false;
      }

      if (stack.getItem() instanceof StandingAndWallBlockItem) {
         return false;
      }

      Block block = ((BlockItem)stack.getItem()).getBlock();
      if (block instanceof FlowerBlock || block instanceof BushBlock || block instanceof FungusBlock || block instanceof CropBlock) {
         return false;
      }

      return !(block instanceof SlabBlock) && !BLACKLISTED_BLOCKS.contains(block);
   }

   @EventTarget
   private void onPreTick(EventUpdate event) {
      int slotId = this.findBlockSlot();
      if (slotId != -1 && mc.player.getInventory().getSelectedSlot() != slotId) {
         mc.player.getInventory().setSelectedSlot(slotId);
      }

      if (mc.player.onGround()) {
         this.airTick = 0;
         this.yLevel = Mth.floor(mc.player.getY()) - 1;
      } else {
         this.airTick++;
      }

      this.getBlockInfo();
      BlockData clutchPlacement = this.clutch.getCurrentValue() ? this.findClutchPlacement() : null;
      if (clutchPlacement != null) {
         this.blockPos = clutchPlacement.pos();
         this.enumFacing = clutchPlacement.facing();
      }

      this.recordEspTrail();
      double strength = new Vec3(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z).length();
      if (strength >= 1.5) {
         ChatUtils.addChatMessage("你也是要飞了: " + strength);
      }

      if (clutchPlacement != null
         && this.rotateCount < 8
         && this.getBlockCount() >= 1
         && isValidStack(mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()))) {
         MovementFreezeManager.performAction();
         Rotation rotation = this.getRotation(this.blockPos, this.enumFacing);
         if (this.blockPos == null || !RayCastUtil.overBlock(rotation, this.blockPos, this.enumFacing)) {
            MovementFreezeManager.performActionEx();
            this.rotateCount = 0;
         } else {
            Nilore.skipTicks++;
            this.rotateCount++;
            RotationManager.currentRotation = rotation;
            RotationManager.rotations = rotation.toVec2f();
            RotationManager.active = true;
            mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(
               rotation.getYaw(), rotation.getPitch(), mc.player.onGround(), mc.player.horizontalCollision
            ));
            InteractionResult result = mc.gameMode.useItemOn(
               mc.player,
               InteractionHand.MAIN_HAND,
               new BlockHitResult(getVec3(this.blockPos, this.enumFacing), this.enumFacing, this.blockPos, false)
            );
            if (this.swing.getCurrentValue() && result.consumesAction()) {
               mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
            }

            return;
         }
      }

      this.rotateCount = 0;
      if (this.telly.getCurrentValue()) {
         this.handleTelly();
      } else {
         this.handleNormal();
      }
   }

   @EventTarget(Priority.HIGHEST)
   public void onMoveInput(EventMoveInput event) {
      if (mc.player == null) {
         return;
      }

      this.forwardInput = event.getForward();
      this.strafeInput = event.getStrafe();
      this.inputYaw = Mth.wrapDegrees(
         Math.round((mc.player.getYRot() + (float)Math.toDegrees(Math.atan2(-this.strafeInput, this.forwardInput))) / 45.0F) * 45.0F
      );
      this.rawInputYaw = Mth.wrapDegrees(
         Math.round(mc.player.getYRot() + (float)Math.toDegrees(Math.atan2(-this.strafeInput, this.forwardInput)))
      );
      if (mc.player.onGround() && !mc.options.keyJump.isDown() && MoveUtils.isMoving() && this.telly.getCurrentValue()) {
         event.setJump(true);
      }

      if (mc.player.onGround()
         && this.isOnBlockEdge(this.edgeDist.getCurrentValue())
         && this.safeWalk.getCurrentValue()
         && !this.telly.getCurrentValue()) {
         event.setSneak(true);
      }
   }

   @Override
   public void onEnable() {
      if (mc.player != null) {
         this.oldSlot = mc.player.getInventory().getSelectedSlot();
      }

      this.airTick = 0;
      this.blockPos = null;
      this.enumFacing = null;
      this.rotation = null;
      this.startHotbarCount = Math.max(1, this.getCounterBlockCount());
      this.rotateCount = 0;
      this.espTrail.clear();
   }

   @Override
   public void onDisable() {
      if (mc.player == null) {
         return;
      }

      boolean holdingShift = InputConstants.isKeyDown(
         mc.getWindow(), mc.options.keyShift.getDefaultKey().getValue()
      );
      mc.options.keyShift.setDown(holdingShift);
      if (this.oldSlot != -1) {
         mc.player.getInventory().setSelectedSlot(this.oldSlot);
      }

      this.yLevel = 0;
      this.espTrail.clear();
   }

   private void handleTelly() {
      if (mc.player.onGround() && (this.strafeInput != 0.0F || this.forwardInput != 0.0F)) {
         this.applyRotation(
            new Rotation(this.rawInputYaw, this.rotation == null ? mc.player.getXRot() : this.rotation.getPitch()),
            this.rotateBackSpeed.getCurrentValue()
         );
         return;
      }

      this.rotation = this.getRotation(this.blockPos, this.enumFacing);
      int speed = (int)this.rotateSpeed.getCurrentValue();
      if (this.rotMod.isCurrentMode("Heypixel")) {
         speed = this.airTick == 1 ? (int)this.rotateSpeed.getCurrentValue() : (int)this.rotateSpeed2.getCurrentValue();
      }

      this.applyRotation(this.rotation, speed);
      if (this.airTick > (int)this.tellyTick.getCurrentValue()) {
         this.place();
      }
   }

   private void applyRotation(Rotation target, double speed) {
      Rotation last = RotationManager.getActiveRotation();
      if (RotationManager.lastRotations != null) {
         last = new Rotation(RotationManager.lastRotations.x, RotationManager.lastRotations.y);
      }

      Rotation smoothed = RotationUtils.smooth(last, target, speed);
      RotationManager.currentRotation = smoothed;
      RotationManager.rotations = smoothed.toVec2f();
      RotationManager.active = true;
   }

   private void handleNormal() {
      if (this.isOnBlockEdge(this.snapDist.getCurrentValue()) || !this.snap.getCurrentValue() || !mc.player.onGround()) {
         this.rotation = this.getRotation(this.blockPos, this.enumFacing);
         this.applyRotation(this.rotation, this.rotateSpeed.getCurrentValue());
      }

      this.place();
   }

   private int findBlockSlot() {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (isValidStack(stack)) {
            return i;
         }
      }

      return -1;
   }

   private int getBlockCount() {
      if (mc.player == null) {
         return 0;
      }

      int total = 0;
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (isValidStack(stack)) {
            total += stack.getCount();
         }
      }

      return total;
   }

   private void place() {
      if (this.blockPos == null
         || this.enumFacing == null
         || !isValidStack(mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()))) {
         return;
      }

      if (this.rayCast.isCurrentMode("Normal") && !RayCastUtil.overBlock(RotationManager.getActiveRotation(), this.blockPos)) {
         return;
      }

      if (this.rayCast.isCurrentMode("Strict")
         && !RayCastUtil.overBlock(RotationManager.getActiveRotation(), this.blockPos, this.enumFacing)) {
         return;
      }

      InteractionResult result = mc.gameMode.useItemOn(
         mc.player,
         InteractionHand.MAIN_HAND,
         new BlockHitResult(getVec3(this.blockPos, this.enumFacing), this.enumFacing, this.blockPos, false)
      );
      if (this.swing.getCurrentValue() && result.consumesAction()) {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
   }

   private int getYLevel() {
      if (!mc.options.keyJump.isDown()
         && MoveUtils.isMoving()
         && this.telly.getCurrentValue()
         && Math.abs(this.yLevel - (Mth.floor(mc.player.getY()) - 1)) <= 1.25) {
         return this.yLevel;
      }

      return Mth.floor(mc.player.getY()) - 1;
   }

   private BlockData findClutchPlacement() {
      PlayerMoveSimulator simulator = new PlayerMoveSimulator(mc.player);
      simulator.onKeyTyped(1);
      Vec3 nextEyePos = simulator.computePosition();
      simulator.onKeyTyped(1);
      BlockData placement = this.getPosRecord2(
         new BlockPos((int)Math.floor(mc.player.getX()), mc.player.blockPosition().getY() - 1, (int)Math.floor(mc.player.getZ()))
      );
      if (placement == null) {
         return null;
      }

      boolean rescue = false;
      double distance = nextEyePos.distanceTo(Vec3.atCenterOf(placement.pos()));
      if (distance >= (double)this.safeDistance.getCurrentValue() || placement.pos().getY() > simulator.getY()) {
         rescue = true;
      }

      AABB box = new AABB(placement.pos()).setMinY(placement.pos().getY() - 1).setMaxY(placement.pos().getY() + 1);
      if (placement.pos().getY() > simulator.getY() && !box.contains(mc.player.position())) {
         BlockData relocated = this.getPosRecord2(
            new BlockPos((int)Math.floor(mc.player.getX()), mc.player.blockPosition().getY() - 1, (int)Math.floor(mc.player.getZ()))
         );
         if (relocated != null) {
            placement = relocated;
         }

         rescue = true;
      }

      return rescue ? placement : null;
   }

   private BlockData getPosRecord2(BlockPos pos) {
      BlockData data;
      if (this.getPosRecord(pos) == null) {
         BlockPos support = this.findBlockPos();
         if (support == null) {
            return null;
         }

         Direction direction = this.getDirection(support);
         if (direction == null) {
            return null;
         }

         data = new BlockData(support, direction);
      } else {
         data = this.getPosRecord(pos);
      }

      return BlockLookUtils.isValidBlock(mc.level.getBlockState(data.pos().relative(data.facing()))) ? data : null;
   }

   private Direction getDirection(BlockPos support) {
      List<BlockData> candidates = new ArrayList<>();
      BlockPos playerPos = new BlockPos(
         (int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ())
      );
      if (this.isValidBlock(support.east()) && !support.east().equals(playerPos)) {
         candidates.add(new BlockData(support.east(), Direction.EAST));
      }

      if (this.isValidBlock(support.north()) && !support.north().equals(playerPos)) {
         candidates.add(new BlockData(support.north(), Direction.NORTH));
      }

      if (this.isValidBlock(support.south()) && !support.south().equals(playerPos)) {
         candidates.add(new BlockData(support.south(), Direction.SOUTH));
      }

      if (this.isValidBlock(support.west()) && !support.west().equals(playerPos)) {
         candidates.add(new BlockData(support.west(), Direction.WEST));
      }

      if (candidates.isEmpty()) {
         return null;
      }

      candidates.sort(java.util.Comparator.comparingDouble(data -> data.pos().distSqr(playerPos)));
      candidates.removeIf(data -> !BlockLookUtils.isValidBlock(mc.level.getBlockState(data.pos().relative(data.facing()))));
      return candidates.isEmpty() ? null : candidates.getFirst().facing();
   }

   private BlockPos findBlockPos() {
      BlockPos playerPos = new BlockPos(
         (int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ())
      );
      List<BlockPos> positions = new ArrayList<>();
      for (Map.Entry<BlockPos, Block> entry : this.buildMap(5).entrySet()) {
         if (this.isValidBlockEx(entry.getKey())) {
            positions.add(entry.getKey());
         }
      }

      positions.removeIf(pos -> pos.getY() >= playerPos.getY());
      if (positions.isEmpty()) {
         return null;
      }

      positions.sort(java.util.Comparator.comparingDouble(pos -> pos.distSqr(playerPos)));
      return positions.getFirst();
   }

   public boolean isValidBlock(BlockPos pos) {
      return BlockLookUtils.isValidBlock(mc.level.getBlockState(pos));
   }

   public Block getBlock(BlockPos pos) {
      return mc.level.getBlockState(pos).getBlock();
   }

   public Map<BlockPos, Block> buildMap(int radius) {
      Map<BlockPos, Block> blocks = new HashMap<>();
      BlockPos origin = mc.player.blockPosition();
      for (int x = radius; x >= -radius + 1; x--) {
         for (int y = radius; y >= -radius + 1; y--) {
            for (int z = radius; z >= -radius + 1; z--) {
               BlockPos pos = new BlockPos(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
               Block block = this.getBlock(pos);
               if (block != null) {
                  blocks.put(pos, block);
               }
            }
         }
      }

      return blocks;
   }

   public BlockData getPosRecord(BlockPos pos) {
      if (this.isValidBlockEx(pos.offset(-1, 0, 0))) {
         return new BlockData(pos.offset(-1, 0, 0), Direction.EAST);
      } else if (this.isValidBlockEx(pos.offset(1, 0, 0))) {
         return new BlockData(pos.offset(1, 0, 0), Direction.WEST);
      } else if (this.isValidBlockEx(pos.offset(0, 0, 1))) {
         return new BlockData(pos.offset(0, 0, 1), Direction.NORTH);
      } else if (this.isValidBlockEx(pos.offset(0, 0, -1))) {
         return new BlockData(pos.offset(0, 0, -1), Direction.SOUTH);
      } else {
         return this.isValidBlockEx(pos.offset(0, -1, 0)) ? new BlockData(pos.offset(0, -1, 0), Direction.UP) : null;
      }
   }

   public boolean isValidBlockEx(BlockPos pos) {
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
         ).contains(block) && !BlockLookUtils.isValidBlock(mc.level.getBlockState(pos))
         : false;
   }

   private static final class EspBox {
      final BlockPos pos;
      int life;

      EspBox(BlockPos pos, int life) {
         this.pos = pos;
         this.life = life;
      }
   }

   @EventTarget
   public void onEspAge(EventRunTicks event) {
      if (event.getType() == EventType.PRE) {
         this.espTrail.removeIf(box -> --box.life <= 0);
      }
   }

   private void recordEspTrail() {
      if (this.blockPos == null || this.enumFacing == null) {
         return;
      }

      BlockPos placed = this.blockPos.relative(this.enumFacing).immutable();
      int index = -1;
      for (int i = 0; i < this.espTrail.size(); i++) {
         if (this.espTrail.get(i).pos.equals(placed)) {
            index = i;
            break;
         }
      }

      EspBox box = index >= 0 ? this.espTrail.remove(index) : new EspBox(placed, ESP_LIFE);
      box.life = ESP_LIFE;
      this.espTrail.add(0, box);
      int max = Math.max(1, (int)this.espCount.getCurrentValue());
      while (this.espTrail.size() > max) {
         this.espTrail.remove(this.espTrail.size() - 1);
      }
   }

   private void getBlockInfo() {
      this.blockPos = null;
      this.enumFacing = null;
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (mc.player.onGround()) {
         this.posY = Math.floor(mc.player.getY() - 1.0);
      }

      if (mc.options.keyJump.isDown()) {
         this.posY = mc.player.blockPosition().getY() - 1;
      }

      BlockPos feet = new BlockPos(
         (int)Math.floor(mc.player.getX()), (int)Math.floor(mc.player.getY()), (int)Math.floor(mc.player.getZ())
      );
      BlockData data = BlockLookUtils.isValidBlock(mc.level.getBlockState(feet))
         ? this.getPosRecord2(
            new BlockPos((int)Math.floor(mc.player.getX()), (int)this.posY, (int)Math.floor(mc.player.getZ()))
         )
         : null;
      if (data != null) {
         this.blockPos = data.pos();
         this.enumFacing = data.facing();
      }
   }

   private Rotation getRotation(BlockPos pos, Direction direction) {
      if (this.rotation == null) {
         return new Rotation(Mth.wrapDegrees(mc.player.getYRot() - 135.0F), 82.0F);
      }

      if (pos == null || direction == null) {
         return this.rotation;
      }

      Rotation calculated = RotationUtils.calculate(pos, direction);
      float[] yawArray = new float[]{-135.0F, -90.0F, -45.0F, 0.0F, 45.0F, 90.0F, 135.0F, 180.0F};
      float baseYaw = Mth.wrapDegrees(this.inputYaw - 180.0F);
      for (int i = 1; i < yawArray.length; i++) {
         float key = yawArray[i];
         int j = i - 1;
         while (j >= 0
            && Math.abs(Mth.wrapDegrees(baseYaw - yawArray[j])) > Math.abs(Mth.wrapDegrees(baseYaw - key))) {
            yawArray[j + 1] = yawArray[j];
            j--;
         }

         yawArray[j + 1] = key;
      }

      float[] pitchArray = new float[]{75.0F, 82.0F, 87.0F};
      float[] finalYawArray = new float[yawArray.length + 1];
      System.arraycopy(yawArray, 0, finalYawArray, 0, yawArray.length);
      finalYawArray[yawArray.length] = calculated.getYaw();
      for (float yaw : finalYawArray) {
         if (this.degrees45.getCurrentValue() && yaw % 90.0F == 0.0F) {
            continue;
         }

         for (float pitch : pitchArray) {
            Rotation candidate = new Rotation(yaw + randomRange(-0.3F, 0.3F), pitch + randomRange(-0.3F, 0.3F));
            boolean matches = this.rayCast.isCurrentMode("Normal")
               ? RayCastUtil.overBlock(candidate, pos)
               : RayCastUtil.overBlock(candidate, pos, direction);
            if (matches) {
               return candidate;
            }
         }

         for (int pitch = -90; pitch < 90; pitch++) {
            Rotation candidate = new Rotation(yaw, pitch);
            boolean matches = this.rayCast.isCurrentMode("Normal")
               ? RayCastUtil.overBlock(candidate, pos)
               : RayCastUtil.overBlock(candidate, pos, direction);
            if (matches) {
               return candidate;
            }
         }
      }

      return calculated;
   }

   private boolean onAir() {
      Vec3 baseVec = mc.player.getEyePosition();
      BlockPos base = BlockPos.containing(baseVec.x, this.getYLevel(), baseVec.z);
      return mc.level.getBlockState(base).canBeReplaced();
   }

   private boolean isOnBlockEdge(float sensitivity) {
      if (!mc.player.onGround()) {
         return false;
      }

      double posX = mc.player.getX();
      double posZ = mc.player.getZ();
      double relX = posX - Math.floor(posX);
      double relZ = posZ - Math.floor(posZ);
      double closestX = Math.min(relX, 1.0 - relX);
      double closestZ = Math.min(relZ, 1.0 - relZ);
      return Math.min(closestX, closestZ) <= (double)sensitivity;
   }

   @EventTarget
   public void onRenderCounter(EventRender2D event) {
      if (!this.counter.isCurrentMode("Southside") || mc.player == null) {
         return;
      }

      int blocks = Math.max(0, this.getCounterBlockCount());
      if (blocks > this.startHotbarCount) {
         this.startHotbarCount = blocks;
      }

      float progress = Mth.clamp((float)blocks / (float)this.startHotbarCount, 0.0F, 1.0F);
      GuiGraphics graphics = event.getGuiGraphics();
      float centerX = mc.getWindow().getGuiScaledWidth() / 2.0F;
      float top = mc.getWindow().getGuiScaledHeight() / 2.0F + 15.0F;
      String label = "Blocks";
      String value = String.valueOf(blocks);
      double labelScale = 0.4;
      double valueScale = 0.44;
      float labelWidth = Fonts.opensans.getWidth(label, labelScale);
      float valueWidth = Fonts.harmony.getWidth(value, valueScale);
      float padding = 5.0F;
      float iconSize = 18.0F;
      float iconGap = 5.0F;
      float textGap = 3.0F;
      float width = padding + iconSize + iconGap + labelWidth + textGap + valueWidth + padding;
      float height = 26.0F;
      float left = centerX - width / 2.0F;
      float labelHeight = (float)Fonts.opensans.getHeight(true, labelScale);
      float valueHeight = (float)Fonts.harmony.getHeight(true, valueScale);
      float labelX = left + padding + iconSize + iconGap;
      float valueX = labelX + labelWidth + textGap;
      float labelY = top + (height - labelHeight) / 2.0F;
      float valueY = top + (height - valueHeight) / 2.0F;
      RenderUtils.drawRoundedRect(graphics, left, top, width, height, 5.0F, new Color(0, 0, 0, 90).getRGB());
      Fonts.opensans.render(graphics, label, labelX, labelY, new Color(220, 220, 220), true, labelScale);
      Fonts.harmony.render(graphics, value, valueX, valueY, new Color(220, 220, 220), true, valueScale);

      float filled = width * progress;
      if (filled > 0.0F) {
         graphics.enableScissor(
            Mth.floor(left), Mth.floor(top), Mth.ceil(left + filled), Mth.ceil(top + height)
         );
         try {
            RenderUtils.drawRoundedRect(
               graphics, left, top, width, height, 5.0F, new Color(255, 255, 255, 90).getRGB()
            );
            Fonts.opensans.render(graphics, label, labelX, labelY, new Color(0, 0, 0, 204), true, labelScale);
            Fonts.harmony.render(graphics, value, valueX, valueY, new Color(0, 0, 0, 204), true, valueScale);
         } finally {
            graphics.disableScissor();
         }
      }

      ItemStack displayStack = this.getCounterItemStack();
      if (!displayStack.isEmpty()) {
         graphics.pose().pushMatrix();
         graphics.pose().translate(left + padding, top + (height - iconSize) / 2.0F);
         float scale = iconSize / 16.0F;
         graphics.pose().scale(scale, scale);
         graphics.renderItem(displayStack, 0, 0);
         graphics.pose().popMatrix();
      }
   }

   private int getCounterBlockCount() {
      if (mc.player == null) {
         return 0;
      }

      int total = 0;
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (isValidStack(stack)) {
            total += stack.getCount();
         }
      }

      ItemStack offhand = mc.player.getOffhandItem();
      if (isValidStack(offhand)) {
         total += offhand.getCount();
      }

      return total;
   }

   private ItemStack getCounterItemStack() {
      if (mc.player == null) {
         return ItemStack.EMPTY;
      }

      ItemStack mainHand = mc.player.getMainHandItem();
      if (isValidStack(mainHand)) {
         return mainHand;
      }

      ItemStack offhand = mc.player.getOffhandItem();
      return isValidStack(offhand) ? offhand : ItemStack.EMPTY;
   }

   @EventTarget
   public void onScaffoldEsp(EventRender event) {
      if (!this.esp.getCurrentValue() || mc.player == null || mc.level == null) {
         return;
      }

      if (!this.espFill.getCurrentValue() && !this.espOutline.getCurrentValue()) {
         return;
      }

      List<EspBox> blocks = new ArrayList<>(this.espTrail);
      int max = Math.max(1, (int)this.espCount.getCurrentValue());
      if (blocks.size() > max) {
         blocks = blocks.subList(0, max);
      }

      if (blocks.isEmpty()) {
         if (this.blockPos == null || this.enumFacing == null) {
            return;
         }

         blocks.add(new EspBox(this.blockPos.relative(this.enumFacing).immutable(), ESP_LIFE));
      }

      float red = this.espRed.getCurrentValue() / 255.0F;
      float green = this.espGreen.getCurrentValue() / 255.0F;
      float blue = this.espBlue.getCurrentValue() / 255.0F;
      float baseAlpha = this.espAlpha.getCurrentValue() / 255.0F;
      PoseStack stack = event.getPMatrixStack();
      stack.pushPose();
      try {
         Vec3 camera = RenderUtils.getCameraPos();
         stack.translate(-camera.x, -camera.y, -camera.z);
         for (int i = 0; i < blocks.size(); i++) {
            EspBox box = blocks.get(i);
            float lifeFraction = Math.max(0.0F, Math.min(1.0F, box.life / (float)ESP_LIFE));
            float alpha = baseAlpha * lifeFraction;
            AABB bounds = new AABB(box.pos);
            if (this.espFill.getCurrentValue()) {
               Render3DUtils.filledBox(stack, bounds, red, green, blue, alpha);
            }

            if (this.espOutline.getCurrentValue()) {
               Render3DUtils.outlinedBox(stack, bounds, red, green, blue, Math.min(1.0F, alpha * 1.6F));
            }
         }
      } finally {
         stack.popPose();
      }
   }

   @Override
   public String getSuffix() {
      return this.telly.getCurrentValue() ? "Telly" : this.snap.getCurrentValue() ? "Snap" : "Normal";
   }
}
