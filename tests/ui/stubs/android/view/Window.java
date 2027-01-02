package android.view;

public class Window {
    public final View decor;
    public int width, height, navigation = -1, status = -1;
    public boolean fits = true, contrast = true;
    public Window(android.content.Context c) { decor = new View(c); }
    public View getDecorView() { return decor; }
    public void setBackgroundDrawable(android.graphics.drawable.Drawable d) {}
    public void setWindowAnimations(int animations) {}
    public void setLayout(int w, int h) { width = w; height = h; }
    public void addFlags(int flags) {}
    public void setDimAmount(float amount) {}
    public void setDecorFitsSystemWindows(boolean value) { fits = value; }
    public void setNavigationBarContrastEnforced(boolean value) { contrast = value; }
    public void setNavigationBarColor(int color) { navigation = color; }
    public void setStatusBarColor(int color) { status = color; }
}
