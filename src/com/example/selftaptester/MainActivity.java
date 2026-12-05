package com.example.selftaptester;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.method.ScrollingMovementMethod;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity implements TestLogBus.Listener {
    private static final long MIN_INTERVAL_MS = 50L;
    private static final long MAX_INTERVAL_MS = 600000L;
    private static final long MAX_DURATION_MS = 600000L;
    private static final long MAX_DELAY_MS = 600000L;
    private static final int MAX_CLICK_COUNT = 2000;

    private EditText pointField;
    private EditText intervalField;
    private EditText durationField;
    private EditText delayField;
    private TextView statusView;
    private TextView screenSizeView;
    private TextView logView;

    private WindowManager pickWindowManager;
    private View pickEntryView;
    private RectPickerOverlayView rectPickerView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scrollView = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 48);
        scrollView.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scrollView);

        TextView title = new TextView(this);
        title.setText("Self Tap Tester");
        title.setTextSize(22);
        title.setTextColor(Color.rgb(180, 30, 45));
        title.setGravity(Gravity.CENTER);
        root.addView(title, matchWrap());

        TextView warning = new TextView(this);
        warning.setText("仅用于自有 App / 授权测试页面。\n时间段模式：从开始时刻起，每隔 X ms 点击一次，直到持续时长结束。");
        warning.setTextSize(13);
        warning.setTextColor(Color.rgb(120, 120, 120));
        warning.setPadding(0, 12, 0, 18);
        root.addView(warning, matchWrap());

        statusView = new TextView(this);
        statusView.setTextSize(14);
        statusView.setTextColor(Color.rgb(40, 40, 40));
        root.addView(statusView, matchWrap());

        screenSizeView = new TextView(this);
        screenSizeView.setTextSize(16);
        screenSizeView.setTextColor(Color.rgb(20, 90, 180));
        screenSizeView.setPadding(0, 8, 0, 4);
        root.addView(screenSizeView, matchWrap());

        pointField = addField(root, "点击坐标 x,y", "例如：540,1200", "540,1200");

        Button pickPointButton = new Button(this);
        pickPointButton.setText("显示蓝色选区入口（切到目标页后点击）");
        pickPointButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPickEntry();
            }
        });
        root.addView(pickPointButton, matchWrap());

        Button hidePickButton = new Button(this);
        hidePickButton.setText("关闭选区入口");
        hidePickButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hidePickControls();
                Toast.makeText(MainActivity.this, "已关闭选区入口", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(hidePickButton, matchWrap());

        intervalField = addField(root, "点击间隔 X ms", "50-600000", "200");
        durationField = addField(root, "持续时长 ms", "0-600000，0 表示只点一次", "2000");
        delayField = addField(root, "开始延迟 ms", "0-600000", "3000");

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(buttonRow, matchWrap());

        Button accessibilityButton = new Button(this);
        accessibilityButton.setText("开启无障碍");
        accessibilityButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAccessibilitySettings();
            }
        });
        buttonRow.addView(accessibilityButton, weightWrap());

        Button overlayButton = new Button(this);
        overlayButton.setText("开启悬浮窗");
        overlayButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOverlaySettings();
            }
        });
        buttonRow.addView(overlayButton, weightWrap());

        Button refreshSizeButton = new Button(this);
        refreshSizeButton.setText("刷新尺寸");
        refreshSizeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateStatus();
                Toast.makeText(MainActivity.this, "已刷新当前屏幕尺寸", Toast.LENGTH_SHORT).show();
            }
        });
        buttonRow.addView(refreshSizeButton, weightWrap());

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(actionRow, matchWrap());

        Button startButton = new Button(this);
        startButton.setText("开始测试");
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startTest();
            }
        });
        actionRow.addView(startButton, weightWrap());

        Button stopButton = new Button(this);
        stopButton.setText("停止");
        stopButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCommand(TapAccessibilityService.ACTION_STOP);
                TestLogBus.log("已下发停止命令");
            }
        });
        actionRow.addView(stopButton, weightWrap());

        Button clearButton = new Button(this);
        clearButton.setText("清空日志");
        clearButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TestLogBus.clear();
                sendCommand(TapAccessibilityService.ACTION_CLEAR_LOG);
            }
        });
        actionRow.addView(clearButton, weightWrap());

        TextView logTitle = new TextView(this);
        logTitle.setText("运行日志");
        logTitle.setTextSize(15);
        logTitle.setPadding(0, 20, 0, 8);
        root.addView(logTitle, matchWrap());

        logView = new TextView(this);
        logView.setBackgroundColor(Color.rgb(24, 24, 24));
        logView.setTextColor(Color.rgb(240, 240, 240));
        logView.setTextSize(12);
        logView.setPadding(16, 16, 16, 16);
        logView.setHeight(240);
        logView.setMovementMethod(new ScrollingMovementMethod());
        logView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                return false;
            }
        });
        root.addView(logView, matchWrap());
    }

    @Override
    protected void onResume() {
        super.onResume();
        TestLogBus.register(this);
        logView.setText(TestLogBus.snapshot());
        scrollLogToBottom();
        updateStatus();
        if (Settings.canDrawOverlays(this)) {
            sendCommand(TapAccessibilityService.ACTION_REFRESH_OVERLAY);
        }
    }

    @Override
    protected void onPause() {
        TestLogBus.unregister(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        hidePickControls();
        super.onDestroy();
    }

    @Override
    public void onLog(String line) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                logView.append(line);
                logView.append("\n");
                scrollLogToBottom();
            }
        });
    }

    @Override
    public void onCleared() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                logView.setText("");
            }
        });
    }

    private void scrollLogToBottom() {
        logView.post(new Runnable() {
            @Override
            public void run() {
                logView.scrollTo(0, logView.getBottom());
            }
        });
    }

    private EditText addField(LinearLayout root, String label, String hint, String value) {
        TextView textLabel = new TextView(this);
        textLabel.setText(label);
        textLabel.setTextSize(14);
        textLabel.setPadding(0, 12, 0, 4);
        root.addView(textLabel, matchWrap());

        EditText field = new EditText(this);
        field.setHint(hint);
        field.setText(value);
        field.setSingleLine(true);
        root.addView(field, matchWrap());
        return field;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams weightWrap() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f);
        params.setMargins(4, 8, 4, 8);
        return params;
    }

    private void updateStatus() {
        String accessibility;
        if (!isAccessibilityEnabled()) {
            accessibility = "未开启";
        } else if (TapAccessibilityService.isConnected()) {
            accessibility = "已开启且已连接";
        } else {
            accessibility = "已开启但未连接（请关闭再打开）";
        }
        String overlay = Settings.canDrawOverlays(this) ? "已开启" : "未开启";
        statusView.setText("无障碍服务：" + accessibility + "\n悬浮窗权限：" + overlay);

        int[] screen = getScreenSize();
        screenSizeView.setText("当前屏幕尺寸：" + screen[0] + " × " + screen[1]);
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

    private int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }

    private boolean isAccessibilityEnabled() {
        String setting = Settings.Secure.getString(
                getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(setting)) {
            return false;
        }
        ComponentName expected = new ComponentName(this, TapAccessibilityService.class);
        String[] entries = setting.split(":");
        for (String entry : entries) {
            ComponentName current = ComponentName.unflattenFromString(entry);
            if (expected.equals(current)) {
                return true;
            }
        }
        return false;
    }

    private void openAccessibilitySettings() {
        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        startActivity(intent);
        Toast.makeText(this, "找到 Self Tap Tester 后开启服务", Toast.LENGTH_LONG).show();
    }

    private void openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
            Toast.makeText(this, "允许显示在其他应用上层后返回", Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "悬浮窗权限已开启", Toast.LENGTH_SHORT).show();
        }
    }

    private void showPickEntry() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "选择区域需要悬浮窗权限", Toast.LENGTH_SHORT).show();
            openOverlaySettings();
            return;
        }

        final WindowManager windowManager =
                (WindowManager) getApplicationContext().getSystemService(WINDOW_SERVICE);
        if (windowManager == null) {
            Toast.makeText(this, "WindowManager 不可用", Toast.LENGTH_SHORT).show();
            return;
        }

        removePickEntry();
        removeRectPicker();

        final TextView entry = new TextView(this);
        entry.setText("选区入口\n点击绘制");
        entry.setBackgroundColor(Color.parseColor("#CC2962FF"));
        entry.setTextColor(Color.WHITE);
        entry.setTextSize(14f);
        entry.setGravity(Gravity.CENTER);
        entry.setPadding(24, 16, 24, 16);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        int[] screen = getScreenSize();
        params.x = Math.max(12, screen[0] / 2 - 120);
        params.y = Math.max(200, screen[1] / 3);

        final float[] startRaw = new float[2];
        final int[] startParams = new int[2];
        final boolean[] moved = new boolean[1];
        entry.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startRaw[0] = event.getRawX();
                    startRaw[1] = event.getRawY();
                    startParams[0] = params.x;
                    startParams[1] = params.y;
                    moved[0] = false;
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    float dx = event.getRawX() - startRaw[0];
                    float dy = event.getRawY() - startRaw[1];
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                        moved[0] = true;
                    }
                    int[] size = getScreenSize();
                    params.x = clamp((int) (startParams[0] + dx), 0, Math.max(0, size[0] - v.getWidth()));
                    params.y = clamp((int) (startParams[1] + dy), 0, Math.max(0, size[1] - v.getHeight()));
                    try {
                        windowManager.updateViewLayout(v, params);
                    } catch (RuntimeException ignored) {
                        // 视图可能已被系统移除。
                    }
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    if (!moved[0]) {
                        showRectPicker();
                    }
                    return true;
                }
                return true;
            }
        });

        try {
            windowManager.addView(entry, params);
            pickWindowManager = windowManager;
            pickEntryView = entry;
            TestLogBus.log("蓝色选区入口已显示：可拖动；切到目标页面后点击入口绘制选区");
            Toast.makeText(this, "蓝色选区入口已显示", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException error) {
            TestLogBus.log("蓝色选区入口显示失败：" + error.getClass().getSimpleName());
            Toast.makeText(this, "入口显示失败：" + error.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
    }

    private void showRectPicker() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "绘制选区需要悬浮窗权限", Toast.LENGTH_SHORT).show();
            return;
        }

        final WindowManager windowManager =
                (WindowManager) getApplicationContext().getSystemService(WINDOW_SERVICE);
        if (windowManager == null) {
            return;
        }

        removePickEntry();
        removeRectPicker();

        RectPickerOverlayView picker = new RectPickerOverlayView(this, new RectPickerOverlayView.Listener() {
            @Override
            public void onConfirm(Rect rect) {
                removeRectPicker();
                int x = rect.centerX();
                int y = rect.centerY();
                pointField.setText(x + "," + y);
                TestLogBus.log("已选择点击区域：(" + rect.left + "," + rect.top + ")-("
                        + rect.right + "," + rect.bottom + ")，回填中心点=(" + x + "," + y + ")");
                Toast.makeText(MainActivity.this, "已回填中心点：(" + x + "," + y + ")", Toast.LENGTH_SHORT).show();
                showPickEntry();
            }

            @Override
            public void onCancel() {
                removeRectPicker();
                TestLogBus.log("已取消选择点击区域");
                showPickEntry();
            }
        });

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = 0;

        try {
            windowManager.addView(picker, params);
            pickWindowManager = windowManager;
            rectPickerView = picker;
            TestLogBus.log("矩形选区已显示：首次点击生成矩形，确认后回填中心点");
        } catch (RuntimeException error) {
            TestLogBus.log("矩形选区显示失败：" + error.getClass().getSimpleName());
            Toast.makeText(this, "选区显示失败：" + error.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            showPickEntry();
        }
    }

    private void hidePickControls() {
        removePickEntry();
        removeRectPicker();
        TestLogBus.log("选区入口和选区已关闭");
    }

    private void removePickEntry() {
        if (pickEntryView != null && pickWindowManager != null) {
            try {
                pickWindowManager.removeView(pickEntryView);
            } catch (RuntimeException ignored) {
                // 视图可能已被系统移除。
            }
        }
        pickEntryView = null;
    }

    private void removeRectPicker() {
        if (rectPickerView != null && pickWindowManager != null) {
            try {
                pickWindowManager.removeView(rectPickerView);
            } catch (RuntimeException ignored) {
                // 视图可能已被系统移除。
            }
        }
        rectPickerView = null;
    }

    private void startTest() {
        TestLogBus.log("收到开始测试点击");

        if (!isAccessibilityEnabled()) {
            failStart("无障碍服务未在设置中开启，请先点击“开启无障碍”");
            return;
        }
        if (!TapAccessibilityService.isConnected()) {
            failStart("无障碍服务未真正连接，请在系统设置中关闭再开启 Self Tap Tester");
            return;
        }

        int[] point;
        long interval;
        long duration;
        long delay;
        try {
            point = parsePoint(pointField.getText().toString());
            interval = parseLong(intervalField.getText().toString(), "点击间隔");
            duration = parseLong(durationField.getText().toString(), "持续时长");
            delay = parseLong(delayField.getText().toString(), "开始延迟");
        } catch (IllegalArgumentException error) {
            failStart(error.getMessage());
            return;
        }

        if (interval < MIN_INTERVAL_MS || interval > MAX_INTERVAL_MS) {
            failStart("点击间隔范围：" + MIN_INTERVAL_MS + "-" + MAX_INTERVAL_MS + " ms");
            return;
        }
        if (duration < 0 || duration > MAX_DURATION_MS) {
            failStart("持续时长范围：0-" + MAX_DURATION_MS + " ms");
            return;
        }
        if (delay < 0 || delay > MAX_DELAY_MS) {
            failStart("开始延迟范围：0-" + MAX_DELAY_MS + " ms");
            return;
        }

        long clickCount = duration / interval + 1;
        if (clickCount > MAX_CLICK_COUNT) {
            failStart("预计点击 " + clickCount + " 次，超过上限 " + MAX_CLICK_COUNT);
            return;
        }

        Intent intent = new Intent(TapAccessibilityService.ACTION_START);
        intent.setPackage(getPackageName());
        intent.putExtra(TapAccessibilityService.EXTRA_POINT_X, point[0]);
        intent.putExtra(TapAccessibilityService.EXTRA_POINT_Y, point[1]);
        intent.putExtra(TapAccessibilityService.EXTRA_INTERVAL_MS, interval);
        intent.putExtra(TapAccessibilityService.EXTRA_DURATION_MS, duration);
        intent.putExtra(TapAccessibilityService.EXTRA_START_DELAY_MS, delay);
        sendBroadcast(intent);

        int[] screen = getScreenSize();
        TestLogBus.log("已下发开始命令（广播已发送）：屏幕=" + screen[0] + "×" + screen[1]
                + "，点位=(" + point[0] + "," + point[1] + ")"
                + "，间隔=" + interval + "ms"
                + "，持续=" + duration + "ms"
                + "，延迟=" + delay + "ms"
                + "，预计=" + clickCount + "次");
        Toast.makeText(this, "任务已下发，请切到要测试的页面并保持前台", Toast.LENGTH_SHORT).show();
    }

    private void failStart(String message) {
        TestLogBus.log("开始测试失败：" + message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void sendCommand(String action) {
        Intent intent = new Intent(action);
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
    }

    private int[] parsePoint(String text) {
        String[] parts = text.split(",");
        if (parts.length != 2) {
            throw new IllegalArgumentException("坐标格式应为 x,y");
        }
        int x = Integer.parseInt(parts[0].trim());
        int y = Integer.parseInt(parts[1].trim());
        int[] screen = getScreenSize();
        if (x < 0 || y < 0 || x >= screen[0] || y >= screen[1]) {
            throw new IllegalArgumentException("坐标超出当前屏幕尺寸：" + screen[0] + "×" + screen[1]);
        }
        return new int[]{x, y};
    }

    private long parseLong(String text, String name) {
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(name + "不是数字");
        }
    }
}
