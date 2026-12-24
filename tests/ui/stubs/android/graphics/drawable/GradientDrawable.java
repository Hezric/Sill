package android.graphics.drawable;

public class GradientDrawable extends Drawable {
    public float[] corners;
    public GradientDrawable() { super(0); }
    public void setCornerRadii(float[] radii) { corners = radii; }
    public void setCornerRadius(float radius) {}
    public int color;
    public void setColor(int color) { this.color = color; }
    public int shape;
    public void setShape(int shape) { this.shape = shape; }
}
