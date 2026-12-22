package com.hezric.sill;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;
import org.json.JSONException;

/**
 * Human-facing settings transfer through the system document picker. The URI
 * passed to {@link #write} or {@link #read} must be the content URI returned by
 * the corresponding pending picker request. Both methods block; call them from
 * a worker thread.
 */
public final class SafTransfer implements Transfer {
    private static final String MIME_TYPE = "application/json";
    private static final String SUGGESTED_NAME = "settings.json";

    private final Codec codec;
    private final Settings settings;

    public SafTransfer(Codec codec, Settings settings) {
        this.codec = Objects.requireNonNull(codec, "codec");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public Intent createDocument() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(MIME_TYPE);
        intent.putExtra(Intent.EXTRA_TITLE, SUGGESTED_NAME);
        return intent;
    }

    @Override
    public Intent openDocument() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(MIME_TYPE);
        return intent;
    }

    @Override
    public void write(Context context, Uri destination) throws IOException, JSONException {
        requireContentUri(destination);
        Objects.requireNonNull(context, "context");
        byte[] document = codec.exportSettings(settings);
        if (document == null || document.length < 1 || document.length > Codec.MAX_BYTES) {
            throw new IOException("Exported document outside allowed size");
        }
        ContentResolver resolver = resolver(context);
        OutputStream stream;
        try {
            stream = resolver.openOutputStream(destination, "wt");
        } catch (SecurityException e) {
            throw new IOException("Provider denied writing document", e);
        }
        if (stream == null) {
            throw new IOException("Provider returned no output stream");
        }
        try (OutputStream out = stream) {
            out.write(document);
            out.flush();
        } catch (IOException e) {
            throw new IOException("Provider failed writing document", e);
        }
    }

    @Override
    public void read(Context context, Uri source) throws IOException, JSONException {
        requireContentUri(source);
        Objects.requireNonNull(context, "context");
        ContentResolver resolver = resolver(context);
        InputStream stream;
        try {
            stream = resolver.openInputStream(source);
        } catch (SecurityException e) {
            throw new IOException("Provider denied reading document", e);
        }
        if (stream == null) {
            throw new IOException("Provider returned no input stream");
        }
        byte[] document;
        try (InputStream in = stream) {
            document = readCapped(in, Codec.MAX_BYTES + 1);
        } catch (IOException e) {
            throw new IOException("Provider failed reading document", e);
        }
        if (document.length > Codec.MAX_BYTES) {
            throw new IOException("Document exceeds allowed size");
        }
        codec.importSettings(settings, document);
    }

    private static ContentResolver resolver(Context context) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        if (resolver == null) {
            throw new IOException("Content resolver unavailable");
        }
        return resolver;
    }

    private static void requireContentUri(Uri uri) throws IOException {
        if (uri == null || !"content".equals(uri.getScheme())
                || uri.getAuthority() == null || uri.getAuthority().isEmpty()) {
            throw new IOException("Only content URIs are accepted");
        }
    }

    private static byte[] readCapped(InputStream in, int limit) throws IOException {
        byte[] buffer = new byte[Math.min(limit, 8192)];
        byte[] data = new byte[0];
        int total = 0;
        while (total < limit) {
            int read = in.read(buffer, 0, Math.min(buffer.length, limit - total));
            if (read < 0) {
                break;
            }
            if (read == 0) {
                continue;
            }
            int next = total + read;
            if (next > data.length) {
                byte[] grown = new byte[Math.max(next, Math.min(limit, Math.max(data.length * 2, 1024)))];
                System.arraycopy(data, 0, grown, 0, total);
                data = grown;
            }
            System.arraycopy(buffer, 0, data, total, read);
            total = next;
        }
        byte[] result = new byte[total];
        System.arraycopy(data, 0, result, 0, total);
        return result;
    }
}
