package android.content;

import android.net.Uri;
import android.os.Bundle;
import java.util.LinkedHashSet;
import java.util.Set;

public class Intent {
    public static final String ACTION_CREATE_DOCUMENT =
            "android.intent.action.CREATE_DOCUMENT";
    public static final String ACTION_OPEN_DOCUMENT =
            "android.intent.action.OPEN_DOCUMENT";
    public static final String CATEGORY_OPENABLE = "android.intent.category.OPENABLE";
    public static final String EXTRA_TITLE = "android.intent.extra.TITLE";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 0x00000001;
    public static final int FLAG_GRANT_WRITE_URI_PERMISSION = 0x00000002;
    public static final int FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 0x00000040;

    private String action;
    private String type;
    private final Set<String> categories = new LinkedHashSet<>();
    private Bundle extras;
    private Uri data;
    private ClipData clipData;
    private ComponentName component;
    private int flags;

    public Intent() {
    }

    public Intent(String action) {
        this.action = action;
    }

    public Intent setAction(String value) {
        action = value;
        return this;
    }

    public String getAction() {
        return action;
    }

    public Intent addCategory(String category) {
        categories.add(category);
        return this;
    }

    public Set<String> getCategories() {
        return categories;
    }

    public boolean hasCategory(String category) {
        return categories.contains(category);
    }

    public Intent setType(String value) {
        type = value;
        return this;
    }

    public String getType() {
        return type;
    }

    public Intent putExtra(String name, String value) {
        if (extras == null) {
            extras = new Bundle();
        }
        extras.putString(name, value);
        return this;
    }

    public Bundle getExtras() {
        return extras;
    }

    public String getStringExtra(String name) {
        return extras == null ? null : extras.getString(name);
    }

    public Intent setData(Uri value) {
        data = value;
        return this;
    }

    public Uri getData() {
        return data;
    }

    public void setClipData(ClipData value) {
        clipData = value;
    }

    public ClipData getClipData() {
        return clipData;
    }

    public Intent setComponent(ComponentName value) {
        component = value;
        return this;
    }

    public ComponentName getComponent() {
        return component;
    }

    public Intent setFlags(int value) {
        flags = value;
        return this;
    }

    public Intent addFlags(int value) {
        flags |= value;
        return this;
    }

    public int getFlags() {
        return flags;
    }
}
