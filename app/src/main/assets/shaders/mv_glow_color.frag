precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uVideo;

vec3 linearRgb(vec3 rgb) {
    return mix(rgb / 12.92, pow((rgb + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), rgb));
}
vec3 encodeSrgb(vec3 rgb) {
    rgb = clamp(rgb, 0.0, 1.0);
    return mix(rgb * 12.92, 1.055 * pow(rgb, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), rgb));
}
vec3 fromLab(vec3 lab) {
    vec3 lms = vec3(
        lab.x + 0.3963377774 * lab.y + 0.2158037573 * lab.z,
        lab.x - 0.1055613458 * lab.y - 0.0638541728 * lab.z,
        lab.x - 0.0894841775 * lab.y - 1.2914855480 * lab.z);
    lms = lms * lms * lms;
    return vec3(
        dot(lms, vec3(4.0767416621, -3.3077115913, 0.2309699292)),
        dot(lms, vec3(-1.2684380046, 2.6097574011, -0.3413193965)),
        dot(lms, vec3(-0.0041960863, -0.7034186147, 1.7076147010)));
}
bool inGamut(vec3 rgb) {
    return all(greaterThanEqual(rgb, vec3(-0.000001))) && all(lessThanEqual(rgb, vec3(1.000001)));
}
void main() {
    vec3 rgb = linearRgb(texture2D(uVideo, vTexCoord).rgb);
    vec3 lms = pow(max(vec3(
        dot(rgb, vec3(0.4122214708, 0.5363325363, 0.0514459929)),
        dot(rgb, vec3(0.2119034982, 0.6806995451, 0.1073969566)),
        dot(rgb, vec3(0.0883024619, 0.2817188376, 0.6299787005))), 0.0), vec3(1.0 / 3.0));
    vec3 lab = vec3(
        dot(lms, vec3(0.2104542553, 0.7936177850, -0.0040720468)),
        dot(lms, vec3(1.9779984951, -2.4285922050, 0.4505937099)),
        dot(lms, vec3(0.0259040371, 0.7827717662, -0.8086757660)));
    lab.x = clamp(lab.x, 0.0, 1.0);
    lab.x *= 1.0 + 0.4 * (1.0 - lab.x);
    rgb = fromLab(lab);
    if (!inGamut(rgb)) {
        float low = 0.0;
        float high = 1.0;
        for (int i = 0; i < 6; ++i) {
            float middle = (low + high) * 0.5;
            if (inGamut(fromLab(vec3(lab.x, lab.yz * middle)))) low = middle;
            else high = middle;
        }
        rgb = fromLab(vec3(lab.x, lab.yz * low));
    }
    gl_FragColor = vec4(encodeSrgb(rgb), 1.0);
}
