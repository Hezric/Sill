package android.content;

import android.net.Uri;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;

public class ContentResolver {
    public InputStream openInputStream(Uri uri) throws FileNotFoundException {
        return null;
    }

    public OutputStream openOutputStream(Uri uri) throws FileNotFoundException {
        return null;
    }

    public OutputStream openOutputStream(Uri uri, String mode) throws FileNotFoundException {
        return null;
    }
}
