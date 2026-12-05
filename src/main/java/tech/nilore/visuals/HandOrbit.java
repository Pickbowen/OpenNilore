package tech.nilore.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.utils.renderer.GL;
import static org.lwjgl.opengl.GL33C.*;

/**
 * Three motes that ride the first-person hand and fly to an entity a melee attack lands on.
 *
 * <p>This is the 1.2 orbit + hit transfer ported to the bytecode-patch path. The mixin version
 * used a {@code RenderPipeline} with std140 uniform buffers; this tree owns its programs through
 * {@link FxProgram} and plain uniforms. The hand pass uses {@code hand_orbit} (eye-space sprites
 * with the rebuilt HUD projection) and the world pass uses {@code orbit_flight} (camera-relative
 * sprites with the frame's actual view-projection).</p>
 *
 * <p>Only an attributed vanilla damage acknowledgement can set the victim. The
 * {@code AttackEntityEvent} listener records the clicked entity so secondary sweeping damage
 * cannot steal the orbit.</p>
 */
public final class HandOrbit {
    public static final float LIGHT_RED = 0.77f, LIGHT_GREEN = 0.52f, LIGHT_BLUE = 1.0f, LIGHT_RADIUS = 4.5f;
    private static final int COUNT = OrbitFlight.COUNT;
    private static final int HOLD_TICKS = 80;
    private static final double RANGE_SQUARED = 16 * 16;
    private static final Matrix4f[] orbits = {new Matrix4f(), new Matrix4f()};
    private static final boolean[] visible = new boolean[2];
    private static final OrbitFlight flight = new OrbitFlight();
    private static final WorldPassState state = new WorldPassState();
    private static final Vec3[] positions = new Vec3[COUNT];
    private static final Vector3f[] handPositions = {new Vector3f(), new Vector3f(), new Vector3f()};
    private static final float[] radii = new float[COUNT];
    private static final Vector3f offset = new Vector3f();
    private static final Matrix4f worldToClip = new Matrix4f(), handToWorld = new Matrix4f(), handProjection = new Matrix4f();
    private static final float[] matrix = new float[16], worldSprites = new float[COUNT * 4], handSprites = new float[COUNT * 4];
    private static FxProgram worldProgram, handProgram;
    private static int vao, uViewProjection, uRight, uUp, uWorldMotes, uHandProjection, uHandMotes, uHandBrightness;
    private static ClientLevel level;
    private static LocalPlayer owner;
    private static LivingEntity target;
    private static boolean capturing, inWorld, transitioning, haveProjection;
    private static int selected, active = -1;
    private static long expires, attemptedAt;
    private static LivingEntity attemptedVictim;

    private HandOrbit() {}

