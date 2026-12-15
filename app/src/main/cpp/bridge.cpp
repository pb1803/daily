#include <jni.h>
#include <whisper.h>
#include <string>
#include <vector>
#include <memory>
#include <algorithm>

static jbyteArray fail(JNIEnv* env, const char* msg) {
    auto cls = env->FindClass("java/lang/IllegalStateException");
    if (cls) env->ThrowNew(cls, msg);
    return nullptr;
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_daymind_privateapp_WhisperNative_transcribeNative(JNIEnv* env, jobject, jstring path, jshortArray pcm, jstring language) {
    if (!path || !pcm || !language) return fail(env, "Missing speech input");
    const auto size = env->GetArrayLength(pcm);
    if (size < 1600 || size > 16000*120) return fail(env, "Record between 0.1 and 120 seconds");
    const char* p = env->GetStringUTFChars(path, nullptr);
    if (!p) return nullptr;
    std::string model(p); env->ReleaseStringUTFChars(path,p);
    const char* l = env->GetStringUTFChars(language,nullptr);
    if (!l) return nullptr;
    std::string lang(l); env->ReleaseStringUTFChars(language,l);
    std::vector<jshort> samples(size);
    env->GetShortArrayRegion(pcm,0,size,samples.data());
    if (env->ExceptionCheck()) return nullptr;
    std::vector<float> audio(size);
    for (int i=0;i<size;i++) audio[i]=samples[i]/32768.0f;
    auto cp=whisper_context_default_params(); cp.use_gpu=false;
    std::unique_ptr<whisper_context, decltype(&whisper_free)> ctx(whisper_init_from_file_with_params(model.c_str(),cp),whisper_free);
    if (!ctx) return fail(env,"Whisper could not load the selected model");
    auto params=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads=4; params.language=lang.c_str(); params.translate=false;
    params.print_progress=false; params.print_realtime=false; params.print_timestamps=false; params.print_special=false;
    params.no_context=true;
    if (whisper_full(ctx.get(),params,audio.data(),size)!=0) return fail(env,"Offline transcription failed");
    std::string text;
    for(int i=0;i<whisper_full_n_segments(ctx.get());i++) text+=whisper_full_get_segment_text(ctx.get(),i);
    // Use bytes rather than JNI modified UTF-8 to preserve Devanagari and other Unicode.
    auto result=env->NewByteArray(static_cast<jsize>(text.size()));
    if (result) env->SetByteArrayRegion(result,0,static_cast<jsize>(text.size()),reinterpret_cast<const jbyte*>(text.data()));
    return result;
}
