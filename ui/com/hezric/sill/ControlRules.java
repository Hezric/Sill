package com.hezric.sill;

final class ControlRules {
    private ControlRules() {}

    static boolean split(int pixels, float density) {
        return pixels >= 600 * density;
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
