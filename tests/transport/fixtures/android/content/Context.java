package android.content;

import java.io.File;

public class Context {
    public String packageName = "org.example.clock";
    public ContentResolver contentResolver;
    public File externalFilesDir;

    public String getPackageName() {
        return packageName;
    }

    public Context getApplicationContext() {
        return this;
    }

    public ContentResolver getContentResolver() {
        return contentResolver;
    }

    public File getExternalFilesDir(String type) {
        return externalFilesDir;
    }
}
