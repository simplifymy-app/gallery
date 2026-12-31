#include <jni.h>
#include <android/bitmap.h>
#include <android/native_window_jni.h>
#include <string.h>
#include <libavcodec/avcodec.h>
#include <libavutil/intreadwrite.h>
#include <libavutil/pixdesc.h>

#define FUNC(type, name, ...) \
    JNIEXPORT type JNICALL Java_app_simplifymy_gallery_core_codec_FfmpegNative_##name(JNIEnv *env, jclass clazz, ##__VA_ARGS__)

static const int YV12 = 0x32315659;

typedef struct {
    AVCodecContext *codec;
    AVPacket *packet;
    AVFrame *frame;
    uint8_t *input;
    unsigned int input_size;
} Decoder;

static void release(Decoder *d) {
    if (!d) return;
    avcodec_free_context(&d->codec);
    av_packet_free(&d->packet);
    av_frame_free(&d->frame);
    av_free(d->input);
    av_free(d);
}

FUNC(jboolean, hasDecoder, jstring jname) {
    const char *name = (*env)->GetStringUTFChars(env, jname, NULL);
    const AVCodec *codec = avcodec_find_decoder_by_name(name);
    (*env)->ReleaseStringUTFChars(env, jname, name);
    return codec != NULL;
}

FUNC(jlong, open, jstring jname, jbyteArray jextradata, jint width, jint height, jint threads) {
    const char *name = (*env)->GetStringUTFChars(env, jname, NULL);
    const AVCodec *codec = avcodec_find_decoder_by_name(name);
    (*env)->ReleaseStringUTFChars(env, jname, name);
    if (!codec) return 0;

    Decoder *d = av_mallocz(sizeof(Decoder));
    if (!d) return 0;
    d->codec = avcodec_alloc_context3(codec);
    d->packet = av_packet_alloc();
    d->frame = av_frame_alloc();
    if (!d->codec || !d->packet || !d->frame) goto fail;

    if (jextradata) {
        jsize size = (*env)->GetArrayLength(env, jextradata);
        d->codec->extradata = av_mallocz(size + AV_INPUT_BUFFER_PADDING_SIZE);
        if (!d->codec->extradata) goto fail;
        (*env)->GetByteArrayRegion(env, jextradata, 0, size, (jbyte *) d->codec->extradata);
        d->codec->extradata_size = size;
    }
    d->codec->width = width;
    d->codec->height = height;
    d->codec->pkt_timebase = (AVRational) {1, 1000000};
    d->codec->thread_count = threads;
    d->codec->thread_type = FF_THREAD_FRAME | FF_THREAD_SLICE;
    if (avcodec_open2(d->codec, codec, NULL) < 0) goto fail;
    return (jlong) (intptr_t) d;

fail:
    release(d);
    return 0;
}

FUNC(void, close, jlong handle) {
    release((Decoder *) (intptr_t) handle);
}

FUNC(void, flush, jlong handle) {
    avcodec_flush_buffers(((Decoder *) (intptr_t) handle)->codec);
}

FUNC(jint, decode, jlong handle, jobject jdata, jint size, jlong time_us) {
    Decoder *d = (Decoder *) (intptr_t) handle;
    const uint8_t *data = (*env)->GetDirectBufferAddress(env, jdata);
    if (!data) return AVERROR(EINVAL);
    av_fast_padded_malloc(&d->input, &d->input_size, size);
    if (!d->input) return AVERROR(ENOMEM);
    memcpy(d->input, data, size);
    d->packet->data = d->input;
    d->packet->size = size;
    d->packet->pts = time_us;
    d->packet->dts = time_us;

    int ret = avcodec_send_packet(d->codec, d->packet);
    if (ret == AVERROR(EAGAIN)) {
        ret = avcodec_receive_frame(d->codec, d->frame);
        if (ret < 0) return ret;
        avcodec_send_packet(d->codec, d->packet);
        return 1;
    }
    if (ret < 0 && ret != AVERROR_INVALIDDATA) return ret;

    ret = avcodec_receive_frame(d->codec, d->frame);
    if (ret == AVERROR(EAGAIN)) return 0;
    return ret < 0 ? ret : 1;
}

FUNC(jboolean, drain, jlong handle) {
    Decoder *d = (Decoder *) (intptr_t) handle;
    avcodec_send_packet(d->codec, NULL);
    return avcodec_receive_frame(d->codec, d->frame) == 0;
}

FUNC(jint, sampleCount, jlong handle) {
    return ((Decoder *) (intptr_t) handle)->frame->nb_samples;
}

FUNC(jint, sampleRate, jlong handle) {
    return ((Decoder *) (intptr_t) handle)->frame->sample_rate;
}

