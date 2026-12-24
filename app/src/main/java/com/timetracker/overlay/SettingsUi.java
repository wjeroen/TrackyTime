package com.timetracker.overlay;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

/**
 * The building blocks of the screens and pop-ups, so they all look the same: a
 * bar with a back arrow, rounded cards that hold rows, buttons, and dialogs.
 */
public class SettingsUi {

    public static final int BACKGROUND = 0xFF1E1E2E;
    public static final int CARD = 0xFF2A2A3C;
    public static final int RAISED = 0xFF45475A;
    public static final int TEXT = 0xFFCDD6F4;
    public static final int HINT = 0xFF9399B2;
    public static final int ACCENT = 0xFF89B4FA;
    public static final int ON_ACCENT = 0xFF11111B;
    public static final int DARK_ACCENT = 0xFF33405C;
    private static final int RIPPLE = 0x33FFFFFF;
    private static final Object LINE = new Object(); // marks the lines between rows
    private static final Object QUIET = new Object(); // marks quietSegments

    private final Context ctx;
    private final float density;

    public SettingsUi(Context ctx) {
        this.ctx = ctx;
        this.density = ctx.getResources().getDisplayMetrics().density;
    }

    public int dp(float v) { return Math.round(v * density); }

    /** Fills the activity with a screen and returns the column its content goes in. */
    public LinearLayout screen(Activity activity, String title) {
        LinearLayout root = column();
        root.setBackgroundColor(BACKGROUND);

        LinearLayout bar = new LinearLayout(ctx);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(16), dp(8));
        ImageView back = icon(R.drawable.ic_arrow_back, TEXT);
        back.setPadding(dp(12), dp(12), dp(12), dp(12));
        back.setBackground(ripple(null, 24));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> activity.finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView heading = text(title, 20, TEXT);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setPadding(dp(8), 0, 0, 0);
        bar.addView(heading);
        root.addView(bar);

