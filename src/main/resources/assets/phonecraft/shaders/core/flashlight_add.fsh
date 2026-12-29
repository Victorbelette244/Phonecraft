#version 150

uniform sampler2D Light;

out vec4 fragColor;

void main() {
    fragColor = vec4(texelFetch(Light, ivec2(gl_FragCoord.xy), 0).rgb, 0.0);
}
