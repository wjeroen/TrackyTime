package com.timetracker.overlay;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The screen where the quick buttons are added, changed, sorted and removed. */
public class QuickStartActivity extends Activity {

    private static final int ICON_COLUMNS = 6;

    private SettingsUi ui;
    private OverlayPreferences prefs;
    private LinearLayout content;
    private List<QuickStart> buttons;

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
        buttons = prefs.getQuickStart(); // an Import can have changed them
        render();
    }

    private void saveAndRender() {
        prefs.setQuickStart(buttons);
        render();
    }

    private void render() {
        content.removeAllViews();
        ui.note(content, "Up to " + QuickStart.MAX + " buttons below the timeline. They show when "
            + "the overlay is expanded. One tap starts the activity.");

        LinearLayout list = ui.column();
        LinearLayout card = ui.card(content);
        card.addView(list);
        for (int i = 0; i < buttons.size(); i++) {
            final int index = i;
            QuickStart q = buttons.get(i);
            ImageView handle = ui.icon(R.drawable.ic_drag_handle, SettingsUi.HINT);
            handle.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
            handle.setContentDescription("Drag to move " + q.name);
            handle.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            LinearLayout item = ui.column();
            // The first line is invisible, so every row has the same height
            View line = new View(this);
            line.setBackgroundColor(i == 0 ? SettingsUi.CARD : SettingsUi.BACKGROUND);
            item.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(1)));
            ui.row(item, face(q), q.name, null, handle, v -> edit(index));
            item.setBackgroundColor(SettingsUi.CARD); // so a dragged row covers the others
            list.addView(item);
            handle.setOnTouchListener(new DragToSort(list, item));
        }

        int left = QuickStart.MAX - buttons.size();
        if (left > 0) {
            ui.row(card, ui.icon(R.drawable.ic_add, SettingsUi.ACCENT), "Add a quick button",
                buttons.isEmpty() ? "None yet, so the overlay shows no row"
                    : left + (left == 1 ? " place left" : " places left"),
                null, v -> edit(-1));
        }
    }

    /** The button as the overlay shows it: the letters or the icon on a rounded square. */
    private View face(QuickStart q) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(ui.rounded(SettingsUi.RAISED, 9));
        box.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(46), ui.dp(36)));
        if (q.drawable() != 0) {
            box.addView(ui.icon(q.drawable(), SettingsUi.TEXT),
                new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER));
        } else {
            TextView letters = ui.text(q.label, 15, SettingsUi.TEXT);
            letters.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            box.addView(letters, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        return box;
    }

    // ---- Sorting by dragging the handle ----

    /**
     * Moves a row with the finger. The other rows make place while it moves,
     * and the new order is saved when the finger lifts.
     */
    private class DragToSort implements View.OnTouchListener {
        private final LinearLayout list;
        private final View item;
        private float startY;
        private int from, to;

        DragToSort(LinearLayout list, View item) {
            this.list = list;
            this.item = item;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startY = e.getRawY();
                    from = to = list.indexOfChild(item);
                    list.getParent().requestDisallowInterceptTouchEvent(true);
                    item.setZ(ui.dp(6));
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dy = e.getRawY() - startY;
                    int height = item.getHeight();
                    dy = Math.max(-from * height, Math.min(dy, (list.getChildCount() - 1 - from) * height));
                    item.setTranslationY(dy);
                    to = from + Math.round(dy / height);
                    for (int i = 0; i < list.getChildCount(); i++) {
                        if (i == from) continue;
                        int shift = (i > from && i <= to) ? -height : (i < from && i >= to) ? height : 0;
                        list.getChildAt(i).setTranslationY(shift);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && to != from) {
                        buttons.add(to, buttons.remove(from));
                        prefs.setQuickStart(buttons);
                    }
                    // Draws every row in its place again. Posted, because removing
                    // the touched row from inside its own touch event sends it a
                    // cancel, which would come back here halfway the removal.
                    content.post(QuickStartActivity.this::render);
                    return true;
            }
            return false;
        }
    }

    // ---- Adding and changing one button ----

    /** @param index the button to change, or -1 to add one */
    private void edit(int index) {
        QuickStart old = index < 0 ? null : buttons.get(index);
        boolean showsIcon = old != null && old.drawable() != 0;
        final String[] icon = {showsIcon ? old.icon : QuickIcons.names().get(0)};
        // The letters follow the activity's name until they were typed by hand
        final boolean[] ownLetters = {
            old != null && !old.label.equals(QuickStart.defaultLabel(old.name))};

        LinearLayout box = ui.column();
        box.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(14));

        TextView title = ui.text(old == null ? "Add a quick button" : "Change the quick button",
            18, SettingsUi.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        box.addView(title);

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
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, ui.dp(16), 0, 0);
        if (old != null) {
            Button remove = ui.button("Remove", false);
            remove.setOnClickListener(v -> {
                buttons.remove(index);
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
            if (old == null) buttons.add(q); else buttons.set(index, q);
            dialog.dismiss();
            saveAndRender();
        });
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveLp.setMarginStart(ui.dp(8));
        actions.addView(save, saveLp);
        box.addView(actions);

        ScrollView scroll = new ScrollView(this); // a small screen with the keyboard open
        scroll.addView(box);
        dialog.setContentView(scroll);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(ui.rounded(SettingsUi.CARD, 20));
            int width = getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(width - ui.dp(32), ui.dp(420)),
                WindowManager.LayoutParams.WRAP_CONTENT);
            if (old == null) window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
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
