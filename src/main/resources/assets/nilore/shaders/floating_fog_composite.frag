#version 150

uniform sampler2D DepthSampler, FogSampler;
uniform vec4 InverseW;
in vec2 uv;
out vec4 fragColor;

float eyeDepth(ivec2 pixel, ivec2 size) {
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    vec2 ndc = (vec2(pixel) + 0.5) / vec2(size) * 2.0 - 1.0;
    float invDepth = dot(InverseW, vec4(ndc, depth * 2.0 - 1.0, 1.0));
    return min(192.0, 1.0 / max(0.00001, abs(invDepth)));
}

void accumulate(ivec2 pixel, float bilinear, float reference, ivec2 fogSize, ivec2 depthSize,
                inout vec4 fog, inout float total) {
    pixel = clamp(pixel, ivec2(0), fogSize - 1);
    vec2 coord = (vec2(pixel) + 0.5) / vec2(fogSize);
    ivec2 depthPixel = clamp(ivec2(coord * vec2(depthSize)), ivec2(0), depthSize - 1);
    float depth = eyeDepth(depthPixel, depthSize);
    float difference = abs(depth - reference) / max(0.45, reference * 0.032);
    float weight = bilinear * (exp(-difference) + 0.0001);
    // A thin foreground edge can miss all four low-res samples: trim to its shorter path.
    float path = min(1.0, reference / max(depth, 0.001));
    fog += texelFetch(FogSampler, pixel, 0) * (weight * path);
    total += weight;
}

void main() {
    ivec2 fogSize = textureSize(FogSampler, 0);
    ivec2 depthSize = textureSize(DepthSampler, 0);
    vec2 pixel = uv * vec2(fogSize) - 0.5;
    ivec2 base = ivec2(floor(pixel));
    vec2 f = fract(pixel);
    float reference = eyeDepth(ivec2(gl_FragCoord.xy), depthSize);
    vec4 fog = vec4(0.0);
    float total = 0.0;
    accumulate(base, (1.0 - f.x) * (1.0 - f.y), reference, fogSize, depthSize, fog, total);
    accumulate(base + ivec2(1, 0), f.x * (1.0 - f.y), reference, fogSize, depthSize, fog, total);
    accumulate(base + ivec2(0, 1), (1.0 - f.x) * f.y, reference, fogSize, depthSize, fog, total);
    accumulate(base + ivec2(1, 1), f.x * f.y, reference, fogSize, depthSize, fog, total);
    fragColor = fog / total;
}
