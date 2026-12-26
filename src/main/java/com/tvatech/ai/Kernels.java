package com.tvatech.ai;

/**
 * The inner loops of the language model.
 *
 * <p>Each one is tiny, starts at index zero and reads separate arrays, because
 * that is the shape HotSpot turns into SIMD code on its own. No incubator
 * module, native library or launch flag is involved; merging or "tidying"
 * these loops makes them about ten times slower.</p>
 */
final class Kernels {

    private Kernels() {}

    // Four 4-bit weights share a short. The top one is signed; the others are
    // stored eight too high, which the caller takes off again at the end.

    static void nibble0(short[] a, short[] b, short[] c, short[] d,
                        int x, int z, int v, int w, short[] y, int n) {
        for (int i = 0; i < n; i++) {
            y[i] = (short) (y[i] + (a[i] & 15) * x + (b[i] & 15) * z
                    + (c[i] & 15) * v + (d[i] & 15) * w);
        }
    }

    static void nibble1(short[] a, short[] b, short[] c, short[] d,
                        int x, int z, int v, int w, short[] y, int n) {
        for (int i = 0; i < n; i++) {
            y[i] = (short) (y[i] + (a[i] >> 4 & 15) * x + (b[i] >> 4 & 15) * z
                    + (c[i] >> 4 & 15) * v + (d[i] >> 4 & 15) * w);
        }
    }

    static void nibble2(short[] a, short[] b, short[] c, short[] d,
                        int x, int z, int v, int w, short[] y, int n) {
        for (int i = 0; i < n; i++) {
            y[i] = (short) (y[i] + (a[i] >> 8 & 15) * x + (b[i] >> 8 & 15) * z
                    + (c[i] >> 8 & 15) * v + (d[i] >> 8 & 15) * w);
        }
    }

    static void nibble3(short[] a, short[] b, short[] c, short[] d,
                        int x, int z, int v, int w, short[] y, int n) {
        for (int i = 0; i < n; i++) {
            y[i] = (short) (y[i] + (a[i] >> 12) * x + (b[i] >> 12) * z
                    + (c[i] >> 12) * v + (d[i] >> 12) * w);
        }
    }

    static void offset(short[] y, int by, int n) {
        for (int i = 0; i < n; i++) {
            y[i] = (short) (y[i] - by);
        }
    }

    static void toFloat(short[] from, float[] to, int n) {
        for (int i = 0; i < n; i++) {
            to[i] = from[i];
        }
    }

    static void addScaled(float[] a, float[] scale, float by, float[] y, int n) {
        for (int i = 0; i < n; i++) {
            y[i] += a[i] * scale[i] * by;
        }
    }

    static void axpy(float[] a, float x, float[] y, int n) {
        for (int i = 0; i < n; i++) {
            y[i] += a[i] * x;
        }
    }

    static void axpy4(float[] a, float[] b, float[] c, float[] d,
                      float x, float z, float v, float w, float[] y, int n) {
        for (int i = 0; i < n; i++) {
            y[i] += a[i] * x + b[i] * z + c[i] * v + d[i] * w;
        }
    }
}
