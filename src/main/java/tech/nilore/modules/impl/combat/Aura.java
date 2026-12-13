package tech.nilore.modules.impl.combat;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleManager;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.misc.KillSay;
import tech.nilore.modules.impl.misc.Teams;
import tech.nilore.modules.impl.move.Blink;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.modules.impl.move.Stuck;
import tech.nilore.modules.impl.render.EspRenderTypes;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.modules.impl.render.arraylist.ArrayListRowRenderer;
import tech.nilore.modules.impl.render.Render3DUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.utils.BlinkingPlayer;
import tech.nilore.utils.AttackTracker;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.CpsManager;
import tech.nilore.utils.FriendManager;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import tech.nilore.utils.Resources;

@ModuleInfo(
   name = "KillAura",
   description = "Automatically attacks entities",
   category = Category.COMBAT
)
public class Aura extends Module {
   private static final int JELLO_RINGS = 4;
   private static final double JELLO_GRADIENT_HEIGHT = 4.2;
   private static final float JELLO_END_ALPHA = 0.6F;
   private static final double JELLO_RING_WIDTH = 0.01;
   private static final Identifier NURIK_CAPTURE_TEXTURE = Identifier.fromNamespaceAndPath("nilore", "nurik/capture");
   private static final String NURIK_CAPTURE_ASSET = "/assets/nilore/nurik/capture.png";
   private static boolean nurikTextureLoaded;
   private static boolean nurikTextureLoadFailed;
   public static Entity target;
   public static Entity aimingTarget;
   public static List<Entity> targets = new ArrayList<>();
   public static Vector2f rotation;
   ModeValue targetEsp = ValueBuilder.create(this, "Target ESP")
      .setModes("None", "NurikZapen", "Jello")
      .setDefaultModeIndex(1)
      .build()
      .getModeValue();
   BooleanValue attackPlayer = ValueBuilder.create(this, "Attack Player").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue attackInvisible = ValueBuilder.create(this, "Attack Invisible").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue attackAnimals = ValueBuilder.create(this, "Attack Animals").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue attackMobs = ValueBuilder.create(this, "Attack Mobs").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue multi = ValueBuilder.create(this, "Multi Attack").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue infSwitch = ValueBuilder.create(this, "Infinity Switch").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue preferBaby = ValueBuilder.create(this, "Prefer Baby").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue moreParticles = ValueBuilder.create(this, "More Particles").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue keepSprint = ValueBuilder.create(this, "Keep Sprint").setDefaultBooleanValue(false).build().getBooleanValue();
   FloatValue aimRange = ValueBuilder.create(this, "Aim Range")
      .setDefaultFloatValue(5.0F)
      .setFloatStep(0.1F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(6.0F)
      .build()
      .getFloatValue();
   FloatValue aps = ValueBuilder.create(this, "Attack Per Second")
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   FloatValue switchSize = ValueBuilder.create(this, "Switch Size")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(5.0F)
      .setVisibility(() -> !this.infSwitch.getCurrentValue())
      .build()
      .getFloatValue();
   FloatValue switchAttackTimes = ValueBuilder.create(this, "Switch Delay (Attack Times)")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(10.0F)
      .build()
      .getFloatValue();
   FloatValue fov = ValueBuilder.create(this, "FoV")
      .setDefaultFloatValue(360.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(10.0F)
      .setMaxFloatValue(360.0F)
      .build()
      .getFloatValue();
   FloatValue hurtTime = ValueBuilder.create(this, "Hurt Time")
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10.0F)
      .build()
      .getFloatValue();
   ModeValue rotationMode = ValueBuilder.create(this, "Rotation Mode")
      .setModes("Normal", "Legit", "Better", "Smart", "None")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   ModeValue priority = ValueBuilder.create(this, "Priority").setModes("Health", "FoV", "Range").build().getModeValue();
   RotationUtils.Data lastRotationData;
   RotationUtils.Data rotationData;
   int attackTimes = 0;
   private long lastAttackMs = 0L;
   private double currentCps = 8.0;
   private int index;
   private boolean canKeepSprinting = true;
   /**
    * Ticks during which the sprint must stay stopped.
    *
    * <p>Vanilla refuses to crit while sprinting — {@code Player.attack} guards the crit branch with
    * {@code !isSprinting()} — so keep-sprint has to drop the sprint for the swing that is supposed to
    * crit. Counting ticks here is what makes the stop stick: it keeps the Sprint module from
    * re-pressing the key, and it forces {@code EventSprinting} to announce the stop. Without it the
    * head and tail sprint state match again and no STOP packet is ever emitted.</p>
    */
   public static int sprintStopTicks;
   private boolean attackReady;
   /** Sprint state the last swing was thrown with (reference: {@code KillAura.lastAttackSprint}). */
   public static boolean lastAttackSprint;
   private double jelloDirection = 1.0;
   private double jelloYPos;
   private double jelloProgress;
   private long jelloLastMs = System.currentTimeMillis();
   private long jelloLastFrameMs;
   private Entity jelloLastEntity;

   @EventTarget
   public void onRender(EventRender e) {
      if (this.targetEsp.isCurrentMode("None")) {
         return;
      }

      Entity entity = aimingTarget;
      if (entity == null || mc.gameRenderer == null || mc.player == null) {
         return;
      }

      PoseStack poseStack = e.getPMatrixStack();
      float partialTick = e.getRenderPartialTicks();
      poseStack.pushPose();
      Vec3 cameraPos = RenderUtils.getCameraPos();
      poseStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
      Vec3 offset = this.interpolationOffset(entity);
      switch (this.targetEsp.getCurrentMode()) {
         case "NurikZapen":
            this.renderNurikZapen(poseStack, entity, partialTick);
            break;
         case "Jello":
            this.renderJello(poseStack, entity, partialTick);
            break;
         default:
            break;
      }

      poseStack.popPose();
   }

   private Vec3 interpolationOffset(Entity entity) {
      Vec3 playerDelta = mc.player.getDeltaMovement();
      return new Vec3(
         entity.getX() - entity.xo + playerDelta.x + 0.005,
         entity.getY() - entity.yo + playerDelta.y - 0.002,
         entity.getZ() - entity.zo + playerDelta.z + 0.005
      );
   }

   private static Vec3 interpolatedPos(Entity entity, float partialTick) {
      return new Vec3(
         Mth.lerp((double)partialTick, entity.xo, entity.getX()),
         Mth.lerp((double)partialTick, entity.yo, entity.getY()),
         Mth.lerp((double)partialTick, entity.zo, entity.getZ())
      );
   }

   private static AABB interpolatedAABB(Entity entity, float partialTick) {
      Vec3 pos = interpolatedPos(entity, partialTick);
      double halfWidth = (double)entity.getBbWidth() / 2.0;
      return new AABB(pos.x - halfWidth, pos.y, pos.z - halfWidth, pos.x + halfWidth, pos.y + (double)entity.getBbHeight(), pos.z + halfWidth);
   }




   private static void ensureNurikCaptureTexture() {
      if (nurikTextureLoaded || nurikTextureLoadFailed) {
         return;
      }

      try (InputStream inputStream = Resources.open(NURIK_CAPTURE_ASSET)) {
         if (inputStream == null) {
            nurikTextureLoadFailed = true;
            return;
         }

         DynamicTexture texture = new DynamicTexture(() -> "nurik_capture", NativeImage.read(inputStream));
         texture.upload();
         mc.getTextureManager().register(NURIK_CAPTURE_TEXTURE, texture);
         nurikTextureLoaded = true;
      } catch (IOException | RuntimeException exception) {
         nurikTextureLoadFailed = true;
      }
   }

   private void renderNurikZapen(PoseStack poseStack, Entity entity, float partialTick) {
      ensureNurikCaptureTexture();
      if (!nurikTextureLoaded) {
         return;
      }

      double x = Mth.lerp((double)partialTick, entity.xo, entity.getX());
      double y = Mth.lerp((double)partialTick, entity.yo, entity.getY()) + entity.getEyeHeight() * 0.5F;
      double z = Mth.lerp((double)partialTick, entity.zo, entity.getZ());
      poseStack.pushPose();
      poseStack.translate(x, y, z);
      poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - mc.gameRenderer.getMainCamera().yRot()));
      poseStack.mulPose(Axis.XP.rotationDegrees(-mc.gameRenderer.getMainCamera().xRot()));
      poseStack.mulPose(Axis.ZP.rotationDegrees((float)((System.currentTimeMillis() / 5.0) % 360.0)));
      float size = 0.75F;
      float[][] corners = new float[][]{{-size, size, 0.0F, 0.0F}, {size, size, 1.0F, 0.0F}, {size, -size, 1.0F, 1.0F}, {-size, -size, 0.0F, 1.0F}};
      int[] colors = nurikCornerColors();
      Matrix4f matrix = poseStack.last().pose();
      Render3DUtils.drawMesh(
         EspRenderTypes.texturedQuads(NURIK_CAPTURE_TEXTURE),
         VertexFormat.Mode.QUADS,
         DefaultVertexFormat.POSITION_TEX_COLOR,
         buffer -> {
            for (int i = 0; i < corners.length; i++) {
               int color = colors[i];
               buffer.addVertex(matrix, corners[i][0], corners[i][1], 0.0F)
                  .setUv(corners[i][2], corners[i][3])
                  .setColor(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, 200);
            }
         }
      );

