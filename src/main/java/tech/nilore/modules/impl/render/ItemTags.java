package tech.nilore.modules.impl.render;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventShader;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.misc.ChestStealer;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.MathUtils;
import tech.nilore.utils.ProjectionUtils;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import com.mojang.logging.LogUtils;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.slf4j.Logger;

@ModuleInfo(
   name = "ItemTags",
   description = "Show item tags.",
   category = Category.RENDER
)
public class ItemTags extends Module {
   private static final boolean DEBUG_COORDS = false;
   private static final Logger LOGGER = LogUtils.getLogger();
   private static long debugFrames;

   private final ConcurrentHashMap<ItemEntity, Vector2f> entityPositions = new ConcurrentHashMap<>();
   private final List<TagGroup> tagGroups = new ArrayList<>();
   private final List<Vector4f> blurMatrices = new ArrayList<>();
   private static final int backgroundColor1 = new Color(0, 0, 0, 40).getRGB();
   public FloatValue scale = ValueBuilder.create(this, "Scale")
      .setDefaultFloatValue(0.35F)
      .setFloatStep(0.01F)
      .setMinFloatValue(0.1F)
      .setMaxFloatValue(0.5F)
      .build()
      .getFloatValue();
   BooleanValue allItems = ValueBuilder.create(this, "All Items").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue godItems = ValueBuilder.create(this, "God Items")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.allItems.getCurrentValue())
      .build()
      .getBooleanValue();
   BooleanValue diamond = ValueBuilder.create(this, "Diamond")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.allItems.getCurrentValue())
      .build()
      .getBooleanValue();
   BooleanValue gold = ValueBuilder.create(this, "Gold")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.allItems.getCurrentValue())
      .build()
      .getBooleanValue();
   BooleanValue iron = ValueBuilder.create(this, "Iron")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.allItems.getCurrentValue())
      .build()
      .getBooleanValue();
   BooleanValue enderPearl = ValueBuilder.create(this, "Ender Pearl")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.allItems.getCurrentValue())
      .build()
      .getBooleanValue();
   BooleanValue goldenApple = ValueBuilder.create(this, "Golden Apple")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.allItems.getCurrentValue())
      .build()
      .getBooleanValue();
   BooleanValue usefulItem = ValueBuilder.create(this, "Useful Item")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> !this.allItems.getCurrentValue())
      .build()
      .getBooleanValue();

   public FloatValue mergeRadius = ValueBuilder.create(this, "Merge Radius")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(0.5F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(5.0F)
      .build()
      .getFloatValue();

   public FloatValue backgroundAlpha = ValueBuilder.create(this, "Background Alpha")
      .setDefaultFloatValue(0.15F)
      .setFloatStep(0.05F)
      .setMinFloatValue(0.05F)
      .setMaxFloatValue(1.0F)
      .build()
      .getFloatValue();

   private static String stripBrackets(String text) {
      if (text == null) return "";
      String s = text.trim();
      if (s.length() >= 2) {
         char first = s.charAt(0);
         char last = s.charAt(s.length() - 1);
         if ((first == '[' && last == ']') || (first == '【' && last == '】') || (first == '（' && last == '）') || (first == '(' && last == ')')) {
            s = s.substring(1, s.length() - 1).trim();
         }
      }
      return s.replace("[", "").replace("]", "").replace("【", "").replace("】", "");
   }

   private static boolean isEnchantedGoldenApple(ItemStack stack) {
      return stack.is(Items.ENCHANTED_GOLDEN_APPLE);
   }

   private static boolean isValidScreenPos(Vector2f pos) {
      if (pos == null) {
         return false;
      }

      float x = pos.getX();
      float y = pos.getY();
      return !Float.isNaN(x) && !Float.isInfinite(x) && !Float.isNaN(y) && !Float.isInfinite(y) && Math.abs(x) < 1.0E6F && Math.abs(y) < 1.0E6F;
   }

   private boolean isValidItem(ItemStack stack) {
      if (stack == null) {
         return false;
      } else if (stack.isEmpty()) {
         return false;
      } else if (this.allItems.getCurrentValue()) {
         return true;
      } else {
         if (this.godItems.getCurrentValue()) {
            if (InventoryUtils.isKBBall(stack)) {
               return true;
            }

            if (isEnchantedGoldenApple(stack)) {
               return true;
            }

            if (InventoryUtils.isGodAxe(stack)) {
               return true;
            }
         }

         if (this.diamond.getCurrentValue() && stack.getItem() == Items.DIAMOND) {
            return true;
         } else if (this.gold.getCurrentValue() && stack.getItem() == Items.GOLD_INGOT) {
            return true;
         } else if (this.iron.getCurrentValue() && stack.getItem() == Items.IRON_INGOT) {
            return true;
         } else if (this.enderPearl.getCurrentValue() && stack.getItem() == Items.ENDER_PEARL) {
            return true;
         } else if (this.goldenApple.getCurrentValue() && stack.getItem() == Items.GOLDEN_APPLE) {
            return true;
         } else {
            if (this.usefulItem.getCurrentValue()) {
               if (stack.getItem() instanceof BlockItem && stack.getCount() < 8) {
                  return false;
               }

               if ((stack.getItem() instanceof SnowballItem || stack.getItem() instanceof EggItem) && stack.getCount() < 3) {
                  return false;
               }

               if (ChestStealer.isItemUseful(stack)) {
                  return true;
               }
            }

            return false;
         }
      }
   }

   private boolean isGodItem(ItemStack stack) {
      if (InventoryUtils.isKBBall(stack)) {
         return true;
      } else if (isEnchantedGoldenApple(stack)) {
         return true;
      } else {
         return stack.getItem() instanceof EndCrystalItem ? true : InventoryUtils.isGodAxe(stack);
      }
   }

   private void updatePositions(float renderPartialTicks) {
      this.entityPositions.clear();
      this.tagGroups.clear();

      for (Entity entity : mc.level.entitiesForRendering()) {
         if (entity instanceof ItemEntity) {
            ItemEntity itemEntity = (ItemEntity)entity;
            if (this.isValidItem(itemEntity.getItem())) {
               double x = MathUtils.interpolate(renderPartialTicks, entity.xo, entity.getX());
               double y = MathUtils.interpolate(renderPartialTicks, entity.yo, entity.getY()) + (double)entity.getBbHeight() + 0.5;
               double z = MathUtils.interpolate(renderPartialTicks, entity.zo, entity.getZ());
               Vec3 worldPos = new Vec3(x, y, z);
               TagGroup group = null;
               double mergeDistance = (double)this.mergeRadius.getCurrentValue();
               double mergeDistanceSq = mergeDistance * mergeDistance;
               for (TagGroup g : this.tagGroups) {
                  if (mergeDistance > 0.0 && g.center.distanceToSqr(worldPos) <= mergeDistanceSq) {
                     group = g;
                     break;
                  }
               }
               if (group == null) {
                  group = new TagGroup(worldPos);
                  this.tagGroups.add(group);
               } else {
                  group.addCenterSample(worldPos);
               }
               group.addItem(itemEntity.getItem());
            }
         }
      }

      for (TagGroup group : this.tagGroups) {
         Vector2f vector = ProjectionUtils.project(group.center.x, group.center.y, group.center.z, renderPartialTicks);
         if (!isValidScreenPos(vector)) {
            continue;
         }
         vector.setY(vector.getY() - 2.0F);
         group.screenPos = vector;
      }

      if (DEBUG_COORDS && ++debugFrames % 60L == 0L) {
         Vec3 camera = RenderUtils.getCameraPos();
         Camera liveCamera = mc.getEntityRenderDispatcher().camera;
         LOGGER.info(
            "[ItemTags] partialTick={} scale={} groups={} items={} camera=({}, {}, {}) camYaw={} camPitch={} guiScaled={}x{} window={}x{} guiScale={}",
            renderPartialTicks,
            this.scale.getCurrentValue(),
            this.tagGroups.size(),
            this.entityPositions.size(),
            fmt(camera.x), fmt(camera.y), fmt(camera.z),
            fmt((double)liveCamera.yRot()), fmt((double)liveCamera.xRot()),
            mc.getWindow().getGuiScaledWidth(),
            mc.getWindow().getGuiScaledHeight(),
            mc.getWindow().getWidth(),
            mc.getWindow().getHeight(),
            mc.getWindow().getGuiScale()
         );

         for (TagGroup group : this.tagGroups) {
            if (group.screenPos != null) {
               LOGGER.info(
                  "[ItemTags] sample world=({}, {}, {}) screen=({}, {})",
                  fmt(group.center.x), fmt(group.center.y), fmt(group.center.z),
                  fmt(group.screenPos.x), fmt(group.screenPos.y)
               );
               break;
            }
         }
      }
   }

   private static String fmt(double value) {
      return String.format("%.2f", value);
   }

   @EventTarget
   public void update(EventRender event) {
      try {
         this.updatePositions(event.getRenderPartialTicks());
      } catch (Exception var3) {
      }
   }

   @EventTarget
   public void onShader(EventShader e) {
      if (e.getType() != EventType.BLUR && e.getType() != EventType.SHADOW && e.getType() != EventType.GLOW) {
         return;
      }
      float screenW = (float)mc.getWindow().getGuiScaledWidth();
      float screenH = (float)mc.getWindow().getGuiScaledHeight();
      for (Vector4f blurMatrix : this.blurMatrices) {
         float x1 = blurMatrix.x();
         float y1 = blurMatrix.y();
         float x2 = blurMatrix.z();
         float y2 = blurMatrix.w();
         if (!Float.isFinite(x1) || !Float.isFinite(y1) || !Float.isFinite(x2) || !Float.isFinite(y2)) {
            continue;
         }
         x1 = Mth.clamp(x1, 0.0F, screenW);
         y1 = Mth.clamp(y1, 0.0F, screenH);
         x2 = Mth.clamp(x2, 0.0F, screenW);
         y2 = Mth.clamp(y2, 0.0F, screenH);
         if (Math.abs(x2 - x1) < 0.5F || Math.abs(y2 - y1) < 0.5F) {
            continue;
         }
         RenderUtils.drawRoundedRect(e.getStack(), x1, y1, x2 - x1, y2 - y1, 4.0F, 1073741824);
      }
   }

   @EventTarget
   public void on2DRender(EventRender2D e) {
      try {
         GuiGraphics guiGraphics = e.getGuiGraphics();
         this.blurMatrices.clear();

         CustomTextRenderer harmony = Fonts.harmony;
         double textScale = (double)this.scale.getCurrentValue();
         float lineHeight = (float)harmony.getHeight(true, textScale);

         for (TagGroup group : this.tagGroups) {
            if (group == null || group.screenPos == null) continue;
            Vector2f renderPositions = group.screenPos;
            List<TagLine> lines = group.buildLines();
            if (lines.isEmpty()) continue;

            float maxWidth = 0.0F;
            for (TagLine line : lines) {
               maxWidth = Math.max(maxWidth, harmony.getWidth(line.text, textScale));
            }
            float allWidth = maxWidth + 8.0F;
            float totalHeight = lines.size() * (lineHeight * 0.9F) + 4.0F;
            float boxTop = renderPositions.y - totalHeight;
            float boxLeft = renderPositions.x - allWidth / 2.0F;
            float boxRight = renderPositions.x + allWidth / 2.0F;

            this.blurMatrices.add(new Vector4f(renderPositions.x - allWidth / 2.0F, boxTop, renderPositions.x + allWidth / 2.0F, renderPositions.y));

            guiGraphics.pose().pushMatrix();
            int backgroundColor = (int)(Mth.clamp(this.backgroundAlpha.getCurrentValue(), 0.0F, 1.0F) * 255.0F) << 24;
            RenderUtils.drawRoundedRect(
               guiGraphics, boxLeft, boxTop, allWidth, renderPositions.y - boxTop, 4.0F, backgroundColor
            );
            float tY = boxTop + 2.0F;
            for (TagLine line : lines) {
               float lineWidth = harmony.getWidth(line.text, textScale);
               harmony.render(
                  guiGraphics,
                  line.text,
                  (double)(renderPositions.x - lineWidth / 2.0F),
                  (double)tY,
                  line.color,
                  true,
                  textScale
               );
               tY += lineHeight * 0.9F;
            }
            guiGraphics.pose().popMatrix();
         }
      } catch (Exception var9) {
      }
   }

   private static class TagLine {
      private final String text;
      private final Color color;

      private TagLine(String text, Color color) {
         this.text = text;
         this.color = color;
      }
   }

   private class TagGroup {
      private Vec3 center;
      private int centerSamples = 1;
      private Vector2f screenPos;
      private final Map<String, LineData> items = new HashMap<>();
      private int totalCount = 0;

      private TagGroup(Vec3 center) {
         this.center = center;
      }

      private void addCenterSample(Vec3 pos) {
         int next = this.centerSamples + 1;
         this.center = new Vec3(
            (this.center.x * this.centerSamples + pos.x) / (double)next,
            (this.center.y * this.centerSamples + pos.y) / (double)next,
            (this.center.z * this.centerSamples + pos.z) / (double)next
         );
         this.centerSamples = next;
      }

      private void addItem(ItemStack stack) {
         if (stack == null || stack.isEmpty()) return;
         String name = stripBrackets(stack.getDisplayName().getString());
         LineData data = this.items.get(name);
         int c = stack.getCount();
         this.totalCount += c;
         if (data == null) {
            this.items.put(name, new LineData(c, isGodItem(stack)));
         } else {
            data.count += c;
            data.godItem = data.godItem || isGodItem(stack);
         }
      }

      private List<TagLine> buildLines() {
         List<TagLine> out = new ArrayList<>();
         if (this.items.isEmpty()) return out;
         List<Map.Entry<String, LineData>> entries = new ArrayList<>(this.items.entrySet());
         entries.sort(Comparator.<Map.Entry<String, LineData>>comparingInt(e -> -e.getValue().count).thenComparing(Map.Entry::getKey));

         for (Map.Entry<String, LineData> entry : entries) {
            String text = entry.getKey() + " * " + entry.getValue().count;
            Color color = entry.getValue().godItem ? Color.RED : Color.WHITE;
            out.add(new TagLine(text, color));
         }

         return out;
      }
   }

   private static class LineData {
      private int count;
      private boolean godItem;

      private LineData(int count, boolean godItem) {
         this.count = count;
         this.godItem = godItem;
      }
   }
}
