package com.timetracker.overlay;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * One quick button: a small button below the overlay's timeline that starts an
 * activity with one tap. It shows two letters or an icon. The buttons stand in
 * rows, as many as the user makes, and every row fills the overlay's width. Not
 * to be confused with the shortcut rows (quick_activities), which show the full
 * name.
 */
class QuickStart {

    /** One row has room for this many. The number of rows has no limit. */
    static final int MAX_PER_ROW = 8;

    final String name;
    /** Up to two characters. Kept when an icon shows, for when the icon goes away. */
    final String label;
    /** A Lucide name from QuickIcons, or empty to show the letters. */
    final String icon;

    QuickStart(String name, String label, String icon) {
        this.name = name == null ? "" : name.trim();
        String l = cutLabel(label);
        this.label = l.isEmpty() ? defaultLabel(this.name) : l;
        this.icon = icon == null ? "" : icon;
    }

    /** The drawable to show, or 0 to show the letters. */
    int drawable() { return QuickIcons.drawable(icon); }

    /** "deep work" gives DW, "reading" gives RE. */
    static String defaultLabel(String name) {
        String[] words = name.trim().split("\\s+");
        String two = words.length > 1
            ? firstCharacters(words[0], 1) + firstCharacters(words[1], 1)
            : firstCharacters(words[0], 2);
        return two.toUpperCase(Locale.getDefault());
    }

    static String cutLabel(String label) {
        return label == null ? "" : firstCharacters(label.trim(), 2);
    }

    /** Counts characters the way a reader does, so an emoji is one and is never cut in half. */
    private static String firstCharacters(String s, int count) {
        BreakIterator it = BreakIterator.getCharacterInstance();
        it.setText(s);
        int end = it.first();
        for (int i = 0; i < count; i++) {
            int next = it.next();
            if (next == BreakIterator.DONE) break;
            end = next;
        }
        return s.substring(0, end);
    }

    /** One flat list, where each button names its row, except in the first row. */
    static JSONArray toJson(List<List<QuickStart>> rows) {
        JSONArray arr = new JSONArray();
        for (int row = 0; row < rows.size(); row++) {
            for (QuickStart q : rows.get(row)) {
                JSONObject o = new JSONObject();
                try {
                    o.put("name", q.name);
                    o.put("label", q.label);
                    if (!q.icon.isEmpty()) o.put("icon", q.icon);
                    if (row > 0) o.put("row", row);
                } catch (JSONException e) {
                    continue; // cannot happen for strings and a number
                }
                arr.put(o);
            }
        }
        return arr;
    }

    /**
     * The rows from top to bottom, none of them empty. Skips entries without a
     * name, and a row that is too long goes on in a new one.
     */
    static List<List<QuickStart>> fromJson(JSONArray arr) {
        List<List<QuickStart>> rows = new ArrayList<>();
        if (arr == null) return rows;
        List<QuickStart> current = null;
        int currentRow = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || o.optString("name", "").trim().isEmpty()) continue;
            int row = o.optInt("row", 0);
            if (current == null || row != currentRow || current.size() == MAX_PER_ROW) {
                current = new ArrayList<>();
                rows.add(current);
                currentRow = row;
            }
            current.add(new QuickStart(o.optString("name", ""), o.optString("label", ""),
                o.optString("icon", "")));
        }
        return rows;
    }

    /** All buttons of all rows. */
    static List<QuickStart> all(List<List<QuickStart>> rows) {
        List<QuickStart> all = new ArrayList<>();
        for (List<QuickStart> row : rows) all.addAll(row);
        return all;
    }
}
