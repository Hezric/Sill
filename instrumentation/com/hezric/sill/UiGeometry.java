package com.hezric.sill;

import android.app.Activity;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Platform-only view geometry assertions for Android instrumentation. */
public final class UiGeometry {
    private UiGeometry() {
    }

    public static final class Anchor {
        public final String id;
        public final String kind;
        public final String text;
        public final int maxLines;
        public final boolean allowEllipsis;

        public Anchor(String id, String kind, String text, int maxLines, boolean allowEllipsis) {
            this.id = id;
            this.kind = kind;
            this.text = text;
            this.maxLines = maxLines;
            this.allowEllipsis = allowEllipsis;
        }
    }

    public static final class AnchorReport {
        public final String id;
        public final String kind;
        public boolean found;
        public int matches;
        public boolean attached;
        public boolean shown;
        public float alpha = 1f;
        public float ancestorAlpha = 1f;
        public int width;
        public int height;
        public int contentWidth;
        public int contentHeight;
        public String text;
        public boolean isTextView;
        public boolean hasLayout;
        public int lines = -1;
        public int maxLines = -1;
        public int ellipsis = -1;
        public float lineRight = -1f;
        public float lineBottom = -1f;
        public int layoutWidth = -1;
        public int layoutHeight = -1;
        public Rect screenRect;
        public Rect visibleRect;
        public Rect fullRect;
        public Rect safeRect;
        public final List<String> errors = new ArrayList<>();

        public AnchorReport(String id, String kind) {
            this.id = id;
            this.kind = kind;
        }
    }

    public static final class OverlapReport {
        public final String first;
        public final String second;
        public boolean ancestorContainment;
        public boolean overlap;
        public Rect firstRect;
        public Rect secondRect;
        public final List<String> errors = new ArrayList<>();

        public OverlapReport(String first, String second) {
            this.first = first;
            this.second = second;
        }
    }

    public static final class Report {
        public final List<AnchorReport> anchors = new ArrayList<>();
        public final List<OverlapReport> overlaps = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();

        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public static Report inspect(Activity activity, List<Anchor> anchors,
            List<String[]> nonOverlapping) {
        Report report = new Report();
        View root = activity.getWindow().getDecorView();
        Rect windowFrame = new Rect();
        root.getWindowVisibleDisplayFrame(windowFrame);
        int[] rootLocation = new int[2];
        root.getLocationOnScreen(rootLocation);
        Rect safeRect = new Rect(windowFrame);
        safeRect.offset(-rootLocation[0], -rootLocation[1]);
        if (safeRect.isEmpty()) {
            globalFailure(report, "window visible display frame is empty");
        }

        Map<String, AnchorReport> reports = new LinkedHashMap<>();
        Map<String, View> views = new HashMap<>();
        for (Anchor anchor : anchors) {
            AnchorReport item = inspectAnchor(activity, root, safeRect, anchor, report);
            reports.put(anchor.id, item);
            View found = item.found ? findUnique(activity, root, anchor.id) : null;
            if (found != null) {
                views.put(anchor.id, found);
            }
        }
        Set<String> checkedPairs = new HashSet<>();
        for (String[] pair : nonOverlapping) {
            String first = pair[0];
            String second = pair[1];
            String key = first + "\u0000" + second;
            if (!checkedPairs.add(key)) {
                globalFailure(report, "duplicate non-overlap pair: " + first + ", " + second);
                continue;
            }
            OverlapReport item = new OverlapReport(first, second);
            report.overlaps.add(item);
            View firstView = views.get(first);
            View secondView = views.get(second);
            if (firstView == null || secondView == null) {
                failure(report, item,
                        "non-overlap pair references missing anchor: " + first + ", " + second);
                continue;
            }
            if (isAncestor(firstView, secondView) || isAncestor(secondView, firstView)) {
                item.ancestorContainment = true;
                continue;
            }
            item.firstRect = boundsInRoot(firstView, root);
            item.secondRect = boundsInRoot(secondView, root);
            item.overlap = Rect.intersects(item.firstRect, item.secondRect);
            if (item.overlap) {
                failure(report, item, "anchors overlap: " + first + " " + item.firstRect.toShortString()
                        + " and " + second + " " + item.secondRect.toShortString());
            }
        }
        return report;
    }

