package com.timetracker.overlay;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import java.util.function.IntConsumer;

/** The color picker for activities and settings: a color grid with a brightness row above it. */
class ColorPicker {

    // 4x5 grid colors (mostly 600-level + black/white)
    private static final int[] GRID_COLORS = {
        0xFF6D4C41, 0xFF546E7A, 0xFF000000, 0xFFFFFFFF,
        0xFFE53935, 0xFFF4511E, 0xFFFB8C00, 0xFFFFB300,
        0xFFFDD835, 0xFFC0CA33, 0xFF7CB342, 0xFF43A047,
        0xFF00897B, 0xFF00ACC1, 0xFF039BE5, 0xFF1E88E5,
        0xFF3949AB, 0xFF5E35B1, 0xFF8E24AA, 0xFFD81B60
    };

    // Brightness variants: 100, 300, 600, 900 for each grid color
    private static int[] brightnessVariants(int gridColor) {
        switch (gridColor) {
            // Grey (also used for black and white)
            case 0xFF000000: case 0xFFFFFFFF:
                return new int[]{0xFFFFFFFF, 0xFFE0E0E0, 0xFF757575, 0xFF000000};
            case 0xFFE53935: return new int[]{0xFFFFCDD2, 0xFFE57373, 0xFFE53935, 0xFFB71C1C};
            case 0xFFF4511E: return new int[]{0xFFFFCCBC, 0xFFFF8A65, 0xFFF4511E, 0xFFBF360C};
            case 0xFFFB8C00: return new int[]{0xFFFFE0B2, 0xFFFFB74D, 0xFFFB8C00, 0xFFE65100};
            case 0xFFFFB300: return new int[]{0xFFFFECB3, 0xFFFFD54F, 0xFFFFB300, 0xFFFF6F00};
            case 0xFFFDD835: return new int[]{0xFFFFF9C4, 0xFFFFF176, 0xFFFDD835, 0xFFF57F17};
            case 0xFFC0CA33: return new int[]{0xFFF0F4C3, 0xFFDCE775, 0xFFC0CA33, 0xFF827717};
            case 0xFF7CB342: return new int[]{0xFFDCEDC8, 0xFFAED581, 0xFF7CB342, 0xFF33691E};
            case 0xFF43A047: return new int[]{0xFFC8E6C9, 0xFF81C784, 0xFF43A047, 0xFF1B5E20};
            case 0xFF00897B: return new int[]{0xFFB2DFDB, 0xFF4DB6AC, 0xFF00897B, 0xFF004D40};
            case 0xFF00ACC1: return new int[]{0xFFB2EBF2, 0xFF4DD0E1, 0xFF00ACC1, 0xFF006064};
            case 0xFF039BE5: return new int[]{0xFFB3E5FC, 0xFF4FC3F7, 0xFF039BE5, 0xFF01579B};
            case 0xFF1E88E5: return new int[]{0xFFBBDEFB, 0xFF64B5F6, 0xFF1E88E5, 0xFF0D47A1};
            case 0xFF3949AB: return new int[]{0xFFC5CAE9, 0xFF7986CB, 0xFF3949AB, 0xFF1A237E};
            case 0xFF5E35B1: return new int[]{0xFFD1C4E9, 0xFF9575CD, 0xFF5E35B1, 0xFF311B92};
            case 0xFF8E24AA: return new int[]{0xFFE1BEE7, 0xFFBA68C8, 0xFF8E24AA, 0xFF4A148C};
            case 0xFFD81B60: return new int[]{0xFFF8BBD0, 0xFFF06292, 0xFFD81B60, 0xFF880E4F};
            case 0xFF6D4C41: return new int[]{0xFFD7CCC8, 0xFFA1887F, 0xFF6D4C41, 0xFF3E2723};
            case 0xFF546E7A: return new int[]{0xFFCFD8DC, 0xFF90A4AE, 0xFF546E7A, 0xFF263238};
            default:         return new int[]{gridColor, gridColor, gridColor, gridColor};
        }
    }

    private ColorPicker() { }

    /**
     * @param callback        called with the picked color on OK
     * @param previewCallback if non-null, called on every tap for live preview.
     *                        On cancel, called with currentColor to revert.
     */
    static void show(Context ctx, int currentColor, IntConsumer callback,
                     IntConsumer previewCallback) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = (int)(12 * d);
        int swatchSize = (int)(52 * d);
        int swatchMargin = (int)(5 * d);
        // Fixed width: 4 swatches + margins
        int gridWidth = 4 * swatchSize + 8 * swatchMargin;

