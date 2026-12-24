package android.content.res;

public class ColorStateList {
    public final int resourceId;

    public ColorStateList(int resourceId) {
        this.resourceId = resourceId;
    }
    public static ColorStateList valueOf(int color) { return new ColorStateList(color); }
}
