#version 150

uniform sampler2D DepthSampler;
uniform mat4 InverseViewProjection;
uniform vec3 Player;
uniform vec3 Origin0, Origin1, Origin2;
uniform vec3 FogColor;
uniform vec2 Fog;
uniform int Samples;
in vec2 uv;
out vec4 fragColor;

// NeoRaven's periodic value noise. Each octave has its own wrapped origin.
vec4 permute(vec4 p) {
    return mod((p * 17.0 + 23.0) * p, 289.0);
}

float fogNoise(vec3 p) {
    vec3 cell = floor(p);
    vec3 f = fract(p);
    vec3 w = f * f * (3.0 - 2.0 * f);
    vec4 x = mod(cell.x + vec4(0.0, 1.0, 0.0, 1.0), 128.0);
    vec4 y = mod(cell.y + vec4(0.0, 0.0, 1.0, 1.0), 128.0);
    vec4 xy = permute(permute(x) + y);
    vec4 a = fract(permute(xy + mod(cell.z, 128.0)) / 41.0);
    vec4 b = fract(permute(xy + mod(cell.z + 1.0, 128.0)) / 41.0);
    vec4 z = mix(a, b, w.z);
    return mix(mix(z.x, z.y, w.x), mix(z.z, z.w, w.x), w.y);
}

void main() {
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 pixel = clamp(ivec2(uv * vec2(size)), ivec2(0), size - 1);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    vec2 ndc = (vec2(pixel) + 0.5) / vec2(size) * 2.0 - 1.0;
    vec4 surface = InverseViewProjection * vec4(ndc, depth * 2.0 - 1.0, 1.0);
    // View bob can shift the projection's optical origin away from the camera origin.
    vec4 eyeH = InverseViewProjection[2];
    vec3 eye = eyeH.xyz / eyeH.w;
    vec3 ray = surface.xyz / surface.w - eye;
    float rayLength = length(ray);
    vec3 direction = ray / max(rayLength, 0.0001);

    vec3 eyeRelative = eye - Player;
    float along = dot(direction, eyeRelative);
    float discriminant = along * along - dot(eyeRelative, eyeRelative) + Fog.y * Fog.y;
    fragColor = vec4(0.0);
    if (discriminant <= 0.0) return;
    float root = sqrt(discriminant);
    float first = max(0.0, -along - root);
    float last = min(rayLength, -along + root);
    float y = eyeRelative.y + 1.5;
    if (abs(direction.y) > 0.00001) {
        vec2 slab = (vec2(-20.0, 20.0) - y) / direction.y;
        first = max(first, min(slab.x, slab.y));
        last = min(last, max(slab.x, slab.y));
    } else if (abs(y) >= 20.0) {
        return;
    }
    if (last <= first) return;

    vec3 light = vec3(0.0);
    float transmission = 1.0;
    float start = first;
    float previousShape = 0.0;
    vec3 shaded = FogColor * 0.35;
    vec3 lit = mix(FogColor * 0.95, vec3(0.91, 0.96, 1.0), 0.68);
    for (int i = 0; i < Samples; ++i) {
        float t = float(i + 1) / float(Samples);
        float end = mix(first, last, t * (0.52 + 0.48 * t));
        vec3 position = eye + direction * ((start + end) * 0.5);
        vec3 relative = position - Player;
        float distanceToPlayer = length(relative);
        float radial = 1.0 - smoothstep(Fog.y * 0.70, Fog.y, distanceToPlayer);
        float vertical = 1.0 - smoothstep(5.0, 20.0, abs(relative.y + 1.5));
        vec3 p = position * vec3(0.092, 1.0 / 5.8, 0.092);
        float broad = fogNoise(p * 0.68 + Origin0);
        float billow = fogNoise(p * 1.34 + Origin1 + vec3(9.3, 4.6, 17.8));
        float detail = fogNoise(p * 2.68 + Origin2 + vec3(21.7, 13.2, 5.1));
        float shape = broad * 0.62 + billow * 0.28 + detail * 0.10;
        float bank = smoothstep(0.47, 0.72, shape);
        float wisps = smoothstep(0.28, 0.72, mix(billow, detail, 0.36));
        float nearMist = (1.0 - smoothstep(2.0, 13.0, distanceToPlayer)) * (0.026 + wisps * 0.112);
        float density = 0.0008 + bank * 0.17 + nearMist;
        float segment = exp(-density * radial * vertical * Fog.x * (end - start));
        float edgeLight = clamp(abs(shape - previousShape) * 4.5, 0.0, 1.0);
        float silverLight = smoothstep(0.50, 0.75, shape) * (0.48 + edgeLight * 0.52);
        vec3 illumination = mix(mix(shaded, lit, silverLight), FogColor * (0.68 + wisps * 0.24), nearMist / density);
        light += transmission * (1.0 - segment) * illumination;
        transmission *= segment;
        if (transmission < 0.008) break;
        start = end;
        previousShape = shape;
    }
    fragColor = vec4(light, 1.0 - transmission);
}
