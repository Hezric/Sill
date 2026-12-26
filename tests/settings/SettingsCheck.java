package com.hezric.sill;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class SettingsCheck {
    private static final String APP = "org.example.clock";
    private static final Pattern TAG = Pattern.compile("[a-z0-9-]{1,16}");
    private static final Set<String> MODES = new HashSet<>(Arrays.asList("auto", "manual", "off"));
    private static final Set<String> TOP_FIELDS = new HashSet<>(Arrays.asList(
            "enabled", "times", "mode", "tags"));
    private static final Set<String> TIME_FIELDS = new HashSet<>(Arrays.asList("start", "end"));

    private interface Body {
        void run() throws Exception;
    }

    private static int passed;

    public static void main(String[] args) throws Exception {
        test("SAF and managed transfer round trip", SettingsCheck::transports);
        test("valid round trip and documented example", SettingsCheck::validRoundTrip);
        test("bidirectional allowlist rejects invalid export snapshots", SettingsCheck::invalidExport);
        test("detached snapshot passed to validate", SettingsCheck::detachedSnapshot);
        test("wrapper, canonical, encoding and syntax rejection", SettingsCheck::invalidDocument);
        test("credential and sensitive fields rejected both directions", SettingsCheck::credentials);
        test("benign key names remain allowed", SettingsCheck::benignKeys);
        test("coercion, fractional numbers, nulls and ranges rejected", SettingsCheck::typesAndRanges);
        test("bounded list count and format rejected both directions", SettingsCheck::boundedList);
        test("depth boundary eight and adversarial parser depth", SettingsCheck::depth);
        test("byte capacity boundary is inclusive and equal on both paths", SettingsCheck::capacity);
        test("atomic replace preserves old state on failure", SettingsCheck::atomicFailure);
        test("replace is called exactly once after all checks", SettingsCheck::replaceOnce);
        test("writers are serialized per store", SettingsCheck::serializedWriters);
        test("invalid settings metadata is rejected", SettingsCheck::badMetadata);
        System.out.println("SettingsCheck: " + passed + " tests passed");
    }

    private static void test(String name, Body body) throws Exception {
        try {
            body.run();
            passed++;
            System.out.println("ok " + name);
        } catch (Throwable failure) {
            throw new AssertionError(name + " failed: " + failure, failure);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void expectRejected(String label, Body body) throws Exception {
        try {
            body.run();
        } catch (JSONException | IOException expected) {
            return;
        }
        throw new AssertionError(label + ": expected JSONException or IOException");
    }

    private static void expectIoFailure(String label, Body body) throws Exception {
        try {
            body.run();
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError(label + ": expected IOException");
    }

    private static JSONObject validValues() {
        JSONObject times = new JSONObject();
        times.put("start", 480);
        times.put("end", 1080);
        JSONArray tags = new JSONArray();
        tags.put("work");
        tags.put("home");
        JSONObject values = new JSONObject();
        values.put("enabled", true);
        values.put("times", times);
        values.put("mode", "auto");
        values.put("tags", tags);
        return values;
    }

    private static JSONObject copy(JSONObject value) {
        return new JSONObject(value.toString());
    }

    private static byte[] document(int version, String app, Object settings) {
        JSONObject root = new JSONObject();
        root.put("schemaVersion", version);
        root.put("app", app);
        root.put("settings", settings);
        return canonical(parse(root));
    }

    private static JSONObject parse(JSONObject value) {
        return new JSONObject(value.toString());
    }

    private static byte[] canonical(JSONObject root) {
        String normalized = new JSONObject(root.toString()).toString();
        return normalized.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] bytes(JSONObject values) {
        return document(1, APP, values);
    }

    private static void exactKeys(JSONObject object, Set<String> expected) throws JSONException {
        int count = 0;
        Iterator<String> keys = object.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!expected.contains(key)) throw new JSONException("unknown field: " + key);
            count++;
        }
        if (count != expected.size()) throw new JSONException("missing field");
        for (String key : expected) {
            if (!object.has(key)) throw new JSONException("missing field: " + key);
        }
    }

    private static int boundedInteger(Object value, int min, int max, String field)
            throws JSONException {
        if (!(value instanceof Integer || value instanceof Long)) {
            throw new JSONException(field + " must be an integer");
        }
        long number = ((Number) value).longValue();
        if (number < min || number > max) throw new JSONException(field + " out of range");
        return (int) number;
    }

    private static final class ClockSettings implements Settings {
        private final String appId;
        private final int version;
        JSONObject state = validValues();
        int validateCalls;
        int replaceCalls;
        boolean returnLiveSnapshot;

        ClockSettings() {
            this(APP, 1);
        }

        ClockSettings(String appId, int version) {
            this.appId = appId;
            this.version = version;
        }

        @Override
        public String appId() {
            return appId;
        }

        @Override
        public int version() {
            return version;
        }

        @Override
        public JSONObject snapshot() {
            return returnLiveSnapshot ? state : copy(state);
        }

        @Override
        public void validate(JSONObject values) throws JSONException {
            validateCalls++;
            if (values == null) throw new JSONException("missing values");
            exactKeys(values, TOP_FIELDS);
            if (!(values.get("enabled") instanceof Boolean)) {
                throw new JSONException("enabled must be boolean");
            }
            Object timesValue = values.get("times");
            if (!(timesValue instanceof JSONObject)) throw new JSONException("times must be object");
            JSONObject times = (JSONObject) timesValue;
            exactKeys(times, TIME_FIELDS);
            int start = boundedInteger(times.get("start"), 0, 1439, "start");
            int end = boundedInteger(times.get("end"), 0, 1439, "end");
            if (start >= end) throw new JSONException("start must be before end");
            Object mode = values.get("mode");
            if (!(mode instanceof String) || !MODES.contains(mode)) {
                throw new JSONException("invalid mode");
            }
            Object tagsValue = values.get("tags");
            if (!(tagsValue instanceof JSONArray)) throw new JSONException("tags must be array");
            JSONArray tags = (JSONArray) tagsValue;
            if (tags.length() > 3) throw new JSONException("too many tags");
            for (int i = 0; i < tags.length(); i++) {
                Object item = tags.get(i);
                if (!(item instanceof String) || !TAG.matcher((String) item).matches()) {
                    throw new JSONException("invalid tag");
                }
            }
        }

        @Override
        public void replace(JSONObject validated) throws IOException {
            replaceCalls++;
            state = copy(validated);
        }
    }

    private static final class PermissiveSettings implements Settings {
        private final String appId;
        private final int version;
        JSONObject state = new JSONObject();
        int replaceCalls;

        PermissiveSettings() {
            this(APP, 1);
        }

        PermissiveSettings(String appId, int version) {
            this.appId = appId;
            this.version = version;
        }

        @Override
        public String appId() {
            return appId;
        }

        @Override
        public int version() {
            return version;
        }

        @Override
        public JSONObject snapshot() {
            return copy(state);
        }

        @Override
        public void validate(JSONObject values) {
            // Deliberately permissive to exercise codec-level checks.
        }

        @Override
        public void replace(JSONObject validated) {
            replaceCalls++;
            state = copy(validated);
        }
    }

    private static final class AtomicFileSettings implements Settings {
        private final Path file;
        private final String appId = APP;
        private final int version = 1;
        private JSONObject state = validValues();
        int replaceCalls;
        boolean failNextReplace;

        AtomicFileSettings(Path file) {
            this.file = file;
        }

        @Override
        public String appId() {
            return appId;
        }

        @Override
        public int version() {
            return version;
        }

        @Override
        public JSONObject snapshot() {
            return copy(state);
        }

        @Override
        public void validate(JSONObject values) throws JSONException {
            ClockSettings delegate = new ClockSettings();
            delegate.validate(values);
        }

        @Override
        public void replace(JSONObject validated) throws IOException {
            replaceCalls++;
            Path temp = Files.createTempFile(file.getParent(), "settings-", ".tmp");
            try {
                Files.write(temp, validated.toString().getBytes(StandardCharsets.UTF_8));
                if (failNextReplace) {
                    failNextReplace = false;
                    throw new IOException("simulated failed write");
                }
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
                state = copy(validated);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
    }

    private static final class ConcurrentSettings implements Settings {
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger maxActive = new AtomicInteger();
        final AtomicInteger replaceCalls = new AtomicInteger();
        volatile JSONObject state = validValues();

        @Override
        public String appId() {
            return APP;
        }

        @Override
        public int version() {
            return 1;
        }

        @Override
        public JSONObject snapshot() {
            return copy(state);
        }

        @Override
        public void validate(JSONObject values) {
        }

        @Override
        public void replace(JSONObject validated) throws IOException {
            replaceCalls.incrementAndGet();
            int now = active.incrementAndGet();
            maxActive.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(30);
                state = copy(validated);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            } finally {
                active.decrementAndGet();
            }
        }
    }

    private static void validRoundTrip() throws Exception {
        JsonCodec codec = new JsonCodec();
        ClockSettings settings = new ClockSettings();
        byte[] exported = codec.exportSettings(settings);
        String text = new String(exported, StandardCharsets.UTF_8);
        check(exported.length > 0 && exported.length <= Codec.MAX_BYTES, "export size");
        check(text.charAt(0) == '{' && text.charAt(text.length() - 1) == '}', "compact object");
        check(!text.contains("\n") && !text.contains("\r"), "no newline");
        check(!text.startsWith("\uFEFF"), "no BOM");
        JSONObject parsed = new JSONObject(text);
        check(parsed.getInt("schemaVersion") == 1, "schema version");
        check(APP.equals(parsed.getString("app")), "app id");
        JSONObject exportedSettings = parsed.getJSONObject("settings");
        check(exportedSettings.getBoolean("enabled"), "enabled");
        check(exportedSettings.getJSONObject("times").getInt("start") == 480, "start");
        check(exportedSettings.getJSONObject("times").getInt("end") == 1080, "end");
        check("auto".equals(exportedSettings.getString("mode")), "mode");
        check(exportedSettings.getJSONArray("tags").length() == 2, "tags");

        settings.replaceCalls = 0;
        settings.validateCalls = 0;
        codec.importSettings(settings, exported);
        check(settings.replaceCalls == 1, "replace once");
        check(settings.validateCalls >= 1, "validate called");
        check(settings.state.getJSONObject("times").getInt("start") == 480, "imported start");
        check(Arrays.equals(exported, codec.exportSettings(settings)), "round trip bytes");

        String documented = "{\"schemaVersion\":1,\"app\":\"org.example.clock\","
                + "\"settings\":{\"enabled\":true,\"times\":{\"start\":480,\"end\":1080},"
                + "\"mode\":\"auto\",\"tags\":[\"work\",\"home\"]}}";
        JSONObject canonicalDocument = new JSONObject(documented);
        ClockSettings documentedSettings = new ClockSettings();
        codec.importSettings(documentedSettings, canonical(canonicalDocument));
        check(documentedSettings.replaceCalls == 1, "documented example replace");
        check(documentedSettings.state.getBoolean("enabled"), "documented enabled");
        check(documentedSettings.state.getJSONObject("times").getInt("end") == 1080, "documented end");
    }

    private static void invalidExport() throws Exception {
        JsonCodec codec = new JsonCodec();
        List<JSONObject> invalid = new ArrayList<>();

        JSONObject unknown = copy(validValues());
        unknown.put("extra", 1);
        for (String field : List.of("deviceGrant", "refreshToken")) {
            JSONObject extra = copy(validValues());
            extra.put(field, true);
            invalid.add(extra);
            ClockSettings importer = new ClockSettings();
            byte[] before = codec.exportSettings(importer);
            expectRejected("reject unlisted " + field, () -> codec.importSettings(importer, bytes(extra)));
            check(importer.replaceCalls == 0 && Arrays.equals(before, codec.exportSettings(importer)),
                    "unlisted fields must leave the last valid settings intact");
        }
        invalid.add(unknown);

        JSONObject missing = copy(validValues());
        missing.remove("mode");
        invalid.add(missing);

        JSONObject range = copy(validValues());
        range.getJSONObject("times").put("start", 1440);
        invalid.add(range);

        JSONObject crossField = copy(validValues());
        crossField.getJSONObject("times").put("start", 1080);
        crossField.getJSONObject("times").put("end", 480);
        invalid.add(crossField);

        JSONObject coercion = copy(validValues());
        coercion.put("enabled", "true");
        invalid.add(coercion);

        JSONObject tooMany = copy(validValues());
        tooMany.getJSONArray("tags").put("fourth");
        tooMany.getJSONArray("tags").put("fifth");
        invalid.add(tooMany);

        for (JSONObject values : invalid) {
            ClockSettings settings = new ClockSettings();
            settings.state = values;
            expectRejected("invalid export snapshot: " + values, () -> codec.exportSettings(settings));
            check(settings.replaceCalls == 0, "export never replaces");
        }

        // A snapshot that is not an object is checked before dereferencing.
        Settings arraySnapshot = new Settings() {
            @Override public String appId() { return APP; }
            @Override public int version() { return 1; }
            @Override public JSONObject snapshot() { return null; }
            @Override public void validate(JSONObject values) { }
            @Override public void replace(JSONObject validated) { }
        };
        expectRejected("null snapshot", () -> codec.exportSettings(arraySnapshot));
    }

    private static void detachedSnapshot() throws Exception {
        JsonCodec codec = new JsonCodec();
        JSONObject live = new JSONObject();
        live.put("value", 1);
        Settings mutatingValidate = new Settings() {
            @Override public String appId() { return APP; }
            @Override public int version() { return 1; }
            @Override public JSONObject snapshot() { return live; }
            @Override public void validate(JSONObject values) throws JSONException {
                values.put("added", 2);
            }
            @Override public void replace(JSONObject validated) { }
        };
        byte[] exported = codec.exportSettings(mutatingValidate);
        check(!live.has("added"), "live snapshot must not be mutated");
        JSONObject parsed = new JSONObject(new String(exported, StandardCharsets.UTF_8));
        check(parsed.getJSONObject("settings").getInt("added") == 2, "validated copy exported");
    }

    private static void transports() throws Exception {
        ClockSettings store = new ClockSettings();
        Context context = new Context();
        Path dir = Files.createTempDirectory("settings");
        context.externalFilesDir = dir.toFile();
        ByteArrayOutputStream document = new ByteArrayOutputStream();
        context.contentResolver = new ContentResolver() {
            public ByteArrayOutputStream openOutputStream(Uri uri, String mode) { return document; }
            public ByteArrayInputStream openInputStream(Uri uri) {
                return new ByteArrayInputStream(document.toByteArray());
            }
        };
        ConfigBroadcast receiver = new ConfigBroadcast() {
            protected Settings settings(Context ignored) { return store; }
        };
        Uri uri = Uri.parse("content://clock/settings");
        SafTransfer saf = new SafTransfer(new JsonCodec(), store);
        saf.write(context, uri);
        Path input = dir.resolve("import.json");
        Files.write(input, document.toByteArray());
        store.state.put("enabled", false);
        for (String action : new String[]{"IMPORT", "EXPORT", "IMPORT"}) {
            Intent intent = new Intent(APP + ".config." + action);
            intent.setComponent(new ComponentName(context, receiver.getClass()));
            receiver.setOrderedForTest(true);
            receiver.onReceive(context, intent);
            check(receiver.lastPendingResult().await(5000), "broadcast completed");
            boolean invalid = store.replaceCalls == 2;
            check(receiver.lastPendingResult().getResultCode() == (invalid ? 1 : 0), action);
            check(!Files.exists(input), "consume input once");
            if (action.equals("EXPORT")) {
                document.reset();
                document.write(Files.readAllBytes(dir.resolve("settings.json")));
                store.state.put("enabled", false);
                saf.read(context, uri);
                check(store.replaceCalls == 2 && store.state.getBoolean("enabled"), "broadcast to SAF");
                Files.writeString(input, new JSONObject(document.toString(StandardCharsets.UTF_8)).toString(2));
            } else {
                check(store.replaceCalls == (invalid ? 2 : 1) && store.state.getBoolean("enabled"),
                        "SAF to broadcast and invalid input preserves state");
            }
        }
    }

    private static void invalidDocument() throws Exception {
        JsonCodec codec = new JsonCodec();
        ClockSettings baseline = new ClockSettings();
        byte[] good = bytes(validValues());
        clockReject(codec, baseline, good, false);
        check(baseline.replaceCalls == 1, "baseline valid import");

        String documented = new String(good, StandardCharsets.UTF_8);
        List<byte[]> bad = new ArrayList<>();
        bad.add(null);
        bad.add(new byte[0]);
        bad.add(new byte[Codec.MAX_BYTES + 1]);
        bad.add((documented + "\n").getBytes(StandardCharsets.UTF_8));
        bad.add((" " + documented).getBytes(StandardCharsets.UTF_8));
        bad.add((documented + "x").getBytes(StandardCharsets.UTF_8));
        bad.add(new JSONObject(documented).toString(2).getBytes(StandardCharsets.UTF_8));
        byte[] bom = new byte[good.length + 3];
        bom[0] = (byte) 0xEF;
        bom[1] = (byte) 0xBB;
        bom[2] = (byte) 0xBF;
        System.arraycopy(good, 0, bom, 3, good.length);
        bad.add(bom);

        byte[] malformedUtf8 = good.clone();
        malformedUtf8[5] = (byte) 0xFF;
        bad.add(malformedUtf8);

        String fullwidth = documented.replace('{', '\uFF5B').replace('}', '\uFF5D')
                .replace(':', '\uFF1A').replace('"', '\u201D');
        bad.add(fullwidth.getBytes(StandardCharsets.UTF_8));
        bad.add(("{\"schemaVersion\":1,\"app\":\"org\\u12G4.example\",\"settings\":{}}")
                .getBytes(StandardCharsets.UTF_8));
        bad.add(("{\"schemaVersion\":1,\"app\":\"org\\u12\",\"settings\":{}}")
                .getBytes(StandardCharsets.UTF_8));
        bad.add(("{\"schemaVersion\":1,\"schemaVersion\":1,\"app\":\"" + APP + "\","
                + "\"settings\":{\"enabled\":true,\"times\":{\"start\":480,\"end\":1080},"
                + "\"mode\":\"auto\",\"tags\":[\"work\",\"home\"]}}")
                .getBytes(StandardCharsets.UTF_8));
        bad.add(("{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                + "{\"enabled\":true,\"enabled\":true,\"times\":{\"start\":480,\"end\":1080},"
                + "\"mode\":\"auto\",\"tags\":[\"work\",\"home\"]}}")
                .getBytes(StandardCharsets.UTF_8));
        bad.add(("{\"schemaVersion\":1,\"app\":\"org\\u002eexample\\u002eclock\","
                + "\"settings\":{\"enabled\":true,\"times\":{\"start\":480,\"end\":1080},"
                + "\"mode\":\"auto\",\"tags\":[\"work\",\"home\"]}}")
                .getBytes(StandardCharsets.UTF_8));
        bad.add(("{'schemaVersion':1,'app':'" + APP + "','settings':{}}")
                .getBytes(StandardCharsets.UTF_8));
        bad.add(("{schemaVersion:1,app:\"" + APP + "\",settings:{}}")
                .getBytes(StandardCharsets.UTF_8));

        JSONObject wrongApp = new JSONObject();
        wrongApp.put("schemaVersion", 1);
        wrongApp.put("app", "org.example.other");
        wrongApp.put("settings", validValues());
        bad.add(canonical(wrongApp));

        JSONObject wrongVersion = new JSONObject();
        wrongVersion.put("schemaVersion", 2);
        wrongVersion.put("app", APP);
        wrongVersion.put("settings", validValues());
        bad.add(canonical(wrongVersion));

        JSONObject zeroVersion = new JSONObject();
        zeroVersion.put("schemaVersion", 0);
        zeroVersion.put("app", APP);
        zeroVersion.put("settings", validValues());
        bad.add(canonical(zeroVersion));

        JSONObject stringVersion = new JSONObject();
        stringVersion.put("schemaVersion", "1");
        stringVersion.put("app", APP);
        stringVersion.put("settings", validValues());
        bad.add(canonical(stringVersion));

        JSONObject unknownField = new JSONObject();
        unknownField.put("schemaVersion", 1);
        unknownField.put("app", APP);
        unknownField.put("settings", validValues());
        unknownField.put("extra", true);
        bad.add(canonical(unknownField));

        JSONObject missingField = new JSONObject();
        missingField.put("schemaVersion", 1);
        missingField.put("app", APP);
        bad.add(canonical(missingField));

        JSONObject arraySettings = new JSONObject();
        arraySettings.put("schemaVersion", 1);
        arraySettings.put("app", APP);
        arraySettings.put("settings", new JSONArray());
        bad.add(canonical(arraySettings));

        JSONObject nullSettings = new JSONObject();
        nullSettings.put("schemaVersion", 1);
        nullSettings.put("app", APP);
        nullSettings.put("settings", JSONObject.NULL);
        bad.add(canonical(nullSettings));

        JSONObject nestedNull = copy(validValues());
        nestedNull.getJSONObject("times").put("start", JSONObject.NULL);
        bad.add(bytes(nestedNull));

        JSONArray nullTag = copy(validValues()).getJSONArray("tags");
        nullTag.put(JSONObject.NULL);
        JSONObject nullInList = copy(validValues());
        nullInList.put("tags", nullTag);
        bad.add(bytes(nullInList));

        bad.add(("{\"schemaVersion\":1.0,\"app\":\"" + APP + "\",\"settings\":{"
                + "\"enabled\":true,\"times\":{\"start\":480,\"end\":1080},"
                + "\"mode\":\"auto\",\"tags\":[\"work\",\"home\"]}}")
                .getBytes(StandardCharsets.UTF_8));

        for (byte[] candidate : bad) {
            clockReject(codec, baseline, candidate, true);
        }
    }

    private static byte[] clockReject(JsonCodec codec, ClockSettings settings, byte[] candidate,
            boolean expectReject) throws Exception {
        int beforeReplace = settings.replaceCalls;
        if (expectReject) {
            expectRejected("invalid document", () -> codec.importSettings(settings, candidate));
            check(settings.replaceCalls == beforeReplace, "invalid import never replaces");
        } else {
            codec.importSettings(settings, candidate);
        }
        return candidate;
    }

    private static void credentials() throws Exception {
        JsonCodec codec = new JsonCodec();
        List<String> forbidden = Arrays.asList(
                "password", "passwd", "token", "accessToken", "apiKey", "api_key",
                "privateKey", "secretKey", "credentials", "cookie", "authorization",
                "location", "latitude", "longitude", "gps", "grants", "permission",
                "cache", "cached", "inferred", "authToken", "sessionId", "key");
        for (String field : forbidden) {
            JSONObject values = new JSONObject();
            values.put(field, "value");
            PermissiveSettings settings = new PermissiveSettings();
            settings.state = copy(values);
            expectRejected("export credential " + field, () -> codec.exportSettings(settings));
            PermissiveSettings importer = new PermissiveSettings();
            expectRejected("import credential " + field,
                    () -> codec.importSettings(importer, bytes(values)));
            check(importer.replaceCalls == 0, "credential import does not replace");
        }
        JSONObject nested = new JSONObject();
        JSONObject inner = new JSONObject();
        inner.put("secretToken", "x");
        nested.put("settings", inner);
        PermissiveSettings nestedImporter = new PermissiveSettings();
        expectRejected("nested credential",
                () -> codec.importSettings(nestedImporter, bytes(nested)));
        check(nestedImporter.replaceCalls == 0, "nested credential does not replace");
    }

    private static void benignKeys() throws Exception {
        JsonCodec codec = new JsonCodec();
        JSONObject values = new JSONObject();
        values.put("monkey", true);
        values.put("hotkey", "ctrl");
        values.put("keyboard", "us");
        PermissiveSettings settings = new PermissiveSettings();
        settings.state = copy(values);
        byte[] exported = codec.exportSettings(settings);
        check(exported.length > 0, "benign keys export");
        PermissiveSettings importer = new PermissiveSettings();
        codec.importSettings(importer, exported);
        check(importer.replaceCalls == 1, "benign keys import");
    }

    private static void typesAndRanges() throws Exception {
        JsonCodec codec = new JsonCodec();
        String[] invalidText = new String[] {
            "{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                    + "{\"enabled\":\"true\",\"times\":{\"start\":480,\"end\":1080},"
                    + "\"mode\":\"auto\",\"tags\":[\"work\"]}}",
            "{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                    + "{\"enabled\":1,\"times\":{\"start\":480,\"end\":1080},"
                    + "\"mode\":\"auto\",\"tags\":[\"work\"]}}",
            "{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                    + "{\"enabled\":true,\"times\":{\"start\":\"480\",\"end\":1080},"
                    + "\"mode\":\"auto\",\"tags\":[\"work\"]}}",
            "{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                    + "{\"enabled\":true,\"times\":{\"start\":-1,\"end\":1080},"
                    + "\"mode\":\"auto\",\"tags\":[\"work\"]}}",
            "{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                    + "{\"enabled\":true,\"times\":{\"start\":480,\"end\":1440},"
                    + "\"mode\":\"auto\",\"tags\":[\"work\"]}}",
            "{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                    + "{\"enabled\":true,\"times\":{\"start\":480,\"end\":1080},"
                    + "\"mode\":\"unknown\",\"tags\":[\"work\"]}}",
            "{\"schemaVersion\":1,\"app\":\"" + APP + "\",\"settings\":"
                    + "{\"enabled\":true,\"times\":{\"start\":480.5,\"end\":1080},"
                    + "\"mode\":\"auto\",\"tags\":[\"work\"]}}"
        };
        for (String text : invalidText) {
            ClockSettings settings = new ClockSettings();
            expectRejected("invalid type/range", () -> codec.importSettings(
                    settings, new JSONObject(text).toString().getBytes(StandardCharsets.UTF_8)));
            check(settings.replaceCalls == 0, "no replace on invalid values");
        }
        ClockSettings fractionalExport = new ClockSettings();
        fractionalExport.state = copy(validValues());
        fractionalExport.state.getJSONObject("times").put("start", 480.0);
        fractionalExport.returnLiveSnapshot = true;
        expectRejected("fractional export", () -> codec.exportSettings(fractionalExport));
    }

    private static void boundedList() throws Exception {
        JsonCodec codec = new JsonCodec();
        JSONObject three = copy(validValues());
        JSONArray ok = new JSONArray();
        ok.put("a");
        ok.put("b");
        ok.put("c");
        three.put("tags", ok);
        ClockSettings acceptedExport = new ClockSettings();
        acceptedExport.state = copy(three);
        byte[] exported = codec.exportSettings(acceptedExport);
        ClockSettings acceptedImport = new ClockSettings();
        codec.importSettings(acceptedImport, exported);
        check(acceptedImport.replaceCalls == 1, "three tags accepted");

        JSONObject four = copy(validValues());
        JSONArray tooMany = new JSONArray();
        tooMany.put("a");
        tooMany.put("b");
        tooMany.put("c");
        tooMany.put("d");
        four.put("tags", tooMany);
        ClockSettings rejectedExport = new ClockSettings();
        rejectedExport.state = copy(four);
        expectRejected("four tags export", () -> codec.exportSettings(rejectedExport));
        ClockSettings rejectedImport = new ClockSettings();
        expectRejected("four tags import",
                () -> codec.importSettings(rejectedImport, bytes(four)));
        check(rejectedImport.replaceCalls == 0, "four tags no replace");

        JSONObject badFormat = copy(validValues());
        JSONArray tags = new JSONArray();
        tags.put("Bad_Tag");
        badFormat.put("tags", tags);
        ClockSettings formatImport = new ClockSettings();
        expectRejected("bad tag import",
                () -> codec.importSettings(formatImport, bytes(badFormat)));
    }

    private static JSONObject nestedChain(int settingsDepth, boolean array) {
        Object value = "leaf";
        for (int i = 0; i < settingsDepth; i++) {
            if (array) {
                JSONArray arrayValue = new JSONArray();
                arrayValue.put(value);
                value = arrayValue;
            } else {
                JSONObject objectValue = new JSONObject();
                objectValue.put("n" + i, value);
                value = objectValue;
            }
        }
        JSONObject values = new JSONObject();
        values.put("root", value);
        return values;
    }

    private static void depth() throws Exception {
        JsonCodec codec = new JsonCodec();
        // Wrapper root is level 1; settings object is level 2; six nested containers reach 8.
        JSONObject allowedValues = nestedChain(6, false);
        PermissiveSettings allowed = new PermissiveSettings();
        allowed.state = copy(allowedValues);
        byte[] exported = codec.exportSettings(allowed);
        PermissiveSettings allowedImport = new PermissiveSettings();
        codec.importSettings(allowedImport, exported);
        check(allowedImport.replaceCalls == 1, "depth 8 accepted");

        JSONObject tooDeepValues = nestedChain(7, false);
        PermissiveSettings tooDeep = new PermissiveSettings();
        tooDeep.state = copy(tooDeepValues);
        expectRejected("depth 9 export", () -> codec.exportSettings(tooDeep));
        PermissiveSettings tooDeepImport = new PermissiveSettings();
        expectRejected("depth 9 import", () -> codec.importSettings(tooDeepImport,
                bytes(tooDeepValues)));
        check(tooDeepImport.replaceCalls == 0, "depth 9 no replace");

        JSONObject allowedArrays = nestedChain(6, true);
        PermissiveSettings allowedArraySettings = new PermissiveSettings();
        allowedArraySettings.state = copy(allowedArrays);
        byte[] arrayBytes = codec.exportSettings(allowedArraySettings);
        PermissiveSettings allowedArrayImport = new PermissiveSettings();
        codec.importSettings(allowedArrayImport, arrayBytes);
        check(allowedArrayImport.replaceCalls == 1, "array depth 8 accepted");

        JSONObject deepArrays = nestedChain(7, true);
        PermissiveSettings arrayTooDeep = new PermissiveSettings();
        arrayTooDeep.state = copy(deepArrays);
        expectRejected("array depth 9 export", () -> codec.exportSettings(arrayTooDeep));

        int depth = 12000;
        StringBuilder builder = new StringBuilder();
        builder.append("{\"schemaVersion\":1,\"app\":\"").append(APP).append("\",\"settings\":");
        for (int i = 0; i < depth; i++) builder.append('[');
        for (int i = 0; i < depth; i++) builder.append(']');
        builder.append('}');
        byte[] adversarial = builder.toString().getBytes(StandardCharsets.UTF_8);
        check(adversarial.length <= Codec.MAX_BYTES, "adversarial input fits size cap");
        PermissiveSettings adversarialSettings = new PermissiveSettings();
        expectRejected("adversarial depth",
                () -> codec.importSettings(adversarialSettings, adversarial));
        check(adversarialSettings.replaceCalls == 0, "adversarial no replace");
    }

    private static String longExport(int length) throws Exception {
        JsonCodec codec = new JsonCodec();
        PermissiveSettings settings = new PermissiveSettings();
        JSONObject values = new JSONObject();
        StringBuilder note = new StringBuilder(length);
        for (int i = 0; i < length; i++) note.append('a');
        values.put("note", note.toString());
        settings.state = values;
        return new String(codec.exportSettings(settings), StandardCharsets.UTF_8);
    }

    private static void capacity() throws Exception {
        JsonCodec codec = new JsonCodec();
        String base = longExport(1);
        int overhead = base.length() - 1;
        int exactNote = Codec.MAX_BYTES - overhead;
        String exactText = longExport(exactNote);
        byte[] exactBytes = exactText.getBytes(StandardCharsets.UTF_8);
        check(exactBytes.length == Codec.MAX_BYTES, "exact maximum export size");

        PermissiveSettings exactImporter = new PermissiveSettings();
        codec.importSettings(exactImporter, exactBytes);
        check(exactImporter.replaceCalls == 1, "exact maximum import accepted");
        byte[] exactAgain = codec.exportSettings(exactImporter);
        check(Arrays.equals(exactBytes, exactAgain), "exact maximum round trip");

        expectRejected("oversize export", () -> longExport(exactNote + 1));
        byte[] over = new byte[Codec.MAX_BYTES + 1];
        over[0] = '{';
        expectRejected("oversize import", () -> codec.importSettings(
                new PermissiveSettings(), over));
        expectRejected("empty import", () -> codec.importSettings(
                new PermissiveSettings(), new byte[0]));
        expectRejected("null import", () -> codec.importSettings(
                new PermissiveSettings(), null));

        // Multi-byte UTF-8 counts bytes, not characters, on export and import.
        PermissiveSettings unicode = new PermissiveSettings();
        JSONObject unicodeValues = new JSONObject();
        int perChar = "\u4e2d".getBytes(StandardCharsets.UTF_8).length;
        int unicodeOverhead = longExport(1).length() - 1;
        int count = (Codec.MAX_BYTES - unicodeOverhead) / perChar;
        StringBuilder chinese = new StringBuilder();
        for (int i = 0; i < count; i++) chinese.append('\u4e2d');
        unicodeValues.put("note", chinese.toString());
        unicode.state = unicodeValues;
        byte[] unicodeBytes = codec.exportSettings(unicode);
        check(unicodeBytes.length <= Codec.MAX_BYTES, "unicode within cap");
        PermissiveSettings unicodeImporter = new PermissiveSettings();
        codec.importSettings(unicodeImporter, unicodeBytes);
        check(unicodeImporter.replaceCalls == 1, "unicode import accepted");
        unicodeValues.put("note", chinese.append('\u4e2d').toString());
        expectRejected("unicode oversize export", () -> codec.exportSettings(unicode));
    }

    private static void atomicFailure() throws Exception {
        JsonCodec codec = new JsonCodec();
        Path dir = Files.createTempDirectory("sill-settings-test");
        try {
            Path file = dir.resolve("settings.json");
            AtomicFileSettings settings = new AtomicFileSettings(file);
            byte[] oldExport = codec.exportSettings(settings);
            Files.write(file, oldExport);
            check(Arrays.equals(Files.readAllBytes(file), oldExport), "initial file");
            JSONObject oldState = copy(settings.state);

            JSONObject invalid = copy(validValues());
            invalid.getJSONObject("times").put("start", 1440);
            int replaceBefore = settings.replaceCalls;
            expectRejected("invalid import preserves state",
                    () -> codec.importSettings(settings, bytes(invalid)));
            check(settings.replaceCalls == replaceBefore, "validate failure never calls replace");
            check(Arrays.equals(Files.readAllBytes(file), oldExport), "file unchanged after invalid");
            check(Arrays.equals(codec.exportSettings(settings), oldExport), "state unchanged after invalid");

            JSONObject changed = copy(validValues());
            changed.getJSONObject("times").put("start", 600);
            byte[] changedDoc = bytes(changed);
            settings.failNextReplace = true;
            expectIoFailure("simulated atomic failure",
                    () -> codec.importSettings(settings, changedDoc));
            check(Arrays.equals(Files.readAllBytes(file), oldExport), "file unchanged after failure");
            check(Arrays.equals(codec.exportSettings(settings), oldExport), "state unchanged after failure");
            check(settings.state.getJSONObject("times").getInt("start")
                    == oldState.getJSONObject("times").getInt("start"), "old value stays visible");

            int beforeSuccess = settings.replaceCalls;
            codec.importSettings(settings, changedDoc);
            check(settings.replaceCalls == beforeSuccess + 1, "successful replace once");
            JSONObject persisted = new JSONObject(
                    new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            check(persisted.getJSONObject("times").getInt("start") == 600, "persisted new state");
            check(Arrays.equals(codec.exportSettings(settings), changedDoc), "visible new state");
        } finally {
            Files.deleteIfExists(dir.resolve("settings.json"));
            Files.deleteIfExists(dir);
        }
    }

    private static void replaceOnce() throws Exception {
        JsonCodec codec = new JsonCodec();
        ClockSettings settings = new ClockSettings();
        int validateBefore = settings.validateCalls;
        int replaceBefore = settings.replaceCalls;

        JSONObject bad = copy(validValues());
        bad.put("enabled", "yes");
        expectRejected("validate failure", () -> codec.importSettings(settings, bytes(bad)));
        check(settings.validateCalls > validateBefore, "validate attempted");
        check(settings.replaceCalls == replaceBefore, "replace not called after validate failure");

        JSONObject badWrapper = new JSONObject();
        badWrapper.put("schemaVersion", 2);
        badWrapper.put("app", APP);
        badWrapper.put("settings", validValues());
        int validateBeforeWrapper = settings.validateCalls;
        expectRejected("wrapper failure",
                () -> codec.importSettings(settings, canonical(badWrapper)));
        check(settings.validateCalls == validateBeforeWrapper, "wrapper checked before validate");
        check(settings.replaceCalls == replaceBefore, "replace not called after wrapper failure");

        byte[] valid = bytes(validValues());
        settings.validateCalls = 0;
        settings.replaceCalls = 0;
        codec.importSettings(settings, valid);
        check(settings.validateCalls == 1, "validate once");
        check(settings.replaceCalls == 1, "replace once");
    }

    private static void serializedWriters() throws Exception {
        JsonCodec codec = new JsonCodec();
        ConcurrentSettings settings = new ConcurrentSettings();
        JSONObject first = copy(validValues());
        first.getJSONObject("times").put("start", 100);
        JSONObject second = copy(validValues());
        second.getJSONObject("times").put("start", 200);
        byte[] firstBytes = bytes(first);
        byte[] secondBytes = bytes(second);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger failures = new AtomicInteger();
        Thread a = new Thread(() -> runImport(codec, settings, firstBytes, ready, start, failures));
        Thread b = new Thread(() -> runImport(codec, settings, secondBytes, ready, start, failures));
        a.start();
        b.start();
        ready.await();
        start.countDown();
        a.join();
        b.join();
        check(failures.get() == 0, "concurrent imports succeeded");
        check(settings.replaceCalls.get() == 2, "both imports replaced");
        check(settings.maxActive.get() == 1, "replace operations never overlap");
        int startValue = settings.state.getJSONObject("times").getInt("start");
        check(startValue == 100 || startValue == 200, "final state is complete");
    }

    private static void runImport(JsonCodec codec, Settings settings, byte[] document,
            CountDownLatch ready, CountDownLatch start, AtomicInteger failures) {
        ready.countDown();
        try {
            start.await();
            codec.importSettings(settings, document);
        } catch (Exception | StackOverflowError e) {
            failures.incrementAndGet();
        }
    }

    private static void badMetadata() throws Exception {
        JsonCodec codec = new JsonCodec();
        for (String app : Arrays.asList(null, "")) {
            ClockSettings settings = new ClockSettings(app, 1);
            expectRejected("bad app id", () -> codec.exportSettings(settings));
            PermissiveSettings importer = new PermissiveSettings(app, 1);
            expectRejected("bad app id import",
                    () -> codec.importSettings(importer, bytes(new JSONObject())));
        }
        for (int version : new int[] {0, -1, -100}) {
            ClockSettings settings = new ClockSettings(APP, version);
            expectRejected("bad version", () -> codec.exportSettings(settings));
            PermissiveSettings importer = new PermissiveSettings(APP, version);
            expectRejected("bad version import",
                    () -> codec.importSettings(importer, bytes(new JSONObject())));
        }
    }
}
