package tech.nilore.visuals;

import java.nio.FloatBuffer;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

/** Render-thread cache. Red is the rain-exposed top Y, green is a 4x4 subcolumn entity mask. */
final class WetSurfaceMap {
    private static final int TILES = 5, SIZE = 16 * TILES;
    private static final float DRY = -65536f;
    private final float[] columns = new float[2 * SIZE * SIZE];
    // Upper bits of the green channel describe the substrate; the low 16 bits change as entities move.
    private final byte[] substrate = new byte[SIZE * SIZE];
    private final FloatBuffer upload = BufferUtils.createFloatBuffer(columns.length);
    private final LevelChunk[] owners = new LevelChunk[TILES * TILES];
    private final long[] sampled = new long[owners.length];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private ClientLevel level;
    private int centerX, centerZ, texture;
    private long lastTick;

    boolean needsUpdate(ClientLevel world, Vec3 camera) {
        return level != world || lastTick != world.getGameTime() || texture == 0 ||
                ((int) Math.floor(camera.x) >> 4) != centerX || ((int) Math.floor(camera.z) >> 4) != centerZ;
    }

    void bindMapping(FxProgram program, Vec3 camera) {
        int minX = (centerX - TILES / 2) * 16, minZ = (centerZ - TILES / 2) * 16;
        glUniform2f(program.uniform("mapOffset"), (float) (camera.x - minX), (float) (camera.z - minZ));
        glUniform2i(program.uniform("mapStart"), Math.floorMod(minX, SIZE), Math.floorMod(minZ, SIZE));
    }

    int update(ClientLevel world, Vec3 camera) {
        int cx = (int) Math.floor(camera.x) >> 4, cz = (int) Math.floor(camera.z) >> 4;
        long now = world.getGameTime();
        if (level == world && lastTick == now && cx == centerX && cz == centerZ && texture != 0) return texture;
        if (level != world) {
            Arrays.fill(owners, null);
            Arrays.fill(columns, DRY);
            level = world;
        }
        lastTick = now;
        centerX = cx;
        centerZ = cz;
        // Reuse overlapping tiles when moving. Invalid entries are dry immediately, even on teleport.
        for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            int x = cx + dx, z = cz + dz, i = tile(x, z);
            LevelChunk chunk = world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            if (owners[i] != chunk) {
                owners[i] = chunk;
                sampled[i] = Long.MIN_VALUE;
                fillTile(i, null);
            }
        }
        // Four tiles per game tick, prioritized by age then distance. Refreshes roofs and biome changes.
        for (int n = 0; n < 4; n++) {
            int next = -1, distance = Integer.MAX_VALUE;
            for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                int i = tile(cx + dx, cz + dz), d = dx * dx + dz * dz;
                if (owners[i] == null || sampled[i] == now) continue;
                if (next < 0 || sampled[i] < sampled[next] || (sampled[i] == sampled[next] && d < distance)) {
                    next = i;
                    distance = d;
                }
            }
            if (next < 0) break;
            fillTile(next, owners[next]);
            sampled[next] = now;
        }
        for (int i = 0; i < substrate.length; i++) columns[2 * i + 1] = substrate[i] << 16;
        // Depth alone cannot distinguish an entity sliver coplanar with the floor. Mask the swept
        // footprint only in columns whose exposed top intersects that entity's vertical extent.
        for (Entity entity : world.entitiesForRendering()) maskFootprint(entity);
        upload.clear();
        upload.put(columns).flip();
        if (texture == 0) {
            texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RG32F, SIZE, SIZE, 0, GL_RG, GL_FLOAT, upload);
        } else {
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, SIZE, SIZE, GL_RG, GL_FLOAT, upload);
        }
        return texture;
    }

    private static int tile(int x, int z) {
        return Math.floorMod(x, TILES) + Math.floorMod(z, TILES) * TILES;
    }

    private void fillTile(int i, LevelChunk chunk) {
        int offset = (i / TILES * SIZE + i % TILES) * 16;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int index = offset + z * SIZE + x;
            columns[2 * index] = chunk == null ? DRY : exposedTop(chunk, x, z, index);
        }
    }

    private float exposedTop(LevelChunk chunk, int x, int z, int index) {
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        if (y < level.getMinY()) return DRY;
        pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
        BlockState state = chunk.getBlockState(pos);
        if (!state.getFluidState().isEmpty()) return DRY;
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) return DRY;
        double height = shape.max(Direction.Axis.Y);
        pos.setY(y + 1);
        if (level.getBiome(pos).value().getPrecipitationAt(pos, level.getSeaLevel()) != Biome.Precipitation.RAIN) return DRY;
        substrate[index] = substrateOf(state);
        return (float) (y + height);
    }

    private static byte substrateOf(BlockState state) {
        if (state.is(BlockTags.LEAVES)) return 4;
        if (state.is(BlockTags.SAND) || state.is(BlockTags.SNOW)) return 3;
        if (state.is(BlockTags.DIRT) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH)) return 2;
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)) return 1;
        return 0;
    }

    private void maskFootprint(Entity entity) {
        AABB box = entity.getBoundingBox();
        double dx = entity.xo - entity.getX(), dy = entity.yo - entity.getY(), dz = entity.zo - entity.getZ();
        // A teleport is discontinuous. Do not mask the entire path to the destination.
        if (dx * dx + dy * dy + dz * dz < 64) box = box.expandTowards(dx, dy, dz);
        int x0 = Math.max((centerX - 2) * 16, (int) Math.floor(box.minX));
        int z0 = Math.max((centerZ - 2) * 16, (int) Math.floor(box.minZ));
        int x1 = Math.min((centerX + 3) * 16, (int) Math.ceil(box.maxX));
        int z1 = Math.min((centerZ + 3) * 16, (int) Math.ceil(box.maxZ));
        for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
            int i = 2 * (Math.floorMod(z, SIZE) * SIZE + Math.floorMod(x, SIZE));
            if (columns[i] < box.minY - 0.05 || columns[i] > box.maxY + 0.05) continue;
            int mask = (int) columns[i + 1];
            int bitsX = rangeMask(box.minX - x, box.maxX - x);
            int bitsZ = rangeMask(box.minZ - z, box.maxZ - z);
            for (int row = 0; row < 4; row++) if ((bitsZ & (1 << row)) != 0) mask |= bitsX << (4 * row);
            columns[i + 1] = mask;
        }
    }

    private static int rangeMask(double lo, double hi) {
        int first = (int) Math.max(0, Math.floor(lo * 4));
        int end = (int) Math.min(4, Math.ceil(hi * 4));
        return (1 << end) - (1 << first);
    }

    void clearWorld() {
        level = null;
        Arrays.fill(owners, null);
    }

    void close() {
        clearWorld();
        if (texture != 0) glDeleteTextures(texture);
        texture = 0;
    }
}
