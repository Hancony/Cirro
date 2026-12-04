precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uVideo;
uniform vec2 uSpan;
uniform float uHdr;

vec3 encodeSrgb(vec3 rgb) {
    vec3 low = rgb * 12.92;
    vec3 high = 1.055 * pow(max(rgb, 0.0), vec3(1.0 / 2.4)) - 0.055;
    return mix(low, high, step(vec3(0.0031308), rgb));
}

void main() {
    vec2 uv = (vTexCoord - 0.5) / uSpan + 0.5;
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    vec3 rgb = texture2D(uVideo, uv).rgb;
    if (uHdr > 0.5) rgb = encodeSrgb(rgb);
    float grey = dot(rgb, vec3(0.213, 0.715, 0.072));
    gl_FragColor = vec4(clamp(vec3(grey) + 3.0 * (rgb - grey), 0.0, 1.0), 1.0);
}
