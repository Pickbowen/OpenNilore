#version 330 core
#include "sky_environment.glsl"
uniform sampler2D scene, depthMap, surfaceMap;
uniform mat4 vp, invVP;
uniform bool zeroToOne;
uniform float wetness;
uniform vec3 cameraPhase; // xz wrapped at 4096 blocks, y absolute
uniform vec2 mapOffset;       // camera's offset from the minimum cached column
uniform ivec2 mapStart;       // minimum cached column modulo the texture size
out vec4 color;

bool positionAt(vec2 uv, float depth, out vec3 position) {
    vec4 p = invVP * vec4(uv * 2.0 - 1.0, zeroToOne ? depth : depth * 2.0 - 1.0, 1.0);
    position = vec3(0.0);
    if (!(p.w > 1e-7) || any(isnan(p)) || any(isinf(p))) return false;
    position = p.xyz / p.w;
    return true;
}

float hash(ivec2 p) {
    uvec2 k = uvec2(p) * uvec2(1664525u, 1013904223u);
    uint n = (k.x ^ k.y) * 2246822519u;
    return float((n ^ (n >> 13)) & 65535u) / 65535.0;
}
float noise2(vec2 p, int period) {
    ivec2 i = ivec2(floor(p)), m = ivec2(period - 1);
    vec2 f = fract(p); f = f*f*(3.0-2.0*f);
    return mix(mix(hash(i & m), hash((i+ivec2(1,0)) & m), f.x),
               mix(hash((i+ivec2(0,1)) & m), hash((i+ivec2(1)) & m), f.x), f.y);
}

// Compare the candidate's radial distance to the visible surface on the *same* camera ray.
// A front-to-back crossing followed by bisection rejects self hits and silhouette jumps.
bool rayGap(vec3 p, out vec2 uv, out float gap) {
    vec4 clip = vp * vec4(p, 1.0);
    if (clip.w <= 0.0) return false;
    vec3 ndc = clip.xyz / clip.w;
    uv = ndc.xy * 0.5 + 0.5;
    if (any(lessThanEqual(uv,vec2(0.0))) || any(greaterThanEqual(uv,vec2(1.0))) ||
        ndc.z < (zeroToOne ? 0.0 : -1.0) || ndc.z > 1.0) return false;
    float depth = textureLod(depthMap, uv, 0.0).r;
    gap = -1e5;
    if (depth < 1.0) {
        vec3 surface;
        if (!positionAt(uv, depth, surface)) return false;
        gap = length(p) - length(surface);
    }
    return true;
}
uniform float rainClock, rain;             // (gameTime & 65535L) + partialTick, rain intensity [0,1]
uniform int lightCount;
uniform vec4 lightPos[16], lightColor[16]; // camera-relative position + radius, color premultiplied by intensity

// Expanding raindrop rings: every cell hosts one drop with its own phase, and the sum is the surface gradient.
vec2 ripples(vec2 world) {
    vec2 grad = vec2(0.0);
    float phase = fract(rainClock / 256.0);
    for (int layer = 0; layer < 2; layer++) {
        int scale = 2 << layer;
        int mask = 4096 * scale - 1;
        vec2 q = world * float(scale) + 13.75 * float(layer);
        ivec2 cell = ivec2(floor(q));
        for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
            ivec2 neighbor = ivec2(i, j);
            // Wrap the hash key only. Local offsets stay continuous across either side of the seam.
            ivec2 c = (cell + neighbor) & ivec2(mask);
            float h = hash(c);
            float drop = step(hash(c + ivec2(7, 91)), rain * 0.9);
            float cycles = 7.0 + floor(5.0 * h);
            float age = fract(phase * cycles + hash(c + ivec2(53, 17)));
            vec2 d = fract(q) - vec2(neighbor) - vec2(h, hash(c + ivec2(11, 3)));
            float r = max(length(d), 1e-3);
            float band = (r - age * 0.7) * 12.0;
            grad += d / r * exp(-band * band) * cos(band * 3.0) * (1.0 - age) * (1.0 - age) * drop;
        }
    }
    return grad;
}

