package com.hezric.sill;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.IBinder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.json.JSONException;
import org.json.JSONObject;
import rikka.shizuku.Shizuku;

public final class TransportChecks {
    private static final String PKG = "org.example.clock";
    private static final String URI_TEXT = "content://provider/settings";
    private static final Uri CONTENT_URI = Uri.parse(URI_TEXT);
    private static int checks;
    private static Path root;

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("sill-transport-tests-");
        try {
            run("saf_create_document_intent", TransportChecks::safCreateDocument);
            run("saf_open_document_intent", TransportChecks::safOpenDocument);
            run("saf_write_validates_before_opening_output",
                    TransportChecks::safWriteValidatesFirst);
            run("saf_write_size_limits", TransportChecks::safWriteSizeLimits);
            run("saf_write_success_writes_and_closes", TransportChecks::safWriteSuccess);
            run("saf_write_provider_open_failure_reported",
                    TransportChecks::safWriteProviderOpenFailure);
            run("saf_write_partial_failure_reported_and_closed",
                    TransportChecks::safWritePartialFailure);
            run("saf_read_success_reports_and_closes", TransportChecks::safReadSuccess);
            run("saf_read_accepts_exact_max_and_rejects_over",
                    TransportChecks::safReadSizeLimits);
            run("saf_read_provider_failure_reported_and_closed",
                    TransportChecks::safReadProviderFailure);
            run("saf_read_codec_invalid_propagates", TransportChecks::safReadCodecInvalid);
            run("saf_rejects_non_content_uris", TransportChecks::safRejectsNonContentUris);
            run("saf_rejects_null_and_security_streams",
                    TransportChecks::safRejectsNullAndSecurityStreams);
            run("saf_background_thread_io_succeeds", TransportChecks::safBackgroundThread);

            run("config_export_success_on_worker", TransportChecks::configExportSuccess);
            run("config_export_replaces_atomically_without_temp",
                    TransportChecks::configExportAtomicReplacement);
            run("config_export_rejects_when_worker_queue_full",
                    TransportChecks::configExportQueueBounded);
            run("config_export_codec_json_failure_removes_stale",
                    TransportChecks::configExportJsonFailure);
            run("config_export_codec_io_failure_removes_stale",
                    TransportChecks::configExportIoFailure);
            run("config_export_settings_failure_removes_stale",
                    TransportChecks::configExportSettingsFailure);
            run("config_export_invalid_size_removes_stale",
                    TransportChecks::configExportInvalidSize);
            run("config_export_storage_unavailable", TransportChecks::configExportUnavailable);
            run("config_export_storage_dir_nonregular", TransportChecks::configStorageNonregular);
            run("config_export_rejects_nonregular_target",
                    TransportChecks::configExportNonregularTarget);
            run("config_rejects_symlink_target", TransportChecks::configRejectsSymlinkTarget);
            run("config_import_success_consumes_once",
                    TransportChecks::configImportSuccess);
            run("config_import_invalid_document_consumes_and_cleans",
                    TransportChecks::configImportInvalid);
            run("config_import_io_failure_returns_2", TransportChecks::configImportIoFailure);
            run("config_import_oversized_returns_1", TransportChecks::configImportOversized);
            run("config_import_missing_returns_1", TransportChecks::configImportMissing);
            run("config_import_rejects_nonregular_and_link",
                    TransportChecks::configImportNonregular);
            run("config_rejects_missing_or_wrong_component",
                    TransportChecks::configRejectsComponent);
            run("config_rejects_unordered_broadcast", TransportChecks::configRejectsUnordered);
            run("config_rejects_data_extras_clipdata",
                    TransportChecks::configRejectsPayloadIntentFields);
            run("config_rejects_wrong_action_and_traversal",
                    TransportChecks::configRejectsActionAndTraversal);
            run("config_rejects_null_request", TransportChecks::configRejectsNull);

            run("shizuku_offline_when_binder_dead", TransportChecks::shizukuOffline);
            run("shizuku_denied_without_permission", TransportChecks::shizukuDeniedPermission);
            run("shizuku_rejects_root_and_unknown_uid",
                    TransportChecks::shizukuRejectsNonShellUid);
            run("shizuku_ready_only_for_granted_shell_uid",
                    TransportChecks::shizukuReadyOnlyShell);
            run("shizuku_observes_sticky_arrival_and_notifies",
                    TransportChecks::shizukuObservesArrival);
            run("shizuku_observes_death_invalidates_connection",
                    TransportChecks::shizukuObservesDeath);
            run("shizuku_observes_permission_result_and_notifies",
                    TransportChecks::shizukuObservesPermission);
            run("shizuku_requests_permission_only_on_user_action",
                    TransportChecks::shizukuRequestOnlyOnAction);
            run("shizuku_binds_only_when_ready_and_owned",
                    TransportChecks::shizukuBindOnlyReady);
            run("shizuku_rejects_foreign_or_invalid_bind",
                    TransportChecks::shizukuBindInvalid);
            run("shizuku_bind_failure_cleans_up", TransportChecks::shizukuBindFailure);
            run("shizuku_close_unbinds_and_removes_listeners_idempotently",
                    TransportChecks::shizukuCloseIdempotent);
            run("shizuku_close_swallows_unbind_failure",
                    TransportChecks::shizukuCloseSwallowsUnbindFailure);
            run("shizuku_unsupported_when_api_missing",
                    TransportChecks::shizukuUnsupported);
            run("shizuku_runtime_failure_degrades_offline",
                    TransportChecks::shizukuRuntimeFailure);
        } finally {
            deleteTree(root);
            Shizuku.reset();
        }
        System.out.println("PASS transport checks: " + checks + " cases");
    }

    private interface Case {
        void run() throws Exception;
    }

    private static void run(String name, Case test) throws Exception {
        try {
            test.run();
            checks++;
            System.out.println("PASS " + name);
        } catch (Throwable failure) {
            System.out.println("FAIL " + name + ": " + failure);
            throw failure;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private interface ThrowingAction {
        void run() throws Exception;
    }

    private static <T extends Throwable> void expect(Class<T> type, ThrowingAction action,
            String message) throws Exception {
        try {
            action.run();
        } catch (Throwable thrown) {
            if (type.isInstance(thrown)) {
                return;
            }
            throw new AssertionError(message + " (got " + thrown + ")", thrown);
        }
        throw new AssertionError(message + " (nothing thrown)");
    }

    private static Path tempDir(String name) throws IOException {
        return Files.createDirectories(root.resolve(name));
    }

    private static void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            for (Path item : paths) {
                try {
                    Files.deleteIfExists(item);
                } catch (IOException ignored) {
                    // Best effort for test-owned temp directories.
                }
            }
        } catch (IOException ignored) {
            // Best effort for test-owned temp directories.
        }
    }

    private static List<String> list(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.map(path -> path.getFileName().toString())
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    // --- Shared fakes -----------------------------------------------------

    private static final class FakeSettings implements Settings {
        @Override
        public String appId() {
            return PKG;
        }

        @Override
        public int version() {
            return 1;
        }

        @Override
        public JSONObject snapshot() {
            return new JSONObject();
        }

        @Override
        public void validate(JSONObject values) {
        }

        @Override
        public void replace(JSONObject validated) {
        }
    }

    private static final class FakeCodec implements Codec {
        byte[] exportBytes = bytes("{\"ok\":true}");
        IOException exportIo;
        JSONException exportJson;
        IOException importIo;
        JSONException importJson;
        int exportCalls;
        int importCalls;
        Settings lastExportSettings;
        Settings lastImportSettings;
        byte[] importedBytes;

        @Override
        public byte[] exportSettings(Settings settings) throws IOException, JSONException {
            exportCalls++;
            lastExportSettings = settings;
            if (exportJson != null) {
                throw exportJson;
            }
            if (exportIo != null) {
                throw exportIo;
            }
            return exportBytes;
        }

        @Override
        public void importSettings(Settings settings, byte[] document)
                throws IOException, JSONException {
            importCalls++;
            lastImportSettings = settings;
            importedBytes = document;
            if (importJson != null) {
                throw importJson;
            }
            if (importIo != null) {
                throw importIo;
            }
        }
    }

    private static final class RecordingOutput extends OutputStream {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private final FakeResolver owner;
        private final String key;
        private final int failAfter;
        private boolean closed;
        private boolean failed;

        RecordingOutput(FakeResolver owner, String key, int failAfter) {
            this.owner = owner;
            this.key = key;
            this.failAfter = failAfter;
        }

        @Override
        public void write(int value) throws IOException {
            write(new byte[] {(byte) value}, 0, 1);
        }

        @Override
        public void write(byte[] data, int offset, int length) throws IOException {
            if (closed) {
                throw new IOException("stream closed");
            }
            if (failAfter >= 0 && buffer.size() + length > failAfter) {
                int allowed = Math.max(0, failAfter - buffer.size());
                if (allowed > 0) {
                    buffer.write(data, offset, allowed);
                }
                failed = true;
                throw new IOException("partial write failure");
            }
            buffer.write(data, offset, length);
        }

        @Override
        public void flush() throws IOException {
            if (closed) {
                throw new IOException("stream closed");
            }
        }

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            owner.closedOutputUris.add(key);
            owner.closedOutputCount++;
            if (owner.failOnClose) {
                throw new IOException("close failure");
            }
        }

        byte[] bytesWritten() {
            return buffer.toByteArray();
        }

        boolean closed() {
            return closed;
        }

        boolean failed() {
            return failed;
        }
    }

    private static final class FakeResolver extends ContentResolver {
        final Map<String, byte[]> inputs = new LinkedHashMap<>();
        final Map<String, RecordingOutput> outputs = new LinkedHashMap<>();
        final Set<String> openedInputUris = new LinkedHashSet<>();
        final Set<String> openedOutputUris = new LinkedHashSet<>();
        final Set<String> closedInputUris = new LinkedHashSet<>();
        final Set<String> closedOutputUris = new LinkedHashSet<>();
        int closedInputCount;
        int closedOutputCount;
        boolean returnNullInput;
        boolean returnNullOutput;
        boolean failOpenInput;
        boolean failOpenOutput;
        boolean securityOnOpen;
        boolean failOnClose;
        int failReadAfter = -1;
        int failWriteAfter = -1;
        int inputBytesRead;
        Runnable onOpenInput;
        Runnable onOpenOutput;

        void serve(String uri, byte[] data) {
            inputs.put(uri, data);
        }

        @Override
        public InputStream openInputStream(Uri uri) throws FileNotFoundException {
            String key = uri.toString();
            openedInputUris.add(key);
            if (onOpenInput != null) {
                onOpenInput.run();
            }
            if (securityOnOpen) {
                throw new SecurityException("denied");
            }
            if (failOpenInput) {
                throw new FileNotFoundException("cannot open input");
            }
            if (returnNullInput) {
                return null;
            }
            byte[] content = inputs.get(key);
            if (content == null) {
                throw new FileNotFoundException("missing input");
            }
            int failAt = failReadAfter;
            return new InputStream() {
                private int position;
                private boolean closed;

                @Override
                public int read() throws IOException {
                    byte[] one = new byte[1];
                    int count = read(one, 0, 1);
                    return count < 0 ? -1 : one[0] & 0xff;
                }

                @Override
                public int read(byte[] target, int offset, int length) throws IOException {
                    if (closed) {
                        throw new IOException("stream closed");
                    }
                    if (failAt >= 0 && position >= failAt) {
                        throw new IOException("read failure");
                    }
                    if (position >= content.length) {
                        return -1;
                    }
                    int room = failAt >= 0 ? failAt - position : Integer.MAX_VALUE;
                    int count = Math.min(length, Math.min(content.length - position, room));
                    if (count <= 0) {
                        throw new IOException("read failure");
                    }
                    System.arraycopy(content, position, target, offset, count);
                    position += count;
                    FakeResolver.this.inputBytesRead += count;
                    return count;
                }

                @Override
                public void close() {
                    closed = true;
                    closedInputUris.add(key);
                    closedInputCount++;
                }
            };
        }

        @Override
        public OutputStream openOutputStream(Uri uri) throws FileNotFoundException {
            return openOutputStream(uri, "w");
        }

        @Override
        public OutputStream openOutputStream(Uri uri, String mode) throws FileNotFoundException {
            String key = uri.toString();
            openedOutputUris.add(key);
            if (onOpenOutput != null) {
                onOpenOutput.run();
            }
            if (securityOnOpen) {
                throw new SecurityException("denied");
            }
            if (failOpenOutput) {
                throw new FileNotFoundException("cannot open output");
            }
            if (returnNullOutput) {
                return null;
            }
            RecordingOutput output = new RecordingOutput(this, key, failWriteAfter);
            outputs.put(key, output);
            return output;
        }
    }

    private static ContentResolver resolver(Context context) {
        return context.getContentResolver();
    }

    private static Context safContext() {
        Context context = new Context();
        context.packageName = PKG;
        context.contentResolver = new FakeResolver();
        return context;
    }

    // --- SafTransfer tests ------------------------------------------------

    private static void safCreateDocument() {
        SafTransfer transfer = new SafTransfer(new FakeCodec(), new FakeSettings());
        Intent intent = transfer.createDocument();
        check(Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction()), "create action");
        check(intent.hasCategory(Intent.CATEGORY_OPENABLE), "create openable");
        check("application/json".equals(intent.getType()), "create type");
        check("settings.json".equals(intent.getStringExtra(Intent.EXTRA_TITLE)), "suggested name");
        check((intent.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0,
                "no persistable grant");
    }

    private static void safOpenDocument() {
        SafTransfer transfer = new SafTransfer(new FakeCodec(), new FakeSettings());
        Intent intent = transfer.openDocument();
        check(Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction()), "open action");
        check(intent.hasCategory(Intent.CATEGORY_OPENABLE), "open openable");
        check("application/json".equals(intent.getType()), "open type");
        check(intent.getExtras() == null, "open has no extras");
        check((intent.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0,
                "no persistable grant");
    }

    private static void safWriteValidatesFirst() throws Exception {
        FakeCodec codec = new FakeCodec();
        codec.exportJson = new JSONException("invalid snapshot");
        FakeSettings settings = new FakeSettings();
        SafTransfer transfer = new SafTransfer(codec, settings);
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        expect(JSONException.class, () -> transfer.write(context, CONTENT_URI),
                "export failure propagated");
        check(resolver.openedOutputUris.isEmpty(), "output not opened before export validated");
        check(codec.lastExportSettings == settings, "settings passed to export");

        FakeCodec ioCodec = new FakeCodec();
        ioCodec.exportIo = new IOException("export io");
        SafTransfer ioTransfer = new SafTransfer(ioCodec, settings);
        expect(IOException.class, () -> ioTransfer.write(context, CONTENT_URI),
                "export io failure propagated");
        check(resolver.openedOutputUris.isEmpty(), "output not opened after export io failure");
    }

    private static void safWriteSizeLimits() throws Exception {
        Context context = safContext();
        FakeSettings settings = new FakeSettings();
        FakeCodec empty = new FakeCodec();
        empty.exportBytes = new byte[0];
        expect(IOException.class,
                () -> new SafTransfer(empty, settings).write(context, CONTENT_URI),
                "empty export rejected");
        FakeCodec oversized = new FakeCodec();
        oversized.exportBytes = new byte[Codec.MAX_BYTES + 1];
        expect(IOException.class,
                () -> new SafTransfer(oversized, settings).write(context, CONTENT_URI),
                "oversized export rejected");
        FakeResolver resolver = (FakeResolver) resolver(context);
        check(resolver.openedOutputUris.isEmpty(), "invalid size never opens output");

        FakeCodec exact = new FakeCodec();
        exact.exportBytes = new byte[Codec.MAX_BYTES];
        new SafTransfer(exact, settings).write(context, CONTENT_URI);
        check(resolver.outputs.get(URI_TEXT).bytesWritten().length == Codec.MAX_BYTES,
                "exact max export written");
    }

    private static void safWriteSuccess() throws Exception {
        FakeCodec codec = new FakeCodec();
        codec.exportBytes = bytes("{\"schemaVersion\":1}");
        FakeSettings settings = new FakeSettings();
        SafTransfer transfer = new SafTransfer(codec, settings);
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        final int[] exportCountAtOpen = {-1};
        resolver.onOpenOutput = () -> exportCountAtOpen[0] = codec.exportCalls;

        transfer.write(context, CONTENT_URI);

        check(codec.exportCalls == 1, "export called once");
        check(exportCountAtOpen[0] == 1, "validate/export happens before opening output");
        RecordingOutput output = resolver.outputs.get(URI_TEXT);
        check(Arrays.equals(output.bytesWritten(), codec.exportBytes), "written bytes");
        check(output.closed(), "output stream closed");
        check(resolver.closedOutputUris.contains(URI_TEXT), "provider saw close");
    }

    private static void safWriteProviderOpenFailure() throws Exception {
        SafTransfer transfer = new SafTransfer(new FakeCodec(), new FakeSettings());
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        resolver.failOpenOutput = true;
        expect(IOException.class, () -> transfer.write(context, CONTENT_URI),
                "provider open failure reported");
        check(resolver.outputs.isEmpty(), "no output recorded");
    }

    private static void safWritePartialFailure() throws Exception {
        SafTransfer transfer = new SafTransfer(new FakeCodec(), new FakeSettings());
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        resolver.failWriteAfter = 3;
        expect(IOException.class, () -> transfer.write(context, CONTENT_URI),
                "partial write reported");
        RecordingOutput output = resolver.outputs.get(URI_TEXT);
        check(output.failed(), "partial write flag");
        check(output.bytesWritten().length == 3, "partial bytes visible to provider");
        check(output.closed(), "stream closed on failure");
    }

    private static void safReadSuccess() throws Exception {
        FakeCodec codec = new FakeCodec();
        FakeSettings settings = new FakeSettings();
        SafTransfer transfer = new SafTransfer(codec, settings);
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        byte[] document = bytes("{\"schemaVersion\":1}");
        resolver.serve(URI_TEXT, document);

        transfer.read(context, CONTENT_URI);

        check(codec.importCalls == 1, "import called once");
        check(codec.lastImportSettings == settings, "settings passed to import");
        check(Arrays.equals(codec.importedBytes, document), "document bytes passed");
        check(resolver.closedInputUris.contains(URI_TEXT), "input stream closed");
    }

    private static void safReadSizeLimits() throws Exception {
        FakeCodec codec = new FakeCodec();
        FakeSettings settings = new FakeSettings();
        SafTransfer transfer = new SafTransfer(codec, settings);
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);

        byte[] exact = new byte[Codec.MAX_BYTES];
        Arrays.fill(exact, (byte) 'a');
        resolver.serve(URI_TEXT, exact);
        transfer.read(context, CONTENT_URI);
        check(codec.importCalls == 1, "exact max read accepted");
        check(codec.importedBytes.length == Codec.MAX_BYTES, "exact max bytes");

        byte[] huge = new byte[1024 * 1024];
        Arrays.fill(huge, (byte) 'b');
        resolver.serve(URI_TEXT, huge);
        resolver.inputBytesRead = 0;
        FakeCodec rejectCodec = new FakeCodec();
        SafTransfer rejectTransfer = new SafTransfer(rejectCodec, settings);
        expect(IOException.class, () -> rejectTransfer.read(context, CONTENT_URI),
                "oversized read rejected");
        check(rejectCodec.importCalls == 0, "oversized not imported");
        check(resolver.inputBytesRead <= Codec.MAX_BYTES + 1, "reads capped at MAX_BYTES + 1");
        check(resolver.closedInputCount == 2, "all streams closed");
    }

    private static void safReadProviderFailure() throws Exception {
        FakeCodec codec = new FakeCodec();
        SafTransfer transfer = new SafTransfer(codec, new FakeSettings());
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        resolver.serve(URI_TEXT, new byte[100]);
        resolver.failReadAfter = 10;
        expect(IOException.class, () -> transfer.read(context, CONTENT_URI),
                "provider read failure reported");
        check(codec.importCalls == 0, "failed read not imported");
        check(resolver.closedInputUris.contains(URI_TEXT), "input stream closed on failure");
    }

    private static void safReadCodecInvalid() throws Exception {
        FakeCodec codec = new FakeCodec();
        codec.importJson = new JSONException("invalid document");
        SafTransfer transfer = new SafTransfer(codec, new FakeSettings());
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        resolver.serve(URI_TEXT, bytes("not json"));
        expect(JSONException.class, () -> transfer.read(context, CONTENT_URI),
                "codec validation error propagated");
        check(codec.importCalls == 1, "codec called once");
        check(resolver.closedInputUris.contains(URI_TEXT), "stream closed");
    }

    private static void safRejectsNonContentUris() throws Exception {
        FakeCodec codec = new FakeCodec();
        SafTransfer transfer = new SafTransfer(codec, new FakeSettings());
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        for (String uri : new String[] {"file:///sdcard/settings.json",
                "http://example.com/settings.json", "content:///noauthority", "bad"}) {
            Uri bad = Uri.parse(uri);
            expect(IOException.class, () -> transfer.write(context, bad),
                    "write rejects " + uri);
            expect(IOException.class, () -> transfer.read(context, bad),
                    "read rejects " + uri);
        }
        expect(IOException.class, () -> transfer.write(context, null), "write rejects null uri");
        expect(IOException.class, () -> transfer.read(context, null), "read rejects null uri");
        check(codec.exportCalls == 0 && codec.importCalls == 0, "no codec calls on bad URI");
        check(resolver.openedInputUris.isEmpty() && resolver.openedOutputUris.isEmpty(),
                "no provider calls on bad URI");
    }

    private static void safRejectsNullAndSecurityStreams() throws Exception {
        SafTransfer transfer = new SafTransfer(new FakeCodec(), new FakeSettings());
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        resolver.returnNullInput = true;
        resolver.returnNullOutput = true;
        expect(IOException.class, () -> transfer.read(context, CONTENT_URI), "null input rejected");
        expect(IOException.class, () -> transfer.write(context, CONTENT_URI),
                "null output rejected");
        resolver.returnNullInput = false;
        resolver.returnNullOutput = false;
        resolver.securityOnOpen = true;
        expect(IOException.class, () -> transfer.read(context, CONTENT_URI),
                "security read failure wrapped");
        expect(IOException.class, () -> transfer.write(context, CONTENT_URI),
                "security write failure wrapped");
    }

    private static void safBackgroundThread() throws Exception {
        FakeCodec codec = new FakeCodec();
        FakeSettings settings = new FakeSettings();
        SafTransfer transfer = new SafTransfer(codec, settings);
        Context context = safContext();
        FakeResolver resolver = (FakeResolver) resolver(context);
        resolver.serve(URI_TEXT, bytes("{\"schemaVersion\":1}"));
        final Throwable[] failure = {null};
        Thread worker = new Thread(() -> {
            try {
                transfer.write(context, CONTENT_URI);
                transfer.read(context, CONTENT_URI);
            } catch (Throwable thrown) {
                failure[0] = thrown;
            }
        });
        worker.start();
        worker.join(5000);
        check(!worker.isAlive(), "worker finished");
        check(failure[0] == null, "worker success: " + failure[0]);
        check(codec.exportCalls == 1 && codec.importCalls == 1, "worker performed both transfers");
        check((transfer.createDocument().getFlags()
                & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0, "no persistent grant");
    }

    // --- ConfigBroadcast tests -------------------------------------------

    private static final class TestReceiver extends ConfigBroadcast {
        Settings provided;
        int settingsCalls;

        @Override
        protected Settings settings(Context context) {
            settingsCalls++;
            return provided;
        }
    }

    private static Context configContext(Path dir) {
        Context context = new Context();
        context.packageName = PKG;
        context.externalFilesDir = dir == null ? null : dir.toFile();
        context.contentResolver = new FakeResolver();
        return context;
    }

    private static Intent configIntent(Context context, TestReceiver receiver, boolean export) {
        Intent intent = new Intent(PKG + (export ? ".config.EXPORT" : ".config.IMPORT"));
        intent.setComponent(new ComponentName(context, receiver.getClass()));
        return intent;
    }

    private static BroadcastReceiver.PendingResult dispatch(TestReceiver receiver, Context context,
            Intent intent, boolean ordered) throws Exception {
        receiver.setOrderedForTest(ordered);
        receiver.onReceive(context, intent);
        BroadcastReceiver.PendingResult pending = receiver.lastPendingResult();
        check(pending != null, "goAsync must return pending result");
        check(pending.await(5000), "worker finished");
        check(pending.finishCount() == 1, "finish called exactly once");
        check(pending.resultData() == null, "no result payload");
        return pending;
    }

    private static int execute(TestReceiver receiver, Context context, Intent intent)
            throws Exception {
        return dispatch(receiver, context, intent, true).getResultCode();
    }

    private static TestReceiver receiver(Settings settings) {
        TestReceiver receiver = new TestReceiver();
        receiver.provided = settings;
        return receiver;
    }

    private static void configExportSuccess() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-export-success");
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        JsonCodec.exportBytes = bytes("{\"schemaVersion\":1,\"app\":\"org.example.clock\"}");
        BroadcastReceiver.PendingResult pending = dispatch(receiver, context,
                configIntent(context, receiver, true), true);
        check(pending.getResultCode() == 0, "success code");
        check(JsonCodec.exportCalls == 1, "export called");
        check(JsonCodec.lastExportSettings == receiver.provided, "settings hook object used");
        check(JsonCodec.lastExportThread != Thread.currentThread(), "ran on worker thread");
        check(receiver.settingsCalls == 1, "settings hook called once");
        Path output = dir.resolve("settings.json");
        if (output.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            check(Files.getPosixFilePermissions(output).equals(
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-r-----")),
                    "managed export mode is 0640");
        }
        byte[] written = Files.readAllBytes(output);
        check(Arrays.equals(written, JsonCodec.exportBytes), "settings.json content");
        check(list(dir).equals(Arrays.asList("settings.json")), "only output file left");
    }

    private static void configExportAtomicReplacement() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-export-atomic");
        Files.write(dir.resolve("settings.json"), bytes("old"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        JsonCodec.exportBytes = bytes("new");
        check(execute(receiver, context, configIntent(context, receiver, true)) == 0, "code");
        check(Arrays.equals(Files.readAllBytes(dir.resolve("settings.json")), bytes("new")),
                "replaced output");
        check(list(dir).equals(Arrays.asList("settings.json")), "no staged temp left");
    }

    private static void configExportQueueBounded() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-export-bounded");
        Context context = configContext(dir);
        JsonCodec.exportBlockEntered = new CountDownLatch(1);
        JsonCodec.exportBlockRelease = new CountDownLatch(1);
        TestReceiver first = receiver(new FakeSettings());
        TestReceiver second = receiver(new FakeSettings());
        TestReceiver third = receiver(new FakeSettings());
        try {
            first.setOrderedForTest(true);
            first.onReceive(context, configIntent(context, first, true));
            check(JsonCodec.exportBlockEntered.await(5, TimeUnit.SECONDS),
                    "first export started on worker");
            second.setOrderedForTest(true);
            second.onReceive(context, configIntent(context, second, true));
            third.setOrderedForTest(true);
            third.onReceive(context, configIntent(context, third, true));
            BroadcastReceiver.PendingResult rejected = third.lastPendingResult();
            check(rejected != null && rejected.await(5000), "rejected request finished");
            check(rejected.getResultCode() == 2, "queue full reports I/O failure");
            check(rejected.finishCount() == 1, "rejected finished once");
        } finally {
            JsonCodec.exportBlockRelease.countDown();
        }
        check(first.lastPendingResult().await(5000), "first finished");
        check(first.lastPendingResult().getResultCode() == 0, "first success");
        check(second.lastPendingResult().await(5000), "second finished");
        check(second.lastPendingResult().getResultCode() == 0, "second success");
        check(first.lastPendingResult().finishCount() == 1, "first finish once");
        check(second.lastPendingResult().finishCount() == 1, "second finish once");
    }

    private static void configExportJsonFailure() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-export-json-fail");
        Files.write(dir.resolve("settings.json"), bytes("stale"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        JsonCodec.exportJsonFailure = new JSONException("invalid");
        check(execute(receiver, context, configIntent(context, receiver, true)) == 1, "code 1");
        check(!Files.exists(dir.resolve("settings.json")), "stale output removed on failure");
        check(list(dir).isEmpty(), "no leftover files");
    }

    private static void configExportIoFailure() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-export-io-fail");
        Files.write(dir.resolve("settings.json"), bytes("stale"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        JsonCodec.exportIoFailure = new IOException("write failed");
        check(execute(receiver, context, configIntent(context, receiver, true)) == 2, "code 2");
        check(!Files.exists(dir.resolve("settings.json")), "stale output removed on io failure");
        check(list(dir).isEmpty(), "no leftover files");
    }

    private static void configExportSettingsFailure() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-export-settings-fail");
        Files.write(dir.resolve("settings.json"), bytes("stale"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(null);
        check(execute(receiver, context, configIntent(context, receiver, true)) == 1, "code 1");
        check(receiver.settingsCalls == 1, "settings hook called");
        check(!Files.exists(dir.resolve("settings.json")), "stale output removed");
        check(JsonCodec.exportCalls == 0, "codec not called without settings");
    }

    private static void configExportInvalidSize() throws Exception {
        Path dir = tempDir("config-export-size");
        Context context = configContext(dir);
        for (int size : new int[] {0, Codec.MAX_BYTES + 1}) {
            JsonCodec.reset();
            Files.write(dir.resolve("settings.json"), bytes("stale"));
            TestReceiver receiver = receiver(new FakeSettings());
            JsonCodec.exportBytes = new byte[size];
            check(execute(receiver, context, configIntent(context, receiver, true)) == 1,
                    "size " + size + " rejected");
            check(!Files.exists(dir.resolve("settings.json")), "stale removed");
        }
    }

    private static void configExportUnavailable() throws Exception {
        JsonCodec.reset();
        Context context = configContext(null);
        TestReceiver receiver = receiver(new FakeSettings());
        check(execute(receiver, context, configIntent(context, receiver, true)) == 2,
                "unavailable storage code 2");
        check(receiver.settingsCalls == 0, "settings not called without storage");
        check(JsonCodec.exportCalls == 0, "codec not called without storage");
    }

    private static void configStorageNonregular() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-storage-nonregular");
        Path file = dir.resolve("not-dir");
        Files.write(file, bytes("x"));
        Context context = configContext(dir);
        context.externalFilesDir = file.toFile();
        TestReceiver receiver = receiver(new FakeSettings());
        check(execute(receiver, context, configIntent(context, receiver, true)) == 2,
                "non-directory storage rejected");
        check(Files.isRegularFile(file), "storage placeholder untouched");
    }

    private static void configExportNonregularTarget() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-export-nonregular");
        Path target = Files.createDirectory(dir.resolve("settings.json"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        check(execute(receiver, context, configIntent(context, receiver, true)) == 1,
                "non-regular output rejected");
        check(Files.isDirectory(target), "non-regular target untouched");
        check(list(dir).equals(Arrays.asList("settings.json")), "no output written");
    }

    private static void configRejectsSymlinkTarget() throws Exception {
        Path dir = tempDir("config-symlink");
        Path outside = dir.resolve("outside.txt");
        Files.write(outside, bytes("outside"));
        Path settings = dir.resolve("settings.json");
        Path importFile = dir.resolve("import.json");
        try {
            Files.createSymbolicLink(settings, outside);
            Files.createSymbolicLink(importFile, outside);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            System.out.println("SKIP symlink test: symlink creation unavailable: " + e);
            return;
        }
        JsonCodec.reset();
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        check(execute(receiver, context, configIntent(context, receiver, true)) == 1,
                "symlink output rejected");
        check(Files.isSymbolicLink(settings), "symlink output left as invalid");
        check(execute(receiver, context, configIntent(context, receiver, false)) == 1,
                "symlink input rejected");
        check(Files.isSymbolicLink(importFile), "symlink input left as invalid");
        check(Arrays.equals(Files.readAllBytes(outside), bytes("outside")),
                "symlink target untouched");
        check(receiver.settingsCalls == 0, "settings not touched");
    }

    private static void configImportSuccess() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-import-success");
        byte[] document = bytes("{\"schemaVersion\":1}");
        Files.write(dir.resolve("import.json"), document);
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        Intent intent = configIntent(context, receiver, false);
        check(execute(receiver, context, intent) == 0, "import success");
        check(JsonCodec.importCalls == 1, "codec import called");
        check(JsonCodec.lastImportSettings == receiver.provided, "settings passed");
        check(Arrays.equals(JsonCodec.lastImportDocument, document), "document bytes");
        check(JsonCodec.lastImportThread != Thread.currentThread(), "worker thread used");
        check(receiver.settingsCalls == 1, "settings hook once");
        check(!Files.exists(dir.resolve("import.json")), "input consumed");
        check(list(dir).isEmpty(), "processing cleanup");
        check(execute(receiver, context, intent) == 1, "second import missing");
        check(JsonCodec.importCalls == 1, "no duplicate import");
    }

    private static void configImportInvalid() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-import-invalid");
        Files.write(dir.resolve("import.json"), bytes("bad"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        JsonCodec.importJsonFailure = new JSONException("invalid document");
        check(execute(receiver, context, configIntent(context, receiver, false)) == 1, "code 1");
        check(!Files.exists(dir.resolve("import.json")), "invalid input consumed");
        check(list(dir).isEmpty(), "processing cleaned");
    }

    private static void configImportIoFailure() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-import-io");
        Files.write(dir.resolve("import.json"), bytes("{}"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        JsonCodec.importIoFailure = new IOException("replace failed");
        check(execute(receiver, context, configIntent(context, receiver, false)) == 2, "code 2");
        check(!Files.exists(dir.resolve("import.json")), "input consumed");
        check(list(dir).isEmpty(), "processing cleaned");
    }

    private static void configImportOversized() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-import-large");
        Files.write(dir.resolve("import.json"), new byte[Codec.MAX_BYTES + 1]);
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        check(execute(receiver, context, configIntent(context, receiver, false)) == 1, "code 1");
        check(JsonCodec.importCalls == 0, "oversized document not imported");
        check(!Files.exists(dir.resolve("import.json")), "oversized input consumed");
        check(list(dir).isEmpty(), "processing cleaned");
    }

    private static void configImportMissing() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-import-missing");
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        check(execute(receiver, context, configIntent(context, receiver, false)) == 1, "code 1");
        check(JsonCodec.importCalls == 0, "no codec call");
        check(list(dir).isEmpty(), "no files created");
    }

    private static void configImportNonregular() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-import-nonregular");
        Path directory = Files.createDirectory(dir.resolve("import.json"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        check(execute(receiver, context, configIntent(context, receiver, false)) == 1,
                "non-regular input rejected");
        check(Files.isDirectory(directory), "non-regular input untouched");
        check(list(dir).equals(Arrays.asList("import.json")), "no processing files");
    }

    private static void configRejectsComponent() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-component");
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        Intent noComponent = new Intent(PKG + ".config.EXPORT");
        check(execute(receiver, context, noComponent) == 1, "missing component rejected");
        Intent wrong = configIntent(context, receiver, true);
        wrong.setComponent(new ComponentName("other.pkg", "OtherReceiver"));
        check(execute(receiver, context, wrong) == 1, "wrong component rejected");
        check(receiver.settingsCalls == 0, "settings not called");
        check(JsonCodec.exportCalls == 0, "codec not called");
    }

    private static void configRejectsUnordered() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-unordered");
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        Intent intent = configIntent(context, receiver, true);
        BroadcastReceiver.PendingResult pending = dispatch(receiver, context, intent, false);
        check(pending.getResultCode() == 1, "unordered rejected");
        check(receiver.settingsCalls == 0, "settings not called");
    }

    private static void configRejectsPayloadIntentFields() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-payload");
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        Intent data = configIntent(context, receiver, true);
        data.setData(CONTENT_URI);
        check(execute(receiver, context, data) == 1, "data rejected");
        Intent extra = configIntent(context, receiver, true);
        extra.putExtra("path", "../settings.json");
        check(execute(receiver, context, extra) == 1, "extras rejected");
        Intent clip = configIntent(context, receiver, true);
        clip.setClipData(new ClipData());
        check(execute(receiver, context, clip) == 1, "clipdata rejected");
        check(receiver.settingsCalls == 0, "settings not called");
        check(list(dir).isEmpty(), "nothing written");
    }

    private static void configRejectsActionAndTraversal() throws Exception {
        JsonCodec.reset();
        Path base = tempDir("config-traversal");
        Path dir = Files.createDirectory(base.resolve("files"));
        Path outside = base.resolve("outside.json");
        Files.write(outside, bytes("outside"));
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        Intent wrong = configIntent(context, receiver, true);
        wrong.setAction(PKG + ".config.OTHER");
        check(execute(receiver, context, wrong) == 1, "wrong action rejected");
        Intent traversalAction = configIntent(context, receiver, true);
        traversalAction.setAction(PKG + ".config.EXPORT/../../outside.json");
        check(execute(receiver, context, traversalAction) == 1, "traversal action rejected");
        Intent traversalExtra = configIntent(context, receiver, false);
        traversalExtra.putExtra("source", "../outside.json");
        check(execute(receiver, context, traversalExtra) == 1, "traversal extra rejected");
        check(Arrays.equals(Files.readAllBytes(outside), bytes("outside")),
                "outside file untouched");
        check(list(dir).isEmpty(), "no fixed output touched");
        check(receiver.settingsCalls == 0, "settings not called");
    }

    private static void configRejectsNull() throws Exception {
        JsonCodec.reset();
        Path dir = tempDir("config-null");
        Context context = configContext(dir);
        TestReceiver receiver = receiver(new FakeSettings());
        Intent valid = configIntent(context, receiver, true);
        check(execute(receiver, context, null) == 1, "null intent rejected");
        check(execute(receiver, null, valid) == 1, "null context rejected");
        check(receiver.settingsCalls == 0, "settings not called");
    }

    // --- ShizukuAccess tests ---------------------------------------------

    private static final class AppService {
        private AppService() {
        }
    }

    private static final class AppServiceTwo {
        private AppServiceTwo() {
        }
    }

    private static final class DummyConnection implements ServiceConnection {
        int connected;
        int disconnected;
        ComponentName lastDisconnected;

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            connected++;
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            disconnected++;
            lastDisconnected = name;
        }
    }

    private static Context shizukuContext() {
        Context context = new Context();
        context.packageName = PKG;
        return context;
    }

    private static ShizukuAccess newAccess(Context context, Runnable callback) {
        return new ShizukuAccess(context, callback);
    }

    private static void shizukuOffline() {
        Shizuku.reset();
        Context context = shizukuContext();
        int[] notified = {0};
        ShizukuAccess access = newAccess(context, () -> notified[0]++);
        check(access.state() == ShellAccess.State.OFFLINE, "offline when no binder");
        check(Shizuku.PERMISSIONS.size() == 1 && Shizuku.DEAD.size() == 1
                && Shizuku.RECEIVED.size() == 1, "listeners registered");
        check(Shizuku.REQUESTS.isEmpty(), "no automatic permission request");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuDeniedPermission() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = -1;
        ShizukuAccess access = newAccess(shizukuContext(), null);
        check(access.state() == ShellAccess.State.DENIED, "denied when permission missing");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuRejectsNonShellUid() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.permission = 0;
        for (int uid : new int[] {0, 1000, 2001, -1}) {
            Shizuku.uid = uid;
            ShizukuAccess access = newAccess(shizukuContext(), null);
            check(access.state() == ShellAccess.State.DENIED, "reject uid " + uid);
            access.close();
        }
        Shizuku.reset();
    }

    private static void shizukuReadyOnlyShell() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        ShizukuAccess access = newAccess(shizukuContext(), null);
        check(access.state() == ShellAccess.State.READY, "shell uid granted is ready");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuObservesArrival() {
        Shizuku.reset();
        int[] notified = {0};
        ShizukuAccess access = newAccess(shizukuContext(), () -> notified[0]++);
        check(access.state() == ShellAccess.State.OFFLINE, "initial offline");
        check(Shizuku.stickyRegistrations == 1, "sticky arrival listener used");
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        Shizuku.fireBinderReceived();
        check(access.state() == ShellAccess.State.READY, "ready after arrival");
        check(notified[0] == 1, "notified once on change");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuObservesDeath() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        int[] notified = {0};
        ShizukuAccess access = newAccess(shizukuContext(), () -> notified[0]++);
        DummyConnection connection = new DummyConnection();
        access.bind(AppService.class, 2, connection);
        check(Shizuku.BINDS.size() == 1, "bound before death");
        Shizuku.binderAlive = false;
        Shizuku.fireBinderDead();
        check(access.state() == ShellAccess.State.OFFLINE, "offline after death");
        check(connection.disconnected == 1, "connection invalidated on death");
        check(connection.lastDisconnected != null, "disconnected component reported");
        check(notified[0] >= 1, "callback notified on death");
        access.close();
        check(Shizuku.UNBINDS.isEmpty(), "dead connection not unbound");
        Shizuku.reset();
    }

    private static void shizukuObservesPermission() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = -1;
        int[] notified = {0};
        ShizukuAccess access = newAccess(shizukuContext(), () -> notified[0]++);
        check(access.state() == ShellAccess.State.DENIED, "initially denied");
        access.request(42);
        check(Shizuku.REQUESTS.equals(Arrays.asList(42)), "request forwarded");
        Shizuku.permission = 0;
        Shizuku.firePermissionResult(42, 0);
        check(access.state() == ShellAccess.State.READY, "ready after permission result");
        check(notified[0] == 1, "permission change notified");
        DummyConnection connection = new DummyConnection();
        access.bind(AppService.class, 2, connection);
        Shizuku.permission = -1;
        Shizuku.firePermissionResult(42, -1);
        check(connection.disconnected == 1, "invalidate on revocation");
        check(Shizuku.UNBINDS.size() == 1 && Shizuku.UNBINDS.get(0).remove,
                "stop owned service on revocation");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuRequestOnlyOnAction() {
        Shizuku.reset();
        int[] notified = {0};
        ShizukuAccess access = newAccess(shizukuContext(), () -> notified[0]++);
        check(Shizuku.REQUESTS.isEmpty(), "construction never requests");
        access.state();
        check(Shizuku.REQUESTS.isEmpty(), "state probe never requests");
        access.request(1);
        check(Shizuku.REQUESTS.isEmpty(), "offline request ignored");
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = -1;
        check(access.state() == ShellAccess.State.DENIED, "denied after binder");
        access.request(1);
        check(Shizuku.REQUESTS.equals(Arrays.asList(1)), "user request forwarded");
        Shizuku.permission = 0;
        access.state();
        access.request(2);
        check(Shizuku.REQUESTS.equals(Arrays.asList(1)), "ready request ignored");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuBindOnlyReady() throws Exception {
        Shizuku.reset();
        Context context = shizukuContext();
        ShizukuAccess access = newAccess(context, null);
        DummyConnection first = new DummyConnection();
        access.bind(AppService.class, 1, first);
        check(Shizuku.BINDS.isEmpty(), "offline bind ignored");
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        Shizuku.UserServiceArgs missingSuffix = new Shizuku.UserServiceArgs(
                new ComponentName(context, AppService.class));
        expect(NullPointerException.class, () -> Shizuku.bindUserService(missingSuffix, first),
                "Shizuku requires a process suffix");
        access.bind(AppService.class, 3, first);
        check(Shizuku.BINDS.size() == 1, "ready bind");
        check("sill".equals(Shizuku.BINDS.get(0).args.processName), "fixed service process suffix");
        Shizuku.BindRecord record = Shizuku.BINDS.get(0);
        check(record.connection == first, "connection passed");
        check(record.args.componentName.getPackageName().equals(context.packageName),
                "app-owned package");
        check(record.args.componentName.getClassName().equals(AppService.class.getName()),
                "service class");
        check(!record.args.daemon, "not daemon");
        check(record.args.version == 3, "version passed");
        access.bind(AppService.class, 3, first);
        check(Shizuku.BINDS.size() == 1, "duplicate bind ignored");
        DummyConnection second = new DummyConnection();
        access.bind(AppService.class, 3, second);
        check(Shizuku.BINDS.size() == 2, "second connection bound");
        Shizuku.permission = -1;
        check(access.state() == ShellAccess.State.DENIED, "permission loss");
        check(first.disconnected == 1 && second.disconnected == 1, "connections invalidated");
        access.bind(AppServiceTwo.class, 1, new DummyConnection());
        check(Shizuku.BINDS.size() == 2, "bind ignored when not ready");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuBindInvalid() throws Exception {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        ShizukuAccess access = newAccess(shizukuContext(), null);
        DummyConnection connection = new DummyConnection();
        expect(IllegalArgumentException.class, () -> access.bind(Object.class, 1, connection),
                "foreign service rejected");
        expect(IllegalArgumentException.class, () -> access.bind(null, 1, connection),
                "null service rejected");
        expect(IllegalArgumentException.class, () -> access.bind(AppService.class, 1, null),
                "null connection rejected");
        expect(IllegalArgumentException.class, () -> access.bind(AppService.class, 0, connection),
                "nonpositive version rejected");
        check(Shizuku.BINDS.isEmpty(), "nothing bound");
        access.close();
        Shizuku.reset();
    }

    private static void shizukuBindFailure() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        ShizukuAccess access = newAccess(shizukuContext(), null);
        Shizuku.bindThrows = true;
        DummyConnection connection = new DummyConnection();
        access.bind(AppService.class, 1, connection);
        check(Shizuku.BINDS.isEmpty(), "failed bind not recorded");
        check(access.state() == ShellAccess.State.READY, "still ready after bind failure");
        access.close();
        check(Shizuku.UNBINDS.isEmpty(), "failed bind not unbound");
        Shizuku.reset();
    }

    private static void shizukuCloseIdempotent() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        int[] notified = {0};
        ShizukuAccess access = newAccess(shizukuContext(), () -> notified[0]++);
        DummyConnection first = new DummyConnection();
        DummyConnection second = new DummyConnection();
        access.bind(AppService.class, 1, first);
        access.bind(AppServiceTwo.class, 2, second);
        check(Shizuku.BINDS.size() == 2, "two binds");
        access.close();
        check(Shizuku.UNBINDS.size() == 2, "unbound both");
        for (Shizuku.UnbindRecord record : Shizuku.UNBINDS) {
            check(record.remove, "terminate owned service");
        }
        check(Shizuku.RECEIVED.isEmpty() && Shizuku.DEAD.isEmpty()
                && Shizuku.PERMISSIONS.isEmpty(), "listeners removed");
        check(access.state() == ShellAccess.State.OFFLINE, "closed state offline");
        access.close();
        check(Shizuku.UNBINDS.size() == 2, "close idempotent");
        access.bind(AppService.class, 1, first);
        check(Shizuku.BINDS.size() == 2, "bind after close ignored");
        access.request(9);
        check(Shizuku.REQUESTS.isEmpty(), "request after close ignored");
        check(notified[0] == 0, "no callback on close");
        Shizuku.reset();
    }

    private static void shizukuCloseSwallowsUnbindFailure() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        ShizukuAccess access = newAccess(shizukuContext(), null);
        access.bind(AppService.class, 1, new DummyConnection());
        Shizuku.unbindThrows = true;
        access.close();
        check(access.state() == ShellAccess.State.OFFLINE, "closed despite unbind failure");
        check(Shizuku.RECEIVED.isEmpty() && Shizuku.DEAD.isEmpty()
                && Shizuku.PERMISSIONS.isEmpty(), "listeners removed");
        Shizuku.reset();
    }

    private static void shizukuUnsupported() {
        Shizuku.reset();
        Shizuku.linkageFailure = true;
        ShizukuAccess access = newAccess(shizukuContext(), null);
        check(access.state() == ShellAccess.State.UNSUPPORTED, "unsupported when API missing");
        check(Shizuku.stickyRegistrations == 0, "no listeners when unsupported");
        access.request(5);
        access.bind(AppService.class, 1, new DummyConnection());
        check(Shizuku.REQUESTS.isEmpty() && Shizuku.BINDS.isEmpty(), "no calls when unsupported");
        access.close();
        check(Shizuku.REQUESTS.isEmpty() && Shizuku.BINDS.isEmpty(), "close degrades cleanly");
        Shizuku.reset();
    }

    private static void shizukuRuntimeFailure() {
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        Shizuku.pingThrows = true;
        ShizukuAccess access = newAccess(shizukuContext(), null);
        check(access.state() == ShellAccess.State.OFFLINE, "runtime failure degrades offline");
        Shizuku.pingThrows = false;
        int[] notified = {0};
        access.close();
        Shizuku.reset();
        Shizuku.binderAlive = true;
        Shizuku.uid = 2000;
        Shizuku.permission = 0;
        Shizuku.pingThrows = true;
        ShizukuAccess second = newAccess(shizukuContext(), () -> notified[0]++);
        check(second.state() == ShellAccess.State.OFFLINE, "still offline while failing");
        Shizuku.pingThrows = false;
        Shizuku.fireBinderReceived();
        check(second.state() == ShellAccess.State.READY, "recovers from runtime failure");
        check(notified[0] >= 1, "notified on recovery");
        second.close();
        Shizuku.reset();
    }
}