    private static AnchorReport inspectAnchor(Activity activity, View root, Rect safeRect,
            Anchor anchor, Report report) {
        AnchorReport item = new AnchorReport(anchor.id, anchor.kind);
        report.anchors.add(item);
        int resourceId = activity.getResources().getIdentifier(anchor.id, "id", activity.getPackageName());
        if (resourceId == 0) {
            failure(report, item, "missing anchor resource id: " + anchor.id);
            return item;
        }
        List<View> matches = new ArrayList<>();
        collect(root, resourceId, matches);
        item.found = !matches.isEmpty();
        item.matches = matches.size();
        if (matches.isEmpty()) {
            failure(report, item, "missing anchor: " + anchor.id);
            return item;
        }
        if (matches.size() != 1) {
            failure(report, item, "anchor " + anchor.id + " matched " + matches.size() + " views");
        }
        View view = matches.get(0);
        item.attached = view.isAttachedToWindow();
        item.shown = view.isShown();
        item.alpha = view.getAlpha();
        item.ancestorAlpha = ancestorAlpha(view);
        if (!item.attached) {
            failure(report, item, "anchor " + anchor.id + " is not attached to a window");
        }
        if (!item.shown) {
            failure(report, item, "anchor " + anchor.id + " is not shown");
        }
        if (item.alpha <= 0f || item.ancestorAlpha <= 0f) {
            failure(report, item, "anchor " + anchor.id + " has transparent alpha: self="
                    + item.alpha + " ancestors=" + item.ancestorAlpha);
        }
        item.width = view.getWidth();
        item.height = view.getHeight();
        item.contentWidth = item.width - view.getPaddingLeft() - view.getPaddingRight();
        item.contentHeight = item.height - view.getPaddingTop() - view.getPaddingBottom();
        if (item.width <= 0) {
            failure(report, item, "anchor " + anchor.id + " width is " + item.width
                    + "px (expected > 0)");
        }
        if (item.height <= 0) {
            failure(report, item, "anchor " + anchor.id + " height is " + item.height
                    + "px (expected > 0)");
        }
        if (item.contentWidth <= 0) {
            failure(report, item, "anchor " + anchor.id + " content width is "
                    + item.contentWidth + "px after padding (expected > 0)");
        }
        if (item.contentHeight <= 0) {
            failure(report, item, "anchor " + anchor.id + " content height is "
                    + item.contentHeight + "px after padding (expected > 0)");
        }
        int[] screenLocation = new int[2];
        view.getLocationOnScreen(screenLocation);
        item.screenRect = new Rect(screenLocation[0], screenLocation[1],
                screenLocation[0] + item.width, screenLocation[1] + item.height);
        item.fullRect = boundsInRoot(view, root);
        item.safeRect = new Rect(safeRect);
        item.visibleRect = new Rect();
        boolean hasVisible = view.getGlobalVisibleRect(item.visibleRect);
        if (!hasVisible || item.visibleRect.isEmpty()) {
            failure(report, item, "anchor " + anchor.id + " is outside the visible area");
        } else {
            if (!item.visibleRect.equals(item.fullRect)) {
                failure(report, item, "anchor " + anchor.id + " is clipped: visible="
                        + item.visibleRect.toShortString() + " full="
                        + item.fullRect.toShortString());
            }
            if (!safeRect.contains(item.visibleRect)) {
                failure(report, item, "anchor " + anchor.id + " visible rect "
                        + item.visibleRect.toShortString() + " is outside window safe area "
                        + safeRect.toShortString());
            }
        }
        if ("text".equals(anchor.kind)) {
            inspectText(anchor, view, item, report);
        } else if (!"view".equals(anchor.kind)) {
            failure(report, item, "anchor " + anchor.id + " has unknown kind: " + anchor.kind);
        }
        return item;
    }

