#pragma once
#ifdef __ANDROID__
#include <cassert>
#include <media/NdkImageReader.h>
#include <unistd.h>

struct Output {
    AImageReader *reader = nullptr;
    ANativeWindow *window = nullptr;
    Output() {
        assert(AImageReader_new(640, 360, AIMAGE_FORMAT_RGBA_8888, 3, &reader) == AMEDIA_OK);
        assert(AImageReader_getWindow(reader, &window) == AMEDIA_OK);
    }
    ~Output() { AImageReader_delete(reader); }
    unsigned pixel(int x = 0, int y = 0) {
        AImage *im = nullptr;
        for (int i = 0; i < 100 && !im; ++i) {
            AImageReader_acquireLatestImage(reader, &im);
            if (!im)
                usleep(5000);
        }
        assert(im);
        uint8_t *p = nullptr;
        int n = 0;
        assert(AImage_getPlaneData(im, 0, &p, &n) == AMEDIA_OK && n >= 4);
        int stride = 0;
        assert(AImage_getPlaneRowStride(im, 0, &stride) == AMEDIA_OK);
        assert(y * stride + x * 4 + 4 <= n);
        p += y * stride + x * 4;
        unsigned rgb = p[0] | (p[1] << 8) | (p[2] << 16);
        AImage_delete(im);
        return rgb;
    }
};
#endif
