Mz Local Agent

An Android AI chat application featuring three different AI processing modes in one app, along with a background agent that keeps working even when the app is closed.

Created by Bimz.

Features

- Cloud Providers — OpenRouter, OpenAI, Groq, DeepSeek, Together AI, and other custom OpenAI-compatible providers.
- Local PC Server (LAN) — Connect to Ollama or LM Studio running on your PC through the same Wi-Fi network.
- On-Device Offline AI — Run GGUF models directly on your Android device using "llama.cpp" (https://github.com/ggml-org/llama.cpp), completely without an internet connection. Multiple CPU backend variants are built (ARMv8.0 through ARMv9.2) and automatically selected at runtime based on your device's CPU capabilities.
- Local Model Catalog + Background Downloads — Download selected GGUF models, ranging from lightweight and uncensored models to experimental ones. Supports Pause, Resume, Cancel, download resumption, and multiple parallel connections.
- Background Agent — Send a message to a local model and leave the app. Processing continues in the background, and a Reply Ready notification appears when the response is complete.
- Multi-Conversation Support — Start new chats without losing previous conversations. All conversations are saved and searchable.
- File & Image Attachments — Edit text and code files with diff previews and automatic backups. Send images to cloud or LAN vision models.
- Cloud Media Generation — Generate and edit images through OpenRouter, and generate videos through fal.ai in the background.
- Backup & Restore — Export and import conversations, settings, downloaded models, and gallery content to another device. API keys are excluded from backups.
- Automatic UI Language — Automatically follows your device's regional settings (Indonesian/English).
- Elegant Black UI — A clean, dark interface with collapsible panels to keep the chat screen distraction-free.

Complete documentation in Indonesian is available in "README-Indonesia.md" (README-Indonesia.md).

API Keys

This application does not include any built-in API keys. To use cloud providers and media generation features, you must enter your own API keys in Provider Settings.

API keys are encrypted and stored on your device using Android Keystore. They are never embedded in the APK and are excluded from exported backups.

Building from Source

The application uses a manual build process without Gradle, utilizing "aapt2" + "javac" + "d8" + "zipalign" + "apksigner", along with CMake for native libraries.

Requirements

- JDK 17
- Android SDK Platform 34 + Build Tools 34.0.0
- Android NDK r26d
- CMake 3.22+

By default, "build.sh" looks for the toolchain inside "./tools/":

- "tools/jdk17"
- "tools/android-sdk"
- "tools/android-ndk-r26d"

Alternative locations can be configured through the following environment variables: "JAVA_HOME", "ANDROID_SDK_ROOT", and "ANDROID_NDK_HOME".

The native library uses llama.cpp, which is not included in this repository. Clone it into "third_party/llama.cpp" first:

git clone https://github.com/ggml-org/llama.cpp third_party/llama.cpp

Build Instructions

Build the native library (arm64-v8a) and APK:

BUILD_NATIVE=1 ./build.sh

Build the APK only (using existing libraries in "native-libs/"):

./build.sh

The resulting APK will be available in the "dist/" directory.

If "debug.keystore" does not exist, the build script automatically generates a debug key for local signing. Keystores are never committed to this repository. For official releases, use your own keystore and store it outside the repository.

Tests

Host-side tests (without network access) are available in the "tests/" directory.

Tests require "tests/lib/json-20240303.jar" ("org.json"), which is not included in this repository. Download it from Maven Central before running:

./tests/run_tests.sh

Credits

Created by Bima Aldyansyah.

### Contributors

- Bima Aldyansyah — creator / owner
- Muse (Meta AI) — co-developer / contributor

Support the Creator

- Sociabuzz: https://sociabuzz.com/bimaldysh
- Saweria: https://saweria.co/BimaGigu

Social Media

- Facebook: https://www.facebook.com/bima.aldyansyah
- TikTok: https://www.tiktok.com/@bimasianakpintar
- Instagram: https://www.instagram.com/bimaldysh
- GitHub: https://github.com/bimz700

Third-Party Licenses

The application source code is licensed under the MIT License (see "LICENSE" (LICENSE)).

Third-party components and services remain the property of their respective owners and are subject to their own licenses and terms, including:

- llama.cpp / ggml (offline local inference engine) — MIT License: https://github.com/ggml-org/llama.cpp
- GGUF Models in the catalog (Qwen/Alibaba, Llama/Meta, Gemma/Google, Phi/Microsoft, DeepSeek, Dolphin/Cognitive Computations, and others) are downloaded from Hugging Face and are subject to their respective model licenses.
- Cloud Providers (OpenRouter, fal.ai, and others), as well as Ollama/LM Studio for local PC servers, are third-party services and products. API keys and account balances belong to the users.