// A ray that leaves the screen would reflect bare sky even under a canopy: march the cached rain-exposed height field instead.
vec3 horizon(vec3 origin, vec3 direction, vec3 openSky) {
    float run = length(direction.xz);
    if (run < 1e-3) return openSky;
    vec2 dirH = direction.xz / run;
    float slope = direction.y / run;
    ivec2 size = textureSize(surfaceMap, 0);
    for (int i = 0; i < 18; i++) {
        float t = 0.9 * float(i) + 1.0;
        vec3 q = origin + vec3(dirH.x * t, slope * t, dirH.y * t);
        vec2 cell = q.xz + mapOffset;
        if (any(lessThan(cell, vec2(0.0))) || any(greaterThanEqual(cell, vec2(size)))) break;
        float top = texelFetch(surfaceMap, (ivec2(floor(cell)) + mapStart) % size, 0).r;
        float over = top - (q.y + cameraPhase.y);
        if (top > -65000.0 && over > 0.05) {
            vec4 clip = vp * vec4(q, 1.0);
            vec3 shade = openSky * 0.22;
            if (clip.w > 0.0) {
                vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
                if (all(greaterThan(uv, vec2(0.0))) && all(lessThan(uv, vec2(1.0)))) shade = textureLod(scene, uv, 0.0).rgb * 0.55;
            }
            return mix(openSky, shade, smoothstep(0.0, 0.3, over) * (1.0 - smoothstep(14.0, 18.0, t)));
        }
    }
    return openSky;
}

// Project a rough reflection cone at the hit. Its long axis follows projected world-up,
// so a grazing puddle stretches a reflected object even when the camera rolls.
vec3 filteredHit(vec2 uv, vec3 hit, float travel, float roughness, float nDotV) {
    ivec2 size = textureSize(scene, 0);
    ivec2 center = ivec2(uv * vec2(size));
    vec3 sum = texelFetch(scene, center, 0).rgb;
    vec4 clip = vp * vec4(hit, 1.0);
    vec4 up = vp[1];
    vec2 axis = (up.xy - clip.xy / clip.w * up.w) * vec2(size);
    axis = dot(axis, axis) > 1e-6 ? normalize(axis) : vec2(0.0, 1.0);
    vec2 side = vec2(-axis.y, axis.x);
    float focal = 0.5 * float(size.y) * length(vec3(vp[0].y, vp[1].y, vp[2].y));
    float radius = min(14.0, focal * travel * 0.035 * roughness / clip.w);
    if (radius < 0.5) return sum;
    float width = radius * mix(0.25, 1.0, nDotV);
    const vec2 taps[8] = vec2[8](vec2(1,0),vec2(-1,0),vec2(0,1),vec2(0,-1),
        vec2(.5,.5),vec2(-.5,-.5),vec2(.5,-.5),vec2(-.5,.5));
    float weight = 1.0;
    vec3 centerPosition;
    if (!positionAt((vec2(center) + 0.5) / vec2(size), texelFetch(depthMap, center, 0).r, centerPosition)) return sum;
    float centerDepth = length(centerPosition);
    for (int i = 0; i < 8; i++) {
        vec2 offset = axis * radius * taps[i].x + side * width * taps[i].y;
        ivec2 pixel = ivec2(floor(uv * vec2(size) + offset));
        if (any(lessThan(pixel, ivec2(0))) || any(greaterThanEqual(pixel, size))) continue;
        float depth = texelFetch(depthMap, pixel, 0).r;
        if (depth >= 1.0) continue;
        vec2 tapUV = (vec2(pixel) + 0.5) / vec2(size);
        vec3 tapPosition;
        if (!positionAt(tapUV, depth, tapPosition)) continue;
        float delta = abs(length(tapPosition) - centerDepth);
        float tolerance = 0.035 + 1.5 * (1.0 + length(offset)) * clip.w / focal;
        float w = (i < 4 ? 0.4 : 0.65) * (1.0 - smoothstep(tolerance, 2.0 * tolerance, delta));
        sum += w * texelFetch(scene, pixel, 0).rgb;
        weight += w;
    }
    return sum / weight;
}

// Project a direction at infinity (w=0). A clear depth texel there contains the rendered
// environment, including the moon, stars, thin clouds and the current frame's aurora.
vec3 reflectedSky(vec3 direction) {
    vec4 clip = vp * vec4(direction, 0.0);
    if (clip.w > 1e-5) {
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        vec2 edge = min(uv, 1.0 - uv);
        if (min(edge.x, edge.y) > 0.0) {
            ivec2 size = textureSize(scene, 0);
            ivec2 center = clamp(ivec2(uv * vec2(size)), ivec2(0), size-1);
            if (texelFetch(depthMap, center, 0).r >= 1.0) {
                float confidence = smoothstep(0.0, 0.035, min(edge.x, edge.y));
                vec3 visible = texelFetch(scene, center, 0).rgb;
                if (confidence >= 1.0) return visible;
                return mix(skyEnvironment(direction), visible, confidence);
            }
        }
    }
    return skyEnvironment(direction);
}

