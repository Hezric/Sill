package android.view;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;

public class ViewGroup extends View {
    public final List<View> children = new ArrayList<>();

    public ViewGroup(Context context) {
        super(context);
    }

    public void addView(View child, LayoutParams params) {
        if (child == null) {
            throw new NullPointerException("child");
        }
        if (child.parent != null) {
            throw new IllegalStateException("child is already attached");
        }
        child.parent = this;
        child.attachCount++;
        child.layoutParams = params;
        children.add(child);
    }

    public void removeView(View child) {
        if (children.remove(child)) child.parent = null;
    }

    public void addView(View child) {
        addView(child, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    public int getChildCount() {
        return children.size();
    }

    public View getChildAt(int index) {
        return children.get(index);
    }

    public static class LayoutParams {
        public static final int MATCH_PARENT = -1;
        public static final int FILL_PARENT = -1;
        public static final int WRAP_CONTENT = -2;

        public int width;
        public int height;

        public LayoutParams(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }

    public static class MarginLayoutParams extends LayoutParams {
        public void resolveLayoutDirection(int direction) {
            leftMargin = direction == 0 ? startMargin : 0;
            rightMargin = direction == 0 ? 0 : startMargin;
        }
        public int startMargin;
        public void setMarginStart(int margin) { startMargin = margin; }
        public int leftMargin;
        public int rightMargin;
        public int topMargin;
        public int bottomMargin;

        public MarginLayoutParams(int width, int height) {
            super(width, height);
        }
    }
    public void addView(View child, int width, int height) {
        addView(child, new android.widget.LinearLayout.LayoutParams(width, height));
    }
}
