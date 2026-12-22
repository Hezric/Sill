package com.hezric.sill;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Attach to an edge-to-edge Activity root. Populate all three slots once. */
public final class AdaptiveScreen extends LinearLayout {
    public final LinearLayout stage;
    public final LinearLayout primary;
    public final LinearLayout settings;
    private final LinearLayout left;
    private final LinearLayout right;
    private final ScrollView panel;
    private final LinearLayout sheet;
    private final Dialog dialog;
    private boolean split;

    public AdaptiveScreen(ViewGroup parent, CharSequence title, CharSequence closeLabel) {
        super(parent.getContext());
        Context c = getContext();
        setBackgroundColor(c.getColor(R.color.sill_page));
        setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        left = column();
        right = column();
        stage = column();
        primary = column();
        settings = column();
        int gap = Expressive.dp(c, 20);
        primary.setPadding(gap, gap, gap, gap);
        settings.setPadding(gap, 0, gap, gap);
        stage.setGravity(Gravity.CENTER);
        left.addView(stage, new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        left.addView(primary);
        addView(scroll(left), new LayoutParams(0, MATCH_PARENT, 1));
        panel = scroll(right);
        panel.setVisibility(GONE);
        panel.setBackgroundColor(c.getColor(R.color.sill_outline_variant));
        panel.setPadding(1, 0, 0, 0);
        right.setBackgroundColor(c.getColor(R.color.sill_page));
        addView(panel, new LayoutParams(0, MATCH_PARENT, 1));

        dialog = new Dialog(c);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        sheet = column();
        LinearLayout header = new LinearLayout(c);
        header.setPadding(gap, gap / 2, gap, gap / 2);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = Expressive.title(header, title);
        heading.setLayoutParams(new LayoutParams(0, WRAP_CONTENT, 1));
        Button close = new NativeComponents().link(header, closeLabel);
        close.setOnClickListener(v -> dialog.dismiss());
        sheet.addView(header);
        sheet.addView(settings);
        ScrollView content = scroll(sheet);
        content.setFillViewport(false);
        GradientDrawable background = new GradientDrawable();
        float r = Expressive.dp(c, 32);
        background.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        background.setColor(c.getColor(R.color.sill_page));
        content.setBackground(background);
        content.setClipToOutline(true);
        dialog.setContentView(content);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setLayout(MATCH_PARENT, WRAP_CONTENT);
        parent.addView(this, MATCH_PARENT, MATCH_PARENT);
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        return column;
    }

    private ScrollView scroll(View child) {
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        scroll.addView(child, MATCH_PARENT, WRAP_CONTENT);
        return scroll;
    }

    public boolean isSplit() {
        return split;
    }

    public void openSettings() {
        if (split) {
            panel.smoothScrollTo(0, settings.getTop());
        } else if (!dialog.isShowing()) {
            dialog.show();
            sheet.setTranslationY(Expressive.dp(getContext(), 96));
            sheet.animate().translationY(0).setDuration(400).setInterpolator(Expressive.SPRING).start();
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        boolean wide = ControlRules.split(MeasureSpec.getSize(widthSpec),
                getResources().getDisplayMetrics().density);
        if (wide != split) {
            boolean showing = dialog.isShowing();
            dialog.dismiss();
            split = wide;
            (wide ? left : right).removeView(primary);
            (wide ? sheet : right).removeView(settings);
            (wide ? right : left).addView(primary);
            (wide ? right : sheet).addView(settings);
            panel.setVisibility(wide ? VISIBLE : GONE);
            if (showing) panel.post(this::openSettings);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onDetachedFromWindow() {
        dialog.dismiss();
        super.onDetachedFromWindow();
    }
}
