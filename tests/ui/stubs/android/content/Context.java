package android.content;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import java.util.HashMap;
import java.util.Map;

public class Context {
    public final Map<Integer, Integer> colors = new HashMap<>();
    public final Resources resources = new Resources();

    public int getColor(int id) {
        Integer color = colors.get(id);
        if (color == null) {
            throw new IllegalArgumentException("Unknown test color: " + id);
        }
        return color;
    }

    public ColorStateList getColorStateList(int id) {
        return new ColorStateList(id);
    }

    public Drawable getDrawable(int id) {
        return new Drawable(id);
    }

    public Resources getResources() {
        return resources;
    }

    public Context getApplicationContext() {
        throw new AssertionError("Children must use the parent's themed context");
    }
    public Intent started;
    public boolean browser = true;
    public void startActivity(Intent intent) {
        if (!browser) throw new ActivityNotFoundException();
        started = intent;
    }
}