vec3 reflection(vec3 origin, vec3 direction, float roughness, float nDotV) {
    // The height march and sky sample are only needed for missed or low-confidence screen hits.
    vec3 hitColor = vec3(0.0);
    float confidence = 0.0;
    float prev = 0.0, stepSize = 0.14;
    bool inFront = false;
    for (int i = 0; i < 30; i++) {
        float t = prev + stepSize, gap;
        vec2 uv;
        if (!rayGap(origin + t * direction, uv, gap)) break;
        if (inFront && gap >= 0.0) {
            float lo = prev, hi = t;
            for (int j = 0; j < 5; j++) {
                float mid = 0.5 * (lo + hi), g;
                vec2 coord;
                if (!rayGap(origin + mid * direction, coord, g)) return horizon(origin, direction, reflectedSky(direction));
                if (g >= 0.0) hi = mid; else lo = mid;
            }
            if (!rayGap(origin + hi * direction, uv, gap)) break;
            float thickness = 0.09 + 0.008 * hi;
            if (gap < 0.0 || gap > thickness) break;
            vec2 edge = min(uv, 1.0 - uv);
            confidence = smoothstep(0.0, 0.065, min(edge.x, edge.y)) * (1.0-smoothstep(30.0,55.0,hi));
            hitColor = filteredHit(uv, origin + hi * direction, hi, roughness, nDotV);
            if (confidence >= 0.995) return hitColor;
            break;
        }
        inFront = gap < 0.0;
        prev = t;
        stepSize *= 1.14;
    }
    return mix(horizon(origin, direction, reflectedSky(direction)), hitColor, confidence);
}

