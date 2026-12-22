package android.widget;

import android.content.Context;

public class Button extends TextView {
    public boolean singleLine = true;

    public void setSingleLine(boolean value) {
        singleLine = value;
    }

    public Button(Context context) {
        super(context);
    }
}
