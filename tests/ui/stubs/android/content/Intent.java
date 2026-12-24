package android.content;

public class Intent {
    public final String action;
    public final android.net.Uri data;
    public Intent(String action, android.net.Uri data) { this.action = action; this.data = data; }
}
