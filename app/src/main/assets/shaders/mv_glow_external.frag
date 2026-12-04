#extension GL_OES_EGL_image_external : require
precision highp float;
varying vec2 vTexCoord;
uniform samplerExternalOES uVideo;
uniform mat4 uTexMatrix;
void main() {
    vec2 uv = (uTexMatrix * vec4(vTexCoord, 0.0, 1.0)).xy;
    gl_FragColor = texture2D(uVideo, uv);
}
