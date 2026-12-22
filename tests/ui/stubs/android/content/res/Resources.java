package android.content.res;

import java.util.HashMap;
import java.util.Map;

public class Resources {
    public final Map<Integer, Integer> dimensions = new HashMap<>();

    public int getDimensionPixelSize(int id) {
        Integer size = dimensions.get(id);
        if (size == null) {
            throw new IllegalArgumentException("Unknown test dimension: " + id);
        }
        return size;
    }
}
