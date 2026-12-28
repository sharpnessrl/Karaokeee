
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

float roundedBoxSDF(
    vec2 p,
    vec2 halfSize,
    float radius
) {
    vec2 q = abs(p) - halfSize + radius;

    return min(max(q.x, q.y), 0.0)
        + length(max(q, 0.0))
        - radius;
}

vec2 roundedBoxNormal(
    vec2 p,
    vec2 halfSize,
    float radius
) {
    float epsilon = 0.002;

    float dx =
        roundedBoxSDF(p + vec2(epsilon, 0.0), halfSize, radius)
        -
        roundedBoxSDF(p - vec2(epsilon, 0.0), halfSize, radius);

    float dy =
        roundedBoxSDF(p + vec2(0.0, epsilon), halfSize, radius)
        -
        roundedBoxSDF(p - vec2(0.0, epsilon), halfSize, radius);

    return normalize(vec2(dx, dy) + vec2(0.00001));
}

void main() {
    vec2 uv = vTexCoord;

    vec4 original = texture2D(uTexture, uv);

    vec2 pixelPosition = uv * uResolution;

    vec2 panelCenter = (uPanelMin + uPanelMax) * 0.5;
    vec2 halfSize = (uPanelMax - uPanelMin) * 0.5;

    vec2 localPosition = pixelPosition - panelCenter;

    float distance = roundedBoxSDF(
        localPosition,
        halfSize,
        uCornerRadius
    );

    if (distance > 0.0) {
        gl_FragColor = original;
        return;
    }

    float edgeDistance = -distance;

    vec2 normal = roundedBoxNormal(
        localPosition,
        halfSize,
        uCornerRadius
    );

    float edgeFactor = 1.0 - smoothstep(
        0.0,
        45.0,
        edgeDistance
    );

    float interiorFactor = smoothstep(
        0.0,
        18.0,
        edgeDistance
    );

    vec2 refraction = normal
        * uRefractionStrength
        * edgeFactor;

    vec2 refractedUV = uv - refraction / uResolution;

    vec2 chromaticOffset =
        normal * uChromaticAberration * edgeFactor / uResolution;

    float red = texture2D(
        uTexture,
        refractedUV + chromaticOffset
    ).r;

    float green = texture2D(
        uTexture,
        refractedUV
    ).g;

    float blue = texture2D(
        uTexture,
        refractedUV - chromaticOffset
    ).b;

    vec3 refractedColor = vec3(red, green, blue);

    vec3 glassColor = mix(
        original.rgb,
        refractedColor,
        clamp(uOpacity, 0.0, 1.0)
    );

    // Едва заметное отражение, без белой обводки.
    float reflection = edgeFactor * 0.035;

    glassColor += vec3(reflection);

    // Сохраняем детали изображения внутри стекла.
    glassColor = mix(
        original.rgb,
        glassColor,
        interiorFactor
    );

    gl_FragColor = vec4(glassColor, original.a);
}
