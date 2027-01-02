package android.view;

import android.content.Context;
import android.graphics.drawable.Drawable;

public class View {
    public static final int IMPORTANT_FOR_ACCESSIBILITY_YES = 1;

    public interface OnApplyWindowInsetsListener {
        WindowInsets onApplyWindowInsets(View view, WindowInsets insets);
    }

    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0;
        public static final int EXACTLY = 1 << 30;
        public static int getMode(int spec) { return spec & (3 << 30); }
        public static int getSize(int spec) { return spec & ~(3 << 30); }
    }

    public boolean post(Runnable action) { return true; }
    public int getLayoutDirection() { return 0; }
    public int naturalWidth;
    public boolean heading;
    public void setAccessibilityHeading(boolean value) { heading = value; }
    public void measure(int width, int height) { onMeasure(width, height); }
    protected void onMeasure(int width, int height) {}
    public int getMeasuredWidth() { return naturalWidth; }
    public ViewGroup.LayoutParams getLayoutParams() { return layoutParams; }

    public final Context context;
    public int id;
    public int paddingLeft;
    public int paddingTop;
    public int paddingRight;
    public int paddingBottom;
    public int paddingStart;
    public int paddingEnd;
    public int backgroundResource;
    public Drawable backgroundDrawable;
    public boolean clickable;
    public boolean longClickable;
    public boolean focusable;
    public boolean focusableInTouchMode;
    public boolean selected;
    public int importantForAccessibility;
    public CharSequence contentDescription;
    public OnApplyWindowInsetsListener insetsListener;
    public ViewGroup parent;
    public interface OnAttachStateChangeListener { void onViewAttachedToWindow(View v); void onViewDetachedFromWindow(View v); }
    public boolean isLaidOut() { return false; }
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener) {}
    public int attachCount;
    public ViewGroup.LayoutParams layoutParams;

    public View(Context context) {
        this.context = context;
    }

    public Context getContext() {
        return context;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    public void setBackgroundColor(int color) {}
    public int visibility;
    public void setVisibility(int value) { visibility = value; }
    public int getPaddingStart() { return paddingStart; }
    public int getPaddingEnd() { return paddingEnd; }

    public int getPaddingLeft() {
        return paddingLeft;
    }

    public int getPaddingTop() {
        return paddingTop;
    }

    public int getPaddingRight() {
        return paddingRight;
    }

    public int getPaddingBottom() {
        return paddingBottom;
    }

    public void setPadding(int left, int top, int right, int bottom) {
        paddingLeft = left;
        paddingTop = top;
        paddingRight = right;
        paddingBottom = bottom;
    }

    public void setPaddingRelative(int start, int top, int end, int bottom) {
        paddingStart = start;
        paddingEnd = end;
        paddingLeft = start;
        paddingTop = top;
        paddingRight = end;
        paddingBottom = bottom;
    }

    public void setBackgroundResource(int resource) {
        backgroundResource = resource;
        backgroundDrawable = null;
    }

    public void setBackground(Drawable drawable) {
        backgroundDrawable = drawable;
        backgroundResource = 0;
    }

    public void setClickable(boolean clickable) {
        this.clickable = clickable;
    }

    public void setLongClickable(boolean longClickable) {
        this.longClickable = longClickable;
    }

    public void setFocusable(boolean focusable) {
        this.focusable = focusable;
    }

    public void setFocusableInTouchMode(boolean focusable) {
        this.focusableInTouchMode = focusable;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public void setImportantForAccessibility(int mode) {
        importantForAccessibility = mode;
    }

    public void setContentDescription(CharSequence description) {
        contentDescription = description;
    }

    public void setOnApplyWindowInsetsListener(OnApplyWindowInsetsListener listener) {
        insetsListener = listener;
    }

    public WindowInsets dispatchApplyWindowInsets(WindowInsets insets) {
        if (insetsListener != null) {
            return insetsListener.onApplyWindowInsets(this, insets);
        }
        return insets;
    }

    public View findViewById(int id) {
        if (this.id == id) {
            return this;
        }
        if (this instanceof ViewGroup) {
            for (View child : ((ViewGroup) this).children) {
                View found = child.findViewById(id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
    public interface OnClickListener { void onClick(View v); }
    public OnClickListener click;
    public boolean enabled = true;
    public int minimumHeight;
    public Drawable foreground;
    public void setOnClickListener(OnClickListener listener) { click = listener; }
    public void setEnabled(boolean state) { enabled = state; }
    public boolean isEnabled() { return enabled; }
    public void setAlpha(float alpha) {}
    public void setMinimumHeight(int height) { minimumHeight = height; }
    public void setMinimumWidth(int width) {}
    public void setLayoutParams(ViewGroup.LayoutParams params) { layoutParams = params; }
    public void setForeground(Drawable drawable) { foreground = drawable; }
    public void setClipToOutline(boolean clip) {}
    public void setElevation(float elevation) {}
    public void setStateListAnimator(android.animation.StateListAnimator animator) {}
    public void setAccessibilityLiveRegion(int mode) {}
    public android.content.res.Resources getResources() { return context.resources; }
}
