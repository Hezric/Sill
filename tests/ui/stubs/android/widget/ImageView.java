package android.widget;

public class ImageView extends android.view.View {
    public int resource;
    public ImageView(android.content.Context c) { super(c); }
    public void setImageResource(int id) { resource = id; }
    public void setImageTintList(android.content.res.ColorStateList tint) {}
}
