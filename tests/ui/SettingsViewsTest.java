import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Insets;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.hezric.sill.AdaptiveScreen;
import com.hezric.sill.Expressive;
import com.hezric.sill.R;
import java.util.ArrayList;
import java.util.List;

public final class SettingsViewsTest {
    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Invalid input must fail before showing or attaching controls.
        }
    }

    private static void neutral(View view, int inset, int role) {
        InsetDrawable background = (InsetDrawable) view.backgroundDrawable;
        assert view.layoutParams.width == 48 && view.layoutParams.height == 48;
        assert background.inset == inset;
        RippleDrawable ripple = (RippleDrawable) background.child;
        assert ripple.color == (0x20000000 | (R.color.sill_ink & 0xffffff));
        GradientDrawable circle = (GradientDrawable) ripple.content;
        assert circle.shape == 1;
        assert circle.color == role;
    }

    private static void transparentClose(View view) {
        InsetDrawable background = (InsetDrawable) view.backgroundDrawable;
        assert view.layoutParams.width == 48 && view.layoutParams.height == 48;
        assert background.inset == 8;
        RippleDrawable ripple = (RippleDrawable) background.child;
        assert ripple.color == (0x20000000 | (R.color.sill_ink & 0xffffff));
        assert ripple.content == null;
        GradientDrawable mask = (GradientDrawable) ripple.mask;
        assert mask.shape == 1;
        assert mask.color == R.color.sill_ink;
    }

    private static LinearLayout body(Dialog dialog) {
        assert dialog.showing && dialog.window.width == -1 && dialog.window.height == -1;
        assert !dialog.window.fits && !dialog.window.contrast;
        assert dialog.window.status == 0 && dialog.window.navigation == 0;
        LinearLayout root = (LinearLayout) dialog.content;
        ScrollView surface = (ScrollView) root.getChildAt(0);
        assert root.gravity == (Gravity.BOTTOM | Gravity.END);
        for (int width : new int[]{599, 600, 720, 359}) {
            root.measure(View.MeasureSpec.EXACTLY | width, View.MeasureSpec.EXACTLY | 800);
            assert surface.layoutParams.width == (width < 600 ? -1 : width / 2) : width;
        }
        float[] corners = ((GradientDrawable) surface.backgroundDrawable).corners;
        assert corners[0] == 28 && corners[2] == 28 && corners[4] == 0 && corners[6] == 0;
        for (int bottom : new int[]{48, 0, 12}) {
            root.dispatchApplyWindowInsets(new WindowInsets(new Insets(3, 24, 5, bottom)));
            assert root.paddingBottom == 0 && root.paddingTop == 24;
            assert surface.paddingBottom == Math.max(16, bottom);
            assert surface.paddingLeft == 3 && surface.paddingRight == 5;
        }
        LinearLayout sheet = (LinearLayout) surface.getChildAt(0);
        View close = ((LinearLayout) sheet.getChildAt(0)).getChildAt(0);
        assert close.contentDescription.equals("Close");
        transparentClose(close);
        return (LinearLayout) sheet.getChildAt(1);
    }

    public static void main(String[] args) {
        Context c = new Context();
        c.resources.dimensions.put(R.dimen.sill_space, 8);
        c.resources.dimensions.put(R.dimen.sill_target, 48);
        for (int role : new int[]{R.color.sill_ink, R.color.sill_ink_variant, R.color.sill_card,
                R.color.sill_primary, R.color.sill_on_primary, R.color.sill_high, R.color.sill_low, R.color.sill_tonal,
                R.color.sill_on_tonal, R.color.sill_surface_container_highest}) c.colors.put(role, role);
        for (int role : new int[]{R.color.sill_page, R.color.sill_outline_variant}) c.colors.put(role, role);
        AdaptiveScreen screen = new AdaptiveScreen(new LinearLayout(c), "Settings", "Close");
        var left = screen.stage.parent;
        var sheet = screen.settings.parent;
        var right = (LinearLayout) ((ScrollView) screen.getChildAt(1)).getChildAt(0);
        assert ((ScrollView) screen.getChildAt(0)).getChildAt(0) == left;
        for (float scale : new float[]{1f, 1.25f}) {
            c.resources.getConfiguration().fontScale = scale;
            for (int width : new int[]{360, 600, 840, 599}) {
                screen.measure(View.MeasureSpec.EXACTLY | width, View.MeasureSpec.EXACTLY | 800);
                assert screen.isSplit() == (width >= 600) : "split at 600dp";
                assert screen.getChildAt(1).visibility == (width >= 600 ? 0 : 8) : "show only the wide panel";
                assert left.getChildAt(0) == screen.stage : "read stage first";
                if (width >= 600) {
                    assert right.children.equals(List.of(screen.primary, screen.settings)) : "controls before settings";
                } else {
                    assert left.getChildAt(1) == screen.primary && screen.settings.parent == sheet
                            : "controls after stage and settings in sheet";
                }
            }
        }
        c.resources.getConfiguration().fontScale = 1f;
        List<Integer> events = new ArrayList<>();
        for (int width : new int[]{360, 680}) {
            c.resources.getConfiguration().screenWidthDp = width;
            Dialog choice = Expressive.choiceDialog(c, "Confirm", "Choose an option",
                    "Continue", () -> events.add(1), "Later", () -> events.add(2));
            assert choice.showing && choice.window.width == (width == 360 ? 312 : 400);
            LinearLayout content = (LinearLayout) ((ScrollView) choice.content).getChildAt(0);
            assert content.getChildAt(0).heading;
            int option = width == 360 ? 1 : 2;
            View button = content.getChildAt(option + 1);
            assert button.getLayoutParams().width == -1;
            button.click.onClick(button);
            assert !choice.showing && events.equals(List.of(option));
            events.clear();
        }
        for (String message : List.of("Unavailable", "Stopped", "Denied")) {
            AlertDialog notice = Expressive.shizukuNotice(c, "Access", message, "Close", null, null);
            assert notice.title.equals("Access") && notice.message.equals(message);
            assert notice.close.equals("Close") && notice.action == null;
        }
        AlertDialog retry = Expressive.shizukuNotice(c, "Access", "Stopped", "Close", "Retry", () -> events.add(0));
        assert retry.getButton(-1).backgroundDrawable instanceof RippleDrawable;
        assert retry.getButton(-3).backgroundDrawable instanceof RippleDrawable;
        assert retry.action.equals("Retry") && events.isEmpty();
        retry.click.onClick(null, 0);
        assert events.equals(List.of(0));
        reject(() -> Expressive.shizukuNotice(c, "Access", "Stopped", "Close", "Retry", null));
        for (String url : List.of("http://example.org", "https:relative", "https://user@example.org",
                "https:///path", "javascript:alert(1)", "https://bad host")) {
            reject(() -> Expressive.aboutSheet(c, "Clock", "1", "Time", 0, url, "Close", "No browser"));
            reject(() -> Expressive.aboutDialog(c, "Clock", "v1", "Time", url, "GitHub", "Close", "No browser"));
        }
        String url = "https://github.com/example/clock";
        AlertDialog about = Expressive.aboutDialog(c, "Clock", "v1", "Time", url, "GitHub", "Close", "No browser");
        LinearLayout legacy = body(about);
        assert ((TextView) legacy.getChildAt(1)).text.equals("1");
        assert ((Button) legacy.getChildAt(3)).text.equals("GitHub");
        Button oldLink = about.getButton(-3);
        assert oldLink == legacy.getChildAt(3);
        oldLink.click.onClick(oldLink);
        assert c.started.data.toString().equals(url);
        c.started = null;
        assert !about.showing;
        Dialog details = Expressive.aboutSheet(c, "Clock", "V0.1.1", "Time", 123, url, "Close", "No browser");
        LinearLayout body = body(details);
        assert ((ImageView) body.getChildAt(0)).resource == 123;
        assert ((TextView) body.getChildAt(1)).text.equals("Clock");
        TextView tag = (TextView) body.getChildAt(2);
        assert tag.text.equals("0.1.1") && tag.features.equals("tnum");
        assert ((TextView) body.getChildAt(3)).text.equals("Time");
        assert body.getChildCount() == 5;
        Button link = (Button) body.getChildAt(4);
        assert !link.singleLine && link.layoutParams.width == -1 && link.layoutParams.height == -2;
        assert link.text.equals("github.com/example/clock");
        assert link.compoundDrawablesRelative[0].resourceId == R.drawable.sill_github;
        assert link.compoundDrawablesRelative[2].resourceId == R.drawable.sill_external;
        assert c.started == null;
        link.click.onClick(link);
        assert c.started.action.equals("android.intent.action.VIEW") && c.started.data.toString().equals(url);
        c.browser = false;
        link.click.onClick(link);
        assert Toast.shown.equals("No browser");
        View close = ((LinearLayout) body.parent.getChildAt(0)).getChildAt(0);
        close.click.onClick(close);
        assert !details.showing;
        Dialog plain = Expressive.aboutSheet(c, "Clock", "0.1.1", "Time", 0, url, "Close", "No browser");
        assert ((TextView) body(plain).getChildAt(1)).text.equals("0.1.1");
        plain.content.click.onClick(plain.content);
        assert !plain.showing;

        LinearLayout parent = new LinearLayout(c);
        c.resources.getConfiguration().fontScale = 1.25f;
        LinearLayout group = Expressive.footer(parent, "Backup", "Import", () -> events.add(1),
                "Export", () -> events.add(2), "About", "v1", () -> events.add(3));
        assert group.orientation == LinearLayout.VERTICAL && group.getChildCount() == 2;
        LinearLayout top = (LinearLayout) group.getChildAt(0), bottom = (LinearLayout) group.getChildAt(1);
        TextView a = (TextView) top.getChildAt(0), b = (TextView) bottom.getChildAt(0);
        assert a.text.equals("Backup") && b.text.equals("About");
        assert a.typeface.family.equals("sans-serif-medium") && a.typeface.family.equals(b.typeface.family);
        assert a.textSize == b.textSize && ((TextView) bottom.getChildAt(1)).text.equals("1");
        assert ((TextView) bottom.getChildAt(1)).compoundDrawablesRelative[2].resourceId == R.drawable.sill_chevron;
        float[] upper = ((GradientDrawable) top.backgroundDrawable).corners;
        float[] lower = ((GradientDrawable) bottom.backgroundDrawable).corners;
        assert upper[0] > upper[4] && lower[0] < lower[4];
        assert bottom.minimumHeight >= 48 && bottom.foreground instanceof RippleDrawable;
        assert ((LinearLayout.LayoutParams) bottom.layoutParams).topMargin == 2;
        a.naturalWidth = 80;
        top.getChildAt(1).naturalWidth = top.getChildAt(2).naturalWidth = 110;
        top.measure(android.view.View.MeasureSpec.EXACTLY | 260, 0);
        assert top.orientation == LinearLayout.VERTICAL;
        top.measure(android.view.View.MeasureSpec.EXACTLY | 360, 0);
        assert top.orientation == LinearLayout.HORIZONTAL;
        top.getChildAt(1).click.onClick(null);
        top.getChildAt(2).click.onClick(null);
        bottom.click.onClick(null);
        assert events.equals(List.of(0, 1, 2, 3));

        events.clear();
        reject(() -> Expressive.stepperRow(parent, "Count", 1, 3, 4, true, true, events::add));
        assert parent.getChildCount() == 1;
        Expressive.StepperRow row = Expressive.stepperRow(parent, "Count", 1, 3, 1, true, true, events::add);
        assert parent.getChildCount() == 2 && row.getChildCount() == 2;
        LinearLayout pill = (LinearLayout) row.getChildAt(1);
        Button minus = (Button) pill.getChildAt(0), plus = (Button) pill.getChildAt(2);
        TextView value = (TextView) pill.getChildAt(1);
        assert pill.backgroundDrawable == null;
        neutral(minus, 8, R.color.sill_tonal);
        neutral(plus, 8, R.color.sill_tonal);
        assert value.minWidth == 32 && value.textSize == 16;
        assert pill.getChildCount() == 3 && value.features.equals("tnum");
        assert minus.minWidth >= 48 && minus.minHeight >= 48 && plus.minWidth >= 48 && plus.minHeight >= 48;
        assert !minus.enabled && plus.enabled && value.text.equals("1") && events.isEmpty();
        minus.click.onClick(minus);
        plus.click.onClick(plus);
        assert minus.enabled && plus.enabled && value.text.equals("2");
        plus.click.onClick(plus);
        plus.click.onClick(plus);
        assert !plus.enabled && value.text.equals("3");
        minus.click.onClick(minus);
        row.setValue(1);
        reject(() -> row.setValue(4));
        assert !minus.enabled && value.text.equals("1") && events.equals(List.of(2, 3, 2));
        for (String sample : List.of("—", "12")) {
            row.setReadOnlyValue(sample);
            assert !row.isEnabled() && !minus.enabled && !plus.enabled && value.text.equals(sample);
            minus.click.onClick(minus);
            plus.click.onClick(plus);
            assert value.text.equals(sample) && events.equals(List.of(2, 3, 2));
        }
        row.setValue(2);
        assert row.isEnabled() && minus.enabled && plus.enabled && value.text.equals("2");
        plus.click.onClick(plus);
        assert value.text.equals("3") && events.equals(List.of(2, 3, 2, 3));
        System.out.println("Settings views passed");
    }
}
