// JNI wrapper minimal ke llama.cpp untuk mode Local Offline.
// Satu model + satu context global (cukup untuk chat di HP).
#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"
#include "ggml-backend.h"

#define LOG_TAG "AIChatLocal"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static std::atomic<bool> g_stop{false};
static std::mutex g_mutex;
static bool g_backend_init = false;

static std::string jstring_to_std(JNIEnv * env, jstring s) {
    if (!s) return "";
    const char * chars = env->GetStringUTFChars(s, nullptr);
    std::string out = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(s, chars);
    return out;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_budi_aichat_LocalEngine_nativeLoad(JNIEnv * env, jclass, jstring modelPath,
                                            jstring nativeLibDir, jint nCtx, jint nThreads) {
    g_stop = true; // hentikan generate lama dulu, jangan tunggu mutex-nya
    std::lock_guard<std::mutex> lock(g_mutex);
    std::string path = jstring_to_std(env, modelPath);

    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }

    if (!g_backend_init) {
        // Muat varian backend CPU dari folder library aplikasi; ggml
        // memilih varian tercepat yang didukung CPU HP (dotprod/fp16/
        // i8mm/SVE2/SME), fallback armv8.0 untuk HP lama.
        std::string libDir = jstring_to_std(env, nativeLibDir);
        if (!libDir.empty()) ggml_backend_load_all_from_path(libDir.c_str());
        llama_backend_init();
        g_backend_init = true;
        LOGI("System info: %s", llama_print_system_info());
    }

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0; // CPU saja, paling kompatibel di HP
    mparams.load_mode = LLAMA_LOAD_MODE_MMAP; // mmap: muat cepat, hemat RAM
    g_model = llama_model_load_from_file(path.c_str(), mparams);
    if (!g_model) {
        return env->NewStringUTF(
                "llama.cpp gagal membaca file model. Pastikan file .gguf utuh dan "
                "arsitektur model didukung (mis. Qwen2.5/Llama).");
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = nCtx > 0 ? (uint32_t) nCtx : 1024;
    cparams.n_batch = 256;
    cparams.n_ubatch = 128;
    cparams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    cparams.n_threads = nThreads > 0 ? nThreads : 4;
    cparams.n_threads_batch = cparams.n_threads;
    // Stop/watchdog bisa memutus llama_decode yang sedang berjalan
    // (prefill panjang / satu token lambat), tidak menunggu selesai.
    cparams.abort_callback = [](void *) { return g_stop.load(); };
    cparams.abort_callback_data = nullptr;
    g_ctx = llama_init_from_model(g_model, cparams);
    if (!g_ctx) {
        llama_model_free(g_model);
        g_model = nullptr;
        return env->NewStringUTF(
                "Gagal membuat context. RAM HP mungkin kurang untuk model ini, "
                "coba model yang lebih kecil.");
    }
    LOGI("Model loaded: %s (n_ctx=%d, threads=%d)", path.c_str(), nCtx, nThreads);
    return nullptr; // sukses
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_budi_aichat_LocalEngine_nativeIsLoaded(JNIEnv *, jclass) {
    return (g_model != nullptr && g_ctx != nullptr) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_budi_aichat_LocalEngine_nativeUnload(JNIEnv *, jclass) {
    g_stop = true; // SEBELUM lock: generate memegang mutex selama jalan
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

extern "C" JNIEXPORT void JNICALL
Java_com_budi_aichat_LocalEngine_nativeStop(JNIEnv *, jclass) {
    g_stop = true;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_budi_aichat_LocalEngine_nativeFormatChat(JNIEnv * env, jclass,
                                                  jobjectArray roles, jobjectArray contents) {
    std::unique_lock<std::mutex> lock(g_mutex, std::try_to_lock);
    if (!lock.owns_lock()) return nullptr; // sibuk generate: Java fallback ChatML
    if (!g_model) return nullptr;
    const char * tmpl = llama_model_chat_template(g_model, nullptr);
    if (!tmpl) return nullptr; // Java memakai fallback ChatML

    jsize n = env->GetArrayLength(roles);
    std::vector<std::string> role_strs(n), content_strs(n);
    std::vector<llama_chat_message> msgs(n);
    for (jsize i = 0; i < n; i++) {
        role_strs[i] = jstring_to_std(env, (jstring) env->GetObjectArrayElement(roles, i));
        content_strs[i] = jstring_to_std(env, (jstring) env->GetObjectArrayElement(contents, i));
        msgs[i] = {role_strs[i].c_str(), content_strs[i].c_str()};
    }
    int32_t needed = llama_chat_apply_template(tmpl, msgs.data(), (size_t) n, true, nullptr, 0);
    if (needed <= 0) return nullptr;
    std::vector<char> buf(needed + 1);
    int32_t written = llama_chat_apply_template(tmpl, msgs.data(), (size_t) n, true,
                                                buf.data(), (int32_t) buf.size());
    if (written <= 0) return nullptr;
    return env->NewStringUTF(std::string(buf.data(), written).c_str());
}

// Kirim hanya potongan UTF-8 yang valid ke Java. Piece token bisa memotong
// karakter multi-byte (ditahan di pending) atau berisi byte invalid dari
// byte-fallback (diganti U+FFFD, jangan diteruskan mentah ke NewStringUTF).
static void emit_utf8(JNIEnv * env, jobject callback, jmethodID onToken,
                      std::string & pending) {
    std::string out;
    size_t i = 0;
    while (i < pending.size()) {
        unsigned char c = pending[i];
        size_t len = (c < 0x80) ? 1 : (c >> 5) == 0x6 ? 2 : (c >> 4) == 0xE ? 3
                     : (c >> 3) == 0x1E ? 4 : 0;
        if (len == 0) { // byte lanjutan/awalan invalid
            out += "\xEF\xBF\xBD";
            i += 1;
            continue;
        }
        if (i + len > pending.size()) break; // karakter belum utuh, tunggu token berikut
        bool valid = true;
        for (size_t k = 1; k < len; k++) {
            if ((pending[i + k] & 0xC0) != 0x80) { valid = false; break; }
        }
        if (!valid) {
            out += "\xEF\xBF\xBD";
            i += 1;
            continue;
        }
        out.append(pending, i, len);
        i += len;
    }
    pending.erase(0, i);
    if (out.empty()) return;
    jstring js = env->NewStringUTF(out.c_str());
    if (js) {
        env->CallVoidMethod(callback, onToken, js);
        env->DeleteLocalRef(js);
    }
    if (env->ExceptionCheck()) env->ExceptionClear();
}

static void emit_progress(JNIEnv * env, jobject callback, jmethodID onProgress,
                          int stage, int done, int total) {
    if (!onProgress) return;
    env->CallVoidMethod(callback, onProgress, (jint) stage, (jint) done, (jint) total);
    if (env->ExceptionCheck()) env->ExceptionClear();
}

// Token penutup giliran yang kadang tidak terdaftar sebagai EOG di metadata
// GGUF (mis. abliterated): jangan bocorkan teksnya ke jawaban.
static bool is_turn_end_piece(const char * piece, int32_t plen) {
    std::string t(piece, plen > 0 ? plen : 0);
    size_t b = t.find_first_not_of(" \t\r\n");
    size_t e = t.find_last_not_of(" \t\r\n");
    if (b == std::string::npos) return false;
    t = t.substr(b, e - b + 1);
    return t == "<|im_end|>" || t == "<|endoftext|>" || t == "<|eot_id|>"
           || t == "<end_of_turn>" || t == "</s>";
}

extern "C" JNIEXPORT jint JNICALL
Java_com_budi_aichat_LocalEngine_nativeGenerate(JNIEnv * env, jclass, jstring jprompt,
                                                jfloat temperature, jfloat topP, jint topK,
                                                jint maxTokens, jobject callback) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_ctx) return -1;
    g_stop = false;

    jclass cbClass = env->GetObjectClass(callback);
    jmethodID onToken = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)V");
    if (!onToken) return -2;
    jmethodID onProgress = env->GetMethodID(cbClass, "onProgress", "(III)V");
    if (env->ExceptionCheck()) env->ExceptionClear();

    std::string prompt = jstring_to_std(env, jprompt);
    const llama_vocab * vocab = llama_model_get_vocab(g_model);

    // Tokenisasi prompt
    int32_t n_prompt = -llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(),
                                       nullptr, 0, true, true);
    if (n_prompt <= 0) return -3;
    std::vector<llama_token> tokens(n_prompt);
    if (llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(),
                       tokens.data(), n_prompt, true, true) < 0) return -3;

    uint32_t n_ctx = llama_n_ctx(g_ctx);
    if ((uint32_t) n_prompt >= n_ctx) {
        LOGE("Prompt %d token >= n_ctx %u", n_prompt, n_ctx);
        return -4; // konteks kepenuhan: user disarankan chat baru
    }
    int budget = (int) n_ctx - n_prompt - 1;
    if (maxTokens > budget) maxTokens = budget;

    // Setiap generate mulai dari KV cache bersih (prompt utuh dikirim ulang).
    llama_memory_clear(llama_get_memory(g_ctx), true);

    // Decode prompt per potongan kecil (64 token): progres bergerak,
    // Stop/watchdog responsif, dan satu batch raksasa tidak terlihat
    // macet di 0 (gejala v1.3: 0/595 token selama 1 menit).
    emit_progress(env, callback, onProgress, 1, 0, n_prompt);
    for (int32_t off = 0; off < n_prompt; off += 64) {
        if (g_stop) return 1;
        int32_t chunk = std::min<int32_t>(64, n_prompt - off);
        llama_batch batch = llama_batch_get_one(tokens.data() + off, chunk);
        if (llama_decode(g_ctx, batch) != 0) return g_stop ? 1 : -5;
        emit_progress(env, callback, onProgress, 1, off + chunk, n_prompt);
    }

    // Sampler: top-k -> top-p -> temperature -> dist (atau greedy bila temp<=0)
    llama_sampler * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    // Penalti pengulangan ringan: cegah model kecil berputar di token
    // kosong/berulang tanpa henti (terlihat seperti macet "berpikir").
    llama_sampler_chain_add(sampler, llama_sampler_init_penalties(
            llama_vocab_n_tokens(vocab), 64, 1.1f, 0.0f, 0.0f));
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    } else {
        if (topK > 0) llama_sampler_chain_add(sampler, llama_sampler_init_top_k(topK));
        if (topP > 0.0f && topP < 1.0f) {
            llama_sampler_chain_add(sampler, llama_sampler_init_top_p(topP, 1));
        }
        llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }

    std::string pending;
    int result = 0;
    for (int i = 0; i < maxTokens; i++) {
        if (g_stop) { result = 1; break; }
        // llama_sampler_sample sudah accept token secara internal
        // (mengikuti pola examples/simple-chat llama.cpp).
        llama_token token = llama_sampler_sample(sampler, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, token)) break;

        char piece[256];
        int32_t plen = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
        if (plen > 0 && is_turn_end_piece(piece, plen)) break;
        if (i == 0) emit_progress(env, callback, onProgress, 2, 1, maxTokens);
        if (plen > 0) {
            pending.append(piece, plen);
            emit_utf8(env, callback, onToken, pending);
        }

        llama_batch next = llama_batch_get_one(&token, 1);
        if (llama_decode(g_ctx, next) != 0) { result = g_stop ? 1 : -6; break; }
    }
    if (!pending.empty()) {
        jstring js = env->NewStringUTF(pending.c_str());
        if (js) {
            env->CallVoidMethod(callback, onToken, js);
            env->DeleteLocalRef(js);
        }
        if (env->ExceptionCheck()) env->ExceptionClear();
    }
    llama_sampler_free(sampler);
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_budi_aichat_LocalEngine_nativeSystemInfo(JNIEnv * env, jclass) {
    std::string out;
    for (size_t i = 0; i < ggml_backend_reg_count(); i++) {
        const char * name = ggml_backend_reg_name(ggml_backend_reg_get(i));
        if (name) { if (!out.empty()) out += ","; out += name; }
    }
    const char * info = llama_print_system_info();
    if (info && info[0]) { if (!out.empty()) out += " | "; out += info; }
    return env->NewStringUTF(out.c_str());
}
