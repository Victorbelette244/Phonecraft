#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
uniform int Upright;

out vec4 tint;
out vec2 place;
flat out float side;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position + ChunkOffset, 1.0);
    place = UV0;
    // The game darkens sides by their direction, which the flashlight does itself. 1 to 6 are the straight sides, 7 is all others.
    vec3 straight = step(0.99, abs(Normal));
    float shade = straight.y > 0.0 ? (Normal.y > 0.0 ? 1.0 : 0.5) : straight.z > 0.0 ? 0.8 : straight.x > 0.0 ? 0.6 : 1.0;
    tint = vec4(min(Color.rgb / shade, 1.0), Color.a);
    side = 7.0;
    if (Upright == 1 && straight.x + straight.y + straight.z > 0.0) {
        side = dot(straight, vec3(1.0, 3.0, 5.0)) + (dot(Normal, straight) < 0.0 ? 1.0 : 0.0);
    }
}
