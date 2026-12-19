package tech.nilore.render.weaponmodel;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.stb.STBVorbis;

/** Plays the external Block Delta weapon samples through the game's OpenAL context. */
public final class WeaponSoundEngine {
    private static final int MAX_SOURCES = 8;
    private static final WeaponSoundEngine INSTANCE = new WeaponSoundEngine();

    private String loadedWeaponId = "";
    private final Map<String, Integer> sampleBuffers = new HashMap<>();
    private final int[] sources = new int[MAX_SOURCES];
    private final boolean[] sourceStopOnExit = new boolean[MAX_SOURCES];
    private int nextSourceIdx;
    private boolean sourcesInitialized;

    private WeaponSoundEngine() {
    }

    public static WeaponSoundEngine getInstance() {
        return INSTANCE;
    }

    public void playEvent(String weaponId, String eventId, WeaponAnimationSet.Metadata meta, float volume, boolean stopOnExit) {
        if (weaponId == null || eventId == null || meta == null || volume <= 0.001F || !isOpenAlReady()) {
            return;
        }
        List<String> samples = meta.soundEventSamples.get(eventId);
        if (samples == null || samples.isEmpty()) {
            return;
        }
        if (!weaponId.equals(this.loadedWeaponId)) {
            this.clearBuffers();
            this.loadedWeaponId = weaponId;
        }
        String sampleId = samples.size() == 1
                ? samples.get(0) : samples.get(ThreadLocalRandom.current().nextInt(samples.size()));
        int bufferId = this.getOrLoadBuffer(weaponId, sampleId);
        if (bufferId <= 0) {
            return;
        }
        this.ensureSources();
        int slot = this.pickSourceSlot();
        int source = this.sources[slot];
        if (source <= 0) {
            return;
        }
        AL10.alSourceStop(source);
        AL10.alSourcei(source, AL10.AL_BUFFER, bufferId);
        AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
        AL10.alSource3f(source, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
        float master = Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.PLAYERS);
        AL10.alSourcef(source, AL10.AL_GAIN, volume * master);
        AL10.alSourcef(source, AL10.AL_PITCH, 1.0F);
        AL10.alSourcei(source, AL10.AL_LOOPING, AL10.AL_FALSE);
        AL10.alSourcePlay(source);
        this.sourceStopOnExit[slot] = stopOnExit;
    }

    public void stopSequenceSounds() {
        if (!this.sourcesInitialized || !isOpenAlReady()) return;
        for (int i = 0; i < MAX_SOURCES; i++) {
            if (this.sources[i] > 0 && this.sourceStopOnExit[i]) {
                AL10.alSourceStop(this.sources[i]);
                this.sourceStopOnExit[i] = false;
            }
        }
    }

    public void stopAll() {
        if (!this.sourcesInitialized || !isOpenAlReady()) return;
        for (int i = 0; i < MAX_SOURCES; i++) {
            if (this.sources[i] > 0) {
                AL10.alSourceStop(this.sources[i]);
                this.sourceStopOnExit[i] = false;
            }
        }
    }

    public void clearBuffers() {
        this.stopAll();
        if (isOpenAlReady()) {
            if (this.sourcesInitialized) {
                for (int source : this.sources) {
                    if (source > 0) AL10.alDeleteSources(source);
                }
            }
            for (int buffer : this.sampleBuffers.values()) {
                if (buffer > 0) AL10.alDeleteBuffers(buffer);
            }
        }
        java.util.Arrays.fill(this.sources, 0);
        this.sourcesInitialized = false;
        this.sampleBuffers.clear();
        this.loadedWeaponId = "";
    }

    private int getOrLoadBuffer(String weaponId, String sampleId) {
        Integer existing = this.sampleBuffers.get(sampleId);
        if (existing != null) return existing;
        Path root = BlockDeltaPaths.root();
        int buffer = -1;
        if (root != null) {
            try {
                Path ogg = AssetInput.within(root.resolve("sounds/weapon").resolve(weaponId), sampleId + ".ogg");
                if (Files.isRegularFile(ogg)) buffer = decode(ogg);
            } catch (Exception error) {
                LogManager.getLogger("WeaponModel").warn("Could not decode sample {}", sampleId, error);
            }
        }
        this.sampleBuffers.put(sampleId, buffer);
        return buffer;
    }

    private static int decode(Path path) {
        IntBuffer channels = BufferUtils.createIntBuffer(1);
        IntBuffer rate = BufferUtils.createIntBuffer(1);
        ShortBuffer pcm = STBVorbis.stb_vorbis_decode_filename(path.toAbsolutePath().toString(), channels, rate);
        if (pcm == null || channels.get(0) < 1 || channels.get(0) > 2) return -1;
        int buffer = AL10.alGenBuffers();
        AL10.alBufferData(buffer, channels.get(0) == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16,
                pcm, rate.get(0));
        return buffer;
    }

    private void ensureSources() {
        if (this.sourcesInitialized) return;
        for (int i = 0; i < MAX_SOURCES; i++) this.sources[i] = AL10.alGenSources();
        this.sourcesInitialized = true;
    }

    private int pickSourceSlot() {
        for (int i = 0; i < MAX_SOURCES; i++) {
            int source = this.sources[i];
            if (source > 0 && AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) return i;
        }
        int slot = this.nextSourceIdx;
        this.nextSourceIdx = (this.nextSourceIdx + 1) % MAX_SOURCES;
        return slot;
    }

    private static boolean isOpenAlReady() {
        try {
            return ALC10.alcGetCurrentContext() != 0L;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