FUNC(jint, channelCount, jlong handle) {
    return ((Decoder *) (intptr_t) handle)->frame->ch_layout.nb_channels;
}

FUNC(jboolean, copySamples, jlong handle, jobject jdst) {
    const AVFrame *f = ((Decoder *) (intptr_t) handle)->frame;
    int16_t *dst = (*env)->GetDirectBufferAddress(env, jdst);
    int channels = f->ch_layout.nb_channels;
    jlong needed = (jlong) f->nb_samples * channels * sizeof(int16_t);
    if (!dst || f->format != AV_SAMPLE_FMT_S16P || (*env)->GetDirectBufferCapacity(env, jdst) < needed) return JNI_FALSE;
    for (int channel = 0; channel < channels; channel++) {
        const int16_t *src = (const int16_t *) f->extended_data[channel];
        for (int i = 0; i < f->nb_samples; i++) dst[i * channels + channel] = src[i];
    }
    return JNI_TRUE;
}

FUNC(jint, frameWidth, jlong handle) {
    return ((Decoder *) (intptr_t) handle)->frame->width;
}

FUNC(jint, frameHeight, jlong handle) {
    return ((Decoder *) (intptr_t) handle)->frame->height;
}

FUNC(jlong, frameTimeUs, jlong handle) {
    return ((Decoder *) (intptr_t) handle)->frame->best_effort_timestamp;
}

static const AVPixFmtDescriptor *readable(const AVFrame *frame) {
    const AVPixFmtDescriptor *desc = av_pix_fmt_desc_get(frame->format);
    if (!desc) return NULL;
    uint64_t rejected = AV_PIX_FMT_FLAG_BE | AV_PIX_FMT_FLAG_PAL | AV_PIX_FMT_FLAG_BITSTREAM |
                        AV_PIX_FMT_FLAG_HWACCEL | AV_PIX_FMT_FLAG_RGB;
    return desc->flags & rejected ? NULL : desc;
}

static inline int component(const AVFrame *f, const AVComponentDescriptor *c, int x, int y) {
    const uint8_t *p = f->data[c->plane] + y * f->linesize[c->plane] + x * c->step + c->offset;
    if (c->depth <= 8) return p[0] >> c->shift;
    return (AV_RL16(p) >> c->shift) >> (c->depth - 8);
}

static inline int chroma(const AVFrame *f, const AVPixFmtDescriptor *desc, int index, int x, int y) {
    if (desc->nb_components < 3) return 128;
    return component(f, &desc->comp[index], x >> desc->log2_chroma_w, y >> desc->log2_chroma_h);
}

FUNC(jboolean, copyFrame, jlong handle, jobject jdst, jint y_stride, jint uv_stride) {
    const AVFrame *f = ((Decoder *) (intptr_t) handle)->frame;
    const AVPixFmtDescriptor *desc = readable(f);
    uint8_t *dst = (*env)->GetDirectBufferAddress(env, jdst);
    if (!desc || !dst) return JNI_FALSE;

    int full = f->color_range == AVCOL_RANGE_JPEG;
    uint8_t luma[256], chroma_lut[256];
    for (int i = 0; i < 256; i++) {
        luma[i] = full ? 16 + i * 219 / 255 : i;
        chroma_lut[i] = full ? 128 + (i - 128) * 224 / 255 : i;
    }

    const AVComponentDescriptor *y_comp = &desc->comp[0];
    for (int y = 0; y < f->height; y++) {
        uint8_t *row = dst + y * y_stride;
        if (!full && y_comp->depth == 8 && y_comp->step == 1) {
            memcpy(row, f->data[y_comp->plane] + y * f->linesize[y_comp->plane] + y_comp->offset, f->width);
            continue;
        }
        for (int x = 0; x < f->width; x++) row[x] = luma[component(f, y_comp, x, y)];
    }

    int uv_width = (f->width + 1) / 2;
    int uv_height = (f->height + 1) / 2;
    uint8_t *u_plane = dst + y_stride * f->height;
    uint8_t *v_plane = u_plane + uv_stride * uv_height;
    for (int y = 0; y < uv_height; y++) {
        for (int x = 0; x < uv_width; x++) {
            u_plane[y * uv_stride + x] = chroma_lut[chroma(f, desc, 1, x * 2, y * 2)];
            v_plane[y * uv_stride + x] = chroma_lut[chroma(f, desc, 2, x * 2, y * 2)];
        }
    }
    return JNI_TRUE;
}

