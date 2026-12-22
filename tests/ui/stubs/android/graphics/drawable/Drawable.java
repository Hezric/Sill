package android.graphics.drawable;

public class Drawable {
    public final int resourceId;
    public int tint;
    public boolean tinted;
    public boolean mutated;

    public Drawable(int resourceId) {
        this.resourceId = resourceId;
    }

    public Drawable mutate() {
        mutated = true;
        return this;
    }

    public void setTint(int tint) {
        this.tint = tint;
        this.tinted = true;
    }
}
