// tplayer_llm JNI 绑定 —— 契约与 app 侧 LlamaNative.kt 一一对应。
//
// 内核：llama.cpp（ggml-org PR #22836「STQ1_0」分支 + TPlayer 编号补丁：
//       腾讯 Hy-MT 1.25-bit GGUF 落盘类型编号为 42，上游原编号为 42=Q2_0 / 43=STQ1_0，
//       此处互换，42=STQ1_0，使 1.25-bit 模型可正确加载）。
//
// 构建（源码 D:\llama.cpp, NDK 28.2.13676358, arm64-v8a）：
//   1) cmake -S D:\llama.cpp -B D:\llama.cpp\build-android -G Ninja
//        -DCMAKE_TOOLCHAIN_FILE=%NDK%\build\cmake\android.toolchain.cmake
//        -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-24
//        -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=ON
//        -DGGML_VULKAN=ON -DGGML_NATIVE=OFF -DLLAMA_CURL=OFF
//        -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF
//        -DLLAMA_BUILD_TOOLS=OFF -DLLAMA_BUILD_SERVER=OFF -DLLAMA_BUILD_COMMON=OFF
//   2) 本目录 CMakeLists 链接 build-android 产出的 libllama/libggml*，生成 libtplayer_llm.so。
//   3) 产物 .so 覆盖 app/src/main/jniLibs/arm64-v8a/ 下的同名文件。

#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define LOG_TAG "tplayer_llm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct HyCtx {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    const llama_vocab *vocab = nullptr;
    std::atomic<bool> cancel{false};
};

std::once_flag g_backend_once;
bool g_backend_ready = false;

void forward_ggml_log(enum ggml_log_level level, const char *text, void * /*user_data*/) {
    if (text == nullptr) return;
    int prio = level == GGML_LOG_LEVEL_ERROR   ? ANDROID_LOG_ERROR
             : level == GGML_LOG_LEVEL_WARN    ? ANDROID_LOG_WARN
             : level == GGML_LOG_LEVEL_INFO    ? ANDROID_LOG_INFO
                                               : ANDROID_LOG_DEBUG;
    __android_log_print(prio, LOG_TAG, "%s", text);
}

bool ensure_backend() {
    std::call_once(g_backend_once, [] {
        llama_backend_init();
        llama_log_set(forward_ggml_log, nullptr);
        g_backend_ready = true;
    });
    return g_backend_ready;
}

HyCtx *handle_from(jlong raw) {
    if (raw == 0) return nullptr;
    return reinterpret_cast<HyCtx *>(static_cast<intptr_t>(raw));
}

