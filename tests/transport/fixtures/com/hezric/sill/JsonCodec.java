package com.hezric.sill;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;

/** Transport-test double; slice B owns the real JsonCodec implementation. */
public final class JsonCodec implements Codec {
    private static final byte[] DEFAULT_EXPORT =
            "{\"schemaVersion\":1}".getBytes(StandardCharsets.UTF_8);

    public static byte[] exportBytes = DEFAULT_EXPORT;
    public static IOException exportIoFailure;
    public static JSONException exportJsonFailure;
    public static IOException importIoFailure;
    public static JSONException importJsonFailure;
    public static int exportCalls;
    public static int importCalls;
    public static Settings lastExportSettings;
    public static Settings lastImportSettings;
    public static byte[] lastImportDocument;
    public static Thread lastExportThread;
    public static Thread lastImportThread;
    public static CountDownLatch exportBlockEntered;
    public static CountDownLatch exportBlockRelease;

    public JsonCodec() {
    }

    public static void reset() {
        exportBytes = DEFAULT_EXPORT;
        exportIoFailure = null;
        exportJsonFailure = null;
        importIoFailure = null;
        importJsonFailure = null;
        exportCalls = 0;
        importCalls = 0;
        lastExportSettings = null;
        lastImportSettings = null;
        lastImportDocument = null;
        lastExportThread = null;
        lastImportThread = null;
        exportBlockEntered = null;
        exportBlockRelease = null;
    }

    @Override
    public byte[] exportSettings(Settings settings) throws IOException, JSONException {
        exportCalls++;
        lastExportSettings = settings;
        lastExportThread = Thread.currentThread();
        if (exportJsonFailure != null) {
            throw exportJsonFailure;
        }
        if (exportIoFailure != null) {
            throw exportIoFailure;
        }
        if (exportBlockEntered != null && exportBlockRelease != null) {
            exportBlockEntered.countDown();
            try {
                if (!exportBlockRelease.await(5, TimeUnit.SECONDS)) {
                    throw new IOException("export unblock timeout");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("export interrupted", e);
            }
        }
        return exportBytes;
    }

    @Override
    public void importSettings(Settings settings, byte[] document)
            throws IOException, JSONException {
        importCalls++;
        lastImportSettings = settings;
        lastImportDocument = document;
        lastImportThread = Thread.currentThread();
        if (importJsonFailure != null) {
            throw importJsonFailure;
        }
        if (importIoFailure != null) {
            throw importIoFailure;
        }
    }
}
