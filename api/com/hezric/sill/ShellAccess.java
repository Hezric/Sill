package com.hezric.sill;

import android.content.ServiceConnection;

public interface ShellAccess extends AutoCloseable {
    enum State { OFFLINE, DENIED, UNSUPPORTED, READY }
    State state();
    void request(int requestCode);
    void bind(Class<?> service, int version, ServiceConnection connection);
    @Override void close();
}