        // Track selected color (mutable via array)
        final int[] selected = { currentColor };

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        // --- Brightness row (top, 4 columns matching grid) ---
        LinearLayout brightnessRow = new LinearLayout(ctx);
        brightnessRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
            gridWidth, LinearLayout.LayoutParams.WRAP_CONTENT);
        brightnessRow.setLayoutParams(brLp);
        root.addView(brightnessRow);

        // --- Divider (matches grid width) ---
        View divider = new View(ctx);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
            gridWidth, (int)(1 * d));
        divLp.setMargins(0, (int)(10 * d), 0, (int)(8 * d));
        divider.setLayoutParams(divLp);
        divider.setBackgroundColor(0x44FFFFFF);
        root.addView(divider);

        // --- 4x5 grid ---
        GridLayout grid = new GridLayout(ctx);
        grid.setColumnCount(4);

        // Find which grid color the current color belongs to
        int initialGrid = findGridColorFor(currentColor);

        for (int color : GRID_COLORS) {
            View sw = new View(ctx);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = swatchSize;
            lp.height = swatchSize;
            lp.setMargins(swatchMargin, swatchMargin, swatchMargin, swatchMargin);
            sw.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(6 * d);
            bg.setColor(color);
            // Show selection on the grid color whose brightness family contains the selected color
            if (color == initialGrid) bg.setStroke((int)(3*d), 0xFFFFFFFF);
            sw.setBackground(bg);

            final int c = color;
            sw.setOnClickListener(v -> {
                int[] variants = brightnessVariants(c);
                // Black/white exception: select the actual clicked color, not 600-level
                if (c == 0xFF000000) {
                    selected[0] = 0xFF000000; // select black (index 3)
                } else if (c == 0xFFFFFFFF) {
                    selected[0] = 0xFFFFFFFF; // select white (index 0)
                } else {
                    selected[0] = variants[2]; // 600-level default
                }
                if (previewCallback != null) previewCallback.accept(selected[0]);
                refreshSelection(ctx, grid, brightnessRow, c, selected, d,
                    swatchSize, swatchMargin, previewCallback);
            });
            grid.addView(sw);
        }

        root.addView(grid);

        // Populate initial brightness row
        populateBrightnessRow(ctx, brightnessRow, initialGrid, selected, d,
            swatchSize, swatchMargin, grid, previewCallback);

        // --- OK / Cancel buttons ---
        LinearLayout buttonRow = new LinearLayout(ctx);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnRowLp.setMargins(0, (int)(8 * d), 0, 0);
        buttonRow.setLayoutParams(btnRowLp);

        Button cancelBtn = new Button(ctx, null, android.R.attr.buttonBarButtonStyle);
        cancelBtn.setText("CANCEL");
        cancelBtn.setTextColor(0xFFBBBBBB);

        Button okBtn = new Button(ctx, null, android.R.attr.buttonBarButtonStyle);
        okBtn.setText("OK");
        okBtn.setTextColor(0xFF8AB4F8);

        buttonRow.addView(cancelBtn);
        buttonRow.addView(okBtn);
        root.addView(buttonRow);

        // Plain Dialog, no AlertDialog minimum-width / internal-padding nonsense
        Dialog dialog = new Dialog(ctx);
        dialog.setContentView(root);

        // Track whether OK was pressed (to distinguish from dismiss-by-back-button)
        final boolean[] confirmed = { false };

        cancelBtn.setOnClickListener(v -> dialog.dismiss()); // dismiss triggers revert below
        okBtn.setOnClickListener(v -> {
            confirmed[0] = true;
            callback.accept(selected[0]);
            dialog.dismiss();
        });

        // Revert on any dismiss that isn't OK (cancel button, back button, tap outside)
        if (previewCallback != null) {
            dialog.setOnDismissListener(d2 -> {
                if (!confirmed[0]) {
                    previewCallback.accept(currentColor); // revert to original
                }
            });
        }

        dialog.show();
        if (dialog.getWindow() != null) {
            GradientDrawable dialogBg = new GradientDrawable();
            dialogBg.setColor(0xFF303030);
            dialogBg.setCornerRadius(16 * d);
            dialog.getWindow().setBackgroundDrawable(dialogBg);
            dialog.getWindow().setLayout(
                android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Refresh both brightness row and grid selection indicators. */
    private static void refreshSelection(Context ctx, GridLayout grid, LinearLayout brightnessRow,
                                              int activeGridColor, int[] selected,
                                              float d, int swatchSize, int swatchMargin,
                                              IntConsumer previewCallback) {
        // Update grid swatches, highlight the active grid color family
        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            int color = GRID_COLORS[i];
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(6 * d);
            bg.setColor(color);
            if (color == activeGridColor) bg.setStroke((int)(3*d), 0xFFFFFFFF);
            child.setBackground(bg);
        }

        populateBrightnessRow(ctx, brightnessRow, activeGridColor, selected, d,
            swatchSize, swatchMargin, grid, previewCallback);
    }

    private static void populateBrightnessRow(Context ctx, LinearLayout row, int gridColor,
                                        int[] selected, float d,
                                        int swatchSize, int swatchMargin,
                                        GridLayout grid,
                                        IntConsumer previewCallback) {
        row.removeAllViews();
        int[] variants = brightnessVariants(gridColor);
        for (int color : variants) {
            View sw = new View(ctx);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                swatchSize, swatchSize);
            lp.setMargins(swatchMargin, swatchMargin, swatchMargin, swatchMargin);
            sw.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(6 * d);
            bg.setColor(color);
            if (color == selected[0]) bg.setStroke((int)(3*d), 0xFFFFFFFF);
            sw.setBackground(bg);

            final int c = color;
            sw.setOnClickListener(v -> {
                selected[0] = c;
                if (previewCallback != null) previewCallback.accept(c);
                // Refresh brightness row selection
                for (int i = 0; i < row.getChildCount(); i++) {
                    View child = row.getChildAt(i);
                    int varColor = variants[i];
                    GradientDrawable vbg = new GradientDrawable();
                    vbg.setShape(GradientDrawable.RECTANGLE);
                    vbg.setCornerRadius(6 * d);
                    vbg.setColor(varColor);
                    if (varColor == c) vbg.setStroke((int)(3*d), 0xFFFFFFFF);
                    child.setBackground(vbg);
                }
            });
            row.addView(sw);
        }
    }

    private static int findGridColorFor(int color) {
        for (int gridColor : GRID_COLORS) {
            int[] variants = brightnessVariants(gridColor);
            for (int v : variants) {
                if (v == color) return gridColor;
            }
        }
        // Default to first grid color if not found
        return GRID_COLORS[0];
    }
}
