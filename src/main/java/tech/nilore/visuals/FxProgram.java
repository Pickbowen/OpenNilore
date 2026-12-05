package tech.nilore.visuals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import tech.nilore.utils.Resources;
import static org.lwjgl.opengl.GL20.*;

/** Render-thread program owned by one effect until resource reload or shutdown. */
final class FxProgram implements AutoCloseable {
    private int program;
    private final Map<String, Integer> uniforms = new HashMap<>();

    FxProgram(String vertFile, String fragFile) {
        int vertex = compile(GL_VERTEX_SHADER, vertFile);
        int fragment = 0;
        try {
            fragment = compile(GL_FRAGMENT_SHADER, fragFile);
            program = glCreateProgram();
            glAttachShader(program, vertex);
            glAttachShader(program, fragment);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == 0) {
                String log = glGetProgramInfoLog(program);
                close();
                throw new IllegalStateException(vertFile + " + " + fragFile + "\n" + log);
            }
        } finally {
            glDeleteShader(vertex);
            if (fragment != 0) glDeleteShader(fragment);
        }
    }

    private static int compile(int stage, String file) {
        // Not through the resource manager: on the injection path the game loader never learns
        // about this jar, so mod resources are not a resource pack. Resources falls back to the
        // directory ModuleInit extracted the non-class entries into.
        var path = "/assets/nilore/shaders/worldfx/" + file;
        String source;
        try (InputStream in = Resources.open(path)) {
            if (in == null) throw new IllegalStateException("Missing shader resource " + path);
            source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + path, e);
        }
        // The sky lighting is shared by the aurora pass and the wet reflections. Expanding the
        // include here keeps both compiled from one source instead of two drifting copies.
        String include = "#include \"sky_environment.glsl\"";
        if (source.contains(include)) source = source.replace(include, shared("sky_environment.glsl"));
        int shader = glCreateShader(stage);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
            String log = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(path + "\n" + log);
        }
        return shader;
    }

    private static String shared(String file) {
        var path = "/assets/nilore/shaders/worldfx/" + file;
        try (InputStream in = Resources.open(path)) {
            if (in == null) throw new IllegalStateException("Missing shader include " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + path, e);
        }
    }

    void bind() { glUseProgram(program); }

    int uniform(String name) {
        return uniforms.computeIfAbsent(name, n -> glGetUniformLocation(program, n));
    }

    public void close() {
        if (program != 0) glDeleteProgram(program);
        program = 0;
        uniforms.clear();
    }
}
