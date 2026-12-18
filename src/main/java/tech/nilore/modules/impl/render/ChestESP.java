package tech.nilore.modules.impl.render;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.BlockUtils;
import tech.nilore.utils.ChunkUtils;
import tech.nilore.utils.RenderUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import com.mojang.blaze3d.vertex.PoseStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
   name = "ChestESP",
   description = "Highlights chests",
   category = Category.RENDER
)
public class ChestESP extends Module {
   private static final float[] chestColor = new float[]{0.0F, 0.8F, 0.0F};
   private static final float[] openedChestColor = new float[]{0.8F, 0.0F, 0.0F};
   private static final float[] zenChestColor = new float[]{0.0F, 1.0F, 0.0F};
   private static final float[] zenOpenedChestColor = new float[]{1.0F, 0.0F, 0.0F};
   private static final float[] rhythmChestColor = new float[]{55.0F / 255.0F, 162.0F / 255.0F, 87.0F / 255.0F};
   private static final float[] rhythmOpenedChestColor = new float[]{153.0F / 255.0F, 30.0F / 255.0F, 76.0F / 255.0F};
   private static final float[] moonChestColor = new float[]{0.24F, 0.75F, 1.0F};
   private static final float[] moonOpenedChestColor = new float[]{1.0F, 0.32F, 0.55F};
   private final List<BlockPos> openedChests = new CopyOnWriteArrayList<>();
   private final List<AABB> renderBoundingBoxes = new CopyOnWriteArrayList<>();

   public final ModeValue style = ValueBuilder.create(this, "Style")
      .setModes("Naven", "Zen", "Rhythm", "Moon")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();

