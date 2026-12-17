// JNI bridge between the app and whisper.cpp. Everything runs on the phone; nothing is sent anywhere.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <vector>
#include "whisper.h"

#define TAG "FocusWhisper"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

namespace {
struct Engine {
    whisper_context *ctx = nullptr;
    std::atomic<bool> abort{false};
};

bool abort_cb(void *data) { return static_cast<Engine *>(data)->abort.load(); }

std::string str(JNIEnv *env, jstring s) {
    if (s == nullptr) return {};
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

void log_cb(ggml_log_level level, const char *text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN) __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
}
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_app_focusproject_voice_WhisperNative_init(JNIEnv *env, jclass, jstring path, jboolean flashAttn) {
    whisper_log_set(log_cb, nullptr);
    auto params = whisper_context_default_params();
    params.use_gpu = false;
    params.flash_attn = flashAttn;
    std::string p = str(env, path);
    whisper_context *ctx = whisper_init_from_file_with_params(p.c_str(), params);
    if (ctx == nullptr) return 0;
    auto *e = new Engine();
    e->ctx = ctx;
    return reinterpret_cast<jlong>(e);
}

JNIEXPORT void JNICALL
Java_app_focusproject_voice_WhisperNative_free(JNIEnv *, jclass, jlong ptr) {
    auto *e = reinterpret_cast<Engine *>(ptr);
    if (e == nullptr) return;
    whisper_free(e->ctx);
    delete e;
}

JNIEXPORT void JNICALL
Java_app_focusproject_voice_WhisperNative_abort(JNIEnv *, jclass, jlong ptr) {
    auto *e = reinterpret_cast<Engine *>(ptr);
    if (e != nullptr) e->abort.store(true);
}

JNIEXPORT jboolean JNICALL
Java_app_focusproject_voice_WhisperNative_multilingual(JNIEnv *, jclass, jlong ptr) {
    auto *e = reinterpret_cast<Engine *>(ptr);
    return e != nullptr && whisper_is_multilingual(e->ctx);
}

/**
 * Transcribes 16 kHz mono float audio. Returns "<language>\n<text>", or null if it failed or was stopped.
 * beamSize 0 or 1 means greedy decoding.
 */
JNIEXPORT jstring JNICALL
Java_app_focusproject_voice_WhisperNative_transcribe(
        JNIEnv *env, jclass, jlong ptr, jfloatArray audio,
        jint threads, jstring language, jboolean translate, jint beamSize, jint bestOf,
        jfloat temperature, jfloat temperatureInc, jstring prompt, jboolean suppressNonSpeech,
        jfloat noSpeechThreshold, jstring vadModel, jfloat vadThreshold, jint audioCtx) {
    auto *e = reinterpret_cast<Engine *>(ptr);
    if (e == nullptr) return nullptr;
    e->abort.store(false);

    jsize n = env->GetArrayLength(audio);
    std::vector<float> pcm(n);
    env->GetFloatArrayRegion(audio, 0, n, pcm.data());

    std::string lang = str(env, language);
    std::string initial = str(env, prompt);
    std::string vad = str(env, vadModel);

    whisper_full_params p = whisper_full_default_params(beamSize > 1 ? WHISPER_SAMPLING_BEAM_SEARCH : WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads;
    p.translate = translate;
    p.language = lang.empty() ? "auto" : lang.c_str();
    p.detect_language = false;
    p.no_context = true;
    p.no_timestamps = true;
    p.single_segment = false;
    p.print_special = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_timestamps = false;
    p.suppress_nst = suppressNonSpeech;
    p.temperature = temperature;
    p.temperature_inc = temperatureInc;
    p.no_speech_thold = noSpeechThreshold;
    p.greedy.best_of = bestOf > 0 ? bestOf : 1;
    p.beam_search.beam_size = beamSize > 1 ? beamSize : 1;
    p.audio_ctx = audioCtx;
    if (!initial.empty()) p.initial_prompt = initial.c_str();
    if (!vad.empty()) {
        p.vad = true;
        p.vad_model_path = vad.c_str();
        p.vad_params.threshold = vadThreshold;
    }
    p.abort_callback = abort_cb;
    p.abort_callback_user_data = e;

    if (whisper_full(e->ctx, p, pcm.data(), (int) pcm.size()) != 0 || e->abort.load()) return nullptr;

    std::string text;
    int segments = whisper_full_n_segments(e->ctx);
    for (int i = 0; i < segments; ++i) {
        // Whisper invents text for noise ("Thank you.", "you"). Drop a segment it thinks is not
        // speech when it is also unsure of the words, as the reference Whisper does.
        float noSpeech = whisper_full_get_segment_no_speech_prob(e->ctx, i);
        int tokens = whisper_full_n_tokens(e->ctx, i);
        float sumP = 0; int counted = 0;
        for (int t = 0; t < tokens; ++t) {
            if (whisper_full_get_token_id(e->ctx, i, t) >= whisper_token_eot(e->ctx)) continue; // special tokens
            sumP += whisper_full_get_token_p(e->ctx, i, t); ++counted;
        }
        float meanP = counted > 0 ? sumP / counted : 0;
        if (noSpeech > noSpeechThreshold && meanP < 0.5f) continue;
        text += whisper_full_get_segment_text(e->ctx, i);
    }
    const char *detected = whisper_lang_str(whisper_full_lang_id(e->ctx));
    std::string out = std::string(detected ? detected : "") + "\n" + text;
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jstring JNICALL
Java_app_focusproject_voice_WhisperNative_systemInfo(JNIEnv *env, jclass) {
    return env->NewStringUTF(whisper_print_system_info());
}

}
