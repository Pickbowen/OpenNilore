package tech.nilore.render.weaponmodel;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;

final class AssetInput {
    private AssetInput() {}

    static int count(DataInputStream input, int max, String label) throws IOException {
        int count = input.readInt();
        if (count < 0 || count > max) throw new IOException("Invalid " + label + " count: " + count);
        return count;
    }

    static int samples(int frames, int frameSize) throws IOException {
        long samples = (long) frames * frameSize;
        if (frames == 0 || samples > 8_000_000) throw new IOException("Invalid animation size: " + samples);
        return (int) samples;
    }

    static Path within(Path directory, String relativePath) throws IOException {
        Path file = directory.resolve(relativePath.replace('\\', '/')).normalize();
        if (!file.startsWith(directory)) throw new IOException("Invalid relative asset path: " + relativePath);
        return file;
    }
}
