package com.example.selftaptester;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class TapAccessibilityService extends AccessibilityService {
    public static final String ACTION_START = "com.example.selftaptester.ACTION_START";
    public static final String ACTION_STOP = "com.example.selftaptester.ACTION_STOP";
    public static final String ACTION_CLEAR_LOG = "com.example.selftaptester.ACTION_CLEAR_LOG";
    public static final String ACTION_REFRESH_OVERLAY = "com.example.selftaptester.ACTION_REFRESH_OVERLAY";

    public static final String EXTRA_POINT_X = "pointX";
    public static final String EXTRA_POINT_Y = "pointY";
    public static final String EXTRA_INTERVAL_MS = "intervalMs";
    public static final String EXTRA_DURATION_MS = "durationMs";
    public static final String EXTRA_START_DELAY_MS = "startDelayMs";

    private static final long MIN_INTERVAL_MS = 50L;
    private static final long MAX_INTERVAL_MS = 600000L;
    private static final long MAX_DURATION_MS = 600000L;
    private static final long MAX_DELAY_MS = 600000L;
    private static final int MAX_CLICK_COUNT = 2000;
    private static final long STROKE_DURATION_MS = 80L;
    private static final int MAX_OVERLAY_CHARS = 5000;

    private static volatile boolean connected;

    public static boolean isConnected() {
        return connected;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ScheduledExecutorService scheduler;
    private int scheduleGeneration;
    private WindowManager overlayWindowManager;
    private TextView overlayView;
    private boolean receiverRegistered;

    private final BroadcastReceiver commandReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent == null ? null : intent.getAction();
            log("收到广播命令：" + (action == null ? "(null)" : action));
            if (ACTION_START.equals(action)) {
                startFromIntent(intent);
            } else if (ACTION_STOP.equals(action)) {
                stopSchedule("已收到停止命令");
            } else if (ACTION_CLEAR_LOG.equals(action)) {
                clearLogs();
            } else if (ACTION_REFRESH_OVERLAY.equals(action)) {
                ensureOverlay();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_START);
        filter.addAction(ACTION_STOP);
        filter.addAction(ACTION_CLEAR_LOG);
        filter.addAction(ACTION_REFRESH_OVERLAY);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(commandReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(commandReceiver, filter);
        }
        receiverRegistered = true;
        TestLogBus.log("无障碍服务 onCreate：命令接收器已注册");
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        int[] screen = getScreenSize();
        log("无障碍服务已连接，当前屏幕=" + screen[0] + "×" + screen[1]);
        ensureOverlay();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 时间段坐标模式不依赖窗口事件；保留实现以满足 AccessibilityService 要求。
    }

    @Override
    public void onInterrupt() {
        connected = false;
        log("无障碍服务被中断");
    }

    @Override
    public void onDestroy() {
        connected = false;
        stopSchedule("服务销毁，任务已停止");
        removeOverlay();
        if (receiverRegistered) {
            unregisterReceiver(commandReceiver);
            receiverRegistered = false;
        }
        super.onDestroy();
    }

    private void startFromIntent(Intent intent) {
        ensureOverlay();

        int x = intent.getIntExtra(EXTRA_POINT_X, Integer.MIN_VALUE);
        int y = intent.getIntExtra(EXTRA_POINT_Y, Integer.MIN_VALUE);
        int[] screen = getScreenSize();
        if (x < 0 || y < 0 || x >= screen[0] || y >= screen[1]) {
            log("任务未启动：点击坐标超出当前屏幕 " + screen[0] + "×" + screen[1]);
            return;
        }

        long interval = intent.getLongExtra(EXTRA_INTERVAL_MS, -1L);
        long duration = intent.getLongExtra(EXTRA_DURATION_MS, -1L);
        long delay = intent.getLongExtra(EXTRA_START_DELAY_MS, -1L);
        if (interval < MIN_INTERVAL_MS || interval > MAX_INTERVAL_MS) {
            log("任务未启动：点击间隔应在 " + MIN_INTERVAL_MS + "-" + MAX_INTERVAL_MS + " ms");
            return;
        }
        if (duration < 0 || duration > MAX_DURATION_MS) {
            log("任务未启动：持续时长应在 0-" + MAX_DURATION_MS + " ms");
            return;
        }
        if (delay < 0 || delay > MAX_DELAY_MS) {
            log("任务未启动：开始延迟应在 0-" + MAX_DELAY_MS + " ms");
            return;
        }

        long clickCount = duration / interval + 1;
        if (clickCount > MAX_CLICK_COUNT) {
            log("任务未启动：预计点击 " + clickCount + " 次，超过上限 " + MAX_CLICK_COUNT);
            return;
        }

        stopSchedule("收到新任务，停止旧任务");

        final int generation = ++scheduleGeneration;
        final int finalX = x;
        final int finalY = y;

        ScheduledExecutorService current = Executors.newSingleThreadScheduledExecutor();
        scheduler = current;

        log("任务已接收：屏幕=" + screen[0] + "×" + screen[1]
                + "，点位=(" + x + "," + y + ")"
                + "，间隔=" + interval + "ms"
                + "，持续=" + duration + "ms"
                + "，延迟=" + delay + "ms"
                + "，预计=" + clickCount + "次");

        int clickNumber = 1;
        for (long elapsed = 0L; elapsed <= duration; elapsed += interval) {
            final int currentClickNumber = clickNumber;
            long taskDelay = delay + elapsed;
            current.schedule(new Runnable() {
                @Override
                public void run() {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (generation != scheduleGeneration) {
                                return;
                            }
                            dispatchOneClick(generation, finalX, finalY, currentClickNumber);
                        }
                    });
                }
            }, taskDelay, TimeUnit.MILLISECONDS);
            clickNumber++;
        }

        long finishDelay = delay + duration + 500L;
        current.schedule(new Runnable() {
            @Override
            public void run() {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (generation != scheduleGeneration) {
                            return;
                        }
                        log("所有任务执行完毕");
                        scheduler = null;
                        current.shutdown();
                    }
                });
            }
        }, finishDelay, TimeUnit.MILLISECONDS);
    }

    private void dispatchOneClick(int generation, int x, int y, int clickNumber) {
        if (generation != scheduleGeneration) {
            return;
        }

        int[] screen = getScreenSize();
        if (x < 0 || y < 0 || x >= screen[0] || y >= screen[1]) {
            log("第" + clickNumber + "次点击跳过：坐标超出当前屏幕 " + screen[0] + "×" + screen[1]);
            return;
        }

        log("第" + clickNumber + "次点击开始 @ (" + x + "," + y + ")");

        Path path = new Path();
        path.moveTo(x, y);
        path.lineTo(x, y);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(
                path, 0L, STROKE_DURATION_MS);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();

        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                log("第" + clickNumber + "次点击完成 @ (" + x + "," + y + ")");
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                log("第" + clickNumber + "次点击取消 @ (" + x + "," + y + ")");
            }
        }, mainHandler);

        if (!dispatched) {
            log("第" + clickNumber + "次点击派发失败 @ (" + x + "," + y + ")");
        }
    }

    private int[] getScreenSize() {
        DisplayMetrics metrics = new DisplayMetrics();
        WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager != null) {
            windowManager.getDefaultDisplay().getRealMetrics(metrics);
        }
        return new int[]{
                Math.max(metrics.widthPixels, 1),
                Math.max(metrics.heightPixels, 1)
        };
    }

    private void stopSchedule(String reason) {
        scheduleGeneration++;
        ScheduledExecutorService current = scheduler;
        if (current != null) {
            current.shutdownNow();
            scheduler = null;
        }
        log(reason);
    }

    private void clearLogs() {
        TestLogBus.clear();
        if (overlayView != null) {
            overlayView.setText("");
        }
        log("日志已清空");
    }

    private void log(String message) {
        final String line = TestLogBus.log(message);
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                appendOverlay(line);
            }
        });
    }

    private void ensureOverlay() {
        if (!Settings.canDrawOverlays(this) || overlayView != null) {
            return;
        }
        try {
            WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            if (windowManager == null) {
                return;
            }

            TextView textView = new TextView(this);
            textView.setBackgroundColor(Color.parseColor("#CC000000"));
            textView.setTextColor(Color.WHITE);
            textView.setTextSize(12f);
            textView.setPadding(18, 14, 18, 14);
            textView.setSingleLine(false);
            textView.setText("Self Tap Tester\n");

            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    flags,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            params.x = 24;
            params.y = 160;

            windowManager.addView(textView, params);
            overlayWindowManager = windowManager;
            overlayView = textView;
            TestLogBus.log("悬浮日志已显示");
        } catch (RuntimeException error) {
            TestLogBus.log("悬浮窗创建失败：" + error.getClass().getSimpleName());
        }
    }

    private void appendOverlay(String line) {
        if (overlayView == null) {
            return;
        }
        String next = overlayView.getText().toString() + line + "\n";
        if (next.length() > MAX_OVERLAY_CHARS) {
            next = next.substring(next.length() - MAX_OVERLAY_CHARS);
        }
        overlayView.setText(next);
    }

    private void removeOverlay() {
        if (overlayView != null && overlayWindowManager != null) {
            try {
                overlayWindowManager.removeView(overlayView);
            } catch (RuntimeException ignored) {
                // 视图可能已被系统移除。
            }
        }
        overlayView = null;
        overlayWindowManager = null;
    }
}
