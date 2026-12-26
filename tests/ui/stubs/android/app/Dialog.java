package android.app;

import android.content.Context;
import android.view.View;
import android.view.Window;

public class Dialog {
    public final Window window;
    public View content;
    public boolean showing;
    public Dialog(Context c, int theme) { window = new Window(c); }
    public void create() {}
    public boolean requestWindowFeature(int feature) { return true; }
    public Window getWindow() { return window; }
    public void setContentView(View view) { content = view; }
    public void dismiss() { showing = false; }
    public void cancel() { dismiss(); }
    public boolean isShowing() { return showing; }
    public void setOnDismissListener(android.content.DialogInterface.OnDismissListener listener) {}
    public void show() { showing = true; }
}