        LinearLayout content = column();
        content.setPadding(dp(16), dp(4), dp(16), dp(32));
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        activity.setContentView(root);
        return content;
    }

    public LinearLayout column() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public TextView text(String s, float size, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(size);
        tv.setTextColor(color);
        return tv;
    }

    public ImageView icon(int drawable, int color) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(drawable);
        iv.setImageTintList(ColorStateList.valueOf(color));
        return iv;
    }

    /** The colored title above a card. */
    public void section(LinearLayout parent, String title) {
        TextView tv = text(title, 14, ACCENT);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(dp(8), dp(parent.getChildCount() == 0 ? 4 : 20), dp(8), dp(8));
        parent.addView(tv);
    }

    /** Small explaining text above or below a card. */
    public TextView note(LinearLayout parent, String s) {
        TextView tv = text(s, 13, HINT);
        tv.setPadding(dp(8), dp(4), dp(8), dp(12));
        parent.addView(tv);
        return tv;
    }

    public LinearLayout card(LinearLayout parent) {
        LinearLayout card = column();
        card.setBackground(rounded(CARD, 16));
        card.setClipToOutline(true); // keeps the ripple of a row inside the corners
        parent.addView(card);
        return card;
    }

    /**
     * Rows of a card that show and hide together, for settings that only matter
     * while the one above them is on. Fill it like a card.
     */
    public LinearLayout group(LinearLayout card, boolean visible) {
        LinearLayout group = column();
        line(group);
        group.setVisibility(visible ? View.VISIBLE : View.GONE);
        card.addView(group);
        return group;
    }

    /** The thin line between two rows of a card. Call it before each row is added. */
    public void divider(LinearLayout card) {
        int count = card.getChildCount();
        // A group starts with its own line
        if (count > 0 && card.getChildAt(count - 1).getTag() != LINE) line(card);
    }

    private void line(LinearLayout card) {
        View line = new View(ctx);
        line.setTag(LINE);
        line.setBackgroundColor(BACKGROUND);
        card.addView(line, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    /**
     * One row: something on the left, a title with an optional line below it,
     * something on the right. Left, sub, right and onClick can be null.
     */
    public LinearLayout row(LinearLayout card, View left, String title, String sub, View right,
                     View.OnClickListener onClick) {
        divider(card);
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        if (left != null) {
            ViewGroup.LayoutParams given = left.getLayoutParams();
            LinearLayout.LayoutParams lp = given != null
                ? new LinearLayout.LayoutParams(given.width, given.height)
                : new LinearLayout.LayoutParams(dp(22), dp(22));
            lp.setMarginEnd(dp(14));
            row.addView(left, lp);
        }
        LinearLayout middle = column();
        TextView t = text(title, 16, TEXT);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        middle.addView(t);
        if (sub != null && !sub.isEmpty()) middle.addView(text(sub, 13, HINT));
        row.addView(middle, new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (right != null) row.addView(right);
        if (onClick != null) {
            row.setBackground(ripple(null, 0));
            row.setOnClickListener(onClick);
        }
        card.addView(row);
        return row;
    }

    /** A row that opens another page. */
    public LinearLayout link(LinearLayout card, int icon, String title, String sub,
                      View.OnClickListener onClick) {
        ImageView arrow = icon(R.drawable.ic_chevron_right, HINT);
        arrow.setLayoutParams(new LinearLayout.LayoutParams(dp(20), dp(20)));
        return row(card, icon(icon, ACCENT), title, sub, arrow, onClick);
    }

    /** An on/off setting. A tap anywhere on the row switches it. */
    public void toggle(LinearLayout card, String title, String sub, boolean on,
                Consumer<Boolean> onChange) {
        Switch sw = new Switch(ctx);
        sw.setChecked(on);
        sw.setClickable(false);
        sw.setFocusable(false);
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, HINT}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{ACCENT, HINT}));
        row(card, null, title, sub, sw, v -> {
            sw.toggle();
            onChange.accept(sw.isChecked());
        });
    }

    /** A setting with a few options, side by side below its title. */
    public LinearLayout choice(LinearLayout card, String title, String[] options, int selected,
                        IntConsumer onPick) {
        LinearLayout box = tall(card);
        box.addView(text(title, 16, TEXT));
        LinearLayout segments = segments(options, selected, onPick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        box.addView(segments, lp);
        return segments;
    }

    /**
     * A setting with a slider. The value next to the title follows the finger,
     * and the setting is saved when the finger lifts.
     */
    public void slider(LinearLayout card, String title, int min, int max, int value,
                IntFunction<String> label, IntConsumer onSave) {
        LinearLayout box = tall(card);
        LinearLayout top = new LinearLayout(ctx);
        top.addView(text(title, 16, TEXT), new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView shown = text(label.apply(value), 15, ACCENT);
        shown.setPadding(dp(8), 0, 0, 0);
        top.addView(shown);
        box.addView(top);

        SeekBar bar = new SeekBar(ctx);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(value);
        bar.setContentDescription(title);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        bar.setPadding(dp(8), dp(10), dp(8), dp(6));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int v, boolean user) {
                shown.setText(label.apply(v));
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) { onSave.accept(sb.getProgress()); }
        });
        box.addView(bar);
    }

    /** A color setting. The picker shows each tap right away, and Cancel puts the old color back. */
    public void color(LinearLayout card, String title, IntSupplier get, IntConsumer set) {
        View swatch = new View(ctx);
        swatch.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        swatch.setBackground(swatch(get.getAsInt()));
        IntConsumer pick = c -> {
            set.accept(c);
            swatch.setBackground(swatch(c));
        };
        row(card, null, title, null, swatch, v -> ColorPicker.show(ctx, get.getAsInt(), pick, pick));
    }

    private Drawable swatch(int color) {
        GradientDrawable g = rounded(color, 8);
        g.setStroke(dp(1), 0x44FFFFFF);
        return g;
    }

    /** A row that holds more than a title: the padding of a row, filled by the caller. */
    public LinearLayout tall(LinearLayout card) {
        divider(card);
        LinearLayout box = column();
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.addView(box);
        return box;
    }

    /** The content of a dialog: a title, to be filled further by the caller. */
    public LinearLayout dialogBox(String title) {
        LinearLayout box = column();
        box.setPadding(dp(20), dp(18), dp(20), dp(14));
        TextView tv = text(title, 18, TEXT);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        box.addView(tv);
        return box;
    }

    /** The end of a dialog: Cancel, and the main action. Both close the dialog. */
    public void dialogActions(Dialog dialog, LinearLayout box, String action, Runnable onAction) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.END);
        row.setPadding(0, dp(16), 0, 0);
        Button cancel = button("Cancel", false);
        cancel.setOnClickListener(v -> dialog.dismiss());
        row.addView(cancel);
        Button main = button(action, true);
        main.setOnClickListener(v -> {
            onAction.run();
            dialog.dismiss();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(8));
        row.addView(main, lp);
        box.addView(row);
    }

    /** Shows the box. With keyboard, the keyboard opens at once. */
    public void showDialog(Dialog dialog, LinearLayout box, boolean keyboard) {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ScrollView(ctx); // a small screen with the keyboard open
        scroll.addView(box);
        dialog.setContentView(scroll);
        dialog.show();
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(rounded(CARD, 20));
        int width = ctx.getResources().getDisplayMetrics().widthPixels;
        window.setLayout(Math.min(width - dp(32), dp(420)), WindowManager.LayoutParams.WRAP_CONTENT);
        if (keyboard) window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    /** A choice between a few options, shown side by side. */
    public LinearLayout segments(String[] options, int selected, IntConsumer onPick) {
        LinearLayout box = new LinearLayout(ctx);
        box.setBackground(rounded(BACKGROUND, 12));
        box.setPadding(dp(3), dp(3), dp(3), dp(3));
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            TextView option = text(options[i], 14, TEXT);
            option.setGravity(Gravity.CENTER);
            option.setPadding(dp(2), dp(8), dp(2), dp(8));
            option.setOnClickListener(v -> {
                markSegment(box, index);
                onPick.accept(index);
            });
            box.addView(option, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        markSegment(box, selected);
        return box;
    }

    /** The same outside a card, with the chosen option in gray, next to a main button in blue. */
    public LinearLayout quietSegments(String[] options, int selected, IntConsumer onPick) {
        LinearLayout box = segments(options, selected, onPick);
        box.setBackground(rounded(CARD, 12));
        box.setTag(QUIET);
        markSegment(box, selected);
        return box;
    }

    /** Shows another option as the chosen one, without calling onPick. */
    public void markSegment(LinearLayout box, int selected) {
        boolean quiet = box.getTag() == QUIET;
        for (int i = 0; i < box.getChildCount(); i++) {
            TextView option = (TextView) box.getChildAt(i);
            boolean on = i == selected;
            option.setSelected(on);
            option.setTextColor(!on ? HINT : quiet ? TEXT : ON_ACCENT);
            option.setTypeface(Typeface.create(on ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            option.setBackground(on ? rounded(quiet ? RAISED : ACCENT, 9) : null);
        }
    }

    /** A rounded button, filled for the main action. */
    public Button button(String label, boolean filled) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(filled ? ON_ACCENT : TEXT);
        b.setStateListAnimator(null); // flat, no shadow
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(dp(40));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(ripple(rounded(filled ? ACCENT : RAISED, 24), 24));
        return b;
    }

    public GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Touch feedback over a background, or over nothing when it is null. */
    public Drawable ripple(Drawable background, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), background,
            rounded(0xFFFFFFFF, radiusDp));
    }
}