    /** Keep the clicked entity so secondary sweeping damage cannot steal the orbit. */
    public static void attempted(Entity victim) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc)) return;
        attemptedVictim = victim instanceof LivingEntity living ? living : null;
        attemptedAt = level.getGameTime();
    }

    private static boolean eligible(Minecraft mc) {
        return VisualConfig.handOrbitEnabled && mc.level != null && mc.player != null && mc.getCameraEntity() == mc.player
                && mc.options.getCameraType().isFirstPerson() && !mc.options.hideGui && mc.player.isAlive()
                && !mc.player.isSpectator() && !mc.player.isSleeping() && !mc.player.isScoping() && !mc.gameRenderer.isPanoramicMode();
    }

    private static boolean ready(Minecraft mc) {
        if (!eligible(mc)) {
            reset();
            return false;
        }
        if (mc.level != level || mc.player != owner) {
            reset();
            level = mc.level;
            owner = mc.player;
        }
        return true;
    }

    public static void begin(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        visible[0] = visible[1] = false;
        capturing = ready(mc) && mc.player == player;
    }

    public static void select(HumanoidArm arm) { selected = slot(arm); }

    private static int slot(HumanoidArm arm) { return arm == HumanoidArm.RIGHT ? 0 : 1; }

    public static void palm(PoseStack pose, HumanoidArm arm) {
        if (!capturing) return;
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        setOrbit(slot(arm), pose, -side * 0.41f, 0.64f, 0f, 0.156f, 0.22f, 0.16f);
    }

    public static void item(PoseStack pose, ItemStackRenderState model, HumanoidArm arm) {
        if (!capturing || model.isEmpty()) return;
        AABB box = model.getModelBoundingBox();
        int slot = slot(arm);
        if (!Double.isFinite(box.getXsize() + box.getYsize() + box.getZsize())) {
            setOrbit(slot, pose, 0, 0.035f, 0, 0.19f, 0.24f, 0.18f);
            return;
        }
        setOrbit(slot, pose, center(box.minX, box.maxX), center(box.minY, box.maxY), center(box.minZ, box.maxZ),
                extent(box.getXsize()), extent(box.getYsize()), extent(box.getZsize()));
    }

    private static float center(double low, double high) { return (float)Math.clamp((low + high) * 0.5, -1.5, 1.5); }

    private static float extent(double size) { return (float)Math.clamp(size * 0.54 + 0.035, 0.115, 0.85); }

    public static void map(PoseStack pose) {
        if (capturing && !visible[selected]) setOrbit(selected, pose, 0, 0, 0, 0.22f, 0.22f, 0.09f);
    }

    private static void setOrbit(int slot, PoseStack pose, float x, float y, float z, float rx, float ry, float rz) {
        // The hand pose chain already cancels the world view matrix, so this basis is eye space.
        Matrix4f basis = orbits[slot].set(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        basis.translate(x, y, z).scale(rx, ry, rz);
        visible[slot] = basis.isFinite();
    }

    private static boolean canOrbit(LivingEntity victim) {
        return victim != owner && victim.level() == level && victim.isAlive() && !victim.isRemoved()
                && level.getEntity(victim.getId()) == victim && !victim.isSpectator() && !victim.isInvisibleTo(owner)
                && owner.distanceToSqr(victim) <= RANGE_SQUARED && owner.hasLineOfSight(victim);
    }

    /**
     * Called from vanilla's inbound damage handling after its client-thread dispatch, and only for
     * a damage acknowledgement whose source is attributed to the local player.
     */
    public static void hit(Entity victim, DamageSource source) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc) || !(victim instanceof LivingEntity living) || source.getEntity() != owner || source.getDirectEntity() != owner
                || !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MACE_SMASH) || source.is(DamageTypes.SPEAR))
                || victim != attemptedVictim || level.getGameTime() - attemptedAt > 40
                || !canOrbit(living) || !flight.hasSample()) return;
        attemptedVictim = null;
        expires = level.getGameTime() + HOLD_TICKS;
        if (target != living) startFlight(living, clock(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc)) return;
        if (attemptedVictim != null && (level.getGameTime() - attemptedAt > 40 || attemptedVictim.isRemoved())) attemptedVictim = null;
        if (target != null && (level.getGameTime() >= expires || !canOrbit(target))) {
            startFlight(null, clock(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
        }
    }

    private static double clock(float partialTick) { return level.getGameTime() + (double)partialTick; }

    private static void startFlight(LivingEntity destination, double now) {
        flight.depart(now);
        target = destination;
        transitioning = inWorld = true;
    }

    /**
     * Rebuild the hand pass projection the way vanilla binds the 3D HUD buffer, then unproject into
     * the current world camera. This keeps flight endpoints attached at sprint FOV and while view
     * bobbing is active.
     */
    private static void updateProjection(Minecraft mc, float partialTick) {
        float fov = handFov(mc, partialTick);
        float aspect = (float)mc.getWindow().getWidth() / mc.getWindow().getHeight();
        handProjection.setPerspective((float)Math.toRadians(fov), aspect, 0.05f, 100f);
        if (haveProjection) handToWorld.set(worldToClip).invert().mul(handProjection);
    }

    /**
     * The exact FOV vanilla binds for {@code hud3dProjectionMatrixBuffer}: {@code getFov(camera,
     * partialTick, false)} is the base 70 degrees plus the fluid/death modifiers, while the world
     * FOV setting and sprint modifier only apply to the {@code true} variant. The simple rebuild is
     * therefore adequate and matches the standalone maths (which re-derives the same base).
     */
    private static float handFov(Minecraft mc, float partialTick) {
        try {
            return (Float)Access.callExact(mc.gameRenderer, "getFov",
                    new Class<?>[]{Camera.class, float.class, boolean.class},
                    mc.gameRenderer.getMainCamera(), partialTick, false);
        } catch (RuntimeException | LinkageError unavailable) {
            return 70f; // Vanilla's base FOV when the accessor cannot be reached.
        }
    }

    private static void handPoints(double now, Vec3 eye) {
        if (active < 0) return;
        for (int i = 0; i < COUNT; i++) {
            Vector3f point = OrbitFlight.offset(i, now, handPositions[i]);
            orbits[active].transformPosition(point);
            radii[i] = Math.min(0.021f, Math.max(0, -point.z) * 0.035f);
            if (haveProjection) {
                handToWorld.transformProject(offset.set(point));
            } else {
                offset.set(point).rotate(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
            }
            positions[i] = eye.add(offset.x, offset.y, offset.z);
        }
    }

    private static void targetPoints(double now, float partialTick) {
        Vec3 center = target.getPosition(partialTick).add(0, target.getBbHeight() * 0.55, 0);
        double radius = Math.clamp(target.getBbWidth() * 0.72 + 0.13, 0.24, 4.0);
        double height = Math.clamp(target.getBbHeight() * 0.25, 0.12, 1.8);
        for (int i = 0; i < COUNT; i++) {
            OrbitFlight.offset(i, now, offset);
            positions[i] = center.add(offset.x * radius, offset.y * height, offset.z * radius);
            radii[i] = (float)Math.clamp(radius * 0.16, 0.065, 0.14);
        }
    }

    /** The world pass supplies its composed camera-relative projection and a populated depth attachment. */
    public static void renderWorld(Matrix4f vp, Vec3 eye, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc)) return;
        worldToClip.set(vp);
        haveProjection = true;
        updateProjection(mc, partialTick);
        if (!inWorld) return;
        double now = clock(partialTick);
        if (target != null && !canOrbit(target)) startFlight(null, now);
        if (target == null) {
            if (active < 0) { reset(); return; }
            handPoints(now, eye);
        } else {
            targetPoints(now, partialTick);
        }
        if (transitioning && flight.blend(positions, radii, now)) {
            transitioning = false;
            if (target == null) { inWorld = false; return; } // This frame's hand pass takes over.
        }
        flight.record(positions, radii, now);
        for (int i = 0; i < COUNT; i++) {
            Vec3 p = positions[i].subtract(eye);
            worldSprites[4 * i] = (float)p.x;
            worldSprites[4 * i + 1] = (float)p.y;
            worldSprites[4 * i + 2] = (float)p.z;
            worldSprites[4 * i + 3] = radii[i];
        }
        drawWorld(vp, worldSprites, mc);
    }

    /**
     * Vanilla has just flushed the hand/item geometry into the cleared hand depth buffer. The motes
     * are drawn in eye space with the rebuilt hand projection; the world positions recorded for
     * the lighting pass and the flight transition come from the same sample.
     */
    public static void draw(float partialTick) {
        if (!capturing) return;
        capturing = false;
        int main = slot(owner.getMainArm());
        int preferred = owner.isUsingItem() && owner.getUsedItemHand() == InteractionHand.OFF_HAND ? 1 - main : main;
        active = visible[preferred] ? preferred : visible[1 - preferred] ? 1 - preferred : -1;
        if (inWorld || active < 0 || RenderSystem.getProjectionMatrixBuffer() == null) return;
        Minecraft mc = Minecraft.getInstance();
        var targetBuffer = mc.getMainRenderTarget();
        if (targetBuffer.width <= 0 || targetBuffer.height <= 0 || targetBuffer.getDepthTextureView() == null) return;
        double now = clock(partialTick);
        handPoints(now, mc.gameRenderer.getMainCamera().position());
        flight.record(positions, radii, now);
        updateProjection(mc, partialTick);
        for (int i = 0; i < COUNT; i++) {
            handSprites[4 * i] = handPositions[i].x;
            handSprites[4 * i + 1] = handPositions[i].y;
            handSprites[4 * i + 2] = handPositions[i].z;
            handSprites[4 * i + 3] = radii[i];
        }
        int framebuffer = GL.getMainTargetFramebuffer();
        if (framebuffer == 0) return;
        state.capture();
        try {
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glViewport(0, 0, targetBuffer.width, targetBuffer.height);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(false);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            // The fragment shader pre-multiplies its falloff into RGB, matching ONE,ONE addition.
            glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ONE, GL_ONE);
            glColorMask(true, true, true, false);
            drawHand();
        } finally {
            state.restore();
            // The raw GL above bypassed the command encoder's caches; a stale cached pipeline
            // would skip re-applying blend/depth state for the following passes.
            GL.invalidateRenderCommandEncoderCache();
        }
    }

    /** Eye-space sprites under the rebuilt HUD projection; right/up are the eye axes. */
    private static void drawHand() {
        if (handProgram == null) initHand();
        handProgram.bind();
        handProjection.get(matrix);
        glUniformMatrix4fv(uHandProjection, false, matrix);
        glUniform4fv(uHandMotes, handSprites);
        glUniform1f(uHandBrightness, VisualConfig.handOrbitBrightness);
        glBindVertexArray(vao); // Corners derive from gl_VertexID, so the VAO needs no buffers.
        glDrawArrays(GL_TRIANGLES, 0, COUNT * 6);
    }

    /**
     * Camera-relative sprites under the frame's actual view-projection. No GL state is changed
     * here: the caller has already enabled additive blending with {@code SRC_ALPHA, ONE}, which is
     * exactly what {@code orbit_flight.frag}'s alpha falloff expects, plus LEQUAL depth and a
     * disabled depth write. Rebinding the program and VAO is harmless before the sibling passes.
     */
    private static void drawWorld(Matrix4f vp, float[] sprites, Minecraft mc) {
        if (worldProgram == null) initWorld();
        worldProgram.bind();
        vp.get(matrix);
        glUniformMatrix4fv(uViewProjection, false, matrix);
        offset.set(1, 0, 0).rotate(mc.gameRenderer.getMainCamera().rotation());
        glUniform3f(uRight, offset.x, offset.y, offset.z);
        offset.set(0, 1, 0).rotate(mc.gameRenderer.getMainCamera().rotation());
        glUniform3f(uUp, offset.x, offset.y, offset.z);
        glUniform4fv(uWorldMotes, sprites);
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, COUNT * 6);
    }

    /**
     * Positions for the lighting pass, which precedes the world pass and the hand pass. The three
     * lights ride the motes and follow the flight to the victim.
     */
    static boolean sampleLights(Vec3 eye, float partialTick, Vector3f[] lights) {
        if (lights.length < COUNT || !ready(Minecraft.getInstance()) || !flight.hasSample()
                || (!inWorld && active < 0)) return false;
        double now = clock(partialTick);
        if (target != null && !canOrbit(target)) startFlight(null, now);
        if (target != null) targetPoints(now, partialTick);
        else if (active >= 0) handPoints(now, eye);
        else return false;
        if (transitioning) flight.blend(positions, radii, now);
        for (int i = 0; i < COUNT; i++) {
            Vec3 p = positions[i].subtract(eye);
            lights[i].set((float)p.x, (float)p.y, (float)p.z);
        }
        return true;
    }

    private static void initHand() {
        // FxProgram cleans up its own shader objects and throws before the field is assigned, so a
        // failed compile retries next frame instead of resetting live orbit state.
        handProgram = new FxProgram("hand_orbit.vert", "hand_orbit.frag");
        uHandProjection = handProgram.uniform("uProjection");
        uHandMotes = handProgram.uniform("uMotes");
        uHandBrightness = handProgram.uniform("uBrightness");
        if (vao == 0) vao = glGenVertexArrays();
    }

    private static void initWorld() {
        worldProgram = new FxProgram("orbit_flight.vert", "orbit_flight.frag");
        uViewProjection = worldProgram.uniform("ViewProjection");
        uRight = worldProgram.uniform("Right");
        uUp = worldProgram.uniform("Up");
        uWorldMotes = worldProgram.uniform("Motes");
        if (vao == 0) vao = glGenVertexArrays();
    }

    public static void reset() {
        capturing = visible[0] = visible[1] = inWorld = transitioning = haveProjection = false;
        active = -1;
        owner = null;
        level = null;
        target = attemptedVictim = null;
        flight.clear();
    }

    /** Call on the render thread during resource reload and shutdown. */
    public static void close() {
        if (worldProgram != null) worldProgram.close();
        if (handProgram != null) handProgram.close();
        if (vao != 0) glDeleteVertexArrays(vao);
        worldProgram = handProgram = null;
        vao = 0;
        reset();
    }
}
