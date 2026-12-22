import android.content.Context;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.hezric.sill.Components;
import com.hezric.sill.NativeComponents;
import com.hezric.sill.R;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public final class ComponentsTest {
    private static int checks;

    private ComponentsTest() {
    }

    public static void main(String[] args) {
        checkClassContract();
        checkShell();
        checkCard();
        checkStatus();
        checkAction();
        checkGroup();
        checkLink();
        System.out.println("NativeComponents checks passed (" + checks + " assertions)");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static Context testContext() {
        Context context = new Context();
        context.resources.dimensions.put(R.dimen.sill_space, 16);
        context.resources.dimensions.put(R.dimen.sill_target, 48);
        context.resources.dimensions.put(R.dimen.sill_card_padding, 20);
        context.resources.dimensions.put(R.dimen.sill_group_gap, 4);
        context.resources.dimensions.put(R.dimen.sill_dot, 6);
        context.resources.dimensions.put(R.dimen.sill_action_min, 88);
        context.resources.dimensions.put(R.dimen.sill_action_padding, 24);
        context.resources.dimensions.put(R.dimen.sill_action_gap, 8);
        context.resources.dimensions.put(R.dimen.sill_heading_top, 24);
        context.resources.dimensions.put(R.dimen.sill_heading_bottom, 8);
        context.colors.put(R.color.sill_ink_variant, 0xFF101010);
        context.colors.put(R.color.sill_primary, 0xFF202020);
        context.colors.put(R.color.sill_outline, 0xFF303030);
        return context;
    }

    private static void checkAttached(ViewGroup parent, int before, View view, String name) {
        check(parent.children.size() == before + 1, name + " attaches exactly once");
        check(parent.children.get(before) == view, name + " returns the attached view");
        check(parent.getChildAt(before) == view, name + " is the new child");
        check(view.attachCount == 1, name + " has exactly one attachment");
        check(view.parent == parent, name + " has the supplied parent");
    }

    private static void checkClassContract() {
        Class<NativeComponents> type = NativeComponents.class;
        check(Components.class.isAssignableFrom(type), "NativeComponents implements Components");
        check(Modifier.isPublic(type.getModifiers()), "NativeComponents is public");
        check(!Modifier.isAbstract(type.getModifiers()), "NativeComponents is concrete");
        Constructor<?>[] constructors = type.getDeclaredConstructors();
        check(constructors.length == 1, "NativeComponents has one constructor");
        check(Modifier.isPublic(constructors[0].getModifiers())
                && constructors[0].getParameterCount() == 0, "NativeComponents has a public no-arg constructor");
        for (Field field : type.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers)) {
                check(Modifier.isFinal(modifiers)
                        && (field.getType().isPrimitive() || field.getType() == String.class),
                        "no static state retains views or activities: " + field.getName());
            } else {
                check(!Context.class.isAssignableFrom(field.getType())
                        && !View.class.isAssignableFrom(field.getType()),
                        "no retained context or view field: " + field.getName());
            }
        }
    }

    private static void checkShell() {
        Context context = testContext();
        Context otherContext = testContext();
        LinearLayout host = new LinearLayout(context);
        LinearLayout otherHost = new LinearLayout(otherContext);
        LinearLayout[] inflatedColumn = new LinearLayout[1];
        LayoutInflater.reset();
        LayoutInflater.factory = layout -> {
            check(layout == R.layout.sill_shell, "shell inflates res/layout/sill_shell");
            Context inflateContext = LayoutInflater.lastContext;
            ScrollView shell = new ScrollView(inflateContext);
            LinearLayout column = new LinearLayout(inflateContext);
            column.setId(R.id.sill_column);
            shell.addView(column, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            inflatedColumn[0] = column;
            return shell;
        };
        NativeComponents components = new NativeComponents();
        ViewGroup column = components.shell(host);
        check(LayoutInflater.inflateCalls == 1, "shell inflates once per screen");
        check(LayoutInflater.lastContext == context, "shell inflater uses parent themed context");
        check(LayoutInflater.lastRoot == host && !LayoutInflater.lastAttach,
                "shell inflates without attaching twice");
        check(host.children.size() == 1, "shell attaches exactly once");
        check(host.attachCount == 0, "host itself is not attached");
        View shell = host.children.get(0);
        check(shell instanceof ScrollView, "shell attaches the ScrollView root");
        check(column == inflatedColumn[0], "shell returns the sill_column child");
        check(column.getContext() == context, "shell column uses parent themed context");
        check(shell.parent == host && shell.attachCount == 1, "shell is attached once");
        check(shell.insetsListener != null, "shell applies system bar insets");
        WindowInsets bars = new WindowInsets(new Insets(3, 5, 7, 9));
        WindowInsets consumed = shell.dispatchApplyWindowInsets(bars);
        check(consumed == WindowInsets.CONSUMED, "shell consumes system bar insets once");
        check(shell.paddingLeft == 3 && shell.paddingTop == 5
                && shell.paddingRight == 7 && shell.paddingBottom == 9,
                "shell padding matches system bar insets");
        shell.dispatchApplyWindowInsets(bars);
        check(shell.paddingLeft == 3 && shell.paddingTop == 5
                && shell.paddingRight == 7 && shell.paddingBottom == 9,
                "reapplying insets does not accumulate padding");
        shell.dispatchApplyWindowInsets(new WindowInsets(new Insets(1, 2, 3, 4)));
        check(shell.paddingLeft == 1 && shell.paddingTop == 2
                && shell.paddingRight == 3 && shell.paddingBottom == 4,
                "insets are computed from the initial padding each time");

        ViewGroup otherColumn = components.shell(otherHost);
        check(LayoutInflater.inflateCalls == 2, "a second screen inflates its own shell once");
        check(LayoutInflater.lastContext == otherContext, "second shell uses its own themed context");
        check(otherHost.children.size() == 1 && otherHost.children.get(0) != shell,
                "second shell attaches a new view once");
        check(otherColumn.getContext() == otherContext && otherColumn != column,
                "second shell returns its own column");
    }

    private static void checkCard() {
        Context context = testContext();
        Context otherContext = testContext();
        LinearLayout column = new LinearLayout(context);
        NativeComponents components = new NativeComponents();
        int before = column.children.size();
        ViewGroup card = components.card(column);
        check(card instanceof LinearLayout, "card is a ViewGroup");
        checkAttached(column, before, card, "card");
        check(((LinearLayout) card).orientation == LinearLayout.VERTICAL, "card is vertical");
        check(card.getContext() == context, "card uses parent themed context");
        check(card.backgroundResource == R.drawable.sill_card, "card uses sill_card drawable");
        check(card.paddingStart == 20 && card.paddingEnd == 20
                && card.paddingTop == 20 && card.paddingBottom == 20,
                "card uses dedicated padding");
        check(card.layoutParams instanceof LinearLayout.LayoutParams,
                "card uses column layout params");
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) card.layoutParams;
        check(params.width == LinearLayout.LayoutParams.MATCH_PARENT
                && params.height == LinearLayout.LayoutParams.WRAP_CONTENT,
                "card fills the column width");
        check(params.bottomMargin == 4, "grouped cards have a small gap");

        ViewGroup second = components.card(column);
        check(column.children.size() == 2 && second != card && column.children.get(1) == second,
                "each card attaches a new view once");

        LinearLayout otherColumn = new LinearLayout(otherContext);
        ViewGroup otherCard = components.card(otherColumn);
        check(otherCard.getContext() == otherContext,
                "card uses its own parent's themed context");
        check(otherCard != card, "cards are never shared between parents");
    }

    private static void checkStatus() {
        Context context = testContext();
        NativeComponents components = new NativeComponents();
        LinearLayout card = new LinearLayout(context);
        int before = card.children.size();
        TextView status = components.status(card, "Offline", false);
        checkAttached(card, before, status, "status");
        check("Offline".equals(status.text.toString()), "status keeps the caller label");
        check(status.textSize == 13 && status.textColor == context.colors.get(R.color.sill_ink_variant),
                "status text uses sill_ink_variant");
        check(status.backgroundResource == R.drawable.sill_status,
                "status uses the outlined sill_status background");
        check(status.typeface != null && status.typeface.style == Typeface.NORMAL
                && "sans-serif".equals(status.typeface.family),
                "status text is regular weight");
        check(!status.clickable && !status.longClickable
                && !status.focusable && !status.focusableInTouchMode,
                "status has no click or focus action");
        check(!status.selected && !status.textIsSelectable,
                "inactive status is unselected and not text-selectable");
        check(status.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_YES,
                "status keeps its TalkBack name");
        check(status.gravity == (Gravity.START | Gravity.CENTER_VERTICAL),
                "status aligns to start and centers vertically");
        Drawable dot = status.compoundDrawablesRelative[0];
        check(dot != null && dot.resourceId == R.drawable.sill_dot,
                "status shows the decorative sill_dot at start");
        check(dot.mutated && dot.tinted, "status dot is mutated before tinting");
        check(dot.tint == context.colors.get(R.color.sill_outline),
                "inactive status dot uses sill_outline");
        check(status.compoundDrawablesRelative[1] == null
                && status.compoundDrawablesRelative[2] == null
                && status.compoundDrawablesRelative[3] == null,
                "status dot is decorative and only at start");
        check(status.compoundDrawablePadding == 6, "status dot gap");
        check(status.layoutParams instanceof LinearLayout.LayoutParams,
                "status uses card layout params");
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) status.layoutParams;
        check(params.width == LinearLayout.LayoutParams.WRAP_CONTENT
                && params.height == LinearLayout.LayoutParams.WRAP_CONTENT,
                "status wraps its label");
        check(params.topMargin == 8 && params.gravity == Gravity.START,
                "status sits under the heading, start aligned");

        LinearLayout activeCard = new LinearLayout(context);
        TextView active = components.status(activeCard, "Online", true);
        check(activeCard.children.size() == 1 && activeCard.children.get(0) == active,
                "active status attaches once");
        check(active.selected, "active status exposes state without relying on color");
        check("Online".equals(active.text.toString()), "active label carries localized state text");
        Drawable activeDot = active.compoundDrawablesRelative[0];
        check(activeDot != null && activeDot.tint == context.colors.get(R.color.sill_primary),
                "active status dot uses sill_primary");
        check(!active.clickable && !active.focusable
                && active.backgroundResource == R.drawable.sill_status,
                "active status keeps the non-interactive outlined tag");

        TextView second = components.status(card, "Unknown", false);
        check(card.children.size() == 2 && second != status && card.children.get(1) == second,
                "each status attaches a new view once");
    }

    private static void checkAction() {
        for (boolean primary : new boolean[] {true, false}) {
            Context context = testContext();
            LinearLayout card = new LinearLayout(context);
            NativeComponents components = new NativeComponents();
            int before = card.children.size();
            Button button = components.action(card, "Continue", primary);
            checkAttached(card, before, button, "action");
            check(button.getContext() == context, "action uses parent themed context");
            check("Continue".equals(button.text.toString()), "action keeps the caller label");
            check(!button.singleLine, "allow wrapped labels");
            check(!button.allCaps, "action preserves localized label case");
            check(button.backgroundResource == (primary
                    ? R.drawable.sill_primary : R.drawable.sill_tonal),
                    "action uses the requested pill drawable");
            check(button.textColorStateList != null && button.textColorStateList.resourceId
                    == (primary ? R.color.sill_primary_label : R.color.sill_tonal_label),
                    "action uses the matching label color state list");
            check(button.minHeight == 48 && button.minWidth == 88,
                    "action preserves sill_target touch bounds");
            check(button.paddingStart == 24 && button.paddingEnd == 24
                    && button.paddingTop == 0 && button.paddingBottom == 0,
                    "action pill padding");
            check(button.gravity == Gravity.CENTER, "action label is centered");
            check(button.layoutParams instanceof LinearLayout.LayoutParams,
                    "action uses card layout params");
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.layoutParams;
            check(button.textSize == 14 && "sans-serif-medium".equals(button.typeface.family),
                    "action typography");
            check(params.width == LinearLayout.LayoutParams.WRAP_CONTENT && params.gravity == Gravity.END
                    && params.height == LinearLayout.LayoutParams.WRAP_CONTENT,
                    "single action aligns to end");
            check(params.topMargin == 16, "action separates from previous content with sill_space");

            Button second = components.action(card, "Continue", primary);
            check(card.children.size() == 2 && second != button && card.children.get(1) == second,
                    "each action attaches a new view once");
        }
    }

    private static void checkGroup() {
        Context context = testContext();
        Components components = new NativeComponents();
        LinearLayout column = new LinearLayout(context);
        TextView title = components.heading(column, "Storage");
        checkAttached(column, 0, title, "heading");
        LinearLayout.LayoutParams margins = (LinearLayout.LayoutParams) title.layoutParams;
        check(title.heading && "Storage".equals(title.text) && title.textSize == 14
                && "sans-serif-medium".equals(title.typeface.family)
                && title.textColor == context.colors.get(R.color.sill_ink_variant), "heading label");
        check(title.paddingStart == 20 && margins.topMargin == 24 && margins.bottomMargin == 8,
                "heading aligns with card content");
        ViewGroup card = components.card(column);
        Button first = components.action(card, "Cancel", false);
        Button last = components.action(card, "Save changes", true);
        first.naturalWidth = 88;
        last.naturalWidth = 150;
        LinearLayout row = (LinearLayout) components.actions(card, first, last);
        checkAttached(card, 0, row, "actions");
        check(row.getChildAt(0) == first && row.getChildAt(1) == last && row.gravity == Gravity.END,
                "actions preserve order and align to end");
        for (int width : new int[] {246, 245, 400, 500}) {
            context.resources.getConfiguration().fontScale = width == 400 ? 2f : 1f;
            row.measure(View.MeasureSpec.EXACTLY | width, 0);
            boolean stacked = width == 245 || width == 400;
            check(row.orientation == (stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL),
                    "stack on overflow or large fonts, restore on resize");
            for (int i = 0; i < 2; i++) {
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) row.getChildAt(i).layoutParams;
                check(p.width == (stacked ? LinearLayout.LayoutParams.MATCH_PARENT
                        : LinearLayout.LayoutParams.WRAP_CONTENT), "responsive action width");
                check(p.leftMargin == (i == 1 && !stacked ? 8 : 0)
                        && p.topMargin == (i == 1 && stacked ? 8 : 0), "gap only between buttons");
            }
        }
    }

    private static void checkLink() {
        Context context = testContext();
        LinearLayout card = new LinearLayout(context);
        NativeComponents components = new NativeComponents();
        int before = card.children.size();
        Button link = components.link(card, "Open settings");
        checkAttached(card, before, link, "link");
        check(link.getContext() == context, "link uses parent themed context");
        check("Open settings".equals(link.text.toString()), "link keeps the caller label");
        check(!link.singleLine, "allow wrapped labels");
        check(!link.allCaps, "link preserves localized label case");
        check(link.backgroundResource == 0 && link.backgroundDrawable == null,
                "link has no pill background");
        check(link.textColorStateList != null
                && link.textColorStateList.resourceId == R.color.sill_link_label,
                "link uses the link label color state list");
        check(link.minHeight == 48 && link.minWidth == 48,
                "link preserves sill_target touch bounds");
        check(link.paddingStart == 0 && link.paddingEnd == 0
                && link.paddingTop == 0 && link.paddingBottom == 0,
                "link has no pill padding");
        check(link.gravity == (Gravity.START | Gravity.CENTER_VERTICAL),
                "link aligns to start and centers vertically");
        check(link.layoutParams instanceof LinearLayout.LayoutParams,
                "link uses card layout params");
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) link.layoutParams;
        check(params.width == LinearLayout.LayoutParams.WRAP_CONTENT
                && params.height == LinearLayout.LayoutParams.WRAP_CONTENT,
                "link wraps its label");
        check(params.topMargin == 8 && params.gravity == Gravity.START,
                "link aligns to start with half sill_space");
    }
}
