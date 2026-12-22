package com.hezric.sill;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.io.IOException;
import org.json.JSONException;

public interface Transfer {
    Intent createDocument();
    Intent openDocument();
    void write(Context context, Uri destination) throws IOException, JSONException;
    void read(Context context, Uri source) throws IOException, JSONException;
}
