package tech.nilore.modules.impl.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.Resources;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

/** tomk-style nine-slot hotbar with selection animation and a compact item name above the selected slot. */
@ModuleInfo(
   name = "Hotbar",
   description = "Custom nine-slot hotbar",
   category = Category.RENDER
)
public class Hotbar extends Module {
   private static final Identifier TOMK_SHADOW = Identifier.fromNamespaceAndPath("nilore", "textures/gui/hotbar.png");
   private static final String TOMK_SHADOW_RESOURCE = "/assets/nilore/textures/gui/hotbar.png";
   private static TextureManager shadowOwner;
   private static boolean shadowReady;
   private static boolean shadowLoadFailed;
   private static final EquipmentSlot[] ARMOR_SLOTS = {
         EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
   };

   private final FloatValue xOffset = ValueBuilder.create(this, "X Offset")
      .setDefaultFloatValue(0.0F).setFloatStep(1.0F).setMinFloatValue(-300.0F).setMaxFloatValue(300.0F)
      .build().getFloatValue();
   private final FloatValue yOffset = ValueBuilder.create(this, "Y Offset")
      .setDefaultFloatValue(0.0F).setFloatStep(1.0F).setMinFloatValue(-300.0F).setMaxFloatValue(300.0F)
      .build().getFloatValue();
   private final FloatValue scale = ValueBuilder.create(this, "Scale")
      .setDefaultFloatValue(1.0F).setFloatStep(0.05F).setMinFloatValue(0.5F).setMaxFloatValue(2.0F)
      .build().getFloatValue();
   private final BooleanValue hotbar = ValueBuilder.create(this, "Hotbar")
      .setDefaultBooleanValue(true).build().getBooleanValue();
   private final BooleanValue armor = ValueBuilder.create(this, "Armor")
      .setDefaultBooleanValue(true).setVisibility(() -> this.hotbar.getCurrentValue())
      .build().getBooleanValue();
   private final float[] selection = new float[9];
   private long lastFrameNs;

   /** Other HUD hooks use this to decide whether the vanilla nine-slot bar is replaced. */
   public boolean isCustomHotbarEnabled() {
      return this.isEnabled() && this.hotbar.getCurrentValue();
   }

   public float getScaleValue() {
      return this.scale.getCurrentValue();
   }

   public float getXOffsetValue() {
      return this.xOffset.getCurrentValue();
   }

   public float getYOffsetValue() {
      return this.yOffset.getCurrentValue();
   }

   @EventTarget
   public void onRender(EventRender2D e) {
      if (!this.isCustomHotbarEnabled() || mc.player == null || mc.options == null || mc.level == null) {
         return;
      }

      GuiGraphics graphics = e.getGuiGraphics();
      Inventory inventory = mc.player.getInventory();
      int selected = inventory.getSelectedSlot();
      float scaleValue = this.scale.getCurrentValue();
      float spacing = 25.0F * scaleValue;
      float screenWidth = (float)mc.getWindow().getGuiScaledWidth();
      float screenHeight = (float)mc.getWindow().getGuiScaledHeight();
      float baseX = screenWidth * 0.5F + this.xOffset.getCurrentValue() - 110.0F * scaleValue;
      // Default to the vanilla band: item top is H-17, name sits below vanilla XP and above the item.
      float baseY = screenHeight - 19.0F * scaleValue + this.yOffset.getCurrentValue();

      this.updateSelectionAnimation(selected);
      this.renderTomkHotbar(graphics, inventory, selected, baseX, baseY, spacing, scaleValue);
      if (this.armor.getCurrentValue()) {
         this.renderArmorHud(graphics, baseX, baseY, spacing, scaleValue);
      }
   }

   private void updateSelectionAnimation(int selected) {
      long now = System.nanoTime();
      if (this.lastFrameNs == 0L) {
         java.util.Arrays.fill(this.selection, 0.0F);
         this.selection[selected] = 1.0F;
         this.lastFrameNs = now;
         return;
      }
      float dt = Math.min(0.05F, (now - this.lastFrameNs) / 1_000_000_000.0F);
      this.lastFrameNs = now;
      float factor = 1.0F - (float)Math.exp(-dt * 18.0F);
      for (int i = 0; i < this.selection.length; i++) {
         float target = i == selected ? 1.0F : 0.0F;
         this.selection[i] += (target - this.selection[i]) * factor;
      }
   }

