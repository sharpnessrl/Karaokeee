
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
    float epsilon = 0.5;

    float dx =
        roundedBoxSDF(
            p + vec2(epsilon, 0.0),
            halfSize,
            radius
        )
        -
        roundedBoxSDF(
            p - vec2(epsilon, 0.0),
            halfSize,
            radius
        );

    float dy =
        roundedBoxSDF(
            p + vec2(0.0, epsilon),
            halfSize,
            radius
        )
        -
        roundedBoxSDF(
            p - vec2(0.0, epsilon),
            halfSize,
            radius
        );

    return normalize(vec2(dx, dy) + vec2(0.00001));
}

vec2 clampUV(vec2 uv) {
    vec2 halfPixel = 0.5 / uResolution;

    return clamp(
        uv,
        halfPixel,
        vec2(1.0) - halfPixel
    );
}

void main() {
    vec2 uv = clampUV(vTexCoord);

    vec4 original = texture2D(uTexture, uv);

    vec2 pixelPosition = uv * uResolution;

    vec2 panelCenter = (uPanelMin + uPanelMax) * 0.5;
    vec2 halfSize = (uPanelMax - uPanelMin) * 0.5;

    float radius = min(
        uCornerRadius,
        min(halfSize.x, halfSize.y)
    );

    vec2 localPosition = pixelPosition - panelCenter;

    float distance = roundedBoxSDF(
        localPosition,
        halfSize,
        radius
    );

    if (distance > 0.0) {
        gl_FragColor = original;
        return;
    }

    float edgeDistance = -distance;

    vec2 normal = roundedBoxNormal(
        localPosition,
        halfSize,
        radius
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

    // Оптическое смещение изображения.
    vec2 refraction = normal
        * uRefractionStrength
        * edgeFactor;

    vec2 refractedUV = clampUV(
        uv - refraction / uResolution
    );

    // Незначительное цветовое расслоение.
    vec2 chromaticOffset =
        normal
        * uChromaticAberration
        * edgeFactor
        / uResolution;

    float red = texture2D(
        uTexture,
        clampUV(refractedUV + chromaticOffset)
    ).r;

    float green = texture2D(
        uTexture,
        refractedUV
    ).g;

    float blue = texture2D(
        uTexture,
        clampUV(refractedUV - chromaticOffset)
    ).b;

    vec3 refractedColor = vec3(red, green, blue);

    vec3 glassColor = mix(
        original.rgb,
        refractedColor,
        clamp(uOpacity, 0.0, 1.0)
    );

    // Слабое оптическое отражение без белой обводки.
    float reflection = edgeFactor * 0.035;

    glassColor += vec3(reflection);

    // В центре панели эффект слабее, чем у краёв.
    glassColor = mix(
        original.rgb,
        glassColor,
        interiorFactor
    );

    gl_FragColor = vec4(
        glassColor,
        original.a
    );
}
