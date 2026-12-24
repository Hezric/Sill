package android.app;

public class AlertDialog {
    public CharSequence title, message, close, action;
    public android.content.DialogInterface.OnClickListener click;

    public static class Builder {
        private final AlertDialog dialog = new AlertDialog();
        public Builder(android.content.Context context) {}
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
