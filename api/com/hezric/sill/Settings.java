package com.hezric.sill;

import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

public interface Settings {
    String appId();
    int version();
    JSONObject snapshot() throws IOException;
    void validate(JSONObject values) throws JSONException;
    void replace(JSONObject validated) throws IOException;
}
