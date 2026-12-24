package android.content.res;

import java.util.HashMap;
import java.util.Map;

public class Resources {
    private final Configuration configuration = new Configuration();
    public Configuration getConfiguration() { return configuration; }

    public final Map<Integer, Integer> dimensions = new HashMap<>();

    public int getDimensionPixelSize(int id) {
        Integer size = dimensions.get(id);
        if (size == null) {
            throw new IllegalArgumentException("Unknown test dimension: " + id);
        }
        return size;
    }
    public android.util.DisplayMetrics getDisplayMetrics() { return new android.util.DisplayMetrics(); }
}