// Test from just outside the emitter back toward the receiver. The emitter can sit inside
// its carrier's model. A segment that leaves the depth buffer cannot confirm a glint.
float lightVisibility(vec3 start, vec3 light) {
    float distanceToLight = length(light - start);
    float end = 1.0 - min(0.28 / max(distanceToLight, 1e-3), 0.25);
    int steps = clamp(int(ceil(distanceToLight * 2.0)), 2, 16);
    float visible = 1.0;
    for (int i = steps; i > 0; i--) {
        vec3 q = mix(start, light, end * float(i) / float(steps));
        vec2 uv;
        float gap;
        if (!rayGap(q, uv, gap)) return 0.0;
        float bias = 0.045 + 0.002 * length(q);
        visible = min(visible, 1.0 - smoothstep(bias, bias + 0.12, gap));
        if (visible <= 0.0) break;
    }
    return visible;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 uv = gl_FragCoord.xy / vec2(textureSize(scene, 0));
    color = texelFetch(scene, pixel, 0);
    float d = texelFetch(depthMap, pixel, 0).r;
    vec3 p;
    bool valid = positionAt(uv, min(d, 0.99999994), p);
    vec3 n = cross(dFdx(p), dFdy(p)); // coverage derivatives before divergent returns
    float normalLength2 = dot(n,n);
    float dist = length(p);
    if (!valid || d >= 1.0 || !(dist > 1e-4 && dist < 35.0) || !(normalLength2 > 1e-24)) return;
    n *= inversesqrt(normalLength2);
    if (dot(n,-p) < 0.0) n = -n;
    if (!(n.y >= 0.84) || p.y >= 0.0) return;
    vec2 cell = p.xz + mapOffset;
    ivec2 size = textureSize(surfaceMap, 0);
    if (any(lessThan(cell, vec2(0))) || any(greaterThanEqual(cell, vec2(size)))) return;
    vec2 top = texelFetch(surfaceMap, (ivec2(floor(cell)) + mapStart) % size, 0).rg;
    ivec2 sub = ivec2(fract(cell)*4.0);
    if (abs((p.y + cameraPhase.y) - top.r) > 0.025 || (int(top.g) & (1 << (sub.y * 4 + sub.x))) != 0) return;
    vec2 world = cameraPhase.xz + p.xz;
    const ivec2 directions[4] = ivec2[4](ivec2(-1,0),ivec2(1,0),ivec2(0,-1),ivec2(0,1));
    float relief = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 adjacent = ivec2(floor(cell)) + directions[i];
        if (any(lessThan(adjacent,ivec2(0))) || any(greaterThanEqual(adjacent,size))) continue;
        float height = texelFetch(surfaceMap,(adjacent + mapStart) % size,0).r;
        if (height > -65000.0) relief += clamp(height-top.r,-1.0,1.0);
    }
    // Raised lips retain water in depressions. A lower neighbor promotes drainage on ledges.
    float saturation = noise2(world * 0.5, 2048)*0.72 + noise2(world*2.0,8192)*0.28 + 0.060*relief;
    // Solid, coarse, soil/grass, sand and leaves retain successively less standing water.
    int material = clamp(int(top.g) >> 16, 0, 4);
    const float poolThreshold[5] = float[5](0.0, 0.10, 0.22, 0.35, 0.39);
    const float retention[5] = float[5](1.0, 0.78, 0.48, 0.26, 0.18);
    float film = smoothstep(0.24,0.48,saturation + 0.18*wetness);
    float pool = smoothstep(0.58,0.71,saturation + 0.13*wetness - poolThreshold[material]) * retention[material];
    float amount = film * wetness * (1.0-smoothstep(28.0,35.0,length(p)));
    if (amount < 0.001) return;
    float filmSheen = 0.35 * retention[material];
    float puddle = amount * mix(filmSheen, 1.0, pool);
    float roughness = mix(0.84, 0.05, puddle);
    // Coverage selects horizontal block tops. Depth-quad normals at silhouettes
    // are not the water plane. Use the height-field normal for the film itself.
    n = vec3(0.0, 1.0, 0.0);
    vec2 ring = (rain > 0.02 && pool > 0.01 && dist < 26.0) ? ripples(world) : vec2(0.0);
    vec2 slope = ring * (0.45 * pool * rain * (1.0 - smoothstep(10.0, 26.0, dist)));
    slope *= 0.35 / max(0.35, length(slope));
    vec3 nr = normalize(vec3(slope.x, 1.0, slope.y));
    vec3 eyeRay = p / dist, r = reflect(eyeRay, nr);
    r = normalize(vec3(r.x, max(r.y, 0.02), r.z));
    float nDotV = clamp(dot(-eyeRay, nr), 0.0, 1.0);
    float fresnel = 0.02 + 0.98 * pow(1.0 - nDotV, 5.0);
    // Darken the albedo first, then layer the reflection on top of the wet base.
    vec3 base = color.rgb * (1.0 - 0.25 * amount);
    float reflectivity = puddle * fresnel;
    vec3 glint = vec3(0.0);
    for (int i = 0; i < lightCount; i++) {
        vec3 toLight = lightPos[i].xyz - p;
        float lightDist = length(toLight);
        float reach = lightPos[i].w * 1.6;
        if (lightDist >= reach || lightDist <= 0.001) continue;
        vec3 l = toLight / lightDist;
        float nDotL = dot(nr, l);
        if (nDotL <= 0.0 || dot(n, l) <= 0.0 || nDotV <= 0.0) continue;
        vec3 halfVector = l - eyeRay;
        float halfLength2 = dot(halfVector, halfVector);
        if (halfLength2 < 1e-8) continue;
        vec3 h = halfVector * inversesqrt(halfLength2);
        float falloff = 1.0 - lightDist / reach;
        float spec = pow(max(dot(nr, h), 0.0), mix(28.0, 420.0, puddle)) * nDotL * falloff * falloff;
        if (spec * puddle < 0.0005) continue;
        glint += lightColor[i].rgb * spec * lightVisibility(p + 0.045 * n, lightPos[i].xyz);
    }
    vec3 wetBase = base;
    if (reflectivity > 0.001) wetBase = mix(base, reflection(p + 0.045 * n, r, roughness, nDotV), reflectivity);
    // The input already includes diffuse entity lighting. Give the reflected
    // emitters a bounded share of the remaining headroom, including held lights.
    float peak = max(glint.r, max(glint.g, glint.b));
    vec3 direct = glint / (1.0 + peak);
    color.rgb = wetBase + max(vec3(1.0) - wetBase, vec3(0.0)) * direct * min(4.0 * reflectivity, 0.5);
}