    private static void inspectText(Anchor anchor, View view, AnchorReport item, Report report) {
        if (!(view instanceof TextView)) {
            failure(report, item, "anchor " + anchor.id + " is not a TextView");
            return;
        }
        TextView textView = (TextView) view;
        item.isTextView = true;
        CharSequence value = textView.getText();
        item.text = value == null ? "" : value.toString();
        if (anchor.text != null && !anchor.text.equals(item.text)) {
            failure(report, item, "anchor " + anchor.id + " text is \"" + item.text
                    + "\" (expected \"" + anchor.text + "\")");
        }
        Layout layout = textView.getLayout();
        item.hasLayout = layout != null;
        item.maxLines = anchor.maxLines;
        if (layout == null) {
            failure(report, item, "anchor " + anchor.id + " has no text layout");
            return;
        }
        int lines = layout.getLineCount();
        item.lines = lines;
        if (lines <= 0) {
            failure(report, item, "anchor " + anchor.id + " has no text lines");
            return;
        }
        if (lines > anchor.maxLines) {
            failure(report, item, "anchor " + anchor.id + " has " + lines
                    + " lines, exceeds max_lines " + anchor.maxLines);
        }
        if (textView.getMaxLines() > 0 && lines > textView.getMaxLines()) {
            failure(report, item, "anchor " + anchor.id + " has " + lines
                    + " lines, exceeds TextView maxLines " + textView.getMaxLines());
        }
        int ellipsis = 0;
        float maxRight = 0f;
        float maxBottom = 0f;
        boolean lineClipped = false;
        for (int line = 0; line < lines; line++) {
            ellipsis += layout.getEllipsisCount(line);
            float left = layout.getLineLeft(line);
            float right = layout.getLineRight(line);
            int top = layout.getLineTop(line);
            int bottom = layout.getLineBottom(line);
            maxRight = Math.max(maxRight, right);
            maxBottom = Math.max(maxBottom, bottom);
            if (left < -0.5f || right > layout.getWidth() + 0.5f
                    || top < 0 || bottom > layout.getHeight()) {
                lineClipped = true;
            }
        }
        item.ellipsis = ellipsis;
        item.lineRight = maxRight;
        item.lineBottom = maxBottom;
        item.layoutWidth = layout.getWidth();
        item.layoutHeight = layout.getHeight();
        if (!anchor.allowEllipsis && ellipsis > 0) {
            failure(report, item, "anchor " + anchor.id + " is ellipsized ("
                    + ellipsis + " glyphs)");
        }
        if (!anchor.allowEllipsis && item.text != null) {
            int end = layout.getLineEnd(lines - 1);
            boolean remaining = false;
            for (int offset = end; offset < item.text.length(); offset++) {
                char character = item.text.charAt(offset);
                if (character != '\n' && character != '\r') {
                    remaining = true;
                    break;
                }
            }
            if (remaining) {
                failure(report, item, "anchor " + anchor.id + " text is truncated at line end "
                        + end + " of " + item.text.length());
            }
        }
        if (lineClipped) {
            failure(report, item, "anchor " + anchor.id + " has clipped line bounds: layout="
                    + layout.getWidth() + "x" + layout.getHeight() + " right=" + maxRight
                    + " bottom=" + maxBottom);
        }
        if (item.layoutWidth <= 0 || item.layoutHeight <= 0) {
            failure(report, item, "anchor " + anchor.id + " has empty layout "
                    + item.layoutWidth + "x" + item.layoutHeight);
        }
        if (maxRight > item.contentWidth + 0.5f) {
            failure(report, item, "anchor " + anchor.id + " line right " + maxRight
                    + " exceeds content width " + item.contentWidth);
        }
        if (maxBottom > item.contentHeight + 0.5f) {
            failure(report, item, "anchor " + anchor.id + " line bottom " + maxBottom
                    + " exceeds content height " + item.contentHeight);
        }
    }

    private static View findUnique(Activity activity, View root, String id) {
        int resourceId = activity.getResources().getIdentifier(id, "id", activity.getPackageName());
        if (resourceId == 0) {
            return null;
        }
        List<View> matches = new ArrayList<>();
        collect(root, resourceId, matches);
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static void collect(View view, int id, List<View> matches) {
        if (view.getId() == id) {
            matches.add(view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                collect(group.getChildAt(index), id, matches);
            }
        }
    }

    private static float ancestorAlpha(View view) {
        float result = 1f;
        ViewParent parent = view.getParent();
        while (parent instanceof View) {
            result = Math.min(result, ((View) parent).getAlpha());
            parent = parent.getParent();
        }
        return result;
    }

    private static boolean isAncestor(View candidate, View view) {
        ViewParent parent = view.getParent();
        while (parent instanceof View) {
            if (parent == candidate) {
                return true;
            }
            parent = parent.getParent();
        }
        return false;
    }

    private static Rect boundsInRoot(View view, View root) {
        int left = 0;
        int top = 0;
        View current = view;
        while (current != null && current != root) {
            left += current.getLeft();
            top += current.getTop();
            ViewParent parent = current.getParent();
            if (!(parent instanceof View)) {
                break;
            }
            View parentView = (View) parent;
            left -= parentView.getScrollX();
            top -= parentView.getScrollY();
            current = parentView;
        }
        return new Rect(left, top, left + view.getWidth(), top + view.getHeight());
    }

    private static void globalFailure(Report report, String message) {
        report.errors.add(message);
    }

    private static void failure(Report report, AnchorReport anchor, String message) {
        report.errors.add(message);
        if (anchor != null) {
            anchor.errors.add(message);
        }
    }

    private static void failure(Report report, OverlapReport overlap, String message) {
        report.errors.add(message);
        if (overlap != null) {
            overlap.errors.add(message);
        }
    }
}
