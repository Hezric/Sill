package android.view;

import android.graphics.Insets;

public class WindowInsets {
    public static final WindowInsets CONSUMED = new WindowInsets(new Insets(0, 0, 0, 0));

    private final Insets bars;

    public WindowInsets(Insets bars) {
        this.bars = bars;
    }

    public Insets getInsets(int typeMask) {
        return bars;
    }

    public static final class Type {
        private Type() {
        }

        public static int displayCutout() { return 128; }

        public static int systemBars() {
            return 7;
        }
    }
}
