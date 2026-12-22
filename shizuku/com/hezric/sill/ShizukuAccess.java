package com.hezric.sill;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import rikka.shizuku.Shizuku;

/**
 * Optional Shizuku-backed shell access. Consumers that include this adapter
 * must also add the Shizuku provider and their own dedicated UserService. Each
 * UserService must verify its callers and expose only typed operations; never
 * expose command execution or a generic Binder relay.
 */
public final class ShizukuAccess implements ShellAccess {
    private static final int SHELL_UID = 2000;
    private static final int PERMISSION_GRANTED = 0;

    private final Context context;
    private final Runnable onChange;
    private final Object lock = new Object();
    private final List<Binding> bindings = new ArrayList<>();

    private State state = State.OFFLINE;
    private boolean closed;
    private boolean unsupported;
    private boolean registered;
    private Listener listener;

    public ShizukuAccess(Context context, Runnable onChange) {
        this.context = applicationContext(Objects.requireNonNull(context, "context"));
        this.onChange = onChange;
        State initial = computeState();
        synchronized (lock) {
            state = initial;
        }
        if (initial == State.UNSUPPORTED) {
            return;
        }
        Listener created = null;
        boolean receivedAdded = false;
        boolean deadAdded = false;
        boolean permissionAdded = false;
        try {
            created = new Listener();
            Shizuku.addBinderReceivedListenerSticky(created);
            receivedAdded = true;
            Shizuku.addBinderDeadListener(created);
            deadAdded = true;
            Shizuku.addRequestPermissionResultListener(created);
            permissionAdded = true;
            synchronized (lock) {
                listener = created;
                registered = true;
            }
        } catch (LinkageError | RuntimeException e) {
            removeAddedListeners(created, receivedAdded, deadAdded, permissionAdded);
            synchronized (lock) {
                unsupported = true;
                state = State.UNSUPPORTED;
                listener = null;
                registered = false;
            }
        }
    }

    @Override
    public State state() {
        refresh();
        synchronized (lock) {
            return closed ? State.OFFLINE : state;
        }
    }

    @Override
    public void request(int requestCode) {
        if (state() != State.DENIED) {
            return;
        }
        try {
            if (Shizuku.getUid() != SHELL_UID) {
                return;
            }
            Shizuku.requestPermission(requestCode);
        } catch (LinkageError e) {
            markUnsupported();
        } catch (RuntimeException e) {
            refresh();
        }
    }

    @Override
    public void bind(Class<?> service, int version, ServiceConnection connection) {
        if (service == null || connection == null || version <= 0) {
            throw new IllegalArgumentException("Invalid user service binding");
        }
        ClassLoader appLoader = ShizukuAccess.class.getClassLoader();
        if (service.getClassLoader() == null
                || (appLoader != null && service.getClassLoader() != appLoader)) {
            throw new IllegalArgumentException("User service must belong to this app");
        }
        if (state() != State.READY) {
            return;
        }
        Object args;
        try {
            args = Api.userServiceArgs(context, service, version);
        } catch (LinkageError e) {
            markUnsupported();
            return;
        } catch (RuntimeException e) {
            refresh();
            return;
        }
        ComponentName component = new ComponentName(context, service);
        Binding binding = new Binding(service, version, connection, args, component);
        synchronized (lock) {
            if (closed || unsupported || state != State.READY) {
                return;
            }
            for (Binding existing : bindings) {
                if (existing.service == service && existing.version == version
                        && existing.connection == connection) {
                    return;
                }
            }
            bindings.add(binding);
        }
        try {
            Api.bind(binding.args, connection);
        } catch (LinkageError e) {
            synchronized (lock) {
                bindings.remove(binding);
                unsupported = true;
            }
            refresh();
            return;
        } catch (RuntimeException e) {
            synchronized (lock) {
                bindings.remove(binding);
            }
            refresh();
            return;
        }
        boolean invalid;
        synchronized (lock) {
            invalid = closed || state != State.READY;
            if (invalid) {
                bindings.remove(binding);
            }
        }
        if (invalid) {
            try {
                Api.unbind(binding.args, connection);
            } catch (LinkageError | RuntimeException ignored) {
                // The service is no longer usable; cleanup is best effort.
            }
        }
    }

    @Override
    public void close() {
        List<Binding> toUnbind;
        Listener registeredListener;
        boolean wasRegistered;
        synchronized (lock) {
            if (closed) {
                return;
            }
            closed = true;
            state = State.OFFLINE;
            toUnbind = new ArrayList<>(bindings);
            bindings.clear();
            registeredListener = listener;
            wasRegistered = registered;
            registered = false;
        }
        if (wasRegistered && registeredListener != null) {
            removeListenerQuietly(registeredListener);
        }
        for (Binding binding : toUnbind) {
            binding.unbind();
        }
    }

