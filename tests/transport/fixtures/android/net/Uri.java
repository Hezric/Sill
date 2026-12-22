package android.net;

import java.util.Locale;

public final class Uri {
    private final String value;

    private Uri(String value) {
        this.value = value;
    }

    public static Uri parse(String value) {
        return value == null ? null : new Uri(value);
    }

    public String getScheme() {
        int colon = value.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        String scheme = value.substring(0, colon);
        if (!scheme.matches("[a-zA-Z][a-zA-Z0-9+.-]*")) {
            return null;
        }
        return scheme.toLowerCase(Locale.ROOT);
    }

    public String getAuthority() {
        if (!value.startsWith("content://")) {
            return null;
        }
        String rest = value.substring("content://".length());
        int slash = rest.indexOf('/');
        String authority = slash < 0 ? rest : rest.substring(0, slash);
        return authority.isEmpty() ? null : authority;
    }

    @Override
    public String toString() {
        return value;
    }
}