      poseStack.popPose();
   }

   private static double easeInOutCubic(double x) {
      return x < 0.5 ? 4.0 * x * x * x : 1.0 - Math.pow(-2.0 * x + 2.0, 3.0) / 2.0;
   }

   private static int[] nurikCornerColors() {
      int[] colors = new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF};
      HUD hud;
      try {
         Module hudModule = Nilore.getInstance().getModuleManager().getModule(HUD.class);
         hud = hudModule instanceof HUD cast ? cast : null;
         if (hud == null) {
            return colors;
         }
      } catch (RuntimeException e) {
         return colors;
      }
      if (hud == null || !hud.rainbow.getCurrentValue()) {
         return colors;
      }

      double base = ArrayListRowRenderer.position(
         System.currentTimeMillis(), (int)hud.rainbowSpeed.getCurrentValue(), 0, 0);
      int custom1 = ArrayListRowRenderer.packColor(
         hud.customColor1R.getCurrentValue(), hud.customColor1G.getCurrentValue(), hud.customColor1B.getCurrentValue());
      int custom2 = ArrayListRowRenderer.packColor(
         hud.customColor2R.getCurrentValue(), hud.customColor2G.getCurrentValue(), hud.customColor2B.getCurrentValue());
      float[] fractions = new float[]{0.0F, 0.33F, 0.67F, 1.0F};
      for (int i = 0; i < colors.length; i++) {
         colors[i] = ArrayListRowRenderer.rowColorAt(
            base + fractions[i] * 0.5,
            hud.gradientTheme.getCurrentMode(),
            hud.gradientSaturation.getCurrentValue(),
            hud.gradientBrightness.getCurrentValue(),
            custom1,
            custom2
         );
      }
      return colors;
   }

   private void renderJello(PoseStack poseStack, Entity entity, float partialTick) {
      long now = System.currentTimeMillis();
      long frameDelta = now - this.jelloLastFrameMs;
      this.jelloLastFrameMs = now;
      if (entity != this.jelloLastEntity || frameDelta > 200L) {
         this.jelloLastEntity = entity;
         this.jelloLastMs = now;
         this.jelloDirection = 1.0;
         this.jelloProgress = 0.0;
         this.jelloYPos = 0.0;
         frameDelta = 0L;
      } else if (now - this.jelloLastMs >= 1000L) {
         this.jelloDirection = -this.jelloDirection;
         this.jelloLastMs = now;
      }

      long elapsed = this.jelloDirection > 0 ? now - this.jelloLastMs : 1000L - (now - this.jelloLastMs);
      this.jelloProgress = Mth.clamp((double)elapsed / 1000.0, 0.0, 1.0);
      AABB box = interpolatedAABB(entity, partialTick);
      Vec3 pos = interpolatedPos(entity, partialTick);
      double radius = Math.max(box.maxX - box.minX - 0.2, 0.02);
      double height = box.maxY - box.minY;
      double lastY = this.jelloYPos;
      this.jelloYPos = easeInOutCubic(this.jelloProgress) * height;
      double shift = this.jelloDirection > 0 ? this.jelloYPos - lastY : lastY - this.jelloYPos;
      if (shift < 0.0 || shift > 0.12 || frameDelta > 80L) {
         shift = 0.0;
      }

      double deltaY = shift * -this.jelloDirection * JELLO_GRADIENT_HEIGHT;
      double bottomY = pos.y + this.jelloYPos;
      double trailTopY = bottomY + deltaY;
      double innerRadius = radius - JELLO_RING_WIDTH;
      Matrix4f matrix = poseStack.last().pose();
      Render3DUtils.drawMesh(EspRenderTypes.filledBox(), VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR, buffer -> {
         for (int i = 0; i < 360; i++) {
            double a1 = Math.toRadians((double)i);
            double a2 = Math.toRadians((double)(i + 1));
            float x1 = (float)(pos.x - Math.sin(a1) * radius);
            float z1 = (float)(pos.z + Math.cos(a1) * radius);
            float x2 = (float)(pos.x - Math.sin(a2) * radius);
            float z2 = (float)(pos.z + Math.cos(a2) * radius);
            buffer.addVertex(matrix, x1, (float)trailTopY, z1).setColor(1.0F, 1.0F, 1.0F, 0.0F);
            buffer.addVertex(matrix, x1, (float)bottomY, z1).setColor(1.0F, 1.0F, 1.0F, JELLO_END_ALPHA);
            buffer.addVertex(matrix, x2, (float)bottomY, z2).setColor(1.0F, 1.0F, 1.0F, JELLO_END_ALPHA);
            buffer.addVertex(matrix, x2, (float)trailTopY, z2).setColor(1.0F, 1.0F, 1.0F, 0.0F);
            float ox1 = (float)(pos.x - Math.sin(a1) * radius);
            float oz1 = (float)(pos.z + Math.cos(a1) * radius);
            float ix1 = (float)(pos.x - Math.sin(a1) * innerRadius);
            float iz1 = (float)(pos.z + Math.cos(a1) * innerRadius);
            float ox2 = (float)(pos.x - Math.sin(a2) * radius);
            float oz2 = (float)(pos.z + Math.cos(a2) * radius);
            float ix2 = (float)(pos.x - Math.sin(a2) * innerRadius);
            float iz2 = (float)(pos.z + Math.cos(a2) * innerRadius);
            for (int ring = 0; ring < JELLO_RINGS; ring++) {
               float ringY = (float)(bottomY + deltaY * (double)ring / (double)(JELLO_RINGS - 1));
               buffer.addVertex(matrix, ox1, ringY, oz1).setColor(1.0F, 1.0F, 1.0F, 1.0F);
               buffer.addVertex(matrix, ix1, ringY, iz1).setColor(1.0F, 1.0F, 1.0F, 1.0F);
               buffer.addVertex(matrix, ix2, ringY, iz2).setColor(1.0F, 1.0F, 1.0F, 1.0F);
               buffer.addVertex(matrix, ox2, ringY, oz2).setColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
         }
      });
   }

   @Override
   public void onEnable() {
      rotation = null;
      this.index = 0;
      target = null;
      aimingTarget = null;
      targets.clear();
      this.canKeepSprinting = true;
      lastAttackSprint = false;
      nurikTextureLoadFailed = false;
   }

   @Override
   public void onDisable() {
      target = null;
      aimingTarget = null;
      this.canKeepSprinting = true;
      lastAttackSprint = false;
      // Static: leaving it set would keep Sprint blocked after the module is switched off.
      sprintStopTicks = 0;
      super.onDisable();
   }

   @EventTarget
   public void onRespawn(EventRespawn e) {
      target = null;
      aimingTarget = null;
      lastAttackSprint = false;
      this.toggle();
   }

   public float getAimRange() {
      return this.aimRange.getCurrentValue();
   }

   /**
    * Targeting stage. Runs inside the rotation veto event, i.e. after every pack-level swing of this
    * tick and before the rotation pass collects requests, so the angle chosen here is the one the
    * move packet carries and the interact packet uses.
    */
   @EventTarget(Priority.LOWEST)
   public void onTargeting(EventDisableRotation event) {
      if (mc.player != null) {
         if (mc.screen instanceof AbstractContainerScreen
            || Nilore.getInstance().getModuleManager().getModule(Stuck.class).isEnabled()
            || InventoryUtils.shouldDisableFeatures()) {
            target = null;
            aimingTarget = null;
            this.rotationData = null;
            rotation = null;
            this.lastRotationData = null;
            targets.clear();
            this.attackReady = false;
            this.canKeepSprinting = true;
            return;
         }

         boolean isSwitch = this.switchSize.getCurrentValue() > 1.0F;
         this.setSuffix(this.multi.getCurrentValue() ? "Multi" : (isSwitch ? "Switch" : "Single"));
         this.updateAttackTargets();
         aimingTarget = this.shouldPreAim();
         this.lastRotationData = this.rotationData;
         this.rotationData = null;
         if (aimingTarget != null) {
            this.rotationData = this.computeRotationData(aimingTarget);
            Vector2f base = this.rotationData == null ? null : this.rotationData.getRotation();
            rotation = base == null ? null : jitter(base);
         }

         if (targets.isEmpty()) {
            this.attackReady = false;
            target = null;
            this.canKeepSprinting = true;
            return;
         }

         if (this.index > targets.size() - 1) {
            this.index = 0;
         }

         if (targets.size() > 1
            && ((float)this.attackTimes >= this.switchAttackTimes.getCurrentValue() || this.rotationData != null && this.rotationData.getDistance() > 3.0)) {
            this.attackTimes = 0;

            for (int i = 0; i < targets.size(); i++) {
               this.index++;
               if (this.index > targets.size() - 1) {
                  this.index = 0;
               }

               Entity nextTarget = targets.get(this.index);
               RotationUtils.Data data = this.computeRotationData(nextTarget);
               if (data.getDistance() < 3.0) {
                  break;
               }
            }
         }

         if (this.index > targets.size() - 1 || !isSwitch) {
            this.index = 0;
         }

         target = targets.get(this.index);
         this.attackReady = true;
      }
   }

   /**
    * Attack dispatch. Runs right before {@code handleKeybinds}, i.e. after this tick's
    * {@code gameRenderer.pick} refreshed {@code hitResult} and after the rotation pass decided the
    * angle the move packet will carry. Attacking from the tick head instead resolves the hit against
    * the previous tick's crosshair and position, which reports reach as soon as knockback makes the
    * distance change quickly.
    *
    * <p>Runs after the pack-level swing of {@link Velocity}: that swing resets the attack timer, and
    * only a later aura can observe it. Swapping the order emits two interact packets in one tick.</p>
    */
   /**
    * Second attack window, after {@code sendPosition} has pushed this tick's move packet.
    *
    * <p>The interact packet is resolved against the position the server has when it reads it. Sent
    * before the move packet, that position is one tick old, which is what a hit registered at 2.9 on
    * the client turns into a 3.4 reach report. {@link #tickAttack()} keeps its own rate gate, so only
    * one of the two windows actually swings.</p>
    */
   @EventTarget(Priority.LOW)
   public void onClientTick(EventClientTick event) {
      // Ticked before any early return: the count has to expire even while a container is open, the
      // Stuck module is on or features are disabled, otherwise Sprint would stay blocked and the
      // player never sprints again.
      if (sprintStopTicks > 0) {
         sprintStopTicks--;
      }

      if (mc.player == null
         || mc.screen instanceof AbstractContainerScreen
         || Nilore.getInstance().getModuleManager().getModule(Stuck.class).isEnabled()
         || InventoryUtils.shouldDisableFeatures()) {
         return;
      }

      this.tickAttack();
   }

   private void tickAttack() {
      if (!this.attackReady) {
         return;
      }

      if (this.target == null
         || mc.player.isUsingItem()
         || Nilore.skipTasks.size() > 0
         || Nilore.getInstance().getModuleManager().getModule(Blink.class).isEnabled()) {
         return;
      }

      if (mc.player.getMainHandItem().is(Items.END_CRYSTAL)
         || mc.player.getOffhandItem().is(Items.END_CRYSTAL)
         || mc.player.getMainHandItem().is(Items.ENDER_PEARL)) {
         return;
      }

      if (!mc.player.hasLineOfSight(this.target)) {
         return;
      }

      if (System.currentTimeMillis() - this.lastAttackMs < (long)(1000.0 / this.currentCps)) {
         return;
      }

      this.currentCps = this.nextCps();
      if (CpsManager.cancelAttack()) {
         return;
      }

      // Reference KillAura:189-197. Vanilla refuses to crit while sprinting, so the swing that is
      // meant to crit has to happen with the sprint already dropped. This tick only stops the sprint
      // and returns — the next tick swings from a non-sprinting state, which is what lets the crit
      // land and what keeps the server from reading the hit as a sprint hit (sprint hits carry the
      // +0.5 knockback bonus and are what the anti-cheat flags during a fall).
      if (this.keepSprint.getCurrentValue()
         && !this.canKeepSprinting
         && mc.player.isSprinting()
         && Velocity.count <= 0
         && !Velocity.activeValue
         && (!mc.player.onGround() || !mc.options.keyJump.isDown())) {
         this.stopSprint();
         return;
      }

      if (!this.doAttack()) {
         return;
      }

      this.attackReady = false;
      CpsManager.click();
      this.lastAttackMs = System.currentTimeMillis();

      // Reference: the Criticals stop lands after the swing, so this tick's hit still carries the
      // sprint state and only the next tick falls for the packet crit.
      if (Criticals.isPacketMode()
         && Velocity.count <= 0
         && mc.player.getDeltaMovement().y < 0.0
         && !mc.player.onGround()) {
         this.stopSprint();
      }
   }

   private double nextCps() {
      double max = (double)this.aps.getCurrentValue();
      double min = Math.max(1.0, max * 0.8);
      return min + Math.random() * (max - min);
   }

   /** Reference: {@code KillAura.msTimer.reset()} after a Velocity-reduced swing. */
   public static void resetAttackTimer() {
      Module module = Nilore.getInstance().getModuleManager().getModule(Aura.class);
      if (module instanceof Aura aura) {
         aura.lastAttackMs = System.currentTimeMillis();
      }
   }

   /**
    * Reference {@code KeepSprint.canKeepSprint()} — level one of the two keep-sprint layers.
    *
    * <p>With no {@code KNOCKBACK} enchant on either hand the attack never actually stops the sprint,
    * so the call is swallowed outright instead of being rewritten. Level two
    * ({@link #keepSprintEnabled()}) forces the argument back to {@code true} for the enchanted case,
    * which is what {@code KillAura.keepSprint} does in the reference project.</p>
    */
   public static boolean canKeepSprint() {
      Module module = Nilore.getInstance().getModuleManager().getModule(Aura.class);
      if (!(module instanceof Aura aura) || !aura.isEnabled() || !aura.keepSprint.getCurrentValue()) {
         return false;
      }
      if (mc.player == null) {
         return false;
      }

      return InventoryUtils.getEnchantmentLevel(Enchantments.KNOCKBACK, mc.player.getMainHandItem()) <= 0
         && InventoryUtils.getEnchantmentLevel(Enchantments.KNOCKBACK, mc.player.getOffhandItem()) <= 0;
   }

   /** Level one under its previous name; kept so the older call sites read as before. */
   public static boolean keepSprintActive() {
      return canKeepSprint();
   }

   public static boolean keepSprintEnabled() {
      Module module = Nilore.getInstance().getModuleManager().getModule(Aura.class);
      return module instanceof Aura aura && aura.isEnabled() && aura.keepSprint.getCurrentValue();
   }

   public Entity shouldPreAim() {
      Entity target = Aura.target;
      if (target == null) {
         List<Entity> aimTargets = this.getTargets(false);
         if (!aimTargets.isEmpty()) {
            target = aimTargets.get(0);
         }
      }

      return target;
   }

   public boolean doAttack() {
      if (targets.isEmpty() || this.target == null) {
         return false;
      }

      // The swing always lands on the selected target. Swinging at whatever the crosshair happens to
      // pick instead lets a teammate or a farther mob absorb the hit: that entity was never validated
      // as a target and skipping the target bookkeeping leaves the switch state one hit behind.
      if (AntiBots.isBot(this.target)) {
         ChatUtils.addChatMessage("Attacking Bot!");
         return false;
      }

      if (this.multi.getCurrentValue()) {
         int attacked = 0;

         Vector2f aim = attackRotation();
         for (Entity entity : targets) {
            // Gate on the aimed ray actually entering the box. A distance test accepts targets the
            // server resolves as misses, which is what shows up as a hitbox or reach report.
            if (RotationUtils.canAttack(aim.x, aim.y, entity.getBoundingBox())) {
               this.attackEntity(entity);
               if (++attacked >= 2) {
                  break;
               }
            }
         }

         return attacked > 0;
      }

      // Attack range is the server's reach, not the aim range: aiming may legitimately point at a
      // target five blocks away, swinging at it does not.
      Vector2f aim = attackRotation();
      if (!RotationUtils.canAttack(aim.x, aim.y, this.target.getBoundingBox())) {
         return false;
      }

      this.attackEntity(this.target);
      return true;
   }

   public void updateAttackTargets() {
      ModuleManager modules = Nilore.getInstance().getModuleManager();
      if (modules.getModule(Scaffold.class).isEnabled()) {
         targets.clear();
         return;
      }

      targets = this.getTargets();
   }

   private RotationUtils.Data computeRotationData(Entity target) {
      return RotationUtils.getRotationDataToEntity(
         target,
         this.rotationMode.getCurrentMode(),
         false,
         (double)this.aimRange.getCurrentValue(),
         true,
         true
      );
   }

   /**
    * Adds sub-visual noise to the aimed angle. Synthetic rotations arrive as exact grid steps, and an
    * unchanged axis is what the "step-like aim" family keys on; real mouse input never produces either.
    */
   private static Vector2f jitter(Vector2f rotation) {
      float yaw = rotation.x + (float) ((Math.random() - 0.5) * 4.0E-3);
      float pitch = rotation.y + (float) ((Math.random() - 0.5) * 2.0E-3);
      return new Vector2f(yaw, pitch);
   }

   /**
    * The angle the move packet actually carries. Validating a swing against the requested angle is
    * wrong whenever another module wins the rotation arbitration: the interact packet then leaves at
    * a different angle than the one the hit was checked against.
    */
   private static Vector2f attackRotation() {
      Rotation active = RotationManager.getActiveRotation();
      return new Vector2f(active.getYaw(), active.getPitch());
   }

   public boolean isValidTarget(Entity entity) {
      if (entity == mc.player) {
         return false;
      } else if (entity instanceof LivingEntity living) {
         if (living instanceof BlinkingPlayer) {
            return false;
         } else {
            AntiBots module = (AntiBots)Nilore.getInstance().getModuleManager().getModule(AntiBots.class);
            if (module == null || !module.isEnabled() || !AntiBots.isBot(entity) && !AntiBots.isBedWarsBot(entity)) {
               if (Teams.isSameTeam(living)) {
                  return false;
               } else if (FriendManager.isFriend(living)) {
                  return false;
               } else if (living.isDeadOrDying() || living.getHealth() <= 0.0F) {
                  return false;
               } else if (entity instanceof ArmorStand) {
                  return false;
               } else if (entity.isInvisible() && !this.attackInvisible.getCurrentValue()) {
                  return false;
               } else if (entity instanceof Player && !this.attackPlayer.getCurrentValue()) {
                  return false;
               } else if (!(entity instanceof Player) || !((double)entity.getBbWidth() < 0.5) && !living.isSleeping()) {
                  if ((entity instanceof Mob || entity instanceof Slime || entity instanceof Bat || entity instanceof AbstractGolem)
                     && !this.attackMobs.getCurrentValue()) {
                     return false;
                  } else if ((entity instanceof Animal || entity instanceof Squid) && !this.attackAnimals.getCurrentValue()) {
                     return false;
                  } else {
                     return entity instanceof Villager && !this.attackAnimals.getCurrentValue() ? false : !(entity instanceof Player) || !entity.isSpectator();
                  }
               } else {
                  return false;
               }
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public boolean isValidAttack(Entity entity) {
      return this.isValidAttack(entity, true);
   }

   private boolean isValidAttack(Entity entity, boolean respectHurtTime) {
      if (!this.isValidTarget(entity)) {
         return false;
      } else if (respectHurtTime && entity instanceof LivingEntity living && (float)living.hurtTime > this.hurtTime.getCurrentValue()) {
         return false;
      } else {
         Vec3 closestPoint = RotationUtils.getClosestPoint(mc.player.getEyePosition(), entity.getBoundingBox());
         return closestPoint.distanceTo(mc.player.getEyePosition()) > (double)this.aimRange.getCurrentValue()
            ? false
            : RotationUtils.inFoV(entity, this.fov.getCurrentValue() / 2.0F);
      }
   }

   private void stopSprint() {
      mc.player.setSprinting(false);
      mc.options.keySprint.setDown(false);
      // Keep it stopped for two ticks: one for this tick's sendPosition to emit STOP, one for the
      // swing itself so it happens from a non-sprinting state.
      sprintStopTicks = 2;
   }

   public void attackEntity(Entity entity) {
      this.attackTimes++;
      this.canKeepSprinting = false;
      if (AttackTracker.INSTANCE.getHeight() < 20) {
         boolean sprinting = (Boolean) Access.get(mc.player, "wasSprinting");
         if (entity instanceof Player && !AntiBots.isBot(entity)) {
            KillSay.attackedPlayers.add(entity.getName().getString());
         }

         mc.gameMode.attack(mc.player, entity);
         mc.player.swing(InteractionHand.MAIN_HAND);
         AttackTracker.INSTANCE.performAction();
         if (this.moreParticles.getCurrentValue()) {
            mc.player.magicCrit(entity);
            mc.player.crit(entity);
         }

         lastAttackSprint = sprinting;
      }
   }

   private List<Entity> getTargets() {
      return this.getTargets(true);
   }

   private List<Entity> getTargets(boolean respectHurtTime) {
      Stream<Entity> stream = StreamSupport.<Entity>stream(mc.level.entitiesForRendering().spliterator(), true)
         .filter(entity -> entity instanceof Entity)
         .filter(entity -> this.isValidAttack(entity, respectHurtTime));
      List<Entity> possibleTargets = stream.collect(Collectors.toList());
      if (this.priority.isCurrentMode("Range")) {
         possibleTargets.sort(Comparator.comparingDouble(o -> (double)o.distanceTo(mc.player)));
      } else if (this.priority.isCurrentMode("FoV")) {
         possibleTargets.sort(
            Comparator.comparingDouble(o -> (double)RotationUtils.getDistanceBetweenAngles(attackRotation().x, RotationUtils.getRotations(o).x))
         );
      } else if (this.priority.isCurrentMode("Health")) {
         possibleTargets.sort(Comparator.comparingDouble(o -> o instanceof LivingEntity living ? (double)living.getHealth() : 0.0));
      }

      if (this.preferBaby.getCurrentValue() && possibleTargets.stream().anyMatch(entity -> entity instanceof LivingEntity && ((LivingEntity)entity).isBaby())) {
         possibleTargets.removeIf(entity -> !(entity instanceof LivingEntity) || !((LivingEntity)entity).isBaby());
      }

      possibleTargets.sort(Comparator.comparing(o -> o instanceof EndCrystal ? 0 : 1));
      return this.infSwitch.getCurrentValue()
         ? possibleTargets
         : possibleTargets.subList(0, (int)Math.min((float)possibleTargets.size(), this.switchSize.getCurrentValue()));
   }
}
