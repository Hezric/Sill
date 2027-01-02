package com.hezric.sill;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.animation.DecelerateInterpolator;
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
        gear.setBackground(Expressive.circleRipple(getContext(), 0, 0));
        gear.setPadding(0, 0, 0, 0);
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
        settings.setPadding(gap, 0, gap, 0);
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
        dialog.setOnDismissListener(d -> rotateGear(0));
        sheet.addView(settings);
        parent.addView(this, MATCH_PARENT, MATCH_PARENT);
    }

    public Dialog openPanel(CharSequence title, CharSequence closeLabel, View body) {
        if (overlay != null) overlay.dismiss();
        LinearLayout container = column();
        overlay = makeSheet(container, title, closeLabel);
        container.addView(body, MATCH_PARENT, WRAP_CONTENT);
        overlay.show();
        preferFastMode(overlay.getWindow(), getDisplay());
        return overlay;
    }

    static Dialog makeSheet(LinearLayout sheet, CharSequence title, CharSequence closeLabel) {
        Context c = sheet.getContext();
        Dialog dialog = new Dialog(c, android.R.style.Theme_Material_NoActionBar) {
            @Override public void cancel() {
                slideOut(sheet, super::cancel);
            }
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        configureSheet(dialog, sheet, title, closeLabel);
        return dialog;
    }

    static void slideOut(View sheet, Runnable finish) {
        if (!sheet.isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) {
            finish.run();
            return;
        }
        View card = (View) sheet.getParent();
        card.animate().translationY(card.getHeight()).setDuration(210)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(finish).start();
    }

    @SuppressWarnings("deprecation") // API 31–34 need explicit transparent bars.
    static void configureSheet(Dialog dialog, LinearLayout sheet, CharSequence title,
                               CharSequence closeLabel) {
        Context c = sheet.getContext();
        int gap = Expressive.dp(c, 20);
        LinearLayout header = new LinearLayout(c);
        header.setPaddingRelative(gap, 0, Expressive.dp(c, 10), 0);
        header.setMinimumHeight(Expressive.dp(c, 60));
        header.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        if (title != null) {
            TextView heading = Expressive.title(header, title);
            heading.setTextSize(20);
            heading.setLayoutParams(new LayoutParams(0, WRAP_CONTENT, 1));
        }
        int target = Expressive.dp(c, 48);
        ImageButton close = new ImageButton(c);
        close.setContentDescription(closeLabel);
        close.setImageResource(R.drawable.sill_close);
        close.setImageTintList(ColorStateList.valueOf(Expressive.color(c, R.color.sill_ink_variant)));
        close.setBackground(Expressive.circleRipple(c, 0, 8));
        close.setPadding(0, 0, 0, 0);
        header.addView(close, target, target);
        close.setOnClickListener(v -> slideOut(sheet, dialog::dismiss));
        sheet.addView(header, MATCH_PARENT, WRAP_CONTENT);
        ScrollView content = scroll(sheet);
        content.setFillViewport(false);
        GradientDrawable background = new GradientDrawable();
        float r = Expressive.dp(c, 28);
        background.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        background.setColor(Expressive.color(c, R.color.sill_low));
        content.setBackground(background);
        // Move the painted card and its children together from the first frame.
        content.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View card) {
                card.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        card.getViewTreeObserver().removeOnPreDrawListener(this);
                        if (ValueAnimator.areAnimatorsEnabled()) {
                            card.setTranslationY(card.getHeight());
                            card.animate().translationY(0).setDuration(330)
                                    .setInterpolator(new DecelerateInterpolator(1.5f)).start();
                        }
                        return true;
                    }
                });
            }

            @Override public void onViewDetachedFromWindow(View card) {
                card.animate().cancel();
                card.setTranslationY(0);
            }
        });
        content.setClipToOutline(true);
        LinearLayout backdrop = new LinearLayout(c) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                content.getLayoutParams().width = ControlRules.split(width,
                        getResources().getDisplayMetrics().density) ? width / 2 : MATCH_PARENT;
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        backdrop.setOrientation(VERTICAL);
        backdrop.setGravity(Gravity.BOTTOM | Gravity.END);
        backdrop.setOnClickListener(v -> dialog.cancel());
        backdrop.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        content.setClickable(true);
        backdrop.addView(content, MATCH_PARENT, WRAP_CONTENT);
        backdrop.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(0, bars.top, 0, 0);
            content.setPadding(bars.left, 0, bars.right,
                    Math.max(Expressive.dp(c, 16), bars.bottom));
            return WindowInsets.CONSUMED;
        });
        dialog.setContentView(backdrop);
        Window window = dialog.getWindow();
        window.setWindowAnimations(0);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.setLayout(MATCH_PARENT, MATCH_PARENT);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.36f);
        window.setDecorFitsSystemWindows(false);
        window.setNavigationBarContrastEnforced(false);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setStatusBarColor(Color.TRANSPARENT);
    }

    private void rotateGear(float angle) {
        if (gear == null) return;
        gear.animate().cancel();
        if (ValueAnimator.areAnimatorsEnabled()) {
            gear.animate().rotation(angle).setDuration(280).setInterpolator(new DecelerateInterpolator()).start();
        } else {
            gear.setRotation(0);
        }
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        return column;
    }

    private static ScrollView scroll(View child) {
        ScrollView scroll = new ScrollView(child.getContext());
        scroll.setFillViewport(true);
        scroll.addView(child, MATCH_PARENT, WRAP_CONTENT);
        return scroll;
    }

    /** Call once after the last setting, then append the footer to the returned column. */
    public LinearLayout pinFooter() {
        Context c = getContext();
        settings.setLayoutParams(new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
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
            rotateGear(60);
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
            settings.setPaddingRelative(settings.getPaddingStart(), 0, settings.getPaddingEnd(),
                    wide ? Expressive.dp(getContext(), 16) : 0);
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
