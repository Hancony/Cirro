precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uPrevious;
uniform sampler2D uCurrent;
uniform float uMix;
uniform vec2 uViewport;
uniform float uBackground;
void main() {
    vec2 uv = vTexCoord;
    if (uBackground > 0.5) {
        float side = max(uViewport.x * 1.8, uViewport.y * 1.4);
        uv = (vTexCoord * uViewport - vec2(uViewport.x * 0.5, uViewport.y * 0.68)) / side + 0.5;
    }
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
    } else {
        gl_FragColor = mix(texture2D(uPrevious, uv), texture2D(uCurrent, uv), uMix);
    }
}
