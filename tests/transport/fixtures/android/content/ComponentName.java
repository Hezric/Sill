package android.content;

import java.util.Objects;

public final class ComponentName {
    private final String packageName;
    private final String className;

    public ComponentName(Context context, Class<?> cls) {
        this(context.getPackageName(), cls.getName());
    }

    public ComponentName(String packageName, String className) {
        this.packageName = packageName;
        this.className = className;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getClassName() {
        return className;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ComponentName)) {
            return false;
        }
        ComponentName that = (ComponentName) other;
        return Objects.equals(packageName, that.packageName)
                && Objects.equals(className, that.className);
    }

    @Override
    public int hashCode() {
        return Objects.hash(packageName, className);
    }

    @Override
    public String toString() {
        return packageName + "/" + className;
    }
}