FUNC(jboolean, render, jobject jsurface, jobject jsrc, jint width, jint height, jint y_stride, jint uv_stride) {
    const uint8_t *src = (*env)->GetDirectBufferAddress(env, jsrc);
    ANativeWindow *window = ANativeWindow_fromSurface(env, jsurface);
    if (!src || !window) {
        if (window) ANativeWindow_release(window);
        return JNI_FALSE;
    }
    ANativeWindow_setBuffersGeometry(window, width, height, YV12);
    ANativeWindow_Buffer buffer;
    if (ANativeWindow_lock(window, &buffer, NULL) != 0 || !buffer.bits) {
        ANativeWindow_release(window);
        return JNI_FALSE;
    }

    uint8_t *bits = buffer.bits;
    int rows = height < buffer.height ? height : buffer.height;
    int cols = width < buffer.width ? width : buffer.width;
    for (int y = 0; y < rows; y++) memcpy(bits + y * buffer.stride, src + y * y_stride, cols);

    int dst_uv_stride = (buffer.stride / 2 + 15) & ~15;
    int dst_uv_height = (buffer.height + 1) / 2;
    int uv_rows = (rows + 1) / 2;
    int uv_cols = (cols + 1) / 2;
    const uint8_t *src_u = src + y_stride * height;
    const uint8_t *src_v = src_u + uv_stride * ((height + 1) / 2);
    uint8_t *dst_v = bits + buffer.stride * buffer.height;
    uint8_t *dst_u = dst_v + dst_uv_stride * dst_uv_height;
    for (int y = 0; y < uv_rows; y++) {
        memcpy(dst_u + y * dst_uv_stride, src_u + y * uv_stride, uv_cols);
        memcpy(dst_v + y * dst_uv_stride, src_v + y * uv_stride, uv_cols);
    }

    ANativeWindow_unlockAndPost(window);
    ANativeWindow_release(window);
    return JNI_TRUE;
}

FUNC(jboolean, setSurfaceSize, jobject jsurface, jint width, jint height) {
    ANativeWindow *window = ANativeWindow_fromSurface(env, jsurface);
    if (!window) return JNI_FALSE;
    int result = ANativeWindow_setBuffersGeometry(window, width, height, WINDOW_FORMAT_RGBA_8888);
    ANativeWindow_release(window);
    return result == 0;
}

static inline uint8_t clamp(int value) {
    return value < 0 ? 0 : value > 255 ? 255 : value;
}

static void to_rgba(const AVFrame *f, const AVPixFmtDescriptor *desc, uint8_t *pixels, uint32_t width, uint32_t height, uint32_t stride) {
    int full = f->color_range == AVCOL_RANGE_JPEG;
    for (uint32_t y = 0; y < height; y++) {
        uint32_t *row = (uint32_t *) (pixels + y * stride);
        int sy = (int) ((uint64_t) y * f->height / height);
        for (uint32_t x = 0; x < width; x++) {
            int sx = (int) ((uint64_t) x * f->width / width);
            int c = component(f, &desc->comp[0], sx, sy) - (full ? 0 : 16);
            int d = chroma(f, desc, 1, sx, sy) - 128;
            int e = chroma(f, desc, 2, sx, sy) - 128;
            int scale = full ? 256 : 298;
            int r = (scale * c + (full ? 359 : 409) * e + 128) >> 8;
            int g = (scale * c - (full ? 88 : 100) * d - (full ? 183 : 208) * e + 128) >> 8;
            int b = (scale * c + (full ? 454 : 516) * d + 128) >> 8;
            row[x] = 0xFF000000u | clamp(b) << 16 | clamp(g) << 8 | clamp(r);
        }
    }
}

FUNC(jboolean, toBitmap, jlong handle, jobject jbitmap) {
    const AVFrame *f = ((Decoder *) (intptr_t) handle)->frame;
    const AVPixFmtDescriptor *desc = readable(f);
    AndroidBitmapInfo info;
    void *pixels;
    if (!desc || AndroidBitmap_getInfo(env, jbitmap, &info) != 0 || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        return JNI_FALSE;
    }
    if (AndroidBitmap_lockPixels(env, jbitmap, &pixels) != 0) return JNI_FALSE;
    to_rgba(f, desc, pixels, info.width, info.height, info.stride);
    AndroidBitmap_unlockPixels(env, jbitmap);
    return JNI_TRUE;
}

FUNC(jboolean, toRgba, jlong handle, jobject jdst, jint width, jint height, jint stride) {
    const AVFrame *f = ((Decoder *) (intptr_t) handle)->frame;
    const AVPixFmtDescriptor *desc = readable(f);
    uint8_t *dst = (*env)->GetDirectBufferAddress(env, jdst);
    if (!desc || !dst || (*env)->GetDirectBufferCapacity(env, jdst) < (jlong) stride * (height - 1) + (jlong) width * 4) {
        return JNI_FALSE;
    }
    to_rgba(f, desc, dst, width, height, stride);
    return JNI_TRUE;
}
