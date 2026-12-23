package com.timetracker.overlay;

import android.app.Activity;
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
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.IntConsumer;

/**
 * The building blocks of the settings screens, so every screen looks the same:
 * a bar with a back arrow, and rounded cards that hold rows.
 */
class SettingsUi {

    static final int BACKGROUND = 0xFF1E1E2E;
    static final int CARD = 0xFF2A2A3C;
    static final int RAISED = 0xFF45475A;
    static final int TEXT = 0xFFCDD6F4;
    static final int HINT = 0xFF9399B2;
    static final int ACCENT = 0xFF89B4FA;
    static final int ON_ACCENT = 0xFF11111B;
    private static final int RIPPLE = 0x33FFFFFF;

    private final Context ctx;
    private final float density;

    SettingsUi(Context ctx) {
        this.ctx = ctx;
        this.density = ctx.getResources().getDisplayMetrics().density;
    }

    int dp(float v) { return Math.round(v * density); }

    /** Fills the activity with a screen and returns the column its content goes in. */
    LinearLayout screen(Activity activity, String title) {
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

    LinearLayout column() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView text(String s, float size, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(size);
        tv.setTextColor(color);
        return tv;
    }

    ImageView icon(int drawable, int color) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(drawable);
        iv.setImageTintList(ColorStateList.valueOf(color));
        return iv;
    }

    /** Small explaining text above or below a card. */
    TextView note(LinearLayout parent, String s) {
        TextView tv = text(s, 13, HINT);
        tv.setPadding(dp(8), dp(4), dp(8), dp(12));
        parent.addView(tv);
        return tv;
    }

    LinearLayout card(LinearLayout parent) {
        LinearLayout card = column();
        card.setBackground(rounded(CARD, 16));
        card.setClipToOutline(true); // keeps the ripple of a row inside the corners
        parent.addView(card);
        return card;
    }

    /** The thin line between two rows of a card. */
    private void divider(LinearLayout card) {
        if (card.getChildCount() == 0) return;
        View line = new View(ctx);
        line.setBackgroundColor(BACKGROUND);
        card.addView(line, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    /**
     * One row: something on the left, a title with an optional line below it,
     * something on the right. Left, sub, right and onClick can be null.
     */
    LinearLayout row(LinearLayout card, View left, String title, String sub, View right,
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

    /** A choice between a few options, shown side by side. */
    LinearLayout segments(String[] options, int selected, IntConsumer onPick) {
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

    private void markSegment(LinearLayout box, int selected) {
        for (int i = 0; i < box.getChildCount(); i++) {
            TextView option = (TextView) box.getChildAt(i);
            boolean on = i == selected;
            option.setSelected(on);
            option.setTextColor(on ? ON_ACCENT : HINT);
            option.setTypeface(Typeface.create(on ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            option.setBackground(on ? rounded(ACCENT, 9) : null);
        }
    }

    /** A rounded button, filled for the main action. */
    Button button(String label, boolean filled) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(filled ? ON_ACCENT : TEXT);
        b.setStateListAnimator(null); // flat, no shadow
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(dp(40));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(ripple(rounded(filled ? ACCENT : RAISED, 20), 20));
        return b;
    }

    GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Touch feedback over a background, or over nothing when it is null. */
    Drawable ripple(Drawable background, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), background,
            rounded(0xFFFFFFFF, radiusDp));
    }
}
