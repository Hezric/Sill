import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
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

    public static void main(String[] args) {
        Context c = new Context();
        c.resources.dimensions.put(R.dimen.sill_space, 8);
        c.resources.dimensions.put(R.dimen.sill_target, 48);
        for (int role : new int[]{R.color.sill_ink, R.color.sill_ink_variant, R.color.sill_card,
                R.color.sill_primary, R.color.sill_lowest}) c.colors.put(role, role);
        List<Integer> events = new ArrayList<>();
        for (String message : List.of("Unavailable", "Stopped", "Denied")) {
            AlertDialog notice = Expressive.shizukuNotice(c, "Access", message, "Close", null, null);
            assert notice.title.equals("Access") && notice.message.equals(message);
            assert notice.close.equals("Close") && notice.action == null;
        }
        AlertDialog retry = Expressive.shizukuNotice(c, "Access", "Stopped", "Close", "Retry", () -> events.add(0));
        assert retry.action.equals("Retry") && events.isEmpty();
        retry.click.onClick(null, 0);
        assert events.equals(List.of(0));
        reject(() -> Expressive.shizukuNotice(c, "Access", "Stopped", "Close", "Retry", null));
        for (String url : List.of("http://example.org", "https:relative", "https://user@example.org",
                "https:///path", "javascript:alert(1)", "https://bad host")) {
            reject(() -> Expressive.aboutDialog(c, "Clock", "v1", "Time", url, "GitHub", "Close", "No browser"));
        }
        String url = "https://github.com/example/clock";
        AlertDialog about = Expressive.aboutDialog(c, "Clock", "v1", "Time", url, "GitHub", "Close", "No browser");
        assert about.title.toString().contains("Clock") && about.title.toString().contains("v1");
        assert about.message.equals("Time") && about.action.equals("GitHub") && about.close.equals("Close");
        assert c.started == null;
        about.click.onClick(null, 0);
        assert c.started.action.equals("android.intent.action.VIEW") && c.started.data.toString().equals(url);
        c.browser = false;
        about.click.onClick(null, 0);
        assert Toast.shown.equals("No browser");

        LinearLayout parent = new LinearLayout(c);
        c.resources.getConfiguration().fontScale = 1.25f;
        LinearLayout group = Expressive.footer(parent, "Backup", "Import", () -> events.add(1),
                "Export", () -> events.add(2), "About", "v1", () -> events.add(3));
        assert group.orientation == LinearLayout.VERTICAL && group.getChildCount() == 2;
        LinearLayout top = (LinearLayout) group.getChildAt(0), bottom = (LinearLayout) group.getChildAt(1);
        TextView a = (TextView) top.getChildAt(0), b = (TextView) bottom.getChildAt(0);
        assert a.text.equals("Backup") && b.text.equals("About");
        assert a.typeface.family.equals("sans-serif-medium") && a.typeface.family.equals(b.typeface.family);
        assert a.textSize == b.textSize && ((TextView) bottom.getChildAt(1)).text.equals("v1");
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
        System.out.println("Settings views passed");
    }
}
