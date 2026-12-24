package android.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;

public class TextView extends View {
    public CharSequence text;
    public float textSize;
    public void setTextSize(float size) { textSize = size; }
    public int textColor;
    public ColorStateList textColorStateList;
    public Typeface typeface;
    public boolean allCaps;
    public int minHeight;
    public int minWidth;
    public int gravity;
    public final Drawable[] compoundDrawablesRelative = new Drawable[4];
    public int compoundDrawablePadding;
    public boolean textIsSelectable;

    public TextView(Context context) {
        super(context);
    }

    public void setText(CharSequence text) {
        this.text = text;
    }

    public void setTextColor(int color) {
        this.textColor = color;
    }

    public void setTextColor(ColorStateList colors) {
        this.textColorStateList = colors;
    }

    public void setTypeface(Typeface typeface) {
        this.typeface = typeface;
    }

    public void setAllCaps(boolean allCaps) {
        this.allCaps = allCaps;
    }

    public void setMinHeight(int minHeight) {
        this.minHeight = minHeight;
    }

    public void setMinWidth(int minWidth) {
        this.minWidth = minWidth;
    }

    public void setGravity(int gravity) {
        this.gravity = gravity;
    }

    public void setCompoundDrawablesRelativeWithIntrinsicBounds(
            Drawable start, Drawable top, Drawable end, Drawable bottom) {
        compoundDrawablesRelative[0] = start;
        compoundDrawablesRelative[1] = top;
        compoundDrawablesRelative[2] = end;
        compoundDrawablesRelative[3] = bottom;
    }

    public void setCompoundDrawablePadding(int padding) {
        compoundDrawablePadding = padding;
    }

    public void setTextIsSelectable(boolean selectable) {
        textIsSelectable = selectable;
    }
    public String features;
    public void setFontFeatureSettings(String value) { features = value; }
    public void setLetterSpacing(float spacing) {}
}
