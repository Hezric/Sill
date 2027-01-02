package com.hezric.sill;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.ImageView;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import java.net.URI;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class Expressive {
    static final OvershootInterpolator SPRING = new OvershootInterpolator(1.4f);

    private Expressive() {}

    /** Opt in to the calibrated blue scale without changing other wallpaper hues. */
    public interface BluePalette {}

    public static int color(Context c, int role) {
        if (c instanceof BluePalette) {
            float[] hsv = new float[3];
            android.graphics.Color.colorToHSV(c.getColor(android.R.color.system_accent1_600), hsv);
            if (ControlRules.blue(hsv[0], hsv[1])) {
                if (role == R.color.sill_primary) return c.getColor(R.color.sill_blue_primary);
                if (role == R.color.sill_on_primary) return c.getColor(R.color.sill_blue_on_primary);
                if (role == R.color.sill_tonal) return c.getColor(R.color.sill_blue_tonal);
                if (role == R.color.sill_on_tonal) return c.getColor(R.color.sill_blue_on_tonal);
                if (role == R.color.sill_secondary_container) return c.getColor(R.color.sill_blue_secondary_container);
                if (role == R.color.sill_on_secondary_container) return c.getColor(R.color.sill_blue_on_secondary_container);
                if (role == R.color.sill_page) return c.getColor(R.color.sill_blue_page);
                if (role == R.color.sill_lowest) return c.getColor(R.color.sill_blue_lowest);
                if (role == R.color.sill_low) return c.getColor(R.color.sill_blue_low);
                if (role == R.color.sill_card) return c.getColor(R.color.sill_blue_card);
                if (role == R.color.sill_high) return c.getColor(R.color.sill_blue_high);
                if (role == R.color.sill_surface_container_highest) return c.getColor(R.color.sill_blue_surface_container_highest);
                if (role == R.color.sill_ink) return c.getColor(R.color.sill_blue_ink);
                if (role == R.color.sill_ink_variant) return c.getColor(R.color.sill_blue_ink_variant);
                if (role == R.color.sill_outline_variant) return c.getColor(R.color.sill_blue_outline_variant);
                if (role == R.color.sill_outline) return c.getColor(R.color.sill_blue_outline);
            }
        }
        return c.getColor(role);
    }

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable pill(Context c, int role) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color(c, role));
        d.setCornerRadius(dp(c, 32));
        return d;
    }

    private static RippleDrawable ripple(Context c, Drawable content, Drawable mask) {
        int ink = color(c, R.color.sill_ink);
        return new RippleDrawable(ColorStateList.valueOf((ink & 0xffffff) | 0x20000000), content, mask);
    }

    static Drawable circleRipple(Context c, int fillColorRes, int inset) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color(c, fillColorRes == 0 ? R.color.sill_ink : fillColorRes));
        if (fillColorRes == 0) {
            Drawable transparent = ripple(c, null, circle);
            return inset == 0 ? transparent : new InsetDrawable(transparent, dp(c, inset));
        }
        return new InsetDrawable(ripple(c, circle, null), dp(c, inset));
    }

    private static void pop(View v) {
        v.setScaleX(.94f);
        v.setScaleY(.94f);
        v.animate().scaleX(1).scaleY(1).setDuration(280).setInterpolator(SPRING).start();
    }

    public static FrameLayout petals(ViewGroup parent) {
        Context c = parent.getContext();
        FrameLayout art = new FrameLayout(c) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                super.onSizeChanged(w, h, oldW, oldH);
                path.reset();
                for (int i = 0; i < 360; i++) {
                    double a = Math.toRadians(i);
                    double scale = .46 + .035 * Math.cos(10 * a);
                    float x = w * (float) (.5 + scale * Math.cos(a));
                    float y = h * (float) (.5 + scale * Math.sin(a));
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                paint.setColor(color(c, R.color.sill_tonal));
            }

            @Override protected void onDraw(Canvas canvas) {
                canvas.drawPath(path, paint);
            }
        };
        art.setWillNotDraw(false);
        parent.addView(art, MATCH_PARENT, dp(c, 272));
        pop(art);
        return art;
    }

    private static TextView text(ViewGroup parent, CharSequence label, int size, int color) {
        Context c = parent.getContext();
        TextView v = new TextView(c);
        v.setText(label);
        v.setTextSize(size);
        v.setTextColor(color(c, color));
        v.setFontFeatureSettings("tnum");
        if (size >= 16) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        parent.addView(v, WRAP_CONTENT, WRAP_CONTENT);
        return v;
    }

    public static TextView title(ViewGroup parent, CharSequence label) {
        TextView v = text(parent, label, 25, R.color.sill_ink);
        v.setAccessibilityHeading(true);
        return v;
    }

    public static TextView badge(ViewGroup parent, CharSequence label, boolean saved) {
        TextView badge = new NativeComponents().status(parent, label, saved);
        badge.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (saved) {
            badge.setTextColor(parent.getContext().getColor(R.color.sill_success));
            pop(badge);
        }
        return badge;
    }

    private static LinearLayout row(ViewGroup parent) {
        LinearLayout row = new LinearLayout(parent.getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return row;
    }

    private static LinearLayout labeledRow(ViewGroup parent, CharSequence label, int size) {
        LinearLayout line = row(parent);
        TextView caption = text(line, label, size, R.color.sill_ink);
        if (parent.getResources().getConfiguration().fontScale >= 1.6f) {
            line.setOrientation(LinearLayout.VERTICAL);
        } else {
            stretch(caption);
        }
        return line;
    }

    private static void stretch(View view) {
        view.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
    }

    private static Button button(ViewGroup parent, CharSequence label) {
        Button b = new NativeComponents().link(parent, label);
        b.setTextSize(14);
        b.setTextColor(color(parent.getContext(), R.color.sill_primary));
        b.setMinimumWidth(dp(parent.getContext(), 48));
        b.setGravity(Gravity.CENTER);
        b.setFontFeatureSettings("tnum");
        b.setLayoutParams(new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        return b;
    }

    public static Button action(ViewGroup parent, CharSequence label) {
        Context c = parent.getContext();
        Button b = button(parent, label);
        b.setMinHeight(dp(c, 48));
        b.setMinWidth(dp(c, 48));
        b.setLetterSpacing(0);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setPaddingRelative(dp(c, 10), 0, dp(c, 10), 0);
        b.setBackground(ripple(c, null, pill(c, R.color.sill_ink)));
        return b;
    }

    public static LinearLayout segments(ViewGroup parent, CharSequence[] labels, int selected,
                                        IntConsumer changed) {
        if (labels.length < 2 || selected < 0 || selected >= labels.length) {
            throw new IllegalArgumentException("Invalid segment selection");
        }
        Context c = parent.getContext();
        LinearLayout group = row(parent);
        boolean stack = c.getResources().getConfiguration().fontScale >= 1.6f;
        if (stack) group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(pill(c, R.color.sill_card));
        int pad = dp(c, 4);
        group.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            Button b = button(group, labels[i]);
            b.setTextSize(13);
            if (stack) b.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            else stretch(b);
            b.setOnClickListener(v -> {
                if (v.isSelected()) return;
                select(group, index);
                pop(v);
                changed.accept(index);
            });
        }
        select(group, selected);
        return group;
    }

    private static void select(LinearLayout group, int index) {
        Context c = group.getContext();
        for (int i = 0; i < group.getChildCount(); i++) {
            Button b = (Button) group.getChildAt(i);
            boolean active = i == index;
            b.setSelected(active);
            b.setBackground(active ? pill(c, R.color.sill_primary) : null);
            b.setTextColor(color(c, active ? R.color.sill_on_primary : R.color.sill_ink_variant));
        }
    }

    public static Switch toggle(ViewGroup parent, CharSequence label, boolean enabled,
                                Consumer<Boolean> changed) {
        Context c = parent.getContext();
        Switch control = new Switch(c);
        control.setText(label);
        control.setTextSize(16);
        control.setTextColor(color(c, R.color.sill_ink));
        control.setMinHeight(dp(c, 48));
        control.setSwitchPadding(dp(c, 8));
        control.setSwitchMinWidth(dp(c, 52));
        int[][] states = {{android.R.attr.state_checked}, {}};
        control.setTrackTintList(new ColorStateList(states,
                new int[] {color(c, R.color.sill_primary), color(c, R.color.sill_outline_variant)}));
        control.setThumbTintList(new ColorStateList(states,
                new int[] {color(c, R.color.sill_on_primary), color(c, R.color.sill_outline)}));
        control.setChecked(enabled);
        control.setOnCheckedChangeListener((v, checked) -> changed.accept(checked));
        parent.addView(control, MATCH_PARENT, WRAP_CONTENT);
        return control;
    }

    public static boolean access(ViewGroup parent, CharSequence label, CharSequence grantLabel,
                                 boolean granted, Boolean preference, Runnable request,
                                 Consumer<Boolean> changed) {
        boolean enabled = ControlRules.enabled(granted, preference);
        if (granted) {
            toggle(parent, label, enabled, changed);
        } else {
            LinearLayout line = labeledRow(parent, label, 16);
            action(line, grantLabel).setOnClickListener(v -> request.run());
        }
        return enabled;
    }

    public static Button tile(ViewGroup parent, CharSequence label, int icon, boolean selected,
                              boolean first, boolean last) {
        return tile(parent, label, icon, selected, first, last, false);
    }

    public static Button tile(ViewGroup parent, CharSequence label, int icon, boolean selected,
                              boolean first, boolean last, boolean animate) {
        Context c = parent.getContext();
        Button b = button(parent, label);
        b.setSelected(selected);
        b.setTextSize(13);
        b.setLetterSpacing(0);
        b.setIncludeFontPadding(false);
        b.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 64));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(0, dp(c, 6), 0, dp(c, 6));
        Drawable image = c.getDrawable(icon).mutate();
        image.setBounds(0, 0, dp(c, 26), dp(c, 26));
        b.setCompoundDrawables(null, image, null, null);
        b.setCompoundDrawablePadding(dp(c, 3));
        GradientDrawable shape = new GradientDrawable();
        int base = color(c, R.color.sill_high), accent = color(c, R.color.sill_primary);
        int ink = color(c, R.color.sill_ink), active = color(c, R.color.sill_on_primary);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(((selected ? active : accent) & 0xffffff) | 0x26000000), shape, null));
        float left = dp(c, first ? 22 : 7), right = dp(c, last ? 22 : 7), radius = dp(c, 28);
        float[] corners = new float[8];
        android.animation.ArgbEvaluator colors = new android.animation.ArgbEvaluator();
        android.animation.ValueAnimator motion = android.animation.ValueAnimator.ofFloat(0, 1);
        motion.setDuration(280);
        motion.setInterpolator(SPRING);
        motion.addUpdateListener(a -> {
            float f = selected ? a.getAnimatedFraction() : 1 - a.getAnimatedFraction();
            float tone = Math.max(0, Math.min(1, f));
            corners[0] = corners[1] = corners[6] = corners[7] = left + f * (radius - left);
            corners[2] = corners[3] = corners[4] = corners[5] = right + f * (radius - right);
            shape.setCornerRadii(corners);
            shape.setColor((int) colors.evaluate(tone, base, accent));
            int tint = (int) colors.evaluate(tone, ink, active);
            image.setTint(tint);
            b.setTextColor(tint);
        });
        if (animate && android.animation.ValueAnimator.areAnimatorsEnabled()) motion.start();
        else motion.setCurrentFraction(1);
        return b;
    }

    public static void groupSurface(View view, boolean first, boolean last) {
        Context c = view.getContext();
        float top = dp(c, first ? 22 : 6), bottom = dp(c, last ? 22 : 6);
        surface(view, R.color.sill_card, top, top, bottom, bottom);
    }

    private static void surface(View view, int role, float a, float b, float d, float e) {
        Context c = view.getContext();
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadii(new float[]{a,a,b,b,d,d,e,e});
        shape.setColor(color(c, role));
        view.setBackground(shape);
    }

    public static void items(ViewGroup parent, View[] items, CharSequence more, CharSequence less) {
        for (int i = 0; i < items.length; i++) {
            parent.addView(items[i]);
            if (i >= 2) items[i].setVisibility(View.GONE);
        }
        if (items.length <= 2) return;
        Button expand = button(parent, more);
        expand.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        expand.setOnClickListener(v -> {
            boolean show = items[2].getVisibility() == View.GONE;
            for (int i = 2; i < items.length; i++) {
                items[i].setVisibility(show ? View.VISIBLE : View.GONE);
            }
            expand.setText(show ? less : more);
            pop(expand);
        });
    }

    public static SeekBar stepper(ViewGroup parent, CharSequence label, int min, int max,
                                  int value, IntConsumer changed) {
        ControlRules.validate(min, max, value);
        Context c = parent.getContext();
        LinearLayout line = labeledRow(parent, label, 14);
        LinearLayout steps = row(line);
        steps.setLayoutParams(new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        steps.setBackground(pill(c, R.color.sill_card));
        Button minus = button(steps, "−");
        TextView readout = text(steps, Integer.toString(value), 16, R.color.sill_ink);
        Button plus = button(steps, "+");
        minus.setContentDescription(label + " −");
        plus.setContentDescription(label + " +");
        SeekBar bar = new SeekBar(c);
        bar.setContentDescription(label);
        bar.setMinHeight(dp(c, 48));
        if (max < 0) bar.setMin(min);
        bar.setMax(max);
        bar.setMin(min);
        bar.setKeyProgressIncrement(1);
        bar.setProgress(value);
        GradientDrawable track = pill(c, R.color.sill_tonal);
        track.setSize(-1, dp(c, 13));
        ClipDrawable fill = new ClipDrawable(pill(c, R.color.sill_primary),
                Gravity.LEFT, ClipDrawable.HORIZONTAL);
        LayerDrawable layers = new LayerDrawable(new Drawable[] {track, fill});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        for (int i = 0; i < 2; i++) {
            layers.setLayerHeight(i, dp(c, 13));
            layers.setLayerGravity(i, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL);
        }
        bar.setProgressDrawable(layers);
        ColorStateList accent = ColorStateList.valueOf(color(c, R.color.sill_primary));
        bar.setProgressTintList(accent);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(color(c, R.color.sill_tonal)));
        GradientDrawable thumb = pill(c, R.color.sill_primary);
        thumb.setSize(dp(c, 6), dp(c, 31));
        bar.setThumb(thumb);
        bar.setThumbOffset(dp(c, 3));
        bar.setThumbTintList(accent);
        if (max - min <= 64) {
            GradientDrawable tick = pill(c, R.color.sill_outline);
            tick.setSize(dp(c, 2), dp(c, 2));
            bar.setTickMark(tick);
        }
        minus.setEnabled(value > min);
        plus.setEnabled(value < max);
        minus.setOnClickListener(v -> bar.incrementProgressBy(-1));
        plus.setOnClickListener(v -> bar.incrementProgressBy(1));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int current, boolean user) {
                readout.setText(Integer.toString(current));
                minus.setEnabled(current > min);
                plus.setEnabled(current < max);
                changed.accept(current);
            }

            @Override public void onStartTrackingTouch(SeekBar view) {}
            @Override public void onStopTrackingTouch(SeekBar view) {}
        });
        parent.addView(bar, MATCH_PARENT, dp(c, 48));
        return bar;
    }

    /** A scrollable two-action notice. Dismiss before handing control back to the host. */
    public static Dialog choiceDialog(Context c, CharSequence heading, CharSequence message,
                                      CharSequence primary, Runnable accept,
                                      CharSequence secondary, Runnable alternate) {
        Dialog dialog = new Dialog(c, 0);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        int gap = dp(c, 24);
        body.setPadding(gap, gap, gap, dp(c, 16));
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
        text(body, heading, 20, R.color.sill_ink).setAccessibilityHeading(true);
        text(body, message, 15, R.color.sill_ink_variant).setPadding(0, dp(c, 12), 0, dp(c, 16));
        Button first = action(body, primary);
        first.setBackground(ripple(c, pill(c, R.color.sill_primary), null));
        first.setTextColor(color(c, R.color.sill_on_primary));
        Button second = action(body, secondary);
        for (Button button : new Button[]{first, second}) {
            button.setSingleLine(false);
            button.getLayoutParams().width = MATCH_PARENT;
            button.setOnClickListener(v -> {
                dialog.dismiss();
                (v == first ? accept : alternate).run();
            });
        }
        dialog.setContentView(scroll);
        dialog.getWindow().setBackgroundDrawable(pill(c, R.color.sill_low));
        int width = c.getResources().getConfiguration().screenWidthDp;
        dialog.getWindow().setLayout(dp(c, Math.max(1, Math.min(400, width - 48))), WRAP_CONTENT);
        dialog.show();
        return dialog;
    }

    public static AlertDialog shizukuNotice(Context c, CharSequence title, CharSequence message,
                                             CharSequence close, CharSequence actionLabel, Runnable action) {
        if ((actionLabel == null) != (action == null)) throw new IllegalArgumentException("Incomplete action");
        AlertDialog.Builder dialog = new AlertDialog.Builder(c).setTitle(title).setMessage(message)
                .setPositiveButton(close, null);
        if (action != null) dialog.setNeutralButton(actionLabel, (d, which) -> action.run());
        AlertDialog notice = dialog.show();
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button button = notice.getButton(which);
            if (button != null) {
                button.setBackground(ripple(c, null, pill(c, R.color.sill_ink)));
                button.setTextColor(color(c, R.color.sill_primary));
            }
        }
        return notice;
    }

    private static CharSequence displayVersion(CharSequence version) {
        if (version != null && version.length() > 0 && (version.charAt(0) == 'v' || version.charAt(0) == 'V'))
            return version.subSequence(1, version.length());
        return version;
    }

    public static AlertDialog aboutDialog(Context c, CharSequence app, CharSequence version,
                                         CharSequence subtitle, String repository, CharSequence githubLabel,
                                         CharSequence close, CharSequence noBrowser) {
        // Keep the original return type while replacing the platform content after creation.
        AboutDialog dialog = new AboutDialog(c);
        dialog.create();
        showAbout(c, dialog, app, version, subtitle, 0, repository, githubLabel, close, noBrowser);
        return dialog;
    }

    private static final class AboutDialog extends AlertDialog {
        Button repositoryButton;
        LinearLayout sheet;

        @Override public void cancel() {
            AdaptiveScreen.slideOut(sheet, super::cancel);
        }

        AboutDialog(Context c) {
            super(c, android.R.style.Theme_Material_NoActionBar);
        }

        @Override public Button getButton(int which) {
            return which == BUTTON_NEUTRAL ? repositoryButton : super.getButton(which);
        }
    }

    public static Dialog aboutSheet(Context c, CharSequence app, CharSequence version, CharSequence subtitle,
                                    int iconRes, String repository, CharSequence close, CharSequence noBrowser) {
        return showAbout(c, null, app, version, subtitle, iconRes,
                repository, null, close, noBrowser);
    }

    private static Dialog showAbout(Context c, AboutDialog legacy, CharSequence app, CharSequence version,
                                    CharSequence subtitle, int iconRes,
                                    String repository, CharSequence linkLabel, CharSequence close, CharSequence noBrowser) {
        URI url = URI.create(repository);
        if (!"https".equals(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null)
            throw new IllegalArgumentException("Expected an HTTPS repository URL");
        LinearLayout sheet = new LinearLayout(c);
        sheet.setOrientation(LinearLayout.VERTICAL);
        Dialog dialog = legacy;
        if (legacy == null) dialog = AdaptiveScreen.makeSheet(sheet, null, close);
        else {
            legacy.sheet = sheet;
            AdaptiveScreen.configureSheet(legacy, sheet, null, close);
        }

        int gap = dp(c, 20), small = dp(c, 8);
        LinearLayout body = row(sheet);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(gap, 0, gap, 0);
        if (iconRes != 0) {
            ImageView emblem = new ImageView(c);
            emblem.setImageResource(iconRes);
            emblem.setBackground(pill(c, R.color.sill_tonal));
            int pad = dp(c, 12);
            emblem.setPadding(pad, pad, pad, pad);
            body.addView(emblem, dp(c, 88), dp(c, 88));
        }
        TextView name = title(body, app);
        name.setGravity(Gravity.CENTER);
        name.setTextSize(24);
        name.setPadding(0, small, 0, small);
        TextView tag = text(body, displayVersion(version), 13, R.color.sill_on_tonal);
        tag.setBackground(pill(c, R.color.sill_tonal));
        tag.setPadding(dp(c, 12), small / 2, dp(c, 12), small / 2);
        TextView summary = text(body, subtitle, 14, R.color.sill_ink_variant);
        summary.setGravity(Gravity.CENTER);
        summary.setPadding(0, dp(c, 12), 0, gap);
        Button link = action(body, linkLabel == null ? url.getRawAuthority() + url.getRawPath() : linkLabel);
        link.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        link.setBackground(ripple(c, pill(c, R.color.sill_tonal), null));
        link.setTextColor(color(c, R.color.sill_on_tonal));
        link.setPadding(dp(c, 12), small, dp(c, 12), small);
        link.setCompoundDrawablePadding(small);
        link.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(c, R.drawable.sill_github, R.color.sill_on_tonal),
                null, icon(c, R.drawable.sill_external, R.color.sill_on_tonal), null);
        if (legacy != null) legacy.repositoryButton = link;
        link.setOnClickListener(v -> {
            try {
                c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(repository)));
            } catch (ActivityNotFoundException missing) {
                Toast.makeText(c, noBrowser, Toast.LENGTH_SHORT).show();
            }
            if (legacy != null) legacy.dismiss();
        });
        dialog.show();
        return dialog;
    }

    private static Drawable icon(Context c, int res, int role) {
        Drawable icon = c.getDrawable(res).mutate();
        icon.setTint(color(c, role));
        return icon;
    }

    private static void cardRow(LinearLayout line, boolean first, boolean last) {
        Context c = line.getContext();
        groupSurface(line, first, last);
        line.setMinimumHeight(dp(c, 54));
        line.setPaddingRelative(dp(c, 13), 0, dp(c, 13), 0);
        if (!first) ((LinearLayout.LayoutParams) line.getLayoutParams()).topMargin = dp(c, 2);
    }

    public static LinearLayout footer(ViewGroup parent, CharSequence backupLabel, CharSequence importLabel,
                                      Runnable restore, CharSequence exportLabel, Runnable export,
                                      CharSequence aboutLabel, CharSequence version, Runnable showAbout) {
        Context c = parent.getContext();
        LinearLayout group = new LinearLayout(c);
        group.setOrientation(LinearLayout.VERTICAL);
        cardRow(backup(group, backupLabel, importLabel, restore, exportLabel, export), true, false);
        LinearLayout about = new SettingsRow(c, aboutLabel);
        group.addView(about, MATCH_PARENT, WRAP_CONTENT);
        cardRow(about, false, true);
        TextView detail = text(about, displayVersion(version), 14, R.color.sill_ink_variant);
        detail.setCompoundDrawablePadding(dp(c, 4));
        detail.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                icon(c, R.drawable.sill_chevron, R.color.sill_ink_variant), null);
        about.setOnClickListener(v -> showAbout.run());
        about.setForeground(ripple(c, null, null));
        about.setClipToOutline(true);
        parent.addView(group, MATCH_PARENT, WRAP_CONTENT);
        return group;
    }

    public static StepperRow stepperRow(LinearLayout parent, CharSequence label, int min, int max,
                                        int value, boolean first, boolean last, IntConsumer changed) {
        ControlRules.validate(min, max, value);
        StepperRow line = new StepperRow(parent.getContext(), label, min, max, value, changed);
        parent.addView(line, MATCH_PARENT, WRAP_CONTENT);
        cardRow(line, first, last);
        return line;
    }

    private static class SettingsRow extends LinearLayout {
        SettingsRow(Context c, CharSequence label) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            stretch(text(this, label, 16, R.color.sill_ink));
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int needed = getPaddingLeft() + getPaddingRight();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
                needed += child.getMeasuredWidth();
            }
            boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                    && needed > MeasureSpec.getSize(widthSpec);
            setOrientation(stack ? VERTICAL : HORIZONTAL);
            LayoutParams caption = (LayoutParams) getChildAt(0).getLayoutParams();
            caption.width = stack ? MATCH_PARENT : 0;
            caption.weight = stack ? 0 : 1;
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    public static final class StepperRow extends SettingsRow {
        private final int min, max;
        private final Button minus, plus;
        private final TextView number;
        private int value;

        private StepperRow(Context c, CharSequence label, int min, int max, int initial, IntConsumer changed) {
            super(c, label);
            this.min = min;
            this.max = max;
            LinearLayout steps = row(this);
            steps.setLayoutParams(new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
            minus = action(steps, "−");
            number = text(steps, "", 16, R.color.sill_ink);
            number.setMinWidth(dp(c, 32));
            number.setGravity(Gravity.CENTER);
            number.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            plus = action(steps, "+");
            minus.setContentDescription(label + " −");
            plus.setContentDescription(label + " +");
            for (Button button : new Button[] {minus, plus}) {
                button.setLayoutParams(new LayoutParams(dp(c, 48), dp(c, 48)));
                button.setBackground(circleRipple(c, R.color.sill_tonal, 8));
                button.setPadding(0, 0, 0, 0);
                button.setTextColor(color(c, R.color.sill_on_tonal));
                button.setTextSize(20);
                button.setOnClickListener(v -> {
                    if (!v.isEnabled()) return;
                    setValue(value + (v == plus ? 1 : -1));
                    changed.accept(value);
                });
            }
            setValue(initial);
        }

        /** Bind restored state without reporting a user change. */
        public void setValue(int next) {
            ControlRules.validate(min, max, next);
            setEditable(true);
            value = next;
            number.setText(Integer.toString(next));
            minus.setEnabled(next > min);
            plus.setEnabled(next < max);
            minus.setAlpha(next > min ? 1f : .35f);
            plus.setAlpha(next < max ? 1f : .35f);
        }

        /** Show an external value or placeholder without changing the editable range or value. */
        public void setReadOnlyValue(CharSequence display) {
            setEditable(false);
            number.setText(display);
            minus.setEnabled(false);
            plus.setEnabled(false);
            minus.setAlpha(.35f);
            plus.setAlpha(.35f);
        }

        private void setEditable(boolean editable) {
            setEnabled(editable);
            getChildAt(0).setEnabled(editable);
            number.setEnabled(editable);
            getChildAt(0).setAlpha(editable ? 1f : .55f);
            number.setAlpha(editable ? 1f : .55f);
        }
    }

    public static LinearLayout backup(ViewGroup parent, CharSequence label, CharSequence importLabel,
                                      Runnable restore, CharSequence exportLabel, Runnable export) {
        LinearLayout line = new SettingsRow(parent.getContext(), label);
        parent.addView(line, MATCH_PARENT, WRAP_CONTENT);
        action(line, importLabel).setOnClickListener(v -> restore.run());
        action(line, exportLabel).setOnClickListener(v -> export.run());
        return line;
    }
}
