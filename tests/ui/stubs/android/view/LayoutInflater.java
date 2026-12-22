package android.view;

import android.content.Context;
import java.util.function.IntFunction;

public class LayoutInflater {
    public static IntFunction<View> factory;
    public static int inflateCalls;
    public static Context lastContext;
    public static ViewGroup lastRoot;
    public static boolean lastAttach;

    public static void reset() {
        factory = null;
        inflateCalls = 0;
        lastContext = null;
        lastRoot = null;
        lastAttach = false;
    }

    public static LayoutInflater from(Context context) {
        lastContext = context;
        return new LayoutInflater();
    }

    public View inflate(int resource, ViewGroup root, boolean attachToRoot) {
        inflateCalls++;
        lastRoot = root;
        lastAttach = attachToRoot;
        if (factory == null) {
            throw new IllegalStateException("Test layout factory is not set");
        }
        View view = factory.apply(resource);
        if (attachToRoot) {
            root.addView(view);
        }
        return view;
    }
}
