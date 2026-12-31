package com.hezric.sill;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Generic instrumentation entry point driven by a UI gate scenario argument. */
public class UiGateInstrumentation extends Instrumentation {
    private Bundle arguments;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        this.arguments = arguments;
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        JSONObject output = new JSONObject();
        try {
            String encoded = arguments == null ? null : arguments.getString("scenario_b64");
            if (encoded == null || encoded.isEmpty()) {
                throw new IllegalArgumentException("missing scenario_b64 instrumentation argument");
            }
            String screenshotPath = arguments.getString("screenshot_path");
            JSONObject scenario = new JSONObject(new String(
                    Base64.decode(encoded, Base64.DEFAULT), StandardCharsets.UTF_8));
            String packageName = scenario.getString("target_package");
            String activityName = scenario.getString("activity");
            List<UiGeometry.Anchor> anchors = readAnchors(scenario);
            List<String[]> pairs = readPairs(scenario);
            Intent intent = new Intent();
            intent.setClassName(packageName, activityName);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            Activity activity = startActivitySync(intent);
            waitForLayout(activity);
            final UiGeometry.Report[] reportHolder = new UiGeometry.Report[1];
            final JSONObject window = new JSONObject();
            runOnMainSync(() -> {
                reportHolder[0] = UiGeometry.inspect(activity, anchors, pairs);
                try {
                    fillWindow(activity, window);
                } catch (JSONException error) {
                    throw new IllegalStateException(error);
                }
            });
            UiGeometry.Report report = reportHolder[0];
            if (screenshotPath != null && !screenshotPath.isEmpty()) {
                captureScreenshot(this, screenshotPath);
            }
            output.put("ok", report.ok());
            output.put("scenario", scenario.optString("name", ""));
            output.put("target_package", packageName);
            output.put("activity", activityName);
            output.put("window", window);
            output.put("anchors", anchorsJson(report));
            output.put("overlaps", overlapsJson(report));
            output.put("errors", strings(report.errors));
            result.putString("ui_gate_result", output.toString());
            finish(report.ok() ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
            return;
        } catch (Throwable error) {
            try {
                output.put("ok", false);
                JSONArray errors = new JSONArray();
                errors.put(error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage()));
                output.put("errors", errors);
                result.putString("ui_gate_result", output.toString());
            } catch (Throwable ignored) {
                result.putString("ui_gate_result", "{\"ok\":false,\"errors\":[\"instrumentation serialization failed\"]}");
            }
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private static void waitForLayout(Instrumentation instrumentation, Activity activity) {
        long deadline = SystemClock.uptimeMillis() + 10000L;
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync();
            final boolean[] ready = new boolean[1];
            instrumentation.runOnMainSync(() -> {
                View decor = activity.getWindow().getDecorView();
                ready[0] = decor.isAttachedToWindow() && decor.isLaidOut()
                        && decor.isShown() && decor.getWindowVisibility() == View.VISIBLE
                        && decor.getWidth() > 0 && decor.getHeight() > 0;
            });
            if (ready[0]) {
                break;
            }
            SystemClock.sleep(100L);
        }
        instrumentation.waitForIdleSync();
        waitForDraw(instrumentation, activity);
    }

    private static void waitForDraw(Instrumentation instrumentation, Activity activity) {
        final CountDownLatch drawn = new CountDownLatch(1);
        final ViewTreeObserver[] observer = new ViewTreeObserver[1];
        final ViewTreeObserver.OnDrawListener[] listener = new ViewTreeObserver.OnDrawListener[1];
        instrumentation.runOnMainSync(() -> {
            View decor = activity.getWindow().getDecorView();
            observer[0] = decor.getViewTreeObserver();
            listener[0] = () -> drawn.countDown();
            observer[0].addOnDrawListener(listener[0]);
            decor.invalidate();
        });
        long deadline = SystemClock.uptimeMillis() + 10000L;
        while (SystemClock.uptimeMillis() < deadline && drawn.getCount() > 0) {
            SystemClock.sleep(50L);
        }
        instrumentation.runOnMainSync(() -> {
            if (observer[0] != null && observer[0].isAlive()) {
                observer[0].removeOnDrawListener(listener[0]);
            }
        });
        if (drawn.getCount() > 0) {
            throw new IllegalStateException("activity did not draw within timeout");
        }
        for (int index = 0; index < 2; index++) {
            final CountDownLatch frame = new CountDownLatch(1);
            instrumentation.runOnMainSync(() -> Choreographer.getInstance()
                    .postFrameCallback(frameTimeNanos -> frame.countDown()));
            long frameDeadline = SystemClock.uptimeMillis() + 2000L;
            while (SystemClock.uptimeMillis() < frameDeadline && frame.getCount() > 0) {
                SystemClock.sleep(16L);
            }
            if (frame.getCount() > 0) {
                throw new IllegalStateException("activity frame did not present within timeout");
            }
        }
        instrumentation.waitForIdleSync();
    }

    private void waitForLayout(Activity activity) {
        waitForLayout(this, activity);
    }

    private static void captureScreenshot(Instrumentation instrumentation, String path)
            throws Exception {
        if (!path.matches("/data/local/tmp/[A-Za-z0-9_.-]+")) {
            throw new IllegalArgumentException("invalid screenshot path");
        }
        // Let the window enter transition finish before freezing the frame.
        SystemClock.sleep(500L);
        ParcelFileDescriptor descriptor = instrumentation.getUiAutomation()
                .executeShellCommand("screencap -p " + path);
        try (ParcelFileDescriptor.AutoCloseInputStream input =
                     new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            while (input.read() != -1) {
                // Wait until screencap exits and closes the pipe.
            }
        }
    }

