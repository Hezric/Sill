package com.hezric.sill;

import android.content.Context;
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

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable pill(Context c, int role) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(c.getColor(role));
        d.setCornerRadius(dp(c, 32));
        return d;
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
                paint.setColor(c.getColor(R.color.sill_tonal));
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
        v.setTextColor(c.getColor(color));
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
        b.setGravity(Gravity.CENTER);
        b.setFontFeatureSettings("tnum");
        b.setLayoutParams(new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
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
            b.setTextColor(c.getColor(active ? R.color.sill_on_primary : R.color.sill_ink_variant));
        }
    }

    public static Switch toggle(ViewGroup parent, CharSequence label, boolean enabled,
                                Consumer<Boolean> changed) {
        Context c = parent.getContext();
        Switch control = new Switch(c);
        control.setText(label);
        control.setTextSize(16);
        control.setTextColor(c.getColor(R.color.sill_ink));
        control.setMinHeight(dp(c, 48));
        control.setSwitchPadding(dp(c, 8));
        control.setSwitchMinWidth(dp(c, 52));
        int[][] states = {{android.R.attr.state_checked}, {}};
        control.setTrackTintList(new ColorStateList(states,
                new int[] {c.getColor(R.color.sill_primary), c.getColor(R.color.sill_outline_variant)}));
        control.setThumbTintList(new ColorStateList(states,
                new int[] {c.getColor(R.color.sill_on_primary), c.getColor(R.color.sill_outline)}));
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
            new NativeComponents().action(line, grantLabel, false).setOnClickListener(v -> request.run());
        }
        return enabled;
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
        ColorStateList accent = ColorStateList.valueOf(c.getColor(R.color.sill_primary));
        bar.setProgressTintList(accent);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(c.getColor(R.color.sill_tonal)));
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

    public static LinearLayout backup(ViewGroup parent, CharSequence label, CharSequence importLabel,
                                      Runnable restore, CharSequence exportLabel, Runnable export) {
        LinearLayout line = labeledRow(parent, label, 16);
        button(line, importLabel).setOnClickListener(v -> restore.run());
        button(line, exportLabel).setOnClickListener(v -> export.run());
        return line;
    }
}
