package com.hezric.sill;

import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

public interface Components {
    ViewGroup shell(ViewGroup parent);
    ViewGroup card(ViewGroup column);
    TextView status(ViewGroup card, CharSequence label, boolean active);
    Button action(ViewGroup card, CharSequence label, boolean primary);
    Button link(ViewGroup card, CharSequence label);
}
