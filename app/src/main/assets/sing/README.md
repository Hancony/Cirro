# Sing models

Only the selected model is loaded, after Sing is activated. Both models use the
existing ONNX Runtime CPU dependency and the selected inference thread setting.

- `vi-nnet.onnx`: existing full precision model; stereo 44.1 kHz, 4096 frames,
  four blocks of model lookahead.
- `mss-model.onnx`: converted from `handoff/model/mss-model.tflite` in the supplied
  `StemKit_v2.4.3_handoff_20261023.zip`. Stereo 44.1 kHz, 2048-point periodic Hann
  STFT, 512-frame hop, eight frames per inference, planar complex tensors.
  `classic/src/sing_frontend.rs` performs STFT and overlap-add reconstruction.
  The adapter exposes two blocks of lookahead (analysis plus complete synthesis
  overlap); `SingStream` removes priming output
  and pads at EOS without adding silent frames to the playback timeline.

MSS source SHA-256:
`5c26862181c29cc24d0f39c247910195eaf1fa685451b88748c497dba7b664e5`

Converted ONNX SHA-256:
`b21bff58ac453a3b7716828938aab135281bedf206627d422762f46a6cd9e87a`

Recreate it with `tools/convert_four_stem.py SOURCE.tflite DESTINATION.onnx`
using Python packages `numpy`, `onnx`, `tflite`, and `flatbuffers`. The converter
preserves the named 29-input/29-output recurrent-state contract and float32
weights, and emits ONNX opset 17 / IR 9. No TensorFlow/TFLite runtime is bundled.

The handoff's runtime measurements refer to its own implementation. Conversion
and native integration do not establish the same performance or audio quality;
the converted model and Android playback path have not been run here.