   // Hidden for Moon: that style always traces the real chest shape, so a "full block cube"
   // switch would contradict what is drawn.
   public final BooleanValue override = ValueBuilder.create(this, "Override")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.style.isCurrentMode("Moon"))
      .build()
      .getBooleanValue();

   public final FloatValue range = ValueBuilder.create(this, "Range")
      .setDefaultFloatValue(64.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(30.0F)
      .setMaxFloatValue(256.0F)
      .build()
      .getFloatValue();

   @EventTarget
   public void onRespawn(EventRespawn e) {
      this.openedChests.clear();
   }

   @EventTarget
   public void onPacket(EventPacket e) {
      if (e.getType() == EventType.RECEIVE && e.getPacket() instanceof ClientboundBlockEventPacket) {
         ClientboundBlockEventPacket packet = (ClientboundBlockEventPacket)e.getPacket();
         if ((packet.getBlock() == Blocks.CHEST || packet.getBlock() == Blocks.TRAPPED_CHEST) && packet.getB0() == 1 && packet.getB1() == 1) {
            this.openedChests.add(packet.getPos());
         }
      }
   }

   @EventTarget
   public void onTick(EventMotion e) {
      if (e.getType() == EventType.PRE) {
         ArrayList<BlockEntity> blockEntities = ChunkUtils.getLoadedBlockEntities().collect(Collectors.toCollection(ArrayList::new));
         this.renderBoundingBoxes.clear();
         double maxDistance = (double)this.range.getCurrentValue();
         double maxDistanceSq = maxDistance * maxDistance;
         for (BlockEntity blockEntity : blockEntities) {
            if (blockEntity instanceof ChestBlockEntity) {
               ChestBlockEntity chestBE = (ChestBlockEntity)blockEntity;
               if (mc.player != null && mc.player.position().distanceToSqr(Vec3.atCenterOf(chestBE.getBlockPos())) > maxDistanceSq) {
                  continue;
               }
               AABB box = this.getChestBox(chestBE);
               if (box != null) {
                  this.renderBoundingBoxes.add(box);
               }
            }
         }
      }
   }

   private AABB getChestBox(ChestBlockEntity chestBE) {
      BlockState state = chestBE.getBlockState();
      if (!state.hasProperty(ChestBlock.TYPE)) {
         return null;
      } else {
         ChestType chestType = (ChestType)state.getValue(ChestBlock.TYPE);
         if (chestType == ChestType.LEFT) {
            return null;
         } else {
            BlockPos pos = chestBE.getBlockPos();
            AABB box = this.getChestBounds(pos);
            if (chestType != ChestType.SINGLE) {
               BlockPos pos2 = pos.relative(ChestBlock.getConnectedDirection(state));
               if (BlockUtils.canBeClicked(pos2)) {
                  AABB box2 = this.getChestBounds(pos2);
                  box = box.minmax(box2);
               }
            }
            return box;
         }
      }
   }

   private AABB getChestBounds(BlockPos pos) {
      if (this.style.isCurrentMode("Naven") || this.style.isCurrentMode("Moon")
            || !this.override.getCurrentValue()) {
         return BlockUtils.getBoundingBox(pos);
      } else {
         return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0, pos.getY() + 1.0, pos.getZ() + 1.0);
      }
   }

   @EventTarget
   public void onRender(EventRender e) {
      PoseStack stack = e.getPMatrixStack();
      if (this.style.isCurrentMode("Naven")) {
         this.renderNaven(stack);
      } else if (this.style.isCurrentMode("Moon")) {
         this.renderMoon(stack);
      } else {
         this.renderStyled(stack);
      }
   }

   private void renderNaven(PoseStack stack) {
      stack.pushPose();
      Vec3 cameraPos = RenderUtils.getCameraPos();
      for (AABB box : this.renderBoundingBoxes) {
         BlockPos pos = BlockPos.containing(box.minX, box.minY, box.minZ);
         float[] color = this.openedChests.contains(pos) ? openedChestColor : chestColor;
         AABB relativeBox = box.move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
         Render3DUtils.filledBox(stack, relativeBox, color[0], color[1], color[2], 0.25F);
      }
      stack.popPose();
   }

   /**
    * Moon style: a glow, not a filled volume.
    *
    * <p>Concentric shells fading outwards build the halo; a crisp outline keeps the chest readable
    * without painting over it. The reference client draws this style as a true post-process glow,
    * but that needs a fullscreen pass per frame — this reproduces the look with a handful of cheap
    * quads instead.</p>
    */
   private void renderMoon(PoseStack stack) {
      Vec3 cameraPos = RenderUtils.getCameraPos();
      stack.pushPose();
      for (AABB box : this.renderBoundingBoxes) {
         BlockPos pos = BlockPos.containing(box.minX, box.minY, box.minZ);
         float[] color = this.openedChests.contains(pos) ? moonOpenedChestColor : moonChestColor;
         AABB relative = box.move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
         for (int layer = 3; layer >= 1; layer--) {
            Render3DUtils.filledBox(stack, relative.inflate(0.014 * layer),
                    color[0], color[1], color[2], 0.055F * layer);
         }
         Render3DUtils.outlinedBox(stack, relative.inflate(0.002), color[0], color[1], color[2], 0.85F);
      }
      stack.popPose();
   }

   private void renderStyled(PoseStack stack) {
      float[] baseColor = this.style.isCurrentMode("Rhythm") ? rhythmChestColor : zenChestColor;
      float[] openColor = this.style.isCurrentMode("Rhythm") ? rhythmOpenedChestColor : zenOpenedChestColor;
      float alpha = 0.25F;
      stack.pushPose();
      Vec3 cameraPos = RenderUtils.getCameraPos();
      for (AABB box : this.renderBoundingBoxes) {
         BlockPos pos = BlockPos.containing(box.minX, box.minY, box.minZ);
         float[] color = this.openedChests.contains(pos) ? openColor : baseColor;
         AABB relativeBox = box.move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
         Render3DUtils.filledBox(stack, relativeBox, color[0], color[1], color[2], alpha);
      }
      stack.popPose();
   }
}
