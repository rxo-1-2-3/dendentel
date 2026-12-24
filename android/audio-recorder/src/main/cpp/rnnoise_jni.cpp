// RNNoise（人の声と雑音を見分けて雑音を減らす）を Kotlin から使うための橋渡し。
//
// RNNoise は 48kHz・モノラル・1 フレーム 480 サンプルで動く。値は float だが、
// 範囲は -1〜1 ではなく **16bit の範囲（-32768〜32767）** で渡す決まり。
// ここでは short 配列をそのまま受け取り、内部で float に移して処理し、short に戻す。

#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <vector>

extern "C" {
#include "rnnoise/include/rnnoise.h"
}

#define LOG_TAG "RnnoiseJni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

/** 1 つの録音につき 1 つ作る処理器。 */
struct Denoiser {
    DenoiseState *state = nullptr;
    int frameSize = 0;
    /** 480 の区切りに満たない分を次回に持ち越すための置き場。 */
    std::vector<float> pending;
    /** 直近のフレームの「声らしさ」（0〜1）。 */
    float lastVoice = 0.0f;
};

inline short clampToShort(float v) {
    if (v > 32767.0f) return 32767;
    if (v < -32768.0f) return -32768;
    return static_cast<short>(v);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_dendentel_audiorec_RnnoiseProcessor_nativeCreate(JNIEnv *, jobject) {
    auto *d = new (std::nothrow) Denoiser();
    if (d == nullptr) return 0;
    d->state = rnnoise_create(nullptr);
    if (d->state == nullptr) {
        LOGE("rnnoise_create が失敗しました");
        delete d;
        return 0;
    }
    d->frameSize = rnnoise_get_frame_size();
    d->pending.reserve(static_cast<size_t>(d->frameSize) * 2);
    return reinterpret_cast<jlong>(d);
}

JNIEXPORT jint JNICALL
Java_com_dendentel_audiorec_RnnoiseProcessor_nativeFrameSize(JNIEnv *, jobject, jlong handle) {
    auto *d = reinterpret_cast<Denoiser *>(handle);
    return d == nullptr ? 0 : d->frameSize;
}

/**
 * 入力の short 配列を雑音抑制して、同じ配列に書き戻す。
 * 480 の倍数に満たない端数は次の呼び出しに持ち越すため、**戻り値は実際に処理できたサンプル数**。
 * 呼び出し側は戻り値の分だけを使う。
 */
JNIEXPORT jint JNICALL
Java_com_dendentel_audiorec_RnnoiseProcessor_nativeProcess(
        JNIEnv *env, jobject, jlong handle, jshortArray data, jint length) {
    auto *d = reinterpret_cast<Denoiser *>(handle);
    if (d == nullptr || d->state == nullptr || length <= 0) return 0;

    jshort *samples = env->GetShortArrayElements(data, nullptr);
    if (samples == nullptr) return 0;

    const int frame = d->frameSize;
    // 持ち越し分 ＋ 今回分
    d->pending.reserve(d->pending.size() + static_cast<size_t>(length));
    for (int i = 0; i < length; i++) {
        d->pending.push_back(static_cast<float>(samples[i]));
    }

    const size_t frames = d->pending.size() / static_cast<size_t>(frame);
    size_t written = 0;
    std::vector<float> work(static_cast<size_t>(frame));
    for (size_t f = 0; f < frames; f++) {
        float *in = d->pending.data() + f * static_cast<size_t>(frame);
        d->lastVoice = rnnoise_process_frame(d->state, work.data(), in);
        for (int i = 0; i < frame; i++) {
            samples[written + static_cast<size_t>(i)] = clampToShort(work[static_cast<size_t>(i)]);
        }
        written += static_cast<size_t>(frame);
    }
    // 使い切らなかった端数を前に詰める
    const size_t used = frames * static_cast<size_t>(frame);
    if (used > 0) d->pending.erase(d->pending.begin(), d->pending.begin() + static_cast<long>(used));

    env->ReleaseShortArrayElements(data, samples, 0);
    return static_cast<jint>(written);
}

JNIEXPORT jfloat JNICALL
Java_com_dendentel_audiorec_RnnoiseProcessor_nativeLastVoiceProbability(JNIEnv *, jobject, jlong handle) {
    auto *d = reinterpret_cast<Denoiser *>(handle);
    return d == nullptr ? 0.0f : d->lastVoice;
}

JNIEXPORT void JNICALL
Java_com_dendentel_audiorec_RnnoiseProcessor_nativeDestroy(JNIEnv *, jobject, jlong handle) {
    auto *d = reinterpret_cast<Denoiser *>(handle);
    if (d == nullptr) return;
    if (d->state != nullptr) rnnoise_destroy(d->state);
    delete d;
}

} // extern "C"
