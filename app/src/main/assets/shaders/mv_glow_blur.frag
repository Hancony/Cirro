precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uVideo;
uniform vec2 uStep;

void main() {
    vec3 sum = vec3(0.0);
    float count = 0.0;
    for (int i = -16; i <= 16; ++i) {
        vec2 uv = vTexCoord + float(i) * uStep;
        if (uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0) {
            sum += texture2D(uVideo, uv).rgb;
            count += 1.0;
        }
    }
    gl_FragColor = vec4(sum / count, 1.0);
}
