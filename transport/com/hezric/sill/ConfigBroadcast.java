package com.hezric.sill;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;

/**
 * Shell-facing settings transport for a concrete app-owned receiver declared
 * in the manifest with android:exported="true" and
 * android:permission="android.permission.DUMP". Never add a uses-permission for
 * the receiver. The platform permission gate must be verified on device before
 * enabling this optional entry point.
 */
public abstract class ConfigBroadcast extends BroadcastReceiver {
    private static final String EXPORT_FILE = "settings.json";
    private static final String IMPORT_FILE = "import.json";
    private static final String EXPORT_SUFFIX = ".config.EXPORT";
    private static final String IMPORT_SUFFIX = ".config.IMPORT";

    private static final ExecutorService WORKERS = new ThreadPoolExecutor(
            1, 1, 30L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1),
            runnable -> {
                Thread thread = new Thread(runnable, "sill-config");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());

    protected abstract Settings settings(Context context);

    @Override
    public final void onReceive(Context context, Intent intent) {
        // goAsync detaches the result used by isOrderedBroadcast().
        boolean ordered = isOrderedBroadcast();
        PendingResult pending = goAsync();
        if (pending == null) {
            return;
        }
        boolean submitted = false;
        try {
            WORKERS.execute(() -> {
                int code = 2;
                try {
                    code = ordered ? handle(context, intent) : 1;
                } catch (RuntimeException e) {
                    code = 1;
                } catch (LinkageError e) {
                    code = 2;
                } finally {
                    pending.setResultCode(code);
                    pending.finish();
                }
            });
            submitted = true;
        } catch (RejectedExecutionException e) {
            // The bounded worker queue is full; finish below with an I/O code.
        } finally {
            if (!submitted) {
                pending.setResultCode(2);
                pending.finish();
            }
        }
    }

    private int handle(Context context, Intent intent) {
        if (context == null || intent == null) {
            return 1;
        }
        if (!new ComponentName(context, getClass()).equals(intent.getComponent())) {
            return 1;
        }
        if (intent.getData() != null || intent.getExtras() != null
                || intent.getClipData() != null) {
            return 1;
        }
        String packageName = context.getPackageName();
        String action = intent.getAction();
        if (packageName == null || packageName.isEmpty() || action == null) {
            return 1;
        }
        boolean export = (packageName + EXPORT_SUFFIX).equals(action);
        boolean importDocument = (packageName + IMPORT_SUFFIX).equals(action);
        if (!export && !importDocument) {
            return 1;
        }
        Path directory;
        try {
            directory = storageDirectory(context);
        } catch (IOException | SecurityException e) {
            return 2;
        }
        if (directory == null) {
            return 2;
        }
        if (export) {
            int targetStatus;
            try {
                targetStatus = inspect(directory.resolve(EXPORT_FILE));
            } catch (IOException | SecurityException e) {
                return 2;
            }
            if (targetStatus < 0) {
                return 1;
            }
        } else {
            int sourceStatus;
            try {
                sourceStatus = inspect(directory.resolve(IMPORT_FILE));
            } catch (IOException | SecurityException e) {
                return 2;
            }
            if (sourceStatus != 1) {
                return 1;
            }
        }
        Settings settings;
        try {
            settings = settings(context);
        } catch (RuntimeException | LinkageError e) {
            if (export) {
                deleteStaleOutput(directory.resolve(EXPORT_FILE));
            }
            throw e;
        }
        if (settings == null) {
            if (export) {
                deleteStaleOutput(directory.resolve(EXPORT_FILE));
            }
            return 1;
        }
        return export
                ? exportDocument(directory, settings)
                : importDocument(directory, settings);
    }