std::string jstring_to_std(JNIEnv *env, jstring s) {
    if (s == nullptr) return {};
    const char *chars = env->GetStringUTFChars(s, nullptr);
    std::string out = chars != nullptr ? chars : "";
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

// 判断是否为腾讯 Hy/Hunyuan 系模型自带的 Jinja 模板（占位符形如 <｜hy_User｜>）。
bool looks_like_hy_template(const char *tmpl) {
    if (tmpl == nullptr) return false;
    return std::strstr(tmpl, "hy_User") != nullptr && std::strstr(tmpl, "hy_begin") != nullptr;
}

// 复刻 Hy 系 tokenizer.chat_template 的语义（与模型自带 Jinja 模板等价）：
//   <｜hy_begin▁of▁sentence｜> [system <｜hy_place▁holder▁no▁3｜>]
//   <｜hy_User｜> user <｜hy_Assistant｜>
std::string build_hy_prompt(const std::string &system, const std::string &user) {
    // 占位符为全角竖线 U+FF5C 与 U+2581 组合，须与模型训练模板逐字节一致
    std::string out = "<｜hy_begin▁of▁sentence｜>";
    if (!system.empty()) {
        out += system + "<｜hy_place▁holder▁no▁3｜>";
    }
    out += "<｜hy_User｜>";
    out += user;
    out += "<｜hy_Assistant｜>";
    return out;
}

std::string build_prompt(const llama_model *model, const std::string &system,
                         const std::string &user) {
    const char *tmpl = llama_model_chat_template(model, nullptr);
    if (looks_like_hy_template(tmpl)) {
        return build_hy_prompt(system, user);
    }
    if (tmpl != nullptr && *tmpl != '\0') {
        // 已知命名模板（chatml/llama3/…），交给 llama_chat_apply_template
        llama_chat_message msgs[2] = {{"system", system.c_str()}, {"user", user.c_str()}};
        std::vector<char> buf(8192);
        int32_t wrote = llama_chat_apply_template(tmpl, msgs, 2, true, buf.data(),
                                                  static_cast<int32_t>(buf.size()));
        if (wrote > 0) return std::string(buf.data(), static_cast<size_t>(wrote));
    }
    // 兜底：纯文本拼接
    if (system.empty()) return user;
    return system + "\n\n" + user;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_viceren_tplayer_domain_translate_LlamaNative_nativeSupportsGpu(JNIEnv * /*env*/,
                                                                       jobject /*thiz*/) {
    if (!ensure_backend()) return JNI_FALSE;
    return llama_supports_gpu_offload() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_viceren_tplayer_domain_translate_LlamaNative_nativeLoad(JNIEnv *env, jobject /*thiz*/,
                                                                jstring jpath, jint threads,
                                                                jint contextSize,
                                                                jboolean flashAttention,
                                                                jint gpuLayers) {
    if (!ensure_backend()) return 0;
    const std::string path = jstring_to_std(env, jpath);
    if (path.empty()) {
        LOGE("load: empty path");
        return 0;
    }

    auto mparams = llama_model_default_params();
    mparams.n_gpu_layers = gpuLayers; // 99 或负数 = 全部卸载到 GPU
    llama_model *model = llama_model_load_from_file(path.c_str(), mparams);
    if (model == nullptr) {
        LOGE("load: llama_model_load_from_file failed: %s", path.c_str());
        return 0;
    }

    auto cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(contextSize);
    cparams.n_batch = cparams.n_ctx;
    cparams.n_ubatch = cparams.n_ctx < 512 ? cparams.n_ctx : 512;
    cparams.n_threads = threads;
    cparams.n_threads_batch = threads;
    cparams.flash_attn_type =
        flashAttention ? LLAMA_FLASH_ATTN_TYPE_ENABLED : LLAMA_FLASH_ATTN_TYPE_DISABLED;

    llama_context *ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        LOGE("load: llama_init_from_model failed");
        llama_model_free(model);
        return 0;
    }

    auto *h = new HyCtx();
    h->model = model;
    h->ctx = ctx;
    h->vocab = llama_model_get_vocab(model);

    char desc[512] = {0};
    llama_model_desc(model, desc, sizeof(desc));
    char arch[128] = {0};
    llama_model_meta_val_str(model, "general.architecture", arch, sizeof(arch));
    LOGI("load ok: arch=%s layers=%d embd=%d ctx=%u | %s", arch, llama_model_n_layer(model),
         llama_model_n_embd(model), llama_n_ctx(ctx), desc);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(h));
}

JNIEXPORT jstring JNICALL
Java_com_viceren_tplayer_domain_translate_LlamaNative_nativeGenerate(
    JNIEnv *env, jobject /*thiz*/, jlong rawHandle, jstring jsystem, jstring juser,
    jint maxTokens, jfloat temperature, jint topK, jfloat topP, jfloat repeatPenalty) {
    HyCtx *h = handle_from(rawHandle);
    if (h == nullptr || h->ctx == nullptr) return env->NewStringUTF("");

    h->cancel.store(false, std::memory_order_relaxed);
    const std::string system = jstring_to_std(env, jsystem);
    const std::string user = jstring_to_std(env, juser);

    const std::string prompt = build_prompt(h->model, system, user);

    std::vector<llama_token> tokens(prompt.size() + 8);
    int32_t n = llama_tokenize(h->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                                tokens.data(), static_cast<int32_t>(tokens.size()),
                                /*add_special=*/true, /*parse_special=*/true);
    if (n < 0) {
        tokens.resize(static_cast<size_t>(-n));
        n = llama_tokenize(h->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                           tokens.data(), static_cast<int32_t>(tokens.size()),
                           /*add_special=*/true, /*parse_special=*/true);
        if (n < 0) {
            LOGE("generate: tokenize failed (%d)", n);
            return env->NewStringUTF("");
        }
    }
    const uint32_t n_ctx = llama_n_ctx(h->ctx);
    if (static_cast<uint32_t>(n) + 8 > n_ctx) {
        LOGE("generate: prompt too long (%d tokens, ctx=%u)", n, n_ctx);
        return env->NewStringUTF("");
    }

    // 每次生成前清空 KV，保证批间无污染
    llama_memory_clear(llama_get_memory(h->ctx), /*data=*/true);

    llama_batch batch = llama_batch_get_one(tokens.data(), n);
    if (llama_decode(h->ctx, batch) != 0) {
        LOGE("generate: prefill decode failed (%d tokens)", n);
        return env->NewStringUTF("");
    }

    auto sparams = llama_sampler_chain_default_params();
    llama_sampler *chain = llama_sampler_chain_init(sparams);
    if (chain == nullptr) return env->NewStringUTF("");
    llama_sampler_chain_add(chain,
        llama_sampler_init_penalties(llama_vocab_n_tokens(h->vocab),
                                    /*penalty_last_n=*/64, repeatPenalty, 0.0f, 0.0f));
    if (topK > 0) {
        llama_sampler_chain_add(chain, llama_sampler_init_top_k(topK));
    }
    if (topP > 0.0f && topP < 1.0f) {
        llama_sampler_chain_add(chain, llama_sampler_init_top_p(topP, 1));
    }
    if (temperature > 0.0f) {
        llama_sampler_chain_add(chain, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(chain, llama_sampler_init_dist(1234u));
    } else {
        llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    }

    std::string out;
    bool cancelled = false;
    for (int32_t i = 0; i < maxTokens; ++i) {
        if (h->cancel.load(std::memory_order_relaxed)) {
            LOGW("generate: cancelled");
            cancelled = true;
            break;
        }
        llama_token id = llama_sampler_sample(chain, h->ctx, -1);
        llama_sampler_accept(chain, id);
        if (llama_vocab_is_eog(h->vocab, id)) break;
        char piece[256];
        int32_t pn = llama_token_to_piece(h->vocab, id, piece, sizeof(piece), /*lstrip=*/0,
                                          /*special=*/false);
        if (pn > 0) out.append(piece, static_cast<size_t>(pn));
        llama_batch next = llama_batch_get_one(&id, 1);
        if (llama_decode(h->ctx, next) != 0) {
            LOGE("generate: decode failed at step %d", i);
            break;
        }
    }
    llama_sampler_free(chain);
    // 取消时返回空串：调用方据此回退原文并暴露失败，而不是输出半截译文造成错位
    if (cancelled) return env->NewStringUTF("");
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_viceren_tplayer_domain_translate_LlamaNative_nativeCancel(JNIEnv * /*env*/,
                                                                  jobject /*thiz*/,
                                                                  jlong rawHandle) {
    HyCtx *h = handle_from(rawHandle);
    if (h != nullptr) h->cancel.store(true, std::memory_order_relaxed);
}

JNIEXPORT jint JNICALL
Java_com_viceren_tplayer_domain_translate_LlamaNative_nativeContextSize(JNIEnv * /*env*/,
                                                                       jobject /*thiz*/,
                                                                       jlong rawHandle) {
    HyCtx *h = handle_from(rawHandle);
    if (h == nullptr || h->ctx == nullptr) return 0;
    return static_cast<jint>(llama_n_ctx(h->ctx));
}

JNIEXPORT jstring JNICALL
Java_com_viceren_tplayer_domain_translate_LlamaNative_nativeModelInfo(JNIEnv *env,
                                                                    jobject /*thiz*/,
                                                                    jlong rawHandle) {
    HyCtx *h = handle_from(rawHandle);
    if (h == nullptr || h->model == nullptr) return env->NewStringUTF("");
    char desc[512] = {0};
    llama_model_desc(h->model, desc, sizeof(desc));
    char arch[128] = {0};
    llama_model_meta_val_str(h->model, "general.architecture", arch, sizeof(arch));
    char info[768] = {0};
    std::snprintf(info, sizeof(info),
                  "llama.cpp(pr#22836+STQ1_0=42) arch=%s layers=%d embd=%d ctx=%u | %s", arch,
                  llama_model_n_layer(h->model), llama_model_n_embd(h->model),
                  llama_n_ctx(h->ctx), desc);
    return env->NewStringUTF(info);
}

JNIEXPORT void JNICALL
Java_com_viceren_tplayer_domain_translate_LlamaNative_nativeFree(JNIEnv * /*env*/,
                                                                jobject /*thiz*/,
                                                                jlong rawHandle) {
    HyCtx *h = handle_from(rawHandle);
    if (h == nullptr) return;
    if (h->ctx != nullptr) llama_free(h->ctx);
    if (h->model != nullptr) llama_model_free(h->model);
    delete h;
}

} // extern "C"