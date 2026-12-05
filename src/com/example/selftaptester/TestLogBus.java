package com.example.selftaptester;

import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class TestLogBus {
    public interface Listener {
        void onLog(String line);

        void onCleared();
    }

    private static final String TAG = "SelfTapTester";
    private static final int MAX_LINES = 5000;
    private static final SimpleDateFormat TIME_FORMAT =
            new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());
    private static final List<String> logs =
            Collections.synchronizedList(new ArrayList<String>());
    private static final List<Listener> listeners =
            Collections.synchronizedList(new ArrayList<Listener>());

    private TestLogBus() {
    }

    public static String log(String message) {
        String line = TIME_FORMAT.format(new Date()) + " " + message;
        logs.add(line);
        trimLogs();
        Log.i(TAG, line);

        List<Listener> snapshot;
        synchronized (listeners) {
            snapshot = new ArrayList<Listener>(listeners);
        }
        for (Listener listener : snapshot) {
            try {
                listener.onLog(line);
            } catch (RuntimeException ignored) {
                // 日志监听失败不应影响测试流程。
            }
        }
        return line;
    }

    public static void clear() {
        logs.clear();
        List<Listener> snapshot;
        synchronized (listeners) {
            snapshot = new ArrayList<Listener>(listeners);
        }
        for (Listener listener : snapshot) {
            try {
                listener.onCleared();
            } catch (RuntimeException ignored) {
                // 日志监听失败不应影响测试流程。
            }
        }
    }

    public static String snapshot() {
        synchronized (logs) {
            StringBuilder builder = new StringBuilder();
            for (String line : logs) {
                builder.append(line).append('\n');
            }
            return builder.toString();
        }
    }

    public static void register(Listener listener) {
        if (listener == null || listeners.contains(listener)) {
            return;
        }
        listeners.add(listener);
    }

    public static void unregister(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private static void trimLogs() {
        synchronized (logs) {
            while (logs.size() > MAX_LINES) {
                logs.remove(0);
            }
        }
    }
}
