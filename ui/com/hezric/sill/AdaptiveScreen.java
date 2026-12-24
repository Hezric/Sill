package com.hezric.sill;

import android.app.Activity;
import android.app.Dialog;
import android.view.Display;
import android.view.WindowManager;
import android.widget.ImageButton;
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
import android.content.res.ColorStateList;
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
    private ImageButton gear;
    private View wideHeading;
    private Dialog overlay;

    static void preferFastMode(Window window, Display display) {
        if (display == null || !display.isValid()) return;
        Display.Mode best = display.getMode();
        for (Display.Mode mode : display.getSupportedModes()) {
            if (ControlRules.faster(best.getPhysicalWidth(), best.getPhysicalHeight(), best.getRefreshRate(),
                    mode.getPhysicalWidth(), mode.getPhysicalHeight(), mode.getRefreshRate())) best = mode;
        }
        WindowManager.LayoutParams params = window.getAttributes();
        if (params.preferredDisplayModeId != best.getModeId()) {
            params.preferredDisplayModeId = best.getModeId();
            window.setAttributes(params);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateMode(this);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        updateMode(this);
    }

    static void updateMode(View view) {
        if (view.getContext() instanceof Activity)
            preferFastMode(((Activity) view.getContext()).getWindow(), view.getDisplay());
    }

    public void settingsAction(ViewGroup header, CharSequence label, View heading) {
        wideHeading = heading;
        gear = new ImageButton(getContext());
        gear.setContentDescription(label);
        gear.setImageResource(R.drawable.sill_settings);
        gear.setBackgroundResource(android.R.drawable.list_selector_background);
        gear.setOnClickListener(v -> openSettings());
        int size = Expressive.dp(getContext(), 48);
        header.addView(gear, size, size);
        showActions();
    }

    private void showActions() {
        if (gear != null) {
            gear.setVisibility(split ? GONE : VISIBLE);
            wideHeading.setVisibility(split ? VISIBLE : GONE);
        }
    }

    public AdaptiveScreen(ViewGroup parent, CharSequence title, CharSequence closeLabel) {
        super(parent.getContext());
        Context c = getContext();
        setBackgroundColor(Expressive.color(c, R.color.sill_page));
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
        panel.setBackgroundColor(Expressive.color(c, R.color.sill_outline_variant));
        panel.setPadding(1, 0, 0, 0);
        right.setBackgroundColor(Expressive.color(c, R.color.sill_page));
        addView(panel, new LayoutParams(0, MATCH_PARENT, 1));

        sheet = column();
        dialog = makeSheet(sheet, title, closeLabel);
        sheet.addView(settings);
        parent.addView(this, MATCH_PARENT, MATCH_PARENT);
    }

    public Dialog openPanel(CharSequence title, CharSequence closeLabel, View body) {
        if (overlay != null) overlay.dismiss();
        LinearLayout container = column();
        overlay = makeSheet(container, title, closeLabel);
        container.addView(body, MATCH_PARENT, WRAP_CONTENT);
        if (split) overlay.getWindow().setLayout(getWidth() / 2, WRAP_CONTENT);
        overlay.show();
        preferFastMode(overlay.getWindow(), getDisplay());
        return overlay;
    }

    private Dialog makeSheet(LinearLayout sheet, CharSequence title, CharSequence closeLabel) {
        Context c = getContext();
        int gap = Expressive.dp(c, 20);
        Dialog dialog = new Dialog(c);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        LinearLayout header = new LinearLayout(c);
        header.setPaddingRelative(gap, 0, Expressive.dp(c, 10), 0);
        header.setMinimumHeight(Expressive.dp(c, 60));
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = Expressive.title(header, title);
        heading.setTextSize(20);
        heading.setLayoutParams(new LayoutParams(0, WRAP_CONTENT, 1));
        int target = Expressive.dp(c, 48);
        ImageButton close = new ImageButton(c);
        close.setContentDescription(closeLabel);
        close.setImageResource(R.drawable.sill_close);
        close.setImageTintList(ColorStateList.valueOf(Expressive.color(c, R.color.sill_ink_variant)));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Expressive.color(c, R.color.sill_surface_container_highest));
        int ink = Expressive.color(c, R.color.sill_ink_variant);
        close.setBackground(new android.graphics.drawable.InsetDrawable(
                new android.graphics.drawable.RippleDrawable(
                        ColorStateList.valueOf((ink & 0xffffff) | 0x20000000), circle, null), Expressive.dp(c, 6)));
        close.setPadding(0, 0, 0, 0);
        header.addView(close, target, target);
        close.setOnClickListener(v -> dialog.dismiss());
        sheet.addView(header, MATCH_PARENT, WRAP_CONTENT);
        ScrollView content = scroll(sheet);
        content.setFillViewport(false);
        GradientDrawable background = new GradientDrawable();
        float r = Expressive.dp(c, 32);
        background.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        background.setColor(Expressive.color(c, R.color.sill_low));
        content.setBackground(background);
        content.setClipToOutline(true);
        dialog.setContentView(content);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM | Gravity.END);
        window.setLayout(MATCH_PARENT, WRAP_CONTENT);
        return dialog;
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

    /** Call once after the last setting, then append the footer to the returned column. */
    public LinearLayout pinFooter() {
        Context c = getContext();
        settings.setLayoutParams(new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        // Align with the visible bottom of a primary button inside its touch target.
        settings.setPaddingRelative(settings.getPaddingStart(), 0, settings.getPaddingEnd(), Expressive.dp(c, 16));
        settings.addView(new android.widget.Space(c), new LayoutParams(MATCH_PARENT, Expressive.dp(c, 12), 1));
        return settings;
    }

    public boolean isSplit() {
        return split;
    }

    public void openSettings() {
        if (split) {
            panel.smoothScrollTo(0, settings.getTop());
        } else if (!dialog.isShowing()) {
            dialog.show();
            preferFastMode(dialog.getWindow(), getDisplay());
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
            showActions();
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
        if (overlay != null) overlay.dismiss();
        super.onDetachedFromWindow();
    }
}
