package com.local.eqglobal;

public final class Eq {

    public static final int BANDS = 10;
    public static final float[] FREQS = {62f, 115f, 250f, 450f, 630f, 1250f, 2700f, 5300f, 7500f, 13000f};
    public static final int SR = 48000;

    private static final float[] gains = new float[BANDS];
    private static final float[][] b = new float[BANDS][3];
    private static final float[][] a = new float[BANDS][3];
    private static final float[][] x1 = new float[BANDS][2];
    private static final float[][] x2 = new float[BANDS][2];
    private static final float[][] y1 = new float[BANDS][2];
    private static final float[][] y2 = new float[BANDS][2];
    private static volatile float preGain = 1f;

    static {
        recalc();
    }

    private Eq() {
    }

    public static synchronized void setGain(int band, float db) {
        if (band < 0 || band >= BANDS) {
            return;
        }
        gains[band] = db;
        recalc();
    }

    public static synchronized float getGain(int band) {
        return gains[band];
    }

    public static void setPreGainDb(float db) {
        preGain = (float) Math.pow(10.0, db / 20.0);
    }

    private static void recalc() {
        for (int i = 0; i < BANDS; i++) {
            double f = FREQS[i];
            if (f >= SR * 0.45) {
                b[i][0] = 1f;
                b[i][1] = 0f;
                b[i][2] = 0f;
                a[i][1] = 0f;
                a[i][2] = 0f;
                continue;
            }
            double amp = Math.pow(10.0, gains[i] / 40.0);
            double w0 = 2.0 * Math.PI * f / SR;
            double cw = Math.cos(w0);
            double alpha = Math.sin(w0) / 2.0;
            double b0 = 1.0 + alpha * amp;
            double b1 = -2.0 * cw;
            double b2 = 1.0 - alpha * amp;
            double a0 = 1.0 + alpha / amp;
            double a1 = -2.0 * cw;
            double a2 = 1.0 - alpha / amp;
            b[i][0] = (float) (b0 / a0);
            b[i][1] = (float) (b1 / a0);
            b[i][2] = (float) (b2 / a0);
            a[i][1] = (float) (a1 / a0);
            a[i][2] = (float) (a2 / a0);
        }
    }

    /** 就地处理立体声 PCM，返回峰值（0~1）。 */
    public static float process(short[] pcm, int count) {
        float pg = preGain;
        float peak = 0f;
        for (int n = 0; n + 1 < count; n += 2) {
            for (int ch = 0; ch < 2; ch++) {
                float x = pcm[n + ch] / 32768f;
                for (int k = 0; k < BANDS; k++) {
                    float y = b[k][0] * x + b[k][1] * x1[k][ch] + b[k][2] * x2[k][ch]
                            - a[k][1] * y1[k][ch] - a[k][2] * y2[k][ch];
                    x2[k][ch] = x1[k][ch];
                    x1[k][ch] = x;
                    y2[k][ch] = y1[k][ch];
                    y1[k][ch] = y;
                    x = y;
                }
                x *= pg;
                if (x > 1f) {
                    x = 1f;
                } else if (x < -1f) {
                    x = -1f;
                }
                if (Math.abs(x) > peak) {
                    peak = Math.abs(x);
                }
                pcm[n + ch] = (short) (x * 32767f);
            }
        }
        return peak;
    }
}
