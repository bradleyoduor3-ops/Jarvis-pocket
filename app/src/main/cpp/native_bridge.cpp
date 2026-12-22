#include <jni.h>
#include "llama.h"
#include <algorithm>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

namespace {
llama_model * model = nullptr;
llama_context * context = nullptr;
std::mutex inference_mutex;

void batch_set(llama_batch_ext * batch, const llama_token * tokens, int count, llama_pos start) {
    llama_batch_ext_clear(batch);
    for (int i = 0; i < count; ++i) {
        const int index = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos position = start + i;
        llama_batch_ext_set_pos(batch, index, &position);
    }
    if (count > 0) llama_batch_ext_set_output_logits(batch, count - 1, true);
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_jarvispocket_model_NativeLlama_loadModel(JNIEnv *env, jobject, jstring path) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    const char *utf = env->GetStringUTFChars(path, nullptr);
    if (utf == nullptr) return JNI_FALSE;
    if (context != nullptr) llama_free(context);
    if (model != nullptr) llama_model_free(model);
    llama_backend_init();
    auto model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    model = llama_model_load_from_file(utf, model_params);
    env->ReleaseStringUTFChars(path, utf);
    if (model == nullptr) return JNI_FALSE;
    auto context_params = llama_context_default_params();
    context_params.n_ctx = 1024;
    context_params.n_batch = 1024;
    context_params.n_threads = 4;
    context_params.n_threads_batch = 4;
    context = llama_init_from_model(model, context_params);
    if (context == nullptr) {
        llama_model_free(model);
        model = nullptr;
        return JNI_FALSE;
    }
    return JNI_TRUE;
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
    if (tokens.size() > 900) tokens.erase(tokens.begin(), tokens.end() - 900);
    llama_memory_clear(llama_get_memory(context), true);
    auto * batch = llama_batch_ext_init(context);
    batch_set(batch, tokens.data(), static_cast<int>(tokens.size()), 0);
    auto * sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(42));
    const jclass callback_class = env->GetObjectClass(callback);
    const jmethodID on_token = env->GetMethodID(callback_class, "onToken", "(Ljava/lang/String;)V");
    std::string answer;
    int count = static_cast<int>(tokens.size());
    for (int position = count; position < 1024 && answer.size() < 1500; ++position) {
        if (llama_process(context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) break;
        const llama_token next = llama_sampler_sample(sampler, context, -1);
        if (llama_vocab_is_eog(vocab, next)) break;
        char piece[256];
        const int piece_size = llama_token_to_piece(vocab, next, piece, sizeof(piece), 0, true);
        if (piece_size <= 0) break;
        std::string fragment(piece, piece_size);
        answer += fragment;
        if (on_token != nullptr) {
            jstring token_text = env->NewStringUTF(fragment.c_str());
            env->CallVoidMethod(callback, on_token, token_text);
            env->DeleteLocalRef(token_text);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                break;
            }
        }
        batch_set(batch, &next, 1, position);
        count = position + 1;
    }
    llama_sampler_free(sampler);
    llama_batch_ext_free(batch);
    return env->NewStringUTF(answer.empty() ? "I'm afraid the local model couldn't answer just now, Sir." : answer.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_jarvispocket_model_NativeLlama_unload(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    if (context != nullptr) llama_free(context);
    if (model != nullptr) llama_model_free(model);
    context = nullptr;
    model = nullptr;
}
