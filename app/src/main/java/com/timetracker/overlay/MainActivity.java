package com.timetracker.overlay;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.CheckBox;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {

    private static final int OVERLAY_PERM_CODE = 100;
    private static final int EXPORT_FILE_CODE = 200;
    private static final int IMPORT_FILE_CODE = 201;

    private Button toggleBtn, prevDayBtn, nextDayBtn, settingsBtn;
    private Button dayViewBtn, weekViewBtn, exportBtn, importBtn;
    private TextView dateText, totalTimeText;
    private PieChartView pieChart;
    private ColorBarView colorBar;
    private LinearLayout historyContainer;

    private DatabaseHelper dbHelper;
    private OverlayPreferences prefs;
    private Calendar calendar;
    private SimpleDateFormat dateFormat;
    private SimpleDateFormat timeFormat;
    private boolean isWeekView = false;

    // Pending export options, set by the export dialog before the file picker opens.
    // startDate == null means all time. Dates are "yyyy-MM-dd" strings.
    private String pendingExportStart = null;
    private String pendingExportEnd = null;
    private boolean pendingExportIncludeSettings = true;

    // The running activity's slice keeps growing, so the graphs and the live
    // row reload every minute while the app is open and something is being
    // tracked. The live row shows minute resolution, so this keeps it honest.
    // Any navigation (date tap, day/week toggle) still refreshes instantly.
    private static final long GRAPH_REFRESH_MS = 60 * 1000;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable graphRefresh = new Runnable() {
        @Override
        public void run() {
            if (OverlayService.isServiceRunning
                    && !OverlayService.liveActivityName.isEmpty()) {
                loadData();
            }
            refreshHandler.postDelayed(this, GRAPH_REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        dbHelper = new DatabaseHelper(this);
        prefs = new OverlayPreferences(this);
        calendar = Calendar.getInstance();
        dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        timeFormat = new SimpleDateFormat("HH:mm", Locale.US);

        toggleBtn = findViewById(R.id.toggleBtn);
        prevDayBtn = findViewById(R.id.prevDayBtn);
        nextDayBtn = findViewById(R.id.nextDayBtn);
        settingsBtn = findViewById(R.id.settingsBtn);
        dayViewBtn = findViewById(R.id.dayViewBtn);
        weekViewBtn = findViewById(R.id.weekViewBtn);
        exportBtn = findViewById(R.id.exportBtn);
        importBtn = findViewById(R.id.importBtn);
        dateText = findViewById(R.id.dateText);
        totalTimeText = findViewById(R.id.totalTimeText);
        pieChart = findViewById(R.id.pieChart);
        colorBar = findViewById(R.id.colorBar);
        historyContainer = findViewById(R.id.historyContainer);

        setupToggle();
        setupDateNav();
        setupViewToggle();
        settingsBtn.setOnClickListener(v ->
            startActivity(new Intent(this, SettingsActivity.class)));
        exportBtn.setOnClickListener(v -> exportData());
        importBtn.setOnClickListener(v -> importData());

        // The "Start/stop overlay" shortcut is made here rather than declared
        // in the manifest, see ToggleOverlayActivity.publishShortcut
        ToggleOverlayActivity.publishShortcut(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Brings back a clock that a force stop switched off, and starts one
        // that an Import just enabled
        ClockService.sync(this);
        updateToggleButton();
        loadData();
        refreshHandler.removeCallbacks(graphRefresh);
        refreshHandler.postDelayed(graphRefresh, GRAPH_REFRESH_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        refreshHandler.removeCallbacks(graphRefresh);
    }

    // ======== Overlay toggle ========

    private void setupToggle() {
        toggleBtn.setOnClickListener(v -> {
            if (OverlayService.isOverlayVisible) {
                stopService(new Intent(this, OverlayService.class));
                toggleBtn.postDelayed(this::updateToggleButton, 300);
            } else {
                if (!Settings.canDrawOverlays(this)) {
                    startActivityForResult(
                        new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())),
                        OVERLAY_PERM_CODE);
                    return;
                }
                startOverlayService();
                toggleBtn.postDelayed(this::updateToggleButton, 300);
            }
        });
    }

    private void startOverlayService() {
        Intent svc = new Intent(this, OverlayService.class);
        svc.putExtra(OverlayService.EXTRA_SHOW_OVERLAY, true);
        startForegroundService(svc);
    }

    private void updateToggleButton() {
        toggleBtn.setText(OverlayService.isOverlayVisible ?
            "Stop Overlay" : "Start Overlay");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == OVERLAY_PERM_CODE && Settings.canDrawOverlays(this)) {
            startOverlayService();
            toggleBtn.postDelayed(this::updateToggleButton, 300);
        }
        if (req == EXPORT_FILE_CODE && res == RESULT_OK && data != null) {
            writeExportToUri(data.getData());
        }
        if (req == IMPORT_FILE_CODE && res == RESULT_OK && data != null) {
            readImportFromUri(data.getData());
        }
    }

    // ======== Day / Week toggle ========

    private void setupViewToggle() {
        updateViewToggleButtons();
        dayViewBtn.setOnClickListener(v -> {
            isWeekView = false;
            updateViewToggleButtons();
            updateDateDisplay();
            loadData();
        });
        weekViewBtn.setOnClickListener(v -> {
            isWeekView = true;
            updateViewToggleButtons();
            updateDateDisplay();
            loadData();
        });
    }

    private void updateViewToggleButtons() {
        dayViewBtn.setAlpha(isWeekView ? 0.5f : 1.0f);
        weekViewBtn.setAlpha(isWeekView ? 1.0f : 0.5f);
    }

    // ======== Date navigation ========

    private void setupDateNav() {
        updateDateDisplay();
        prevDayBtn.setOnClickListener(v -> {
            calendar.add(Calendar.DAY_OF_MONTH, isWeekView ? -7 : -1);
            updateDateDisplay();
            loadData();
        });
        nextDayBtn.setOnClickListener(v -> {
            calendar.add(Calendar.DAY_OF_MONTH, isWeekView ? 7 : 1);
            updateDateDisplay();
            loadData();
        });
        // Tap date text to jump back to today / this week
        dateText.setOnClickListener(v -> {
            calendar = Calendar.getInstance(); // reset to now
            updateDateDisplay();
            loadData();
        });
    }

    private void updateDateDisplay() {
        if (isWeekView) {
            String[] range = getWeekRange();
            SimpleDateFormat shortFmt = new SimpleDateFormat("MMM d", Locale.US);
            try {
                Date start = dateFormat.parse(range[0]);
                Date end = dateFormat.parse(range[1]);
                dateText.setText(shortFmt.format(start) + " - " + shortFmt.format(end));
            } catch (Exception e) {
                dateText.setText(range[0] + " - " + range[1]);
            }
        } else {
            String current = dateFormat.format(calendar.getTime());
            String today = dateFormat.format(new Date());
            if (current.equals(today)) {
                dateText.setText("Today");
            } else {
                SimpleDateFormat display = new SimpleDateFormat("EEE, MMM d", Locale.US);
                dateText.setText(display.format(calendar.getTime()));
            }
        }
    }

    /** Returns [startDate, endDate] for the week (Mon-Sun) containing the current calendar date. */
    private String[] getWeekRange() {
        Calendar cal = (Calendar) calendar.clone();
        // Go back to Monday
        while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
            cal.add(Calendar.DAY_OF_MONTH, -1);
        }
        String start = dateFormat.format(cal.getTime());
        cal.add(Calendar.DAY_OF_MONTH, 6);
        String end = dateFormat.format(cal.getTime());
        return new String[]{start, end};
    }

    // ======== Data loading ========

    private void loadData() {
        List<ActivityEntry> rawEntries;
        if (isWeekView) {
            String[] range = getWeekRange();
            rawEntries = dbHelper.getEntriesByDateRange(range[0], range[1]);
        } else {
            String date = dateFormat.format(calendar.getTime());
            rawEntries = dbHelper.getEntriesByDate(date);
        }

        // Live activity (running or paused) belonging to the viewed day/week.
        // It gets a row at the top of the history, and once it has 10 tracked
        // seconds (the same threshold that decides whether it will be saved at
        // all) it also joins the graphs and the total, so the charts reflect
        // right now rather than only what is already stored.
        boolean showLive = false;
        ActivityEntry liveEntry = null;
        if (OverlayService.isServiceRunning
                && (OverlayService.liveIsRunning || OverlayService.livePaused)
                && !OverlayService.liveActivityName.isEmpty()) {
            String today = dateFormat.format(new Date());
            String viewDate = dateFormat.format(calendar.getTime());
            if (!isWeekView && viewDate.equals(today)) {
                showLive = true;
            } else if (isWeekView) {
                String[] range = getWeekRange();
                if (today.compareTo(range[0]) >= 0 && today.compareTo(range[1]) <= 0) {
                    showLive = true;
                }
            }
            if (showLive) {
                long elapsed = OverlayService.livePaused
                    ? OverlayService.liveAccumulatedMs / 1000
                    : (System.currentTimeMillis() - OverlayService.liveVirtualStart) / 1000;
                if (elapsed >= OverlayService.MIN_ACTIVITY_SECONDS) {
                    liveEntry = new ActivityEntry();
                    liveEntry.setName(OverlayService.liveActivityName);
                    liveEntry.setDurationSeconds((int) elapsed);
                    liveEntry.setColor(OverlayService.liveActivityColor);
                    liveEntry.setStartTime(OverlayService.liveStartTime);
                    liveEntry.setDate(today);
                }
            }
        }

        // Pie chart uses grouped data (same name = one slice)
        List<ActivityEntry> counted = rawEntries;
        if (liveEntry != null) {
            counted = new ArrayList<>(rawEntries);
            counted.add(liveEntry);
        }
        List<ActivityEntry> grouped = groupEntries(counted);
        pieChart.setEntries(grouped);
        colorBar.setEntries(grouped);

        int totalSec = 0;
        for (ActivityEntry e : counted) totalSec += e.getDurationSeconds();
        if (totalSec > 0) {
            int h = totalSec / 3600;
            int m = (totalSec % 3600) / 60;
            totalTimeText.setText(h > 0 ?
                String.format(Locale.US, "Total: %dh %dm", h, m) :
                String.format(Locale.US, "Total: %dm", m));
        } else {
            totalTimeText.setText("");
        }

        // History shows individual entries (not grouped), each session editable
        historyContainer.removeAllViews();

        // Live activity row at the top (showLive computed above with the graphs)
        if (showLive) {
            addLiveHistoryItem();
        }

        if (rawEntries.isEmpty() && !showLive) {
            TextView empty = new TextView(this);
            empty.setText("No activities recorded");
            empty.setTextColor(0xFF888899);
            empty.setTextSize(14f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, 48, 0, 48);
            historyContainer.addView(empty);
        } else {
            for (ActivityEntry entry : rawEntries) {
                addHistoryItem(entry);
            }
        }
    }

    /** Group entries by name (case-insensitive), sum durations, used for pie chart. */
    private List<ActivityEntry> groupEntries(List<ActivityEntry> raw) {
        Map<String, ActivityEntry> map = new LinkedHashMap<>();
        for (ActivityEntry e : raw) {
            String key = ActivityEntry.normalizeName(e.getName());
            if (map.containsKey(key)) {
                ActivityEntry existing = map.get(key);
                existing.setDurationSeconds(
                    existing.getDurationSeconds() + e.getDurationSeconds());
            } else {
                ActivityEntry group = new ActivityEntry();
                group.setName(e.getName());
                group.setDurationSeconds(e.getDurationSeconds());
                group.setColor(e.getColor());
                group.setStartTime(e.getStartTime());
                group.setDate(e.getDate());
                map.put(key, group);
            }
        }
        return new ArrayList<>(map.values());
    }

    private void addHistoryItem(ActivityEntry entry) {
        View item = getLayoutInflater().inflate(
            R.layout.item_activity_entry, historyContainer, false);

        View colorDot = item.findViewById(R.id.colorDot);
        EditText nameEdit = (EditText) item.findViewById(R.id.entryName);
        TextView startText = item.findViewById(R.id.entryStart);
        TextView durationText = item.findViewById(R.id.entryDuration);
        Button colorBtn = item.findViewById(R.id.colorBtn);
        Button deleteBtn = item.findViewById(R.id.deleteBtn);

        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(entry.getColor());
        colorDot.setBackground(dotBg);

        nameEdit.setText(entry.getName());

        // "Start: 10:00 · Duration: 1h 5m 30s". No end time: the duration
        // excludes pauses, so start + duration is not when the entry ended.
        String startStr = timeFormat.format(new Date(entry.getStartTime()));
        startText.setText("Start: " + startStr);
        durationText.setText(" · Duration: " + entry.getFormattedDuration());

        // Inline rename: tap name → becomes editable, press Done → saves
        nameEdit.setOnClickListener(v -> {
            nameEdit.setFocusable(true);
            nameEdit.setFocusableInTouchMode(true);
            nameEdit.setCursorVisible(true);
            nameEdit.requestFocus();
            nameEdit.setSelection(nameEdit.getText().length());
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(nameEdit, InputMethodManager.SHOW_IMPLICIT);
        });

        nameEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                String newName = nameEdit.getText().toString().trim();
                if (!newName.isEmpty() && !ActivityEntry.normalizeName(newName).equals(
                        ActivityEntry.normalizeName(entry.getName()))) {
                    int color = dbHelper.getColorForName(newName);
                    dbHelper.updateEntryNameAndColor(entry.getId(), newName, color);
                    loadData();
                }
                // Disable editing
                nameEdit.setFocusable(false);
                nameEdit.setFocusableInTouchMode(false);
                nameEdit.setCursorVisible(false);
                nameEdit.clearFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(nameEdit.getWindowToken(), 0);
                return true;
            }
            return false;
        });

        // Separate tap targets: start moves the entry, duration edits its length
        startText.setOnClickListener(v -> showStartTimeEditor(entry));
        durationText.setOnClickListener(v -> showDurationEditor(entry));

        // Color picker (updates all entries with same name)
        colorBtn.setOnClickListener(v -> showEntryColorPicker(entry));

        // Delete this individual entry
        deleteBtn.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                .setTitle("Delete")
                .setMessage("Delete this entry?")
                .setPositiveButton("Delete", (d, w) -> {
                    dbHelper.deleteEntry(entry.getId());
                    loadData();
                })
                .setNegativeButton("Cancel", null)
                .show();
        });

        historyContainer.addView(item);
    }

    // ======== Live activity entry (currently recording) ========

    private void addLiveHistoryItem() {
        float d = getResources().getDisplayMetrics().density;

        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding((int)(12*d), (int)(12*d), (int)(12*d), (int)(12*d));
        item.setBackgroundColor(0xFF33334A); // slightly different bg to stand out

        // Color dot
        View colorDot = new View(this);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
            (int)(20*d), (int)(20*d));
        dotParams.setMarginEnd((int)(12*d));
        colorDot.setLayoutParams(dotParams);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(OverlayService.liveActivityColor);
        colorDot.setBackground(dotBg);
        item.addView(colorDot);

        // Text column
        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        // Activity name
        TextView nameText = new TextView(this);
        nameText.setText(OverlayService.liveActivityName);
        nameText.setTextColor(0xFFCDD6F4);
        nameText.setTextSize(15f);
        nameText.setTypeface(null, android.graphics.Typeface.BOLD);
        textCol.addView(nameText);

        // "Start: 15:30 · Duration: 12m so far". Minute resolution on purpose:
        // the row refreshes once a minute, so seconds would mostly be stale.
        // Duration is tracked time (pauses excluded), matching what gets
        // saved. The REC/PAUSED label on the right carries the running state.
        boolean paused = OverlayService.livePaused;
        String startStr = timeFormat.format(new Date(OverlayService.liveStartTime));
        long elapsed = paused
            ? OverlayService.liveAccumulatedMs / 1000
            : (System.currentTimeMillis() - OverlayService.liveVirtualStart) / 1000;
        int eh = (int)(elapsed / 3600);
        int em = (int)((elapsed % 3600) / 60);
        String durStr = eh > 0
            ? String.format(Locale.US, "%dh %dm", eh, em)
            : String.format(Locale.US, "%dm", em);

        TextView durationText = new TextView(this);
        durationText.setText("Start: " + startStr + " · Duration: " + durStr + " so far");
        durationText.setTextColor(paused ? 0xFFFFA726 : 0xFF43A047); // amber when paused, green when live
        durationText.setTextSize(13f);
        textCol.addView(durationText);

        item.addView(textCol);

        // Status label: red REC dot while recording, amber pause bars while paused
        TextView liveLabel = new TextView(this);
        liveLabel.setText(paused ? "❚❚ PAUSED" : "● REC");
        liveLabel.setTextColor(paused ? 0xFFFFA726 : 0xFFE53935);
        liveLabel.setTextSize(12f);
        liveLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        item.addView(liveLabel);

        // Bottom margin
        LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        itemParams.setMargins(0, 0, 0, (int)(4*d));
        item.setLayoutParams(itemParams);

        historyContainer.addView(item);
    }

    // ======== Duration editor ========

    private void showDurationEditor(ActivityEntry entry) {
        float d = getResources().getDisplayMetrics().density;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding((int)(20*d), (int)(16*d), (int)(20*d), (int)(8*d));

        // Show current duration
        int curH = entry.getDurationSeconds() / 3600;
        int curM = (entry.getDurationSeconds() % 3600) / 60;
        int curS = entry.getDurationSeconds() % 60;
        TextView currentLabel = new TextView(this);
        currentLabel.setText("Current: " + entry.getFormattedDuration());
        currentLabel.setTextColor(0xFFCDD6F4);
        currentLabel.setTextSize(14f);
        layout.addView(currentLabel);

        addSpacer(layout, 12);

        // Hours input
        LinearLayout hoursRow = new LinearLayout(this);
        hoursRow.setOrientation(LinearLayout.HORIZONTAL);
        hoursRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText hoursInput = new EditText(this);
        hoursInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        hoursInput.setText(String.valueOf(curH));
        hoursInput.setTextColor(0xFFCDD6F4);
        hoursInput.setTextSize(16f);
        hoursInput.setMinWidth((int)(60*d));
        hoursInput.selectAll();
        TextView hoursLabel = new TextView(this);
        hoursLabel.setText(" hours");
        hoursLabel.setTextColor(0xFF9399B2);
        hoursLabel.setTextSize(14f);
        hoursRow.addView(hoursInput);
        hoursRow.addView(hoursLabel);
        layout.addView(hoursRow);

        // Minutes input
        LinearLayout minsRow = new LinearLayout(this);
        minsRow.setOrientation(LinearLayout.HORIZONTAL);
        minsRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText minsInput = new EditText(this);
        minsInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        minsInput.setText(String.valueOf(curM));
        minsInput.setTextColor(0xFFCDD6F4);
        minsInput.setTextSize(16f);
        minsInput.setMinWidth((int)(60*d));
        TextView minsLabel = new TextView(this);
        minsLabel.setText(" minutes");
        minsLabel.setTextColor(0xFF9399B2);
        minsLabel.setTextSize(14f);
        minsRow.addView(minsInput);
        minsRow.addView(minsLabel);
        layout.addView(minsRow);

        // Seconds input
        LinearLayout secsRow = new LinearLayout(this);
        secsRow.setOrientation(LinearLayout.HORIZONTAL);
        secsRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText secsInput = new EditText(this);
        secsInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        secsInput.setText(String.valueOf(curS));
        secsInput.setTextColor(0xFFCDD6F4);
        secsInput.setTextSize(16f);
        secsInput.setMinWidth((int)(60*d));
        TextView secsLabel = new TextView(this);
        secsLabel.setText(" seconds");
        secsLabel.setTextColor(0xFF9399B2);
        secsLabel.setTextSize(14f);
        secsRow.addView(secsInput);
        secsRow.addView(secsLabel);
        layout.addView(secsRow);

        new AlertDialog.Builder(this)
            .setTitle("Edit Duration")
            .setView(layout)
            .setPositiveButton("Save", (dialog, which) -> {
                try {
                    int h = Integer.parseInt(hoursInput.getText().toString().trim());
                    int m = Integer.parseInt(minsInput.getText().toString().trim());
                    int s = Integer.parseInt(secsInput.getText().toString().trim());
                    int totalSec = h * 3600 + m * 60 + s;
                    if (totalSec > 0) {
                        dbHelper.updateEntryDuration(entry.getId(), totalSec);
                        loadData();
                    } else {
                        Toast.makeText(this, "Duration must be > 0", Toast.LENGTH_SHORT).show();
                    }
                } catch (NumberFormatException e) {
                    Toast.makeText(this, "Invalid number", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    // ======== Start time editor ========

    /**
     * Moves an entry's start (clock time and day). Moving the start earlier
     * can also add the newly covered time to the duration (checked by
     * default), for the "forgot to start the tracker" case. Moving it later
     * never shrinks the duration: an entry that runs too long is fixed with
     * the duration editor instead.
     */
    private void showStartTimeEditor(ActivityEntry entry) {
        float d = getResources().getDisplayMetrics().density;

        Calendar startCal = Calendar.getInstance();
        startCal.setTimeInMillis(entry.getStartTime());

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding((int)(20*d), (int)(16*d), (int)(20*d), (int)(8*d));

        TextView currentLabel = new TextView(this);
        currentLabel.setText("Current: " + dateFormat.format(startCal.getTime())
            + " " + timeFormat.format(startCal.getTime()));
        currentLabel.setTextColor(0xFFCDD6F4);
        currentLabel.setTextSize(14f);
        layout.addView(currentLabel);

        addSpacer(layout, 8);

        // Day + clock buttons open the system pickers
        LinearLayout pickerRow = new LinearLayout(this);
        pickerRow.setOrientation(LinearLayout.HORIZONTAL);

        Button dateBtn = new Button(this, null, android.R.attr.buttonBarButtonStyle);
        dateBtn.setTextColor(0xFF8AB4F8);
        Button timeBtn = new Button(this, null, android.R.attr.buttonBarButtonStyle);
        timeBtn.setTextColor(0xFF8AB4F8);
        pickerRow.addView(dateBtn);
        pickerRow.addView(timeBtn);
        layout.addView(pickerRow);

        CheckBox addToDurationCb = new CheckBox(this);
        addToDurationCb.setTextColor(0xFFCDD6F4);
        addToDurationCb.setTextSize(14f);
        addToDurationCb.setChecked(true);
        layout.addView(addToDurationCb);

        TextView effectHint = new TextView(this);
        effectHint.setTextColor(0xFF9399B2);
        effectHint.setTextSize(12f);
        layout.addView(effectHint);

        // Refreshes the picker button labels, the checkbox text (with the
        // computed gap), and the effect hint whenever the start moves.
        Runnable refresh = () -> {
            dateBtn.setText(dateFormat.format(startCal.getTime()));
            timeBtn.setText(timeFormat.format(startCal.getTime()));
            long deltaSec = (entry.getStartTime() - startCal.getTimeInMillis()) / 1000;
            if (deltaSec > 0) {
                addToDurationCb.setEnabled(true);
                addToDurationCb.setText("I was working during that time (+"
                    + ActivityEntry.formatDuration((int) deltaSec) + ")");
                effectHint.setText("Checked: the moved time is added to the "
                    + "duration. Unchecked: the entry just moves.");
            } else {
                addToDurationCb.setEnabled(false);
                addToDurationCb.setText("I was working during that time");
                effectHint.setText(deltaSec == 0
                    ? "Start unchanged"
                    : "Start moved later: the entry just moves, duration stays");
            }
        };
        refresh.run();

        dateBtn.setOnClickListener(v -> new DatePickerDialog(this, (view, y, m, day) -> {
            startCal.set(y, m, day);
            refresh.run();
        }, startCal.get(Calendar.YEAR), startCal.get(Calendar.MONTH),
           startCal.get(Calendar.DAY_OF_MONTH)).show());

        timeBtn.setOnClickListener(v -> new TimePickerDialog(this, (view, h, min) -> {
            startCal.set(Calendar.HOUR_OF_DAY, h);
            startCal.set(Calendar.MINUTE, min);
            refresh.run();
        }, startCal.get(Calendar.HOUR_OF_DAY), startCal.get(Calendar.MINUTE), true).show());

        new AlertDialog.Builder(this)
            .setTitle("Edit Start Time")
            .setView(layout)
            .setPositiveButton("Save", (dialog, which) -> {
                long newStart = startCal.getTimeInMillis();
                if (newStart == entry.getStartTime()) return;
                long deltaSec = (entry.getStartTime() - newStart) / 1000;
                dbHelper.updateEntryStart(entry.getId(), newStart,
                    dateFormat.format(new Date(newStart)));
                if (deltaSec > 0 && addToDurationCb.isChecked()) {
                    dbHelper.updateEntryDuration(entry.getId(),
                        entry.getDurationSeconds() + (int) deltaSec);
                }
                loadData();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showEntryColorPicker(ActivityEntry entry) {
        ColorPicker.show(this, entry.getColor(), color -> {
            dbHelper.updateColorByName(entry.getName(), color);
            loadData();
            // Signal overlay to reload segment colors immediately
            prefs.notifyTaskColorChanged();
        }, null);
    }

    // ======== Export / Import ========

    private void exportData() {
        float d = getResources().getDisplayMetrics().density;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding((int)(20*d), (int)(12*d), (int)(20*d), (int)(8*d));

        TextView rangeLabel = new TextView(this);
        rangeLabel.setText("Date Range");
        rangeLabel.setTextColor(0xFFCDD6F4);
        rangeLabel.setTextSize(15f);
        layout.addView(rangeLabel);

        // Same id-by-index pattern as the size RadioGroup in settings
        RadioGroup rangeGroup = new RadioGroup(this);
        String[] ranges = {"Today", "Past week", "All time", "Custom"};
        for (int i = 0; i < ranges.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(ranges[i]);
            rb.setTextColor(0xFFCDD6F4);
            rb.setId(i);
            rangeGroup.addView(rb);
        }
        rangeGroup.check(2); // All time, matches the old export behavior
        layout.addView(rangeGroup);

        addSpacer(layout, 8);
        CheckBox settingsCb = new CheckBox(this);
        settingsCb.setText("Include settings");
        settingsCb.setTextColor(0xFFCDD6F4);
        settingsCb.setTextSize(14f);
        settingsCb.setChecked(true); // old exports always included settings
        layout.addView(settingsCb);

        new AlertDialog.Builder(this)
            .setTitle("Export")
            .setView(layout)
            .setPositiveButton("Next", (dialog, which) -> {
                boolean includeSettings = settingsCb.isChecked();
                int sel = rangeGroup.getCheckedRadioButtonId();
                String today = dateFormat.format(new Date());
                if (sel == 0) {
                    // Today
                    launchExportFilePicker(today, today, includeSettings);
                } else if (sel == 1) {
                    // Past week: the last 7 days including today
                    Calendar cal = Calendar.getInstance();
                    cal.add(Calendar.DAY_OF_MONTH, -6);
                    launchExportFilePicker(dateFormat.format(cal.getTime()), today, includeSettings);
                } else if (sel == 3) {
                    // Custom: pick start and end dates
                    showCustomRangePicker(includeSettings);
                } else {
                    // All time
                    launchExportFilePicker(null, null, includeSettings);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    /** Custom range: two chained system date pickers (start, then end). */
    private void showCustomRangePicker(boolean includeSettings) {
        Calendar now = Calendar.getInstance();
        Toast.makeText(this, "Pick the START date", Toast.LENGTH_SHORT).show();
        DatePickerDialog startDlg = new DatePickerDialog(this, (view, y, m, day) -> {
            Calendar sc = Calendar.getInstance();
            sc.set(y, m, day);
            String start = dateFormat.format(sc.getTime());
            Toast.makeText(this, "Pick the END date", Toast.LENGTH_SHORT).show();
            DatePickerDialog endDlg = new DatePickerDialog(this, (view2, y2, m2, day2) -> {
                Calendar ec = Calendar.getInstance();
                ec.set(y2, m2, day2);
                String end = dateFormat.format(ec.getTime());
                // Swap silently if picked in reverse order
                if (end.compareTo(start) < 0) {
                    launchExportFilePicker(end, start, includeSettings);
                } else {
                    launchExportFilePicker(start, end, includeSettings);
                }
            }, y, m, day);
            endDlg.setTitle("End date");
            endDlg.show();
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));
        startDlg.setTitle("Start date");
        startDlg.show();
    }

    /** Stores the chosen range, then opens the system file picker for the export file. */
    private void launchExportFilePicker(String startDate, String endDate, boolean includeSettings) {
        pendingExportStart = startDate;
        pendingExportEnd = endDate;
        pendingExportIncludeSettings = includeSettings;

        String fileName;
        if (startDate == null) {
            fileName = "trackytime_backup.json";
        } else if (startDate.equals(endDate)) {
            fileName = "trackytime_backup_" + startDate + ".json";
        } else {
            fileName = "trackytime_backup_" + startDate + "_to_" + endDate + ".json";
        }

        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        startActivityForResult(intent, EXPORT_FILE_CODE);
    }

    private void importData() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, IMPORT_FILE_CODE);
    }

    private void writeExportToUri(Uri uri) {
        try {
            // Range chosen in the export dialog (null start = all time)
            List<ActivityEntry> entries = (pendingExportStart == null)
                ? dbHelper.getAllEntries()
                : dbHelper.getEntriesByDateRange(pendingExportStart, pendingExportEnd);
            JSONArray arr = new JSONArray();
            for (ActivityEntry e : entries) {
                JSONObject obj = new JSONObject();
                obj.put("name", e.getName());
                obj.put("duration_seconds", e.getDurationSeconds());
                obj.put("color", e.getColor());
                obj.put("start_time", e.getStartTime());
                obj.put("date", e.getDate());
                arr.put(obj);
            }
            // Quick-select shortcuts (backward-compatible: older imports just ignore this)
            List<String> shortcuts = prefs.getQuickActivities();
            JSONArray shortcutsArr = new JSONArray();
            for (String s : shortcuts) shortcutsArr.put(s);

            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("entries", arr);
            root.put("quick_activities", shortcutsArr);
            root.put("quick_start", prefs.getQuickStartJson());

            // Customization preferences, only when the export dialog toggle is on
            // (backward-compatible: import treats a missing field as "no settings")
            if (pendingExportIncludeSettings) {
                root.put("preferences", prefs.exportToString());
            }

            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os != null) {
                os.write(root.toString(2).getBytes("UTF-8"));
                os.close();
            }
            Toast.makeText(this,
                "Exported " + entries.size() + " entries", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this,
                "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void readImportFromUri(Uri uri) {
        try {
            // Read the whole file as raw bytes. The old line-by-line reader dropped
            // newlines, which only worked because our exports are pretty-printed.
            InputStream is = getContentResolver().openInputStream(uri);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = is.read(chunk)) != -1) buf.write(chunk, 0, n);
            is.close();

            JSONObject root = new JSONObject(new String(buf.toByteArray(), "UTF-8"));
            JSONArray arr = root.getJSONArray("entries");
            List<ActivityEntry> entries = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                ActivityEntry e = new ActivityEntry();
                e.setName(obj.getString("name"));
                e.setDurationSeconds(obj.getInt("duration_seconds"));
                e.setColor(obj.getInt("color"));
                e.setStartTime(obj.getLong("start_time"));
                e.setDate(obj.getString("date"));
                entries.add(e);
            }

            // Restore quick-select shortcuts if present (backward-compatible)
            JSONArray shortcutsArr = root.optJSONArray("quick_activities");
            if (shortcutsArr != null && shortcutsArr.length() > 0) {
                List<String> shortcuts = new ArrayList<>();
                for (int i = 0; i < shortcutsArr.length(); i++) {
                    shortcuts.add(shortcutsArr.getString(i));
                }
                new OverlayPreferences(this).setQuickActivities(shortcuts);
            }

            // Restore the quick buttons if present (backward-compatible)
            List<List<QuickStart>> quickStart = QuickStart.fromJson(root.optJSONArray("quick_start"));
            if (!quickStart.isEmpty()) new OverlayPreferences(this).setQuickStart(quickStart);

            // Restore customization preferences if present (backward-compatible)
            String prefsData = root.optString("preferences", null);
            if (prefsData != null && !prefsData.isEmpty()) {
                new OverlayPreferences(this).importFromString(prefsData);
            }

            int count = dbHelper.importEntries(entries);
            String shortcutMsg = (shortcutsArr != null && shortcutsArr.length() > 0)
                ? ", " + shortcutsArr.length() + " shortcuts" : "";
            if (!quickStart.isEmpty()) {
                shortcutMsg += ", " + QuickStart.all(quickStart).size() + " quick buttons";
            }
            String prefsMsg = (prefsData != null && !prefsData.isEmpty()) ? ", settings" : "";
            Toast.makeText(this,
                "Imported " + count + " new entries" + shortcutMsg + prefsMsg +
                (count < entries.size() ? " (" + (entries.size() - count) + " duplicates skipped)" : ""),
                Toast.LENGTH_SHORT).show();
            loadData();
        } catch (Exception e) {
            Toast.makeText(this,
                "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void addSpacer(LinearLayout parent, int dp) {
        View s = new View(this);
        s.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (int)(dp * getResources().getDisplayMetrics().density)));
        parent.addView(s);
    }
}