    private static void fillWindow(Activity activity, JSONObject window) throws JSONException {
        Configuration config = activity.getResources().getConfiguration();
        WindowManager manager = activity.getWindowManager();
        Rect current = manager.getCurrentWindowMetrics().getBounds();
        Rect maximum = manager.getMaximumWindowMetrics().getBounds();
        View decor = activity.getWindow().getDecorView();
        window.put("screen_width_dp", config.screenWidthDp);
        window.put("screen_height_dp", config.screenHeightDp);
        window.put("density_dpi", config.densityDpi);
        window.put("night_mode", nightMode(config));
        window.put("window_width_px", current.width());
        window.put("window_height_px", current.height());
        window.put("display_width_px", maximum.width());
        window.put("display_height_px", maximum.height());
        window.put("root_width_px", decor.getWidth());
        window.put("root_height_px", decor.getHeight());
    }

    private static String nightMode(Configuration config) {
        int mode = config.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (mode == Configuration.UI_MODE_NIGHT_YES) {
            return "yes";
        }
        if (mode == Configuration.UI_MODE_NIGHT_NO) {
            return "no";
        }
        return "unknown";
    }

    private static List<UiGeometry.Anchor> readAnchors(JSONObject scenario) throws JSONException {
        JSONArray array = scenario.getJSONArray("anchors");
        List<UiGeometry.Anchor> anchors = new ArrayList<>();
        for (int index = 0; index < array.length(); index++) {
            JSONObject item = array.getJSONObject(index);
            String text = item.has("text") && !item.isNull("text") ? item.getString("text") : null;
            int maxLines = item.optInt("max_lines", -1);
            boolean allowEllipsis = item.optBoolean("allow_ellipsis", false);
            anchors.add(new UiGeometry.Anchor(item.getString("id"), item.getString("kind"),
                    text, maxLines, allowEllipsis));
        }
        return anchors;
    }

    private static List<String[]> readPairs(JSONObject scenario) throws JSONException {
        List<String[]> pairs = new ArrayList<>();
        JSONArray array = scenario.optJSONArray("non_overlapping");
        if (array == null) {
            return pairs;
        }
        for (int index = 0; index < array.length(); index++) {
            JSONArray pair = array.getJSONArray(index);
            pairs.add(new String[] {pair.getString(0), pair.getString(1)});
        }
        return pairs;
    }

    private static JSONArray anchorsJson(UiGeometry.Report report) throws JSONException {
        JSONArray array = new JSONArray();
        for (UiGeometry.AnchorReport anchor : report.anchors) {
            JSONObject item = new JSONObject();
            item.put("id", anchor.id);
            item.put("kind", anchor.kind);
            item.put("found", anchor.found);
            item.put("matches", anchor.matches);
            item.put("attached", anchor.attached);
            item.put("shown", anchor.shown);
            item.put("alpha", anchor.alpha);
            item.put("ancestor_alpha", anchor.ancestorAlpha);
            item.put("width_px", anchor.width);
            item.put("height_px", anchor.height);
            item.put("content_width_px", anchor.contentWidth);
            item.put("content_height_px", anchor.contentHeight);
            item.put("text", anchor.text == null ? JSONObject.NULL : anchor.text);
            item.put("is_text_view", anchor.isTextView);
            item.put("has_layout", anchor.hasLayout);
            item.put("lines", anchor.lines);
            item.put("max_lines", anchor.maxLines);
            item.put("ellipsis", anchor.ellipsis);
            item.put("line_right", anchor.lineRight);
            item.put("line_bottom", anchor.lineBottom);
            item.put("layout_width_px", anchor.layoutWidth);
            item.put("layout_height_px", anchor.layoutHeight);
            putRect(item, "screen_rect", anchor.screenRect);
            putRect(item, "visible_rect", anchor.visibleRect);
            putRect(item, "full_rect", anchor.fullRect);
            putRect(item, "safe_rect", anchor.safeRect);
            item.put("errors", strings(anchor.errors));
            array.put(item);
        }
        return array;
    }

    private static JSONArray overlapsJson(UiGeometry.Report report) throws JSONException {
        JSONArray array = new JSONArray();
        for (UiGeometry.OverlapReport overlap : report.overlaps) {
            JSONObject item = new JSONObject();
            item.put("first", overlap.first);
            item.put("second", overlap.second);
            item.put("ancestor_containment", overlap.ancestorContainment);
            item.put("overlap", overlap.overlap);
            putRect(item, "first_rect", overlap.firstRect);
            putRect(item, "second_rect", overlap.secondRect);
            item.put("errors", strings(overlap.errors));
            array.put(item);
        }
        return array;
    }

    private static void putRect(JSONObject target, String key, Rect rect) throws JSONException {
        if (rect == null) {
            target.put(key, JSONObject.NULL);
            return;
        }
        JSONArray values = new JSONArray();
        values.put(rect.left);
        values.put(rect.top);
        values.put(rect.right);
        values.put(rect.bottom);
        target.put(key, values);
    }

    private static JSONArray strings(List<String> values) {
        JSONArray array = new JSONArray();
        for (String value : values) {
            array.put(value);
        }
        return array;
    }
}
