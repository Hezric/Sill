package android.app;

public class AlertDialog extends Dialog {
    private final android.widget.Button positive, neutral;
    protected AlertDialog(android.content.Context c, int theme) { this(c); }
    public AlertDialog(android.content.Context c) {
        super(c, 0);
        positive = new android.widget.Button(c);
        neutral = new android.widget.Button(c);
    }
    public android.widget.Button getButton(int which) { return which == -1 ? positive : neutral; }
    public CharSequence title, message, close, action;
    public android.content.DialogInterface.OnClickListener click;

    public static class Builder {
        private final AlertDialog dialog;
        public Builder(android.content.Context context) { dialog = new AlertDialog(context); }
        public Builder(android.content.Context context, int theme) { this(context); }
        public AlertDialog create() { return dialog; }
        public Builder setTitle(CharSequence title) { dialog.title = title; return this; }
        public Builder setMessage(CharSequence message) { dialog.message = message; return this; }
        public Builder setPositiveButton(CharSequence label, android.content.DialogInterface.OnClickListener click) {
            dialog.close = label;
            return this;
        }
        public Builder setNeutralButton(CharSequence label, android.content.DialogInterface.OnClickListener click) {
            dialog.action = label;
            dialog.click = click;
            return this;
        }
        public AlertDialog show() { return dialog; }
    }
}
