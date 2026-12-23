package com.hezric.sill;

public final class ControlTest {
    public static void main(String[] args) {
        assert ControlRules.blue(220, .5f);
        assert !ControlRules.blue(220, .05f);
        assert !ControlRules.blue(150, .7f);
        assert !ControlRules.split(360, 1);
        assert !ControlRules.split(1799, 3);
        assert ControlRules.split(1800, 3);
        assert ControlRules.split(1968, 3);
        assert ControlRules.split(680, 1);
        assert ControlRules.faster(1080, 2520, 60, 1080, 2520, 120);
        assert !ControlRules.faster(1080, 2520, 60, 720, 1680, 144);
        assert !ControlRules.faster(1080, 2520, 120, 1080, 2520, 90);
        assert !ControlRules.enabled(false, true);
        assert ControlRules.enabled(true, null);
        assert !ControlRules.enabled(true, false);
        assert ControlRules.enabled(true, true);
        for (int i = 1; i <= 32; i++) {
            ControlRules.validate(1, 32, i);
        }
        for (int[] r : new int[][] {{1, 32, 0}, {1, 32, 33}, {2, 2, 2},
                {3, 1, 2}, {Integer.MIN_VALUE, Integer.MAX_VALUE, 0}}) {
            try {
                ControlRules.validate(r[0], r[1], r[2]);
                throw new AssertionError("Invalid slider accepted");
            } catch (IllegalArgumentException expected) {
                // Invalid input must fail before any views attach.
            }
        }
        System.out.println("Control rules passed");
    }
}
