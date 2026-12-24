package android.graphics.drawable;

public class InsetDrawable extends Drawable {
    public final Drawable child;
    public final int inset;
    public InsetDrawable(Drawable child, int inset) {
        super(0);
        this.child = child;
        this.inset = inset;
    }
}
