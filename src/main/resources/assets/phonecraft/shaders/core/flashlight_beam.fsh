#version 150

uniform sampler2D SceneColor;
uniform sampler2D SceneDepth;
uniform sampler2D SurfaceColor;
uniform sampler2D SurfaceDepth;
uniform sampler2DShadow ShadowDepth;

uniform mat4 FromScreen;
uniform mat4 ToShadow;
uniform vec3 LampPosition;
uniform vec3 LampDirection;
uniform vec2 Cone; // the cosines of the angles where it starts to fade and where it ends
uniform float Range;
uniform float Strength;
uniform float Sight;
uniform float ShadowTexel; // how wide a pixel of the shadow map is at a distance of one block, or 0 without shadows

out vec4 fragColor;

const vec3 LIGHT_COLOR = vec3(1.0, 0.97, 0.9);
const vec3 BRIGHTNESS = vec3(0.3, 0.59, 0.11);
/** Up to this depth, about a tenth of a block, there is only the hand of the player, which shader packs draw into the same picture. */
const float HAND = 0.57;

ivec2 size;

/** Where in the world a pixel is, from the camera. */
vec3 placeOf(sampler2D depths, ivec2 pixel) {
    pixel = clamp(pixel, ivec2(0), size - 1);
    float depth = texelFetch(depths, pixel, 0).r;
    vec4 place = FromScreen * vec4(vec3((vec2(pixel) + 0.5) / vec2(size), depth) * 2.0 - 1.0, 1.0);
    return place.xyz / place.w;
}

/** The side of a surface, from the neighbors that are the most likely to be on it as well. */
vec3 sideOf(sampler2D depths, ivec2 pixel, vec3 place) {
    vec3 left = place - placeOf(depths, pixel - ivec2(1, 0));
    vec3 right = placeOf(depths, pixel + ivec2(1, 0)) - place;
    vec3 down = place - placeOf(depths, pixel - ivec2(0, 1));
    vec3 up = placeOf(depths, pixel + ivec2(0, 1)) - place;
    vec3 side = cross(dot(left, left) < dot(right, right) ? left : right, dot(down, down) < dot(up, up) ? down : up);
    float length2 = dot(side, side);
    vec3 toEye = -normalize(place);
    side = length2 > 0.0 ? side / sqrt(length2) : toEye;
    return dot(side, toEye) < 0.0 ? -side : side;
}

float lit(vec3 place, vec3 side, float away) {
    if (ShadowTexel == 0.0) {
        return 1.0;
    }
    float texel = ShadowTexel * away;
    vec3 from = place + side * (0.012 + 2.5 * texel) + normalize(LampPosition - place) * (0.01 + texel);
    vec4 onMap = ToShadow * vec4(from, 1.0);
    if (onMap.w <= 0.0) {
        return 1.0;
    }
    vec3 at = onMap.xyz / onMap.w * 0.5 + 0.5;
    float pixel = 1.0 / float(textureSize(ShadowDepth, 0).x);
    float sum = 0.0;
    for (int x = -2; x <= 2; x++) {
        for (int y = -2; y <= 2; y++) {
            sum += texture(ShadowDepth, vec3(at.xy + vec2(x, y) * pixel, at.z));
        }
    }
    return sum / 25.0;
}

void main() {
    fragColor = vec4(0.0);
    size = textureSize(SceneDepth, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(SceneDepth, pixel, 0).r;
    if (depth >= 1.0 || depth < HAND) {
        return;
    }
    vec3 place = placeOf(SceneDepth, pixel);
    float seen = length(place);

    // The surface that the mod drew itself says which color this is without any light. It can be missing or a bit off.
    vec4 surface = texelFetch(SurfaceColor, pixel, 0);
    bool known = texelFetch(SurfaceDepth, pixel, 0).r < 1.0;
    vec3 surfacePlace = placeOf(SurfaceDepth, pixel);
    float surfaceSeen = known ? length(surfacePlace) : 1.0e6;
    float nearest = surfaceSeen;
    float farthest = surfaceSeen;
    for (int i = 0; i < 4 && known; i++) {
        float next = length(placeOf(SurfaceDepth, pixel + ivec2(i < 2 ? i * 2 - 1 : 0, i < 2 ? 0 : i * 2 - 5)));
        nearest = min(nearest, next);
        farthest = max(farthest, next);
    }
    float slack = 0.02 + 0.004 * seen;
    bool same = known && seen > nearest - slack && seen < min(farthest, surfaceSeen + 1.0) + slack;
    bool behind = known && !same && seen < surfaceSeen && surface.a > 0.5 && surface.a < 0.8;

    vec3 side;
    float through = 1.0;
    if (same || behind) {
        place = surfacePlace;
        int code = surface.a < 0.5 ? int(surface.a * 16.0 + 0.5) : 0;
        if (code >= 1 && code <= 6) {
            int axis = (code - 1) / 2;
            side = vec3(axis == 0, axis == 1, axis == 2) * (code % 2 == 1 ? 1.0 : -1.0);
        } else {
            side = sideOf(SurfaceDepth, pixel, place);
        }
        through = behind ? 0.6 : 1.0;
    } else {
        side = sideOf(SceneDepth, pixel, place);
    }

    vec3 toLamp = LampPosition - place;
    float away = length(toLamp);
    toLamp /= max(away, 1.0e-4);
    float middle = dot(-toLamp, LampDirection);
    float cone = smoothstep(Cone.y, Cone.x, middle);
    // What the lit surfaces throw back, so that the holder is not in complete darkness.
    float glow = 0.07 / (1.0 + away * away / 8.0) * (1.0 - smoothstep(6.0, 12.0, away));
    if (away >= Range || cone <= 0.0 && glow <= 0.0) {
        return;
    }
    cone *= 0.75 + 0.25 * smoothstep(Cone.x, 1.0, middle);
    float facing = clamp(dot(side, toLamp), 0.0, 1.0);
    facing = mix(facing, sqrt(facing), 0.7);
    float distance = 1.0 / (1.0 + away * away / 200.0) * (1.0 - smoothstep(Range * 0.65, Range, away));
    float sight = 1.0 - smoothstep(Sight * 0.4, Sight, length(place));
    float light = Strength * cone * facing * distance;
    if (light > 0.002) {
        light *= lit(place, side, away);
    }
    light = (light + glow) * sight * through;
    if (light <= 0.002) {
        return;
    }

    vec3 scene = texelFetch(SceneColor, pixel, 0).rgb;
    float most = max(scene.r, max(scene.g, scene.b));
    vec3 guess = mix(vec3(0.4), scene / max(most, 0.001) * 0.6, smoothstep(0.02, 0.12, most));
    vec3 color = behind ? surface.rgb : same ? surface.rgb : mix(surface.rgb, guess, known ? smoothstep(0.2, 1.2, abs(surfaceSeen - seen)) : 1.0);
    // Where it is light already, a flashlight adds little.
    float already = clamp(dot(scene, BRIGHTNESS) / max(dot(color, BRIGHTNESS), 0.04), 0.0, 1.0);
    vec3 added = color * LIGHT_COLOR * light * (1.0 - 0.8 * already);
    // A little noise keeps the edge of the light free of steps.
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    fragColor = vec4(max(added + noise / 255.0, 0.0), 1.0);
}