   /** tomk Hotbar.kt shadows, with a smooth 1.5x scale animation on the selected item. */
   private void renderTomkHotbar(GuiGraphics graphics, Inventory inventory, int selected,
                                 float baseX, float baseY, float spacing, float scaleValue) {
      float itemY = baseY + 2.0F * scaleValue;
      float shadowSize = 30.0F * scaleValue;
      boolean drawShadow = ensureShadowTexture();
      for (int index = 0; index < 9; index++) {
         ItemStack stack = inventory.getItem(index);
         float itemX = baseX + index * spacing + 2.0F * scaleValue;
         int shadowX = Math.round(itemX - 7.0F * scaleValue);
         int shadowY = Math.round(itemY - 7.0F * scaleValue);
         int shadowPixels = Math.round(shadowSize);
         if (drawShadow) {
            graphics.blit(RenderPipelines.GUI_TEXTURED, TOMK_SHADOW, shadowX, shadowY, 0.0F, 0.0F,
                  shadowPixels, shadowPixels, 80, 80, 80, 80, -1);
            graphics.blit(RenderPipelines.GUI_TEXTURED, TOMK_SHADOW, shadowX, shadowY, 0.0F, 0.0F,
                  shadowPixels, shadowPixels, 80, 80, 80, 80, -1);
         }

         if (!stack.isEmpty()) {
            float amount = Math.max(0.0F, Math.min(1.0F, this.selection[index]));
            float pop = 1.0F + 0.5F * amount;
            Matrix3x2fStack pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(itemX + 8.0F * scaleValue, itemY + 8.0F * scaleValue);
            pose.scale(pop, pop);
            pose.translate(-8.0F * scaleValue, -8.0F * scaleValue);
            graphics.renderItem(stack, 0, 0);
            graphics.renderItemDecorations(mc.font, stack, 0, 0);
            pose.popMatrix();
         }

      }
   }

   /** Injection users do not expose the mod jar as a resource pack, so upload the PNG explicitly. */
   private static boolean ensureShadowTexture() {
      TextureManager manager = mc.getTextureManager();
      if (manager == null) {
         return false;
      }
      if (shadowReady && shadowOwner == manager) {
         return true;
      }
      if (shadowLoadFailed) {
         return false;
      }
      try (InputStream input = Resources.open(TOMK_SHADOW_RESOURCE)) {
         if (input == null) {
            throw new IOException("Missing hotbar shadow texture " + TOMK_SHADOW_RESOURCE);
         }
         ShadowTexture texture = new ShadowTexture(NativeImage.read(input));
         texture.upload();
         if (shadowOwner != null && shadowOwner != manager) {
            shadowOwner.release(TOMK_SHADOW);
         }
         manager.register(TOMK_SHADOW, texture);
         shadowOwner = manager;
         shadowReady = true;
         return true;
      } catch (IOException | RuntimeException error) {
         shadowLoadFailed = true;
         shadowReady = false;
         return false;
      }
   }

   private static final class ShadowTexture extends DynamicTexture {
      ShadowTexture(NativeImage pixels) {
         super(() -> "nilore hotbar shadow", pixels);
         this.sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
      }
   }

   /** Helmet, chestplate, leggings and boots stacked to the right of the nine slots, no background. */
   private void renderArmorHud(GuiGraphics graphics, float baseX, float baseY, float spacing, float scaleValue) {
      float slotStep = 18.0F * scaleValue;
      float x = baseX + 9.0F * spacing + 6.0F * scaleValue;
      float bottom = baseY + 18.0F * scaleValue;
      float top = bottom - ARMOR_SLOTS.length * slotStep + 2.0F * scaleValue;
      for (int i = 0; i < ARMOR_SLOTS.length; i++) {
         ItemStack stack = mc.player.getItemBySlot(ARMOR_SLOTS[i]);
         if (!stack.isEmpty()) {
            int itemX = Math.round(x);
            int itemY = Math.round(top + i * slotStep);
            graphics.renderItem(stack, itemX, itemY);
            graphics.renderItemDecorations(mc.font, stack, itemX, itemY);
         }
      }
   }
}
