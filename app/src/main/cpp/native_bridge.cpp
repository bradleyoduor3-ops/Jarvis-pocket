#include <jni.h>
#include "llama.h"
#include <algorithm>
#include <atomic>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

namespace {
llama_model * model = nullptr;
llama_context * context = nullptr;
std::mutex inference_mutex;
std::atomic<bool> generation_cancelled{false};
bool backend_initialized = false;
constexpr int kContextSize = 1024;
constexpr int kBatchSize = 128;

void batch_set(llama_batch_ext * batch, const llama_token * tokens, int count, llama_pos start) {
    llama_batch_ext_clear(batch);
    for (int i = 0; i < count; ++i) {
        const int index = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos position = start + i;
        llama_batch_ext_set_pos(batch, index, &position);
    }
    if (count > 0) llama_batch_ext_set_output_logits(batch, count - 1, true);
}

jstring to_java_string(JNIEnv *env, const std::string &text) {
    std::vector<jchar> utf16;
    for (size_t i = 0; i < text.size();) {
        const auto first = static_cast<unsigned char>(text[i]);
        uint32_t codepoint = 0xFFFD;
        size_t length = 1;
        if (first < 0x80) {
            codepoint = first;
        } else if ((first & 0xE0) == 0xC0 && i + 1 < text.size()) {
            codepoint = ((first & 0x1F) << 6) | (static_cast<unsigned char>(text[i + 1]) & 0x3F);
            length = 2;
        } else if ((first & 0xF0) == 0xE0 && i + 2 < text.size()) {
            codepoint = ((first & 0x0F) << 12)
                    | ((static_cast<unsigned char>(text[i + 1]) & 0x3F) << 6)
                    | (static_cast<unsigned char>(text[i + 2]) & 0x3F);
            length = 3;
        } else if ((first & 0xF8) == 0xF0 && i + 3 < text.size()) {
            codepoint = ((first & 0x07) << 18)
                    | ((static_cast<unsigned char>(text[i + 1]) & 0x3F) << 12)
                    | ((static_cast<unsigned char>(text[i + 2]) & 0x3F) << 6)
                    | (static_cast<unsigned char>(text[i + 3]) & 0x3F);
            length = 4;
        }
        i += length;
        if (codepoint <= 0xFFFF) {
            utf16.push_back(static_cast<jchar>(codepoint));
        } else {
            codepoint -= 0x10000;
            utf16.push_back(static_cast<jchar>(0xD800 + (codepoint >> 10)));
            utf16.push_back(static_cast<jchar>(0xDC00 + (codepoint & 0x3FF)));
        }
    }
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

size_t complete_utf8_prefix(const std::string &text) {
    size_t i = 0;
    while (i < text.size()) {
        const auto first = static_cast<unsigned char>(text[i]);
        const size_t length = first < 0x80 ? 1 : (first & 0xE0) == 0xC0 ? 2
                : (first & 0xF0) == 0xE0 ? 3 : (first & 0xF8) == 0xF0 ? 4 : 1;
        if (i + length > text.size()) break;
        i += length;
    }
    return i;
}
}

extern "C" JNIEXPORT void JNICALL
Java_com_jarvispocket_model_NativeLlama_beginGeneration(JNIEnv *, jobject) {
    generation_cancelled.store(false);
}

extern "C" JNIEXPORT void JNICALL
Java_com_jarvispocket_model_NativeLlama_cancelGeneration(JNIEnv *, jobject) {
    generation_cancelled.store(true);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_jarvispocket_model_NativeLlama_loadModel(JNIEnv *env, jobject, jstring path) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    const char *utf = env->GetStringUTFChars(path, nullptr);
    if (utf == nullptr) return to_java_string(env, "Could not read the selected model path.");
    if (context != nullptr) llama_free(context);
    if (model != nullptr) llama_model_free(model);
    context = nullptr;
    model = nullptr;
    if (!backend_initialized) {
        llama_backend_init();
        backend_initialized = true;
    }
    auto model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    model = llama_model_load_from_file(utf, model_params);
    env->ReleaseStringUTFChars(path, utf);
    if (model == nullptr) {
        return to_java_string(env,
            "llama.cpp could not open this GGUF. The file may be incomplete, incompatible, or too large for available memory.");
    }
    auto context_params = llama_context_default_params();
    context_params.n_ctx = kContextSize;
    context_params.n_batch = kBatchSize;
    context_params.n_ubatch = kBatchSize;
    context_params.n_threads = 4;
    context_params.n_threads_batch = 4;
    context = llama_init_from_model(model, context_params);
    if (context == nullptr) {
        llama_model_free(model);
        model = nullptr;
        return to_java_string(env,
            "The weights opened, but Android could not allocate a 1,024-token context. Close other apps and retry.");
    }
    return to_java_string(env, "OK");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_jarvispocket_model_NativeLlama_generate(JNIEnv *env, jobject, jstring prompt, jobject callback) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    if (context == nullptr || model == nullptr) {
        return env->NewStringUTF("Please choose a valid local language model in Settings first, Sir.");
    }
    const char * prompt_chars = env->GetStringUTFChars(prompt, nullptr);
    if (prompt_chars == nullptr) return env->NewStringUTF("I couldn't read that request, Sir.");
    const auto * vocab = llama_model_get_vocab(model);
    const int token_count = -llama_tokenize(vocab, prompt_chars, static_cast<int32_t>(strlen(prompt_chars)),
                                             nullptr, 0, true, true);
    if (token_count <= 0) {
        env->ReleaseStringUTFChars(prompt, prompt_chars);
        return env->NewStringUTF("I couldn't prepare that request for the local model, Sir.");
    }
    std::vector<llama_token> tokens(token_count);
    const int parsed = llama_tokenize(vocab, prompt_chars, static_cast<int32_t>(strlen(prompt_chars)),
                                      tokens.data(), token_count, true, true);
    env->ReleaseStringUTFChars(prompt, prompt_chars);
    if (parsed < 0) return env->NewStringUTF("That request is too long for the local model, Sir.");
    if (tokens.size() > 900) {
        return env->NewStringUTF("That message is too long for the 1,024-token context, Sir.");
    }
    llama_memory_clear(llama_get_memory(context), true);
    auto * batch = llama_batch_ext_init(context);
    if (batch == nullptr) return env->NewStringUTF("llama.cpp could not allocate a prompt batch, Sir.");
    for (size_t offset = 0; offset < tokens.size(); offset += kBatchSize) {
        const int chunk_size = static_cast<int>(
            std::min(static_cast<size_t>(kBatchSize), tokens.size() - offset));
        batch_set(batch, tokens.data() + offset, chunk_size, static_cast<llama_pos>(offset));
        if (llama_process(context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            llama_batch_ext_free(batch);
            return env->NewStringUTF("llama.cpp failed while processing the prompt. Please retry, Sir.");
        }
    }
    auto * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (sampler == nullptr) {
        llama_batch_ext_free(batch);
        return env->NewStringUTF("llama.cpp could not allocate a text sampler, Sir.");
    }
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(42));
    const jclass callback_class = env->GetObjectClass(callback);
    const jmethodID on_token = env->GetMethodID(callback_class, "onToken", "(Ljava/lang/String;)V");
    std::string answer;
    std::string pending_utf8;
    for (int position = static_cast<int>(tokens.size());
         position < kContextSize && answer.size() < 1'000; ++position) {
        if (generation_cancelled.load()) break;
        const llama_token next = llama_sampler_sample(sampler, context, -1);
        if (generation_cancelled.load()) break;
        if (llama_vocab_is_eog(vocab, next)) break;
        char piece[256];
        const int piece_size = llama_token_to_piece(vocab, next, piece, sizeof(piece), 0, true);
        if (piece_size <= 0) {
            answer = "llama.cpp could not decode a generated token.";
            break;
        }
        std::string fragment(piece, piece_size);
        answer += fragment;
        pending_utf8 += fragment;
        const size_t ready = complete_utf8_prefix(pending_utf8);
        if (ready > 0 && on_token != nullptr) {
            if (generation_cancelled.load()) break;
            const std::string ready_text = pending_utf8.substr(0, ready);
            pending_utf8.erase(0, ready);
            jstring token_text = to_java_string(env, ready_text);
            env->CallVoidMethod(callback, on_token, token_text);
            env->DeleteLocalRef(token_text);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                break;
            }
        }
        if (generation_cancelled.load()) break;
        batch_set(batch, &next, 1, position);
        if (llama_process(context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            answer = answer.empty()
                ? "llama.cpp failed while generating a reply."
                : answer + "\n[Generation stopped after a native decoding error.]";
            break;
        }
    }
    llama_sampler_free(sampler);
    llama_batch_ext_free(batch);
    if (!pending_utf8.empty() && on_token != nullptr) {
        jstring final_text = to_java_string(env, pending_utf8);
        env->CallVoidMethod(callback, on_token, final_text);
        env->DeleteLocalRef(final_text);
    }
    return to_java_string(env, answer.empty()
        ? "I'm afraid the local model couldn't answer just now, Sir."
        : answer);
}

extern "C" JNIEXPORT void JNICALL
Java_com_jarvispocket_model_NativeLlama_unload(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    if (context != nullptr) llama_free(context);
    if (model != nullptr) llama_model_free(model);
    context = nullptr;
    model = nullptr;
}
