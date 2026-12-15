# Mesin TTS Piper offline (dibundel di APK)

- sherpa-onnx v2.0.4 — Apache License 2.0
  https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4
  File: sherpa-onnx-2.0.4-classes.jar (dari AAR resmi) dan
  jni/arm64-v8a/libsherpa-onnx-jni.so (dari AAR
  sherpa-onnx-static-link-onnxruntime-2.0.4.aar, arm64-v8a saja).
  Versi v2 sudah tanpa espeak-ng/piper-phonemize (GPL); fonem
  dibuat aplikasi sendiri (G2P aturan, PiperTtsEngine.java).
- ONNX Runtime (tertaut statis di libsherpa-onnx-jni.so) — MIT
  https://github.com/microsoft/onnxruntime
- Kotlin standard library 2.0.21 — Apache License 2.0
  https://github.com/JetBrains/kotlin

Model suara Piper TIDAK dibundel; didownload pengguna dari katalog
(csukuangfj/vits-piper-* di Hugging Face, paket sherpa-onnx:
.onnx + tokens.txt). Lisensi tiap suara/dataset ditampilkan di
katalog aplikasi.
