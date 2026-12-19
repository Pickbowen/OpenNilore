package tech.nilore.modules.impl.combat;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.misc.AutoTools;
import tech.nilore.modules.impl.misc.KillSay;
import tech.nilore.modules.impl.misc.Teams;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.modules.impl.render.EspRenderTypes;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.modules.impl.render.arraylist.ArrayListRowRenderer;
import tech.nilore.modules.impl.render.Render3DUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.utils.AttackTracker;
import tech.nilore.utils.BlinkingPlayer;
import tech.nilore.utils.BoxRaytraceUtils;
import tech.nilore.utils.FriendManager;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.MillisTimer;
import tech.nilore.utils.NanoTimer;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.rotation.AimPointUtils;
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
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.animal.squid.Squid;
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
   public static boolean activeValue;
   public static int sprintStopTicks;
   public static boolean lastAttackSprint;
   public static final MillisTimer lastTimeUtil = new MillisTimer();
   private static final Map<Entity, Rotation> attackableTargets = new HashMap<>();
   ModeValue targetEsp = ValueBuilder.create(this, "Target ESP")
      .setModes("None", "NurikZapen", "Jello")
      .setDefaultModeIndex(1)
      .build()
      .getModeValue();
   BooleanValue attackPlayer = ValueBuilder.create(this, "Attack Player").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue attackInvisible = ValueBuilder.create(this, "Attack Invisible").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue attackAnimals = ValueBuilder.create(this, "Attack Animals").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue attackMobs = ValueBuilder.create(this, "Attack Mobs").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue moreParticles = ValueBuilder.create(this, "More Particles").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue keepSprint = ValueBuilder.create(this, "Keep Sprint").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue useAttackCooldown = ValueBuilder.create(this, "Attack Cooldown").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue waitForRod = ValueBuilder.create(this, "Check Auto FishRod").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue raycast = ValueBuilder.create(this, "RayCast").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue requireRaycastForRotation = ValueBuilder.create(this, "Rotation Only RayCast").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue rotationNoise = ValueBuilder.create(this, "Noise").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue autoDisable = ValueBuilder.create(this, "Auto Disable").setDefaultBooleanValue(false).build().getBooleanValue();
   FloatValue range = ValueBuilder.create(this, "Range")
      .setDefaultFloatValue(3.0F)
      .setFloatStep(0.01F)
      .setMinFloatValue(3.0F)
      .setMaxFloatValue(8.0F)
      .build()
      .getFloatValue();
   FloatValue searchRangeOffset = ValueBuilder.create(this, "Discover Offset")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(0.01F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(3.0F)
      .build()
      .getFloatValue();
   FloatValue minCps = ValueBuilder.create(this, "Min CPS")
      .setDefaultFloatValue(8.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   FloatValue maxCps = ValueBuilder.create(this, "Max CPS")
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   ModeValue targetMode = ValueBuilder.create(this, "Target Mode")
      .setModes("Switch", "Single", "Multi")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   FloatValue switchDelay = ValueBuilder.create(this, "Switch delay")
      .setDefaultFloatValue(500.0F)
      .setFloatStep(10.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(1000.0F)
      .setVisibility(() -> this.targetMode.isCurrentMode("Switch"))
      .build()
      .getFloatValue();
   ModeValue rotationMode = ValueBuilder.create(this, "Rotation Mode")
      .setModes("Normal", "Legit", "Better", "Smart", "None")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   ModeValue targetPriority = ValueBuilder.create(this, "Sorted by")
      .setModes("Closest Distance", "Lowest Armor", "Lowest Health")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   private final NanoTimer switchTimer = new NanoTimer();
   private Rotation targetRotation = new Rotation(0.0F, 0.0F);
   private boolean attackReady;
   private boolean hasTarget;
   private boolean canKeepSprinting = true;
   private double currentCps;
   private int targetIndex;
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
      this.hasTarget = false;
      this.attackReady = false;
      targets.clear();
      this.switchTimer.reset();
      target = null;
      aimingTarget = null;
      rotation = null;
      this.canKeepSprinting = true;
      attackableTargets.clear();
      this.targetIndex = 0;
      this.currentCps = this.nextCps();
      sprintStopTicks = 0;
      lastAttackSprint = false;
      nurikTextureLoadFailed = false;
   }

   @Override
   public void onDisable() {
      this.hasTarget = false;
      target = null;
      aimingTarget = null;
      rotation = null;
      this.canKeepSprinting = true;
      attackableTargets.clear();
      targets.clear();
      this.targetIndex = 0;
      sprintStopTicks = 0;
      lastAttackSprint = false;
   }

   @EventTarget
   public void onRespawn(EventRespawn e) {
      target = null;
      aimingTarget = null;
      rotation = null;
      this.attackReady = false;
      attackableTargets.clear();
      targets.clear();
      lastAttackSprint = false;
   }

   public float getAimRange() {
      return this.range.getCurrentValue();
   }

   @EventTarget(-128)
   public void onClientTick(EventClientTick event) {
      if (sprintStopTicks > 0) {
         sprintStopTicks--;
         if (sprintStopTicks == 0 && this.keepSprint.getCurrentValue() && mc.options != null) {
            mc.options.keySprint.setDown(true);
         }
      }

      if (mc == null || mc.player == null || mc.level == null) {
         return;
      }

      if (isValidImpl()) {
         return;
      }

      if (target == null || !target.isAlive() || !mc.player.hasLineOfSight(target)) {
         return;
      }

      if (this.raycast.getCurrentValue() && !this.isHoveredTarget(target) && !this.isValidAlt()) {
         return;
      }

      if (mc.player.isUsingItem()) {
         return;
      }

      if (this.attackReady) {
         this.performActionAlt();
         this.attackReady = false;
      }
   }

   @EventTarget(-100)
   public void onDisableRotation(EventDisableRotation event) {
      this.hasTarget = target != null;
      rotation = null;
      if (mc == null || mc.player == null || mc.level == null) {
         return;
      }

      if (isValidImpl()) {
         this.clear();
         aimingTarget = null;
         return;
      }

      this.performActionSafe();
      if (!targets.isEmpty()) {
         this.performActionCustom();
         if (target != null && target.isAlive() && mc.player.hasLineOfSight(target)) {
            this.performActionDirect();
            this.attackReady = true;
         }
      }

      aimingTarget = target;
   }

   @EventTarget
   public void onRunTicks(EventRunTicks event) {
      if (event.getType() != EventType.PRE || mc.player == null || mc.level == null) {
         return;
      }

      if (isValidImpl()) {
         this.clear();
      }

      if (this.autoDisable.getCurrentValue()) {
         if (!mc.player.isAlive()) {
            this.setEnabled(false);
            return;
         }

         if (mc.player.tickCount <= 1) {
            this.setEnabled(false);
         }
      }
   }

   @EventTarget
   public void onClientPlayer(EventUpdate event) {
      if (mc.player != null) {
         this.setSuffix(this.targetMode.getCurrentMode());
      }
   }

   private void performActionAlt() {
      if (mc.player == null
         || mc.player.isUsingItem()
         || isValidImpl()
         || mc.player.getMainHandItem().is(Items.ENDER_PEARL)) {
         return;
      }

      if (this.useAttackCooldown.getCurrentValue() && mc.player.getAttackStrengthScale(0.0F) < 1.0F) {
         return;
      }

      if (target == null || !target.isAlive()) {
         return;
      }

      AutoTools autoTool = module(AutoTools.class);
      if (autoTool != null && autoTool.isEnabled()) {
         autoTool.performActionEx();
      }

      long delayMs = this.currentCps <= 0.0 ? Long.MAX_VALUE : (long)(1000.0 / this.currentCps);
      if (lastTimeUtil.hasElapsed(delayMs)) {
         this.currentCps = this.nextCps();
         if (this.isValidAlt() && !attackableTargets.isEmpty()) {
            for (Entity entity : attackableTargets.keySet()) {
               this.updateEntity(entity);
            }

            lastTimeUtil.reset();
            return;
         }

         if (this.keepSprint.getCurrentValue()
            && !this.canKeepSprinting
            && mc.player.isSprinting()
            && Velocity.count <= 0
            && !Velocity.activeValue
            && (!mc.player.onGround() || !mc.options.keyJump.isDown())) {
            this.performActionImpl();
            return;
         }

         this.updateEntity(target);
         lastTimeUtil.reset();
         activeValue = (Boolean)Access.get(mc.player, "wasSprinting");
      }

      if (Criticals.mode != null
         && Criticals.mode.isCurrentMode("Packet")
         && Velocity.count <= 0
         && mc.player.getDeltaMovement().y < 0.0
         && criticalsEnabled()
         && !mc.player.onGround()) {
         this.performActionImpl();
      }
   }

   private double nextCps() {
      double min = (double)((int)this.minCps.getCurrentValue());
      double max = (double)((int)this.maxCps.getCurrentValue());
      return min < max ? min + (max - min) * ThreadLocalRandom.current().nextDouble() : min;
   }

   private void performActionImpl() {
      mc.player.setSprinting(false);
      mc.options.keySprint.setDown(false);
      sprintStopTicks = 2;
   }

   private void updateEntity(Entity entity) {
      if (AttackTracker.INSTANCE.getHeight() < 20) {
         boolean sprinting = (Boolean)Access.get(mc.player, "wasSprinting");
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

      this.canKeepSprinting = false;
   }

   private void performActionDirect() {
      if (target == null) {
         rotation = null;
         return;
      }

      if (this.isValidAlt()) {
         if (!attackableTargets.isEmpty()) {
            this.targetRotation = attackableTargets.get(target);
            if (this.targetRotation != null) {
               rotation = this.targetRotation.toVec2f();
            }
         }

         return;
      }

      double reach = (double)this.range.getCurrentValue();
      Rotation computed = switch (this.rotationMode.getCurrentMode()) {
         case "Normal" -> RotationUtils.computeRotation(
            mc.player.getEyePosition(),
            BoxRaytraceUtils.computePosition(mc.player.getEyePosition(), target.getBoundingBox()),
            this.rotationNoise.getCurrentValue()
         );
         case "Legit" -> RotationUtils.raycast(target, reach, 0.0, 1.0F);
         case "Better" -> RotationUtils.raycast(mc.player, target, reach);
         case "Smart" -> AimPointUtils.computeRotation(
            AimPointUtils.getInner(mc.player, target, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false))
         );
         default -> null;
      };

      if (computed != null) {
         float sensitivity = ((Double)mc.options.sensitivity().get()).floatValue();
         float f2 = sensitivity * 0.6F + 0.2F;
         float f3 = f2 * f2 * f2 * 1.2F;
         computed.setYaw(computed.getYaw() - computed.getYaw() % f3);
         computed.setPitch(computed.getPitch() - computed.getPitch() % f3);
      }

      this.targetRotation = computed;
      if (computed != null
         && (!this.requireRaycastForRotation.getCurrentValue()
            || RotationUtils.isHovered(
               computed.getYaw(), computed.getPitch(), reach, target.getBoundingBox()
            ))) {
         rotation = computed.toVec2f();
      }
   }

   private void performActionSafe() {
      targets.clear();
      attackableTargets.clear();
      if (mc.level == null) {
         return;
      }

      if (!scaffoldEnabled()) {
         for (Entity entity : mc.level.entitiesForRendering()) {
            if (this.isValidTarget(entity)
               && this.computeDistance(entity)
                  <= (double)this.range.getCurrentValue() + (double)this.searchRangeOffset.getCurrentValue()) {
               targets.add(entity);
               if (this.isValidAlt()) {
                  Rotation multiRotation = AimPointUtils.computeRotation(
                     AimPointUtils.getInner(mc.player, entity, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false))
                  );
                  if (RotationUtils.isHovered(
                     multiRotation.getYaw(), multiRotation.getPitch(), (double)this.range.getCurrentValue(), entity.getBoundingBox()
                  )) {
                     attackableTargets.put(entity, multiRotation);
                  }
               }
            }
         }
      }

      if (targets.isEmpty()) {
         target = null;
         this.canKeepSprinting = true;
         attackableTargets.clear();
      } else {
         targets.sort(Comparator.comparingDouble(this::computeDistanceEx));
      }
   }

   private double computeDistance(Entity entity) {
      Vec3 eye = mc.player.getEyePosition();
      return BoxRaytraceUtils.computePosition(eye, entity.getBoundingBox()).distanceTo(eye);
   }

   private double computeDistanceEx(Entity entity) {
      if (mc.player != null && entity instanceof LivingEntity living) {
         return switch (this.targetPriority.getCurrentMode()) {
            case "Lowest Health" -> (double)living.getHealth();
            case "Lowest Armor" -> (double)living.getArmorValue();
            default -> (double)mc.player.distanceTo(entity);
         };
      } else {
         return Double.MAX_VALUE;
      }
   }

   private void performActionCustom() {
      if (targets.isEmpty()) {
         return;
      }

      if (this.targetIndex >= targets.size()) {
         this.targetIndex = 0;
      }

      target = this.computeDistance(targets.get(this.targetIndex)) <= (double)this.range.getCurrentValue()
         ? targets.get(this.targetIndex)
         : targets.get(0);
      if (targets.size() > 1
         && this.targetMode.isCurrentMode("Switch")
         && this.switchTimer.hasTimePassedDouble((double)this.switchDelay.getCurrentValue())) {
         this.targetIndex++;
         this.switchTimer.reset();
      }

      if (targets.size() > 1
         && this.targetMode.isCurrentMode("Single")
         && (this.computeDistance(target)
               > (double)this.range.getCurrentValue() + (double)this.searchRangeOffset.getCurrentValue()
            || !target.isAlive())) {
         this.targetIndex++;
      }
   }

   private void clear() {
      target = null;
      this.canKeepSprinting = true;
      attackableTargets.clear();
      this.attackReady = false;
      rotation = null;
   }

   public boolean isHoveredTarget(Entity entity) {
      if (entity == null) {
         return false;
      }

      Rotation active = RotationManager.getActiveRotation();
      return RotationUtils.isHovered(active.getYaw(), active.getPitch(), (double)this.range.getCurrentValue(), entity.getBoundingBox())
         && mc.screen == null;
   }

   private boolean isValidImpl() {
      return mc.player != null
         && (mc.player.getMainHandItem().is(Items.END_CRYSTAL) || mc.player.getOffhandItem().is(Items.END_CRYSTAL));
   }

   private boolean isValidAlt() {
      return this.targetMode.isCurrentMode("Multi");
   }

   public static boolean keepSprintEnabled() {
      Module module = Nilore.getInstance().getModuleManager().getModule(Aura.class);
      return module instanceof Aura aura && aura.isEnabled() && aura.keepSprint.getCurrentValue();
   }

   public static void resetAttackTimer() {
      lastTimeUtil.reset();
   }

   public boolean isValidTarget(Entity entity) {
      if (entity == mc.player) {
         return false;
      } else if (entity instanceof LivingEntity living) {
         if (living instanceof BlinkingPlayer) {
            return false;
         } else {
            AntiBots module = (AntiBots)Nilore.getInstance().getModuleManager().getModule(AntiBots.class);
            boolean bot = entity instanceof Player
               && module != null
               && module.isEnabled()
               && (AntiBots.isBot(entity) || AntiBots.isBedWarsBot(entity));
            if (!bot) {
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
                     && !(entity instanceof Animal)
                     && !(entity instanceof Squid)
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

   private static boolean scaffoldEnabled() {
      Scaffold scaffold = module(Scaffold.class);
      return scaffold != null && scaffold.isEnabled();
   }

   private static boolean criticalsEnabled() {
      Criticals criticals = module(Criticals.class);
      return criticals != null && criticals.isEnabled();
   }

   private static <T extends Module> T module(Class<T> type) {
      try {
         Module found = Nilore.getInstance().getModuleManager().getModule(type);
         return type.isInstance(found) ? type.cast(found) : null;
      } catch (RuntimeException e) {
         return null;
      }
   }
}
