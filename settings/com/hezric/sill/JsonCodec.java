package com.hezric.sill;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

public final class JsonCodec implements Codec {
    private static final int MAX_DEPTH = 8;
    private static final Set<String> DOCUMENT_KEYS = new HashSet<>(Arrays.asList(
            "schemaVersion", "app", "settings"));
    private static final Set<String> FORBIDDEN_TOKENS = new HashSet<>(Arrays.asList(
            "password", "passwd", "pwd", "passphrase", "secret", "secrets",
            "token", "tokens", "credential", "credentials", "cookie", "cookies",
            "authorization", "bearer", "auth", "authentication", "session", "sessions",
            "apikey", "accesskey", "privatekey", "secretkey", "signingkey", "sshkey",
            "location", "locations", "latitude", "longitude", "lat", "lng", "gps",
            "geolocation", "coordinates", "coords",
            "grant", "grants", "permission", "permissions",
            "cache", "caches", "cached",
            "inferred"));
    private static final Set<String> KEY_QUALIFIERS = new HashSet<>(Arrays.asList(
            "api", "access", "private", "public", "secret", "signing", "ssh",
            "encryption", "license", "auth", "session"));

    @Override
    public byte[] exportSettings(Settings settings) throws IOException, JSONException {
        if (settings == null) throw new JSONException("missing settings");
        synchronized (settings) {
            String app = applicationId(settings);
            int version = schemaVersion(settings);
            Object snapshot = settings.snapshot();
            if (!(snapshot instanceof JSONObject)) {
                throw new JSONException("settings snapshot must be an object");
            }
            JSONObject values = (JSONObject) detach(snapshot, 2);
            settings.validate(values);
            JSONObject document = new JSONObject();
            document.put("schemaVersion", version);
            document.put("app", app);
            document.put("settings", values);
            String text = document.toString();
            if (text == null) throw new JSONException("settings cannot be serialized");
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 1 || bytes.length > MAX_BYTES) {
                throw new JSONException("settings document outside size limits");
            }
            return bytes;
        }
    }

    @Override
    public void importSettings(Settings settings, byte[] document) throws IOException, JSONException {
        if (settings == null) throw new JSONException("missing settings");
        synchronized (settings) {
            String app = applicationId(settings);
            int version = schemaVersion(settings);
            if (document == null || document.length < 1 || document.length > MAX_BYTES) {
                throw new JSONException("settings document outside size limits");
            }
            String text = decode(document);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                throw new JSONException("byte order mark is not allowed");
            }
            JSONObject root = parseObject(text);
            JSONObject detached = (JSONObject) detach(root, 1);
            String canonicalText = root.toString();
            if (canonicalText == null) throw new JSONException("settings cannot be serialized");
            if (!Arrays.equals(document, canonicalText.getBytes(StandardCharsets.UTF_8))) {
                throw new JSONException("settings document is not compact canonical JSON");
            }
            checkDocument(detached, app, version);
            JSONObject values = detached.getJSONObject("settings");
            settings.validate(values);
            settings.replace(values);
        }
    }

    private static String applicationId(Settings settings) throws JSONException {
        String app = settings.appId();
        if (app == null || app.isEmpty()) throw new JSONException("invalid application id");
        return app;
    }

    private static int schemaVersion(Settings settings) throws JSONException {
        int version = settings.version();
        if (version <= 0) throw new JSONException("schema version must be positive");
        return version;
    }

    private static void checkDocument(JSONObject root, String app, int version) throws JSONException {
        int count = 0;
        Iterator<String> keys = root.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!DOCUMENT_KEYS.contains(key)) throw new JSONException("unknown document field");
            count++;
        }
        if (count != DOCUMENT_KEYS.size() || !root.has("schemaVersion")
                || !root.has("app") || !root.has("settings")) {
            throw new JSONException("missing document field");
        }
        Object schema = root.get("schemaVersion");
        if (!(schema instanceof Integer || schema instanceof Long)) {
            throw new JSONException("schemaVersion must be an integer");
        }
        long schemaValue = ((Number) schema).longValue();
        if (schemaValue <= 0 || schemaValue > Integer.MAX_VALUE || schemaValue != version) {
            throw new JSONException("unsupported schemaVersion");
        }
        Object appValue = root.get("app");
        if (!(appValue instanceof String) || !app.equals(appValue)) {
            throw new JSONException("unexpected application id");
        }
        if (!(root.get("settings") instanceof JSONObject)) {
            throw new JSONException("settings must be an object");
        }
    }

    private static String decode(byte[] document) throws JSONException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(document)).toString();
        } catch (CharacterCodingException e) {
            JSONException invalid = new JSONException("settings document is not valid UTF-8");
            invalid.initCause(e);
            throw invalid;
        }
    }

    private static JSONObject parseObject(String text) throws JSONException {
        try {
            JSONTokener tokener = new JSONTokener(text);
            Object value = tokener.nextValue();
            if (!(value instanceof JSONObject)) {
                throw new JSONException("settings document must be an object");
            }
            if (tokener.nextClean() != 0) throw new JSONException("trailing content");
            return (JSONObject) value;
        } catch (StackOverflowError e) {
            JSONException invalid = new JSONException("JSON nesting is too deep");
            invalid.initCause(e);
            throw invalid;
        }
    }

    private static Object detach(Object value, int depth) throws JSONException {
        if (value == null || value == JSONObject.NULL) {
            throw new JSONException("null values are not allowed");
        }
        if (value instanceof JSONObject) {
            if (depth > MAX_DEPTH) throw new JSONException("settings exceed maximum depth");
            JSONObject source = (JSONObject) value;
            JSONObject copy = new JSONObject();
            Iterator<String> keys = source.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                checkFieldName(key);
                Object child = source.get(key);
                copy.put(key, detach(child, depth + 1));
            }
            return copy;
        }
        if (value instanceof JSONArray) {
            if (depth > MAX_DEPTH) throw new JSONException("settings exceed maximum depth");
            JSONArray source = (JSONArray) value;
            JSONArray copy = new JSONArray();
            for (int i = 0; i < source.length(); i++) {
                copy.put(detach(source.get(i), depth + 1));
            }
            return copy;
        }
        if (value instanceof String || value instanceof Boolean || isIntegral(value)) {
            return value;
        }
        throw new JSONException("unsupported JSON value");
    }

    private static boolean isIntegral(Object value) {
        return value instanceof Byte || value instanceof Short
                || value instanceof Integer || value instanceof Long
                || value instanceof BigInteger;
    }

    private static void checkFieldName(String key) throws JSONException {
        List<String> tokens = tokens(key);
        for (String token : tokens) {
            if (FORBIDDEN_TOKENS.contains(token)) throw new JSONException("forbidden settings field");
        }
        if (tokens.contains("key") || tokens.contains("keys")) {
            if (tokens.size() == 1) throw new JSONException("forbidden settings field");
            for (String token : tokens) {
                if (KEY_QUALIFIERS.contains(token)) {
                    throw new JSONException("forbidden settings field");
                }
            }
        }
    }

    private static List<String> tokens(String key) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!Character.isLetterOrDigit(c)) {
                flush(tokens, current);
                continue;
            }
            boolean upper = Character.isUpperCase(c);
            boolean previousLower = i > 0 && Character.isLowerCase(key.charAt(i - 1));
            boolean nextLower = i + 1 < key.length() && Character.isLowerCase(key.charAt(i + 1));
            if (upper && current.length() > 0 && (previousLower || nextLower)) {
                flush(tokens, current);
            }
            current.append(Character.toLowerCase(c));
        }
        flush(tokens, current);
        return tokens;
    }

    private static void flush(List<String> tokens, StringBuilder current) {
        if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
        }
    }
}
