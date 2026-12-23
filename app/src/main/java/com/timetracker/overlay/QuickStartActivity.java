package com.timetracker.overlay;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The screen where the quick buttons are added, changed, sorted and removed. */
public class QuickStartActivity extends Activity {

    private static final int ICON_COLUMNS = 6;

    private SettingsUi ui;
    private OverlayPreferences prefs;
    private LinearLayout content;
    private List<List<QuickStart>> rows;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ui = new SettingsUi(this);
        prefs = new OverlayPreferences(this);
        content = ui.screen(this, "Quick buttons");
    }

    @Override
    protected void onResume() {
        super.onResume();
        rows = prefs.getQuickStart(); // an Import can have changed them
        render();
    }

    private void saveAndRender() {
        rows.removeIf(List::isEmpty);
        prefs.setQuickStart(rows);
        render();
    }

    private void render() {
        content.removeAllViews();
        ui.note(content, "Buttons below the timeline that start an activity with one tap. They show "
            + "when the overlay is expanded. A row holds up to " + QuickStart.MAX_PER_ROW
            + " buttons, and you can make as many rows as you like.");
        if (!rows.isEmpty()) content.addView(preview());

        // One list with everything, so a button can be dragged to any row
        LinearLayout list = ui.column();
        content.addView(list);
        for (int r = 0; r < rows.size(); r++) {
            List<QuickStart> row = rows.get(r);
            addHeader(list, "Row " + (r + 1));
            boolean full = row.size() >= QuickStart.MAX_PER_ROW;
            for (int i = 0; i < row.size(); i++) {
                addButton(list, r, i, i == 0, full && i == row.size() - 1);
            }
            if (!full) addAddLine(list, r, "Add a button", false);
        }
        addHeader(list, rows.isEmpty() ? "Row 1" : "New row");
        addAddLine(list, -1, rows.isEmpty() ? "Add the first button" : "Add a button in a new row", true);
        if (QuickStart.all(rows).size() > 1) {
            ui.note(content, "Drag a button by its handle to move it, also to another row or to "
                + "the new row.");
        }
    }

    /** The rows as the overlay shows them: each one fills the width, shared equally. */
    private View preview() {
        LinearLayout card = ui.column();
        card.setBackground(ui.rounded(SettingsUi.CARD, 16));
        card.setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(12));
        for (List<QuickStart> row : rows) {
            LinearLayout line = new LinearLayout(this);
            for (int i = 0; i < row.size(); i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(34), 1);
                lp.setMargins(i == 0 ? 0 : ui.dp(5), ui.dp(5), 0, 0);
                line.addView(face(row.get(i)), lp);
            }
            card.addView(line);
        }
        return card;
    }

    private void addHeader(LinearLayout list, String text) {
        TextView tv = ui.text(text, 14, SettingsUi.ACCENT);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(ui.dp(8), ui.dp(18), ui.dp(8), ui.dp(8));
        list.addView(tv);
    }

    private void addButton(LinearLayout list, int row, int index, boolean first, boolean last) {
        QuickStart q = rows.get(row).get(index);
        ImageView handle = ui.icon(R.drawable.ic_drag_handle, SettingsUi.HINT);
        handle.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        handle.setContentDescription("Drag to move " + q.name);
        handle.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        View face = face(q);
        face.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(46), ui.dp(34)));
        LinearLayout item = piece(first, last);
        LinearLayout line = ui.row(item, face, q.name, null, handle, v -> edit(row, index));
        line.setPadding(ui.dp(14), ui.dp(2), ui.dp(6), ui.dp(2));
        item.setTag(q); // tells a button from the headers when a drag ends
        list.addView(item);
        handle.setOnTouchListener(new DragToSort(list, item));
    }

    private void addAddLine(LinearLayout list, int row, String text, boolean first) {
        LinearLayout item = piece(first, true);
        LinearLayout line = ui.row(item, ui.icon(R.drawable.ic_add, SettingsUi.ACCENT), text, null,
            null, v -> edit(row, -1));
        line.setMinimumHeight(ui.dp(48));
        list.addView(item);
    }

    /** One line of a card, rounded where the card starts and ends, so a button can leave it. */
    private LinearLayout piece(boolean first, boolean last) {
        LinearLayout item = ui.column();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SettingsUi.CARD);
        float top = first ? ui.dp(16) : 0, bottom = last ? ui.dp(16) : 0;
        bg.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        item.setBackground(bg);
        item.setClipToOutline(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = first ? 0 : Math.max(1, ui.dp(1)); // the thin line between two pieces
        item.setLayoutParams(lp);
        return item;
    }

    /** The button as the overlay shows it: the letters or the icon on a rounded square. */
    private View face(QuickStart q) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(ui.rounded(SettingsUi.RAISED, 9));
        if (q.drawable() != 0) {
            box.addView(ui.icon(q.drawable(), SettingsUi.TEXT),
                new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER));
        } else {
            TextView letters = ui.text(q.label, 15, SettingsUi.TEXT);
            letters.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            letters.setSingleLine(true);
            box.addView(letters, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        return box;
    }

    // ---- Moving a button by dragging its handle ----

    /**
     * Moves a button with the finger, within its row or past the headers into
     * another one. The other lines make place while it moves, the screen scrolls
     * near its edges, and the new order is saved when the finger lifts.
     */
    private class DragToSort implements View.OnTouchListener {
        private final LinearLayout list;
        private final View item;
        private final ScrollView scroll;
        private float startY, lastY;
        private int startScroll, from, to;

        private final Runnable scrollAtEdge = new Runnable() {
            @Override
            public void run() {
                int[] at = new int[2];
                scroll.getLocationOnScreen(at);
                int edge = ui.dp(56), step = 0;
                if (lastY < at[1] + edge) step = -ui.dp(6);
                else if (lastY > at[1] + scroll.getHeight() - edge) step = ui.dp(6);
                if (step != 0) {
                    scroll.scrollBy(0, step);
                    follow();
                }
                scroll.postOnAnimation(this);
            }
        };

        DragToSort(LinearLayout list, View item) {
            this.list = list;
            this.item = item;
            this.scroll = (ScrollView) content.getParent();
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            lastY = e.getRawY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startY = lastY;
                    startScroll = scroll.getScrollY();
                    from = to = list.indexOfChild(item);
                    list.getParent().requestDisallowInterceptTouchEvent(true);
                    item.setZ(ui.dp(6));
                    scroll.postOnAnimation(scrollAtEdge);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    follow();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    scroll.removeCallbacks(scrollAtEdge);
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && to != from) drop();
                    // Draws every line in its place again. Posted, because removing
                    // the touched line from inside its own touch event sends it a
                    // cancel, which would come back here halfway the removal.
                    content.post(QuickStartActivity.this::render);
                    return true;
            }
            return false;
        }

        /** Puts the line under the finger, and shifts the ones it passed. */
        private void follow() {
            float dy = lastY - startY + scroll.getScrollY() - startScroll;
            // Never above the first header, or past the end
            dy = Math.max(list.getChildAt(0).getBottom() - item.getTop(),
                Math.min(dy, list.getHeight() - item.getBottom()));
            item.setTranslationY(dy);
            float middle = item.getTop() + dy + item.getHeight() / 2f;
            to = from;
            for (int i = 1; i < list.getChildCount(); i++) {
                View other = list.getChildAt(i);
                float otherMiddle = (other.getTop() + other.getBottom()) / 2f;
                if (i < from && otherMiddle > middle) {
                    to = Math.min(to, i);
                    other.setTranslationY(item.getHeight());
                } else if (i > from && otherMiddle < middle) {
                    to = i;
                    other.setTranslationY(-item.getHeight());
                } else if (i != from) {
                    other.setTranslationY(0);
                }
            }
        }

        /** Reads the rows back from the new order: a header starts a row. */
        private void drop() {
            List<View> order = new ArrayList<>();
            for (int i = 0; i < list.getChildCount(); i++) order.add(list.getChildAt(i));
            order.add(to, order.remove(from));
            List<List<QuickStart>> moved = new ArrayList<>();
            for (View v : order) {
                if (v instanceof TextView) {
                    moved.add(new ArrayList<>());
                } else if (v.getTag() instanceof QuickStart) {
                    moved.get(moved.size() - 1).add((QuickStart) v.getTag());
                }
            }
            for (List<QuickStart> row : moved) {
                if (row.size() > QuickStart.MAX_PER_ROW) {
                    Toast.makeText(QuickStartActivity.this, "That row is full: "
                        + QuickStart.MAX_PER_ROW + " buttons", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            moved.removeIf(List::isEmpty);
            rows = moved;
            prefs.setQuickStart(rows);
        }
    }

    // ---- Adding and changing one button ----

    /**
     * @param row   its row, or -1 for a new row at the end
     * @param index the button to change, or -1 to add one at the end of the row
     */
    private void edit(int row, int index) {
        QuickStart old = index < 0 ? null : rows.get(row).get(index);
        boolean showsIcon = old != null && old.drawable() != 0;
        final String[] icon = {showsIcon ? old.icon : QuickIcons.names().get(0)};
        // The letters follow the activity's name until they were typed by hand
        final boolean[] ownLetters = {
            old != null && !old.label.equals(QuickStart.defaultLabel(old.name))};

        LinearLayout box = ui.dialogBox(
            old == null ? "Add a quick button" : "Change the quick button");

        box.addView(label("Activity to start"));
        AutoCompleteTextView name = new AutoCompleteTextView(this);
        name.setTextColor(SettingsUi.TEXT);
        name.setHintTextColor(SettingsUi.HINT);
        name.setHint("activity name");
        name.setTextSize(16);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.setText(old == null ? "" : old.name);
        name.setThreshold(1);
        name.setAdapter(new ArrayAdapter<>(this,
            android.R.layout.simple_dropdown_item_1line, knownNames()));
        box.addView(name);

        box.addView(label("Show as"));
        LinearLayout lettersBox = ui.column();
        LinearLayout iconsBox = ui.column();
        box.addView(ui.segments(new String[]{"Letters", "Icon"}, showsIcon ? 1 : 0, i -> {
            lettersBox.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            iconsBox.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
            if (i == 1) { // the icons need the room the keyboard takes
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(box.getWindowToken(), 0);
            }
        }));
        lettersBox.setVisibility(showsIcon ? View.GONE : View.VISIBLE);
        iconsBox.setVisibility(showsIcon ? View.VISIBLE : View.GONE);
        box.addView(lettersBox);
        box.addView(iconsBox);

        lettersBox.addView(label("Two letters, or an emoji"));
        EditText letters = new EditText(this);
        letters.setTextColor(SettingsUi.TEXT);
        letters.setTextSize(16);
        letters.setSingleLine(true);
        letters.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        letters.setImeOptions(EditorInfo.IME_ACTION_DONE);
        letters.setText(old == null ? "" : old.label);
        lettersBox.addView(letters);

        ScrollView iconScroll = new ScrollView(this);
        iconScroll.addView(iconGrid(icon));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(232));
        iconLp.topMargin = ui.dp(12);
        iconsBox.addView(iconScroll, iconLp);

        final boolean[] filling = {false}; // true while the code types, not the user
        name.addTextChangedListener(new AfterChange(() -> {
            if (ownLetters[0]) return;
            filling[0] = true;
            letters.setText(QuickStart.defaultLabel(name.getText().toString()));
            filling[0] = false;
        }));
        letters.addTextChangedListener(new AfterChange(() -> {
            if (filling[0]) return;
            ownLetters[0] = letters.length() > 0;
            String cut = QuickStart.cutLabel(letters.getText().toString());
            if (!cut.equals(letters.getText().toString().trim())) {
                letters.setText(cut);
                letters.setSelection(cut.length());
            }
        }));

        Dialog dialog = new Dialog(this);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, ui.dp(16), 0, 0);
        if (old != null) {
            Button remove = ui.button("Remove", false);
            remove.setOnClickListener(v -> {
                rows.get(row).remove(index);
                dialog.dismiss();
                saveAndRender();
            });
            actions.addView(remove);
        }
        actions.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        Button cancel = ui.button("Cancel", false);
        cancel.setOnClickListener(v -> dialog.dismiss());
        actions.addView(cancel);
        Button save = ui.button("Save", true);
        save.setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) {
                name.setError("Type the activity this button starts");
                name.requestFocus();
                return;
            }
            boolean showIcon = iconsBox.getVisibility() == View.VISIBLE;
            QuickStart q = new QuickStart(n, letters.getText().toString(), showIcon ? icon[0] : "");
            if (row < 0) rows.add(new ArrayList<>());
            List<QuickStart> target = rows.get(row < 0 ? rows.size() - 1 : row);
            if (old == null) target.add(q); else target.set(index, q);
            dialog.dismiss();
            saveAndRender();
        });
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveLp.setMarginStart(ui.dp(8));
        actions.addView(save, saveLp);
        box.addView(actions);

        ui.showDialog(dialog, box, old == null);
        if (old == null) name.requestFocus();
    }

    private TextView label(String s) {
        TextView tv = ui.text(s, 13, SettingsUi.HINT);
        tv.setPadding(0, ui.dp(16), 0, ui.dp(4));
        return tv;
    }

    /** All icons to pick from. picked[0] holds the picked name. */
    private GridLayout iconGrid(String[] picked) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(ICON_COLUMNS);
        for (String n : QuickIcons.names()) {
            ImageView iv = ui.icon(QuickIcons.drawable(n), SettingsUi.TEXT);
            iv.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
            iv.setContentDescription(n.replace('-', ' '));
            iv.setTag(n);
            iv.setOnClickListener(v -> {
                picked[0] = n;
                markIcon(grid, n);
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = ui.dp(42);
            lp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
            grid.addView(iv, lp);
        }
        markIcon(grid, picked[0]);
        return grid;
    }

    private void markIcon(GridLayout grid, String picked) {
        for (int i = 0; i < grid.getChildCount(); i++) {
            ImageView iv = (ImageView) grid.getChildAt(i);
            boolean on = iv.getTag().equals(picked);
            iv.setSelected(on);
            iv.setBackground(ui.ripple(ui.rounded(on ? SettingsUi.ACCENT : SettingsUi.RAISED, 9), 9));
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(
                on ? SettingsUi.ON_ACCENT : SettingsUi.TEXT));
        }
    }

    /** The shortcut rows first, then what was tracked before, each activity once. */
    private String[] knownNames() {
        Map<String, String> known = new LinkedHashMap<>();
        for (String s : prefs.getQuickActivities()) known.putIfAbsent(ActivityEntry.normalizeName(s), s);
        for (String s : new DatabaseHelper(this).getRecentNames(300)) {
            known.putIfAbsent(ActivityEntry.normalizeName(s), s);
        }
        return known.values().toArray(new String[0]);
    }

    /** Runs something after each change of a text field. */
    private static class AfterChange implements TextWatcher {
        private final Runnable action;
        AfterChange(Runnable action) { this.action = action; }
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
        @Override public void afterTextChanged(Editable s) { action.run(); }
    }
}
