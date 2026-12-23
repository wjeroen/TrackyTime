package com.timetracker.overlay;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.DragEvent;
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
    private LinearLayout rowList;
    private List<List<QuickStart>> rows;
    private QuickStart dragged; // the button under the finger, null when there is none

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ui = new SettingsUi(this);
        prefs = new OverlayPreferences(this);
        content = ui.screen(this, "Quick buttons");
        // On the whole screen, so a button can also be let go next to the rows
        ((View) content.getParent()).setOnDragListener(new DragButton());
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
        LinearLayout card = ui.card(content);
        rowList = ui.column();
        if (!rows.isEmpty()) card.addView(rowList);
        drawRows();
        ui.row(card, ui.icon(R.drawable.ic_add, SettingsUi.ACCENT),
            rows.isEmpty() ? "Add a button" : "Add a row", null, null, v -> edit(-1, -1));
    }

    private void drawRows() {
        rowList.removeAllViews();
        for (int r = 0; r < rows.size(); r++) addRow(r);
    }

    /** One row as the overlay shows it, with a + to add a button and a handle to move the row. */
    private void addRow(int index) {
        List<QuickStart> row = rows.get(index);
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinimumHeight(ui.dp(52));
        item.setBackground(ui.rounded(SettingsUi.CARD, 14)); // so a dragged row covers the others

        LinearLayout faces = new LinearLayout(this);
        for (int i = 0; i < row.size(); i++) {
            final int place = i;
            QuickStart q = row.get(i);
            View face = q == dragged ? gap() : face(q);
            face.setContentDescription(q.name);
            face.setOnClickListener(v -> edit(index, place));
            face.setOnLongClickListener(v -> startDrag(v, q));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(36), 1);
            lp.setMarginStart(i == 0 ? 0 : ui.dp(5));
            faces.addView(face, lp);
        }
        item.setPadding(ui.dp(10), 0, 0, 0);
        item.addView(faces, new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        if (row.size() < QuickStart.MAX_PER_ROW) {
            ImageView add = ui.icon(R.drawable.ic_add, SettingsUi.ACCENT);
            add.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
            add.setBackground(ui.ripple(null, 20));
            add.setContentDescription("Add a button to row " + (index + 1));
            add.setOnClickListener(v -> edit(index, -1));
            item.addView(add, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(48)));
        } else {
            item.addView(new View(this), new LinearLayout.LayoutParams(ui.dp(6), 1));
        }
        if (rows.size() > 1) {
            ImageView handle = ui.icon(R.drawable.ic_drag_handle, SettingsUi.HINT);
            handle.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
            handle.setContentDescription("Drag to move row " + (index + 1));
            handle.setOnTouchListener(new DragRow(item));
            item.addView(handle, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(48)));
        }
        rowList.addView(item);
    }

    /** The button as the overlay shows it: the letters or the icon on a rounded square. */
    private View face(QuickStart q) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(ui.ripple(ui.rounded(SettingsUi.RAISED, 9), 9));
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

    /** The empty place where the dragged button lands. */
    private View gap() {
        View gap = new View(this);
        GradientDrawable outline = ui.rounded(SettingsUi.BACKGROUND, 9);
        outline.setStroke(ui.dp(2), SettingsUi.ACCENT);
        gap.setBackground(outline);
        return gap;
    }

    // ---- Dragging a button ----

    private boolean startDrag(View face, QuickStart q) {
        dragged = q;
        if (!face.startDragAndDrop(null, new View.DragShadowBuilder(face), null, 0)) {
            dragged = null;
            return false;
        }
        rowList.post(this::drawRows);
        return true;
    }

    /**
     * Follows a button that was held: the rows make place where it would land,
     * and letting go saves them. Below the last row it gets a new row.
     */
    private class DragButton implements View.OnDragListener {
        @Override
        public boolean onDrag(View scroll, DragEvent e) {
            if (dragged == null) return false;
            switch (e.getAction()) {
                case DragEvent.ACTION_DRAG_LOCATION:
                case DragEvent.ACTION_DROP:
                    View card = (View) rowList.getParent();
                    moveTo(e.getX() - content.getLeft() - card.getLeft(),
                        e.getY() + scroll.getScrollY() - content.getTop() - card.getTop());
                    return true;
                case DragEvent.ACTION_DRAG_ENDED:
                    dragged = null;
                    if (e.getResult()) {
                        content.post(QuickStartActivity.this::saveAndRender);
                    } else { // let go outside the app
                        rows = prefs.getQuickStart();
                        content.post(QuickStartActivity.this::render);
                    }
                    return true;
                default:
                    return true;
            }
        }

        /** @param x and y the finger's place, counted from the corner of the first row */
        private void moveTo(float x, float y) {
            int height = rowList.getHeight() / Math.max(1, rowList.getChildCount());
            if (height == 0) return; // not laid out yet
            // The rows without the dragged button. A row it leaves empty keeps its
            // place until the end, so nothing jumps under the finger.
            List<List<QuickStart>> next = new ArrayList<>();
            int oldRow = -1, oldPlace = -1;
            for (int r = 0; r < rows.size(); r++) {
                List<QuickStart> row = new ArrayList<>(rows.get(r));
                int at = row.indexOf(dragged);
                if (at >= 0) {
                    oldRow = r;
                    oldPlace = at;
                    row.remove(at);
                }
                next.add(row);
            }
            int last = next.size() - 1;
            int bottom = next.get(last).isEmpty() ? last : last + 1; // one new row is enough
            int r = Math.max(0, Math.min((int) (y / height), bottom));
            if (r > last) next.add(new ArrayList<>());
            List<QuickStart> row = next.get(r);
            if (row.size() >= QuickStart.MAX_PER_ROW) return; // full, so it stays where it was

            View faces = ((LinearLayout) rowList.getChildAt(Math.min(r, last))).getChildAt(0);
            if (faces.getWidth() == 0) return;
            int place = (int) ((x - faces.getLeft()) * (row.size() + 1) / faces.getWidth());
            place = Math.max(0, Math.min(place, row.size()));
            if (r == oldRow && place == oldPlace) return;
            row.add(place, dragged);
            rows = next;
            rowList.post(QuickStartActivity.this::drawRows);
        }
    }

    // ---- Dragging a row by its handle ----

    /**
     * Moves a row with the finger. The other rows make place while it moves, the
     * screen scrolls near its edges, and letting go saves the new order.
     */
    private class DragRow implements View.OnTouchListener {
        private final View item;
        private final ScrollView scroll = (ScrollView) content.getParent();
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

        DragRow(View item) { this.item = item; }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            lastY = e.getRawY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startY = lastY;
                    startScroll = scroll.getScrollY();
                    from = to = rowList.indexOfChild(item);
                    rowList.getParent().requestDisallowInterceptTouchEvent(true);
                    item.setZ(ui.dp(6));
                    scroll.postOnAnimation(scrollAtEdge);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    follow();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    scroll.removeCallbacks(scrollAtEdge);
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && to != from) {
                        rows.add(to, rows.remove(from));
                        prefs.setQuickStart(rows);
                    }
                    // Draws every row in its place again. Posted, because removing
                    // the touched row from inside its own touch event sends it a
                    // cancel, which would come back here halfway the removal.
                    content.post(QuickStartActivity.this::render);
                    return true;
            }
            return false;
        }

        /** Puts the row under the finger, and shifts the ones it passed. */
        private void follow() {
            int height = item.getHeight();
            float dy = lastY - startY + scroll.getScrollY() - startScroll;
            dy = Math.max(-from * height,
                Math.min(dy, (rowList.getChildCount() - 1 - from) * height));
            item.setTranslationY(dy);
            to = from + Math.round(dy / height);
            for (int i = 0; i < rowList.getChildCount(); i++) {
                if (i == from) continue;
                int shift = (i > from && i <= to) ? -height : (i < from && i >= to) ? height : 0;
                rowList.getChildAt(i).setTranslationY(shift);
            }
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
            old == null ? "Add a button" : "Change the button");

        box.addView(label("Activity"));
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

        lettersBox.addView(label("Two letters or an emoji"));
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
