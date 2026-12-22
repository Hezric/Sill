package com.hezric.sill;

import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

public interface Components {
    ViewGroup shell(ViewGroup parent);
    TextView heading(ViewGroup column, CharSequence text);
    ViewGroup card(ViewGroup column);
    TextView status(ViewGroup card, CharSequence label, boolean active);
    Button action(ViewGroup card, CharSequence label, boolean primary);
    ViewGroup actions(ViewGroup card, View... buttons);
    Button link(ViewGroup card, CharSequence label);
}
