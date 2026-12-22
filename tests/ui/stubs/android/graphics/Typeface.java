package android.graphics;

public class Typeface {
    public static final int NORMAL = 0;
    public static final int BOLD = 1;
    public static final Typeface SANS_SERIF = new Typeface("sans-serif", NORMAL);

    public final String family;
    public final int style;

    private Typeface(String family, int style) {
        this.family = family;
        this.style = style;
    }

    public static Typeface create(String family, int style) {
        return new Typeface(family, style);
    }

    public static Typeface create(Typeface family, int style) {
        return new Typeface(family.family, style);
    }
}
