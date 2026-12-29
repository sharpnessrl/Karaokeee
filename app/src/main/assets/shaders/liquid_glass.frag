
precision highp float;

uniform sampler2D uTexture;
uniform vec2 uResolution;
uniform vec2 uPanelMin;
uniform vec2 uPanelMax;

uniform float uCornerRadius;
uniform float uRefractionStrength;
uniform float uChromaticAberration;
uniform float uOpacity;

varying vec2 vTexCoord;

float roundedBox(
    vec2 p,
    vec2 halfSize,
    float radius
) {
    vec2 q = abs(p) - halfSize + radius;

    return min(max(q.x, q.y), 0.0)
        + length(max(q, 0.0))
        - radius;
}

vec2 clampUV(vec2 uv) {
    vec2 edge = 0.5 / uResolution;

    return clamp(
        uv,
        edge,
        1.0 - edge
    );
}

void main() {
    vec2 uv = clampUV(vTexCoord);
    vec4 original = texture2D(uTexture, uv);

    vec2 center = (uPanelMin + uPanelMax) * 0.5;
    vec2 halfSize = (uPanelMax - uPanelMin) * 0.5;

    vec2 position = uv * uResolution - center;

    float radius = min(
        uCornerRadius,
        min(halfSize.x, halfSize.y)
    );

    float distance = roundedBox(
        position,
        halfSize,
        radius
    );

    if (distance > 0.0) {
        gl_FragColor = original;
        return;
    }

    float edge = 1.0 - smoothstep(
        0.0,
        60.0,
        -distance
    );

    vec2 normal = normalize(
        position / max(length(position), 0.001)
    );

    vec2 offset =
        normal * uRefractionStrength * edge / uResolution;

    vec2 chromatic =
        normal * uChromaticAberration * edge / uResolution;

    float red = texture2D(
        uTexture,
        clampUV(uv - offset + chromatic)
    ).r;

    float green = texture2D(
        uTexture,
        clampUV(uv - offset)
    ).g;

    float blue = texture2D(
        uTexture,
        clampUV(uv - offset - chromatic)
    ).b;

    vec3 glass = vec3(red, green, blue);

    vec3 reflected = glass;
    reflected += texture2D(
        uTexture,
        clampUV(uv - offset * 2.2)
    ).rgb * edge * 0.18;

    float reflection = edge * 0.09;

    reflected += vec3(reflection);

    gl_FragColor = vec4(
        mix(original.rgb, reflected, uOpacity),
        mix(original.a, 1.0, uOpacity)
    );
}