    private void refresh() {
        State next = computeState();
        List<Binding> dropped = null;
        boolean changed;
        synchronized (lock) {
            if (closed) {
                state = State.OFFLINE;
                return;
            }
            changed = next != state;
            state = next;
            if (next != State.READY && !bindings.isEmpty()) {
                dropped = new ArrayList<>(bindings);
                bindings.clear();
            }
        }
        if (dropped != null) {
            for (Binding binding : dropped) {
                if (next == State.DENIED) {
                    binding.unbind();
                }
                binding.disconnected();
            }
        }
        if (changed) {
            notifyChanged();
        }
    }

    private State computeState() {
        synchronized (lock) {
            if (closed) {
                return State.OFFLINE;
            }
            if (unsupported) {
                return State.UNSUPPORTED;
            }
        }
        try {
            if (!Shizuku.pingBinder()) {
                return State.OFFLINE;
            }
            if (Shizuku.getUid() != SHELL_UID) {
                return State.DENIED;
            }
            if (Shizuku.checkSelfPermission() != PERMISSION_GRANTED) {
                return State.DENIED;
            }
            return State.READY;
        } catch (LinkageError e) {
            markUnsupportedLocked();
            return State.UNSUPPORTED;
        } catch (RuntimeException e) {
            return State.OFFLINE;
        }
    }

    private void markUnsupported() {
        markUnsupportedLocked();
        refresh();
    }

    private void markUnsupportedLocked() {
        synchronized (lock) {
            unsupported = true;
        }
    }

    private void notifyChanged() {
        Runnable callback = onChange;
        if (callback == null) {
            return;
        }
        try {
            callback.run();
        } catch (RuntimeException ignored) {
            // Consumer failures must not break binder callbacks.
        }
    }

    private void removeListenerQuietly(Listener target) {
        try {
            Shizuku.removeBinderReceivedListener(target);
        } catch (LinkageError | RuntimeException ignored) {
            // Unsupported runtime already unavailable.
        }
        try {
            Shizuku.removeBinderDeadListener(target);
        } catch (LinkageError | RuntimeException ignored) {
            // Unsupported runtime already unavailable.
        }
        try {
            Shizuku.removeRequestPermissionResultListener(target);
        } catch (LinkageError | RuntimeException ignored) {
            // Unsupported runtime already unavailable.
        }
    }

    private static void removeAddedListeners(Listener target, boolean received,
            boolean dead, boolean permission) {
        if (target == null) {
            return;
        }
        if (received) {
            try {
                Shizuku.removeBinderReceivedListener(target);
            } catch (LinkageError | RuntimeException ignored) {
                // Registration already failed.
            }
        }
        if (dead) {
            try {
                Shizuku.removeBinderDeadListener(target);
            } catch (LinkageError | RuntimeException ignored) {
                // Registration already failed.
            }
        }
        if (permission) {
            try {
                Shizuku.removeRequestPermissionResultListener(target);
            } catch (LinkageError | RuntimeException ignored) {
                // Registration already failed.
            }
        }
    }

    private static Context applicationContext(Context context) {
        Context application = context.getApplicationContext();
        return application != null ? application : context;
    }

    private final class Listener implements Shizuku.OnBinderReceivedListener,
            Shizuku.OnBinderDeadListener, Shizuku.OnRequestPermissionResultListener {
        @Override
        public void onBinderReceived() {
            refresh();
        }

        @Override
        public void onBinderDead() {
            refresh();
        }

        @Override
        public void onRequestPermissionResult(int requestCode, int grantResult) {
            refresh();
        }
    }

    private static final class Binding {
        final Class<?> service;
        final int version;
        final ServiceConnection connection;
        final Object args;
        final ComponentName component;

        Binding(Class<?> service, int version, ServiceConnection connection, Object args,
                ComponentName component) {
            this.service = service;
            this.version = version;
            this.connection = connection;
            this.args = args;
            this.component = component;
        }

        void unbind() {
            try {
                Api.unbind(args, connection);
            } catch (LinkageError | RuntimeException ignored) {
                // The service may already be unavailable after permission loss.
            }
        }

        void disconnected() {
            try {
                connection.onServiceDisconnected(component);
            } catch (RuntimeException ignored) {
                // One consumer must not block invalidation of the others.
            }
        }
    }

    private static final class Api {
        private Api() {
        }

        static Object userServiceArgs(Context context, Class<?> service, int version) {
            return new Shizuku.UserServiceArgs(new ComponentName(context, service))
                    .processNameSuffix("sill")
                    .daemon(false)
                    .version(version);
        }

        static void bind(Object args, ServiceConnection connection) {
            Shizuku.bindUserService((Shizuku.UserServiceArgs) args, connection);
        }

        static void unbind(Object args, ServiceConnection connection) {
            Shizuku.unbindUserService((Shizuku.UserServiceArgs) args, connection, true);
        }
    }
}
