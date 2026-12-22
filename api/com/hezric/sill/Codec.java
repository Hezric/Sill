package com.hezric.sill;

import java.io.IOException;
import org.json.JSONException;

public interface Codec {
    int MAX_BYTES = 65536;
    byte[] exportSettings(Settings settings) throws IOException, JSONException;
    void importSettings(Settings settings, byte[] document) throws IOException, JSONException;
}
