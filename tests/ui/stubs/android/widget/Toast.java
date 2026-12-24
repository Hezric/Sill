package android.widget;

public class Toast {
    public static CharSequence shown;
    public static Toast makeText(android.content.Context c, CharSequence text, int duration) {
        shown = text;
        return new Toast();
    }
    public void show() {}
}