    private int exportDocument(Path directory, Settings settings) {
        Path target = directory.resolve(EXPORT_FILE);
        int status;
        try {
            status = inspect(target);
        } catch (IOException | SecurityException e) {
            return 2;
        }
        if (status < 0) {
            return 1;
        }
        boolean success = false;
        try {
            byte[] document;
            try {
                document = new JsonCodec().exportSettings(settings);
            } catch (JSONException e) {
                return 1;
            } catch (IOException e) {
                return 2;
            }
            if (document == null || document.length < 1 || document.length > Codec.MAX_BYTES) {
                return 1;
            }
            Path staged = null;
            try {
                staged = Files.createTempFile(directory, ".settings-", ".tmp");
                if (inspect(staged) != 1) {
                    return 2;
                }
                writeDurably(staged, document);
                PosixFileAttributeView permissions = Files.getFileAttributeView(
                        staged, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
                if (permissions != null) {
                    permissions.setPermissions(PosixFilePermissions.fromString("rw-r-----"));
                }
                if (inspect(target) < 0) {
                    return 1;
                }
                Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                staged = null;
                success = true;
                return 0;
            } catch (AtomicMoveNotSupportedException e) {
                return 2;
            } catch (IOException | SecurityException e) {
                return 2;
            } finally {
                if (staged != null) {
                    try {
                        Files.deleteIfExists(staged);
                    } catch (IOException ignored) {
                        // Best effort: a failed export must not leave a staged file.
                    }
                }
            }
        } finally {
            if (!success) {
                deleteStaleOutput(target);
            }
        }
    }

    private int importDocument(Path directory, Settings settings) {
        Path source = directory.resolve(IMPORT_FILE);
        int status;
        try {
            status = inspect(source);
        } catch (IOException | SecurityException e) {
            return 2;
        }
        if (status != 1) {
            return 1;
        }
        Path processing = directory.resolve(
                "." + IMPORT_FILE + "." + UUID.randomUUID() + ".processing");
        try {
            Files.move(source, processing, StandardCopyOption.ATOMIC_MOVE);
        } catch (NoSuchFileException e) {
            return 1;
        } catch (IOException | SecurityException e) {
            return 2;
        }
        boolean cleanupFailed = false;
        int result;
        try {
            int processingStatus;
            boolean processingInspectFailed = false;
            try {
                processingStatus = inspect(processing);
            } catch (IOException | SecurityException e) {
                processingStatus = -1;
                processingInspectFailed = true;
            }
            if (processingInspectFailed) {
                result = 2;
            } else if (processingStatus != 1) {
                result = 1;
            } else {
                byte[] document;
                try {
                    document = readCapped(processing, Codec.MAX_BYTES + 1);
                } catch (IOException | SecurityException e) {
                    document = null;
                }
                if (document == null) {
                    result = 2;
                } else if (document.length > Codec.MAX_BYTES) {
                    result = 1;
                } else {
                    try {
                        new JsonCodec().importSettings(settings, document);
                        result = 0;
                    } catch (JSONException e) {
                        result = 1;
                    } catch (IOException e) {
                        result = 2;
                    }
                }
            }
        } finally {
            try {
                Files.deleteIfExists(processing);
            } catch (IOException | SecurityException e) {
                cleanupFailed = true;
            }
        }
        return cleanupFailed ? 2 : result;
    }

    private static Path storageDirectory(Context context) throws IOException {
        File directory = context.getExternalFilesDir(null);
        if (directory == null) {
            return null;
        }
        Path path = directory.toPath();
        if (Files.isSymbolicLink(path)) {
            return null;
        }
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectories(path);
        }
        BasicFileAttributes attributes = Files.readAttributes(
                path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (attributes.isSymbolicLink() || !attributes.isDirectory()) {
            return null;
        }
        return path;
    }

    private static int inspect(Path path) throws IOException {
        try {
            BasicFileAttributes attributes = Files.readAttributes(
                    path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return attributes.isRegularFile() && !attributes.isSymbolicLink() ? 1 : -1;
        } catch (NoSuchFileException e) {
            return 0;
        }
    }

    private static void deleteStaleOutput(Path target) {
        try {
            if (inspect(target) == 1) {
                Files.deleteIfExists(target);
            }
        } catch (IOException | SecurityException ignored) {
            // The failed export already reports the error; reject invalid entries untouched.
        }
    }

    private static void writeDurably(Path path, byte[] document) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.wrap(document);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
    }

    private static byte[] readCapped(Path path, int limit) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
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
                    byte[] grown = new byte[Math.max(next,
                            Math.min(limit, Math.max(data.length * 2, 1024)))];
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
}
