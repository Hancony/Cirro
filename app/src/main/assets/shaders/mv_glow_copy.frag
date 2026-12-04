precision highp float;
varying vec2 vTexCoord;
uniform sampler2D uVideo;
void main() {
    gl_FragColor = texture2D(uVideo, vTexCoord);
}
