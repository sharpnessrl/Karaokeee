
#version 100

attribute vec4 aFramePosition;

uniform mat4 uTexTransformationMatrix;

varying vec2 vTexCoord;

void main() {
    gl_Position = aFramePosition;

    vec4 texturePosition = vec4(
        aFramePosition.x * 0.5 + 0.5,
        aFramePosition.y * 0.5 + 0.5,
        0.0,
        1.0
    );

    vTexCoord = (
        uTexTransformationMatrix * texturePosition
    ).xy;
}
