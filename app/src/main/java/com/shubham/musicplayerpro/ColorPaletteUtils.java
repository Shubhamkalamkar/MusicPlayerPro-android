package com.shubham.musicplayerpro;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

public final class ColorPaletteUtils {
    private static final int DEFAULT_TOP_COLOR = 0xFF241734;
    private static final int DEFAULT_CENTER_COLOR = 0xFF141322;
    private static final int DEFAULT_BOTTOM_COLOR = 0xFF0D0F17;

    private ColorPaletteUtils() {}

    public static int extractDarkAccentColor(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return DEFAULT_TOP_COLOR;
        }
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 16, 16, true);
        float[] hsv = new float[3];
        double bestScore = -1.0;
        int bestColor = DEFAULT_TOP_COLOR;

        for (int y = 0; y < scaled.getHeight(); y++) {
            for (int x = 0; x < scaled.getWidth(); x++) {
                int pixel = scaled.getPixel(x, y);
                if (Color.alpha(pixel) < 200) continue;
                Color.colorToHSV(pixel, hsv);
                float sat = hsv[1];
                float val = hsv[2];
                if (val < 0.12f || val > 0.95f) continue;

                double score = sat * 2.0 + (1.0 - Math.abs(val - 0.55));
                if (score > bestScore) {
                    bestScore = score;
                    bestColor = pixel;
                }
            }
        }
        if (scaled != bitmap) {
            scaled.recycle();
        }

        Color.colorToHSV(bestColor, hsv);
        hsv[1] = Math.min(0.80f, Math.max(0.35f, hsv[1]));
        hsv[2] = Math.min(0.32f, Math.max(0.16f, hsv[2] * 0.45f));
        return Color.HSVToColor(hsv);
    }

    public static GradientDrawable createPlayerGradient(int topColor) {
        int midColor = blendColors(topColor, DEFAULT_BOTTOM_COLOR, 0.58f);
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topColor, midColor, DEFAULT_BOTTOM_COLOR}
        );
        drawable.setCornerRadius(0f);
        return drawable;
    }

    public static GradientDrawable createDefaultPlayerGradient() {
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{DEFAULT_TOP_COLOR, DEFAULT_CENTER_COLOR, DEFAULT_BOTTOM_COLOR}
        );
    }

    private static int blendColors(int from, int to, float ratio) {
        float inv = 1f - ratio;
        int r = (int) (Color.red(from) * inv + Color.red(to) * ratio);
        int g = (int) (Color.green(from) * inv + Color.green(to) * ratio);
        int b = (int) (Color.blue(from) * inv + Color.blue(to) * ratio);
        return Color.rgb(r, g, b);
    }
}
