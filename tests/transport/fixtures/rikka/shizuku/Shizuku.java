package rikka.shizuku;

import android.content.ComponentName;
import android.content.ServiceConnection;
import java.util.ArrayList;
import java.util.List;

public final class Shizuku {
    public interface OnBinderReceivedListener {
        void onBinderReceived();
    }

    public interface OnBinderDeadListener {
        void onBinderDead();
    }

    public interface OnRequestPermissionResultListener {
        void onRequestPermissionResult(int requestCode, int grantResult);
    }

    public static final class UserServiceArgs {
        public final ComponentName componentName;
        public boolean daemon;
        public int version;
        public String tag;
        public String processName;

        public UserServiceArgs(ComponentName componentName) {
            this.componentName = componentName;
        }

        public UserServiceArgs daemon(boolean value) {
            daemon = value;
            return this;
        }

        public UserServiceArgs tag(String value) {
            tag = value;
            return this;
        }

        public UserServiceArgs version(int value) {
            version = value;
            return this;
        }

        public UserServiceArgs debuggable(boolean value) {
            return this;
        }

        public UserServiceArgs processNameSuffix(String value) {
            processName = value;
            return this;
        }
    }

    public static final class BindRecord {
        public final UserServiceArgs args;
        public final ServiceConnection connection;

        BindRecord(UserServiceArgs args, ServiceConnection connection) {
            this.args = args;
            this.connection = connection;
        }
    }

    public static final class UnbindRecord {
        public final UserServiceArgs args;
        public final ServiceConnection connection;
        public final boolean remove;

        UnbindRecord(UserServiceArgs args, ServiceConnection connection, boolean remove) {
            this.args = args;
            this.connection = connection;
            this.remove = remove;
        }
    }

    public static boolean binderAlive;
    public static int uid = 2000;
    public static int permission = 0;
    public static boolean linkageFailure;
    public static boolean pingThrows;
    public static boolean requestThrows;
    public static boolean bindThrows;
    public static boolean unbindThrows;
    public static boolean stickyOnAdd = true;
    public static int stickyRegistrations;
    public static final List<OnBinderReceivedListener> RECEIVED = new ArrayList<>();
    public static final List<OnBinderDeadListener> DEAD = new ArrayList<>();
    public static final List<OnRequestPermissionResultListener> PERMISSIONS = new ArrayList<>();
    public static final List<Integer> REQUESTS = new ArrayList<>();
    public static final List<BindRecord> BINDS = new ArrayList<>();
    public static final List<UnbindRecord> UNBINDS = new ArrayList<>();

    private Shizuku() {
    }

    public static void reset() {
        binderAlive = false;
        uid = 2000;
        permission = 0;
        linkageFailure = false;
        pingThrows = false;
        requestThrows = false;
        bindThrows = false;
        unbindThrows = false;
        stickyOnAdd = true;
        stickyRegistrations = 0;
        RECEIVED.clear();
        DEAD.clear();
        PERMISSIONS.clear();
        REQUESTS.clear();
        BINDS.clear();
        UNBINDS.clear();
    }

    private static void available() {
        if (linkageFailure) {
            throw new NoClassDefFoundError("rikka/shizuku/Shizuku");
        }
    }

    public static boolean pingBinder() {
        available();
        if (pingThrows) {
            throw new IllegalStateException("ping failed");
        }
        return binderAlive;
    }

    public static int getUid() {
        available();
        return uid;
    }

    public static int checkSelfPermission() {
        available();
        return permission;
    }

    public static void requestPermission(int requestCode) {
        available();
        if (requestThrows) {
            throw new IllegalStateException("request failed");
        }
        REQUESTS.add(requestCode);
    }

    public static void addBinderReceivedListenerSticky(OnBinderReceivedListener listener) {
        available();
        RECEIVED.add(listener);
        stickyRegistrations++;
        if (stickyOnAdd && binderAlive) {
            listener.onBinderReceived();
        }
    }

    public static void addBinderDeadListener(OnBinderDeadListener listener) {
        available();
        DEAD.add(listener);
    }

    public static void addRequestPermissionResultListener(
            OnRequestPermissionResultListener listener) {
        available();
        PERMISSIONS.add(listener);
    }

    public static boolean removeBinderReceivedListener(OnBinderReceivedListener listener) {
        available();
        return RECEIVED.remove(listener);
    }

    public static boolean removeBinderDeadListener(OnBinderDeadListener listener) {
        available();
        return DEAD.remove(listener);
    }

    public static boolean removeRequestPermissionResultListener(
            OnRequestPermissionResultListener listener) {
        available();
        return PERMISSIONS.remove(listener);
    }

    public static void bindUserService(UserServiceArgs args, ServiceConnection connection) {
        available();
        java.util.Objects.requireNonNull(args.processName, "process name suffix must not be null");
        if (bindThrows) {
            throw new IllegalStateException("bind failed");
        }
        BINDS.add(new BindRecord(args, connection));
    }

    public static void unbindUserService(UserServiceArgs args, ServiceConnection connection,
            boolean remove) {
        available();
        if (unbindThrows) {
            throw new IllegalStateException("unbind failed");
        }
        UNBINDS.add(new UnbindRecord(args, connection, remove));
    }

    public static void fireBinderReceived() {
        for (OnBinderReceivedListener listener : new ArrayList<>(RECEIVED)) {
            listener.onBinderReceived();
        }
    }

    public static void fireBinderDead() {
        for (OnBinderDeadListener listener : new ArrayList<>(DEAD)) {
            listener.onBinderDead();
        }
    }

    public static void firePermissionResult(int requestCode, int result) {
        for (OnRequestPermissionResultListener listener : new ArrayList<>(PERMISSIONS)) {
            listener.onRequestPermissionResult(requestCode, result);
        }
    }
}
