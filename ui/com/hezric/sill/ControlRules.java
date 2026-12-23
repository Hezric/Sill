package com.hezric.sill;

final class ControlRules {
    private ControlRules() {}

    static boolean blue(float hue, float saturation) {
        return saturation >= .15f && hue >= 195 && hue <= 235;
    }

    static boolean split(int pixels, float density) {
        return pixels >= 600 * density;
    }

    static boolean faster(int width, int height, float rate, int w, int h, float candidate) {
        return width == w && height == h && candidate > rate;
    }

    static boolean enabled(boolean granted, Boolean preference) {
        return granted && !Boolean.FALSE.equals(preference);
    }

    static void validate(int min, int max, int value) {
        if (min >= max || (long) max - min > Integer.MAX_VALUE || value < min || value > max) {
            throw new IllegalArgumentException("Invalid slider bounds or selection");
        }
    }
}
