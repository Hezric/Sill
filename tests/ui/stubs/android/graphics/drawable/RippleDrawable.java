package android.graphics.drawable;

public class RippleDrawable extends Drawable {
    public final int color;
    public final Drawable content, mask;
    public RippleDrawable(android.content.res.ColorStateList colors, Drawable content, Drawable mask) {
        super(0);
        color = colors.resourceId;
        this.content = content;
        this.mask = mask;
    }
}
