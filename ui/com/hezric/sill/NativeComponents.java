package com.hezric.sill;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class NativeComponents implements Components {
    @Override
    public ViewGroup shell(ViewGroup parent) {
        Context context = parent.getContext();
        ScrollView shell = (ScrollView) LayoutInflater.from(context)
                .inflate(R.layout.sill_shell, parent, false);
        int baseLeft = shell.getPaddingLeft();
        int baseTop = shell.getPaddingTop();
        int baseRight = shell.getPaddingRight();
        int baseBottom = shell.getPaddingBottom();
        shell.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(baseLeft + bars.left, baseTop + bars.top,
                    baseRight + bars.right, baseBottom + bars.bottom);
            return WindowInsets.CONSUMED;
        });
        parent.addView(shell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return shell.findViewById(R.id.sill_column);
    }

    @Override
    public ViewGroup card(ViewGroup column) {
        Context context = column.getContext();
        Resources resources = context.getResources();
        int space = resources.getDimensionPixelSize(R.dimen.sill_space);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.sill_card);
        card.setPaddingRelative(space, space, space, space);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = space;
        column.addView(card, params);
        return card;
    }

    @Override
    public TextView status(ViewGroup card, CharSequence label, boolean active) {
        Context context = card.getContext();
        Resources resources = context.getResources();
        int space = resources.getDimensionPixelSize(R.dimen.sill_space);
        TextView status = new TextView(context);
        status.setText(label);
        status.setTextColor(context.getColor(R.color.sill_ink));
        status.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        status.setBackgroundResource(R.drawable.sill_status);
        Drawable dot = context.getDrawable(R.drawable.sill_dot);
        if (dot != null) {
            dot = dot.mutate();
            dot.setTint(context.getColor(active ? R.color.sill_primary : R.color.sill_outline));
            status.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
            status.setCompoundDrawablePadding(space / 2);
        }
        status.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        status.setClickable(false);
        status.setLongClickable(false);
        status.setFocusable(false);
        status.setFocusableInTouchMode(false);
        status.setSelected(active);
        status.setTextIsSelectable(false);
        status.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = space / 2;
        params.gravity = Gravity.START;
        card.addView(status, params);
        return status;
    }

    @Override
    public Button action(ViewGroup card, CharSequence label, boolean primary) {
        Context context = card.getContext();
        Resources resources = context.getResources();
        int space = resources.getDimensionPixelSize(R.dimen.sill_space);
        int target = resources.getDimensionPixelSize(R.dimen.sill_target);
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setBackgroundResource(primary ? R.drawable.sill_primary : R.drawable.sill_tonal);
        ColorStateList labelColors = context.getColorStateList(
                primary ? R.color.sill_primary_label : R.color.sill_tonal_label);
        button.setTextColor(labelColors);
        button.setMinHeight(target);
        button.setMinWidth(target);
        button.setPaddingRelative(space, 0, space, 0);
        button.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = space;
        card.addView(button, params);
        return button;
    }

    @Override
    public Button link(ViewGroup card, CharSequence label) {
        Context context = card.getContext();
        Resources resources = context.getResources();
        int space = resources.getDimensionPixelSize(R.dimen.sill_space);
        int target = resources.getDimensionPixelSize(R.dimen.sill_target);
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setBackground(null);
        button.setTextColor(context.getColorStateList(R.color.sill_link_label));
        button.setMinHeight(target);
        button.setMinWidth(target);
        button.setPaddingRelative(0, 0, 0, 0);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = space / 2;
        params.gravity = Gravity.START;
        card.addView(button, params);
        return button;
    }
}
