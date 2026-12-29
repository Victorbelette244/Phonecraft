#version 150

uniform sampler2D Sampler0;
uniform float AlphaCutoff;
uniform int SeeThrough;

in vec4 tint;
in vec2 place;
flat in float side;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, place) * tint;
    if (color.a < AlphaCutoff) {
        discard;
    }
    // What lights the picture reads from the alpha which side it is. 0.6 says that something see-through is in front.
    fragColor = vec4(color.rgb, SeeThrough == 1 ? 0.6 : side / 16.0);
}
