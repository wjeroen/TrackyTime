package com.timetracker.overlay;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.text.InputType;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class OverlayService extends Service {

    public static boolean isServiceRunning = false;
    public static boolean isOverlayVisible = false;

    // Live activity data (readable by MainActivity for showing current activity)
    public static String liveActivityName = "";
    public static long liveStartTime = 0;
    public static boolean liveIsRunning = false;
    public static boolean livePaused = false;
    public static int liveActivityColor = 0;
    // Tracked-time bookkeeping so MainActivity can show the real duration
    // (excluding pauses): while running, now - liveVirtualStart is the tracked
    // time. While paused, liveAccumulatedMs holds the frozen tracked time.
    public static long liveVirtualStart = 0;
    public static long liveAccumulatedMs = 0;

    private WindowManager windowManager;
    private View overlayView;
    private View content;                           // everything in the overlay, hidden in mini mode
    private WindowManager.LayoutParams params;

    private TimelineBarView timelineBar;
    private StrokeTextView timerText, separator;
    private StrokeImageView openAppBtn, closeBtn, addBtn;
    private StrokeEditText editText;
    private LinearLayout quickSelectContainer;
    private LinearLayout quickStartRows;            // quick buttons, see QuickStart
    private float quickStartScale = 1;              // below 1 when the letters need less room
    private GradientDrawable overlayBgFill;        // background fill (inset when border > 0)
    private GradientDrawable overlayBorderDrawable; // stroke-only border layer (null when border = 0)
    private boolean isExpanded = false;

    // Mini mode: the collapsed overlay as a dot. Never saved, so every start of
    // the overlay shows the normal one.
    private static final float MINI_HEIGHT = 0.45f; // of the collapsed overlay's height
    private static final int MINI_TOUCH_DP = 32;    // the area that reacts to a finger, often larger than the dot
    private boolean isMini = false;
    private int miniDx, miniDy;                     // from the overlay's corner to the dot's

    // Cached timeline segments (from DB, chronological order)
    private List<TimelineBarView.Segment> savedSegments = new ArrayList<>();
    private int currentActivityColor = 0;

    private Handler timerHandler;
    private boolean isRunning = false;

    // Drift-proof timer
    private long virtualStartTimestamp = -1;
    private long accumulatedMs = 0;

    private String currentActivityName = "";
    private long currentStartTime = 0;

    private DatabaseHelper dbHelper;

    private ValueAnimator pulseAnimator;
    private long currentPulseDuration = 0; // 0 = no pulse active

    // Cached values for overlay pulse (avoid reading prefs every animation frame)
    private boolean cachedOverlayPulseEnabled = true;
    private int cachedBgColor, cachedBgOpacity, cachedBorderOpacity, cachedAccentColor, cachedBorderWidth;
    private int cachedBreathingTransparency, cachedBreathingBrightness, cachedBreathingGrayscale;
    private boolean cachedUseTaskColorBg;
    private int cachedTaskColorBrightness;
    private float cachedDensity;

    // Throttle animation updates to 30fps (~33ms between frames)
    private static final long FRAME_INTERVAL_MS = 33;
    private long lastFrameTime = 0;

    // Crash recovery: heartbeat saves running activity state every 5s
    private static final int HEARTBEAT_INTERVAL_MS = 5000;
    private Handler heartbeatHandler;
    private Runnable heartbeatRunnable;

    // Live-update: listen for pref changes from the settings dialog
    private SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    private Runnable applyPrefsRunnable = () -> {
        if (isOverlayVisible) {
            loadTodaySegments();
            applyPreferences();
            refreshPulseCache();
            currentPulseDuration = 0; // force restart on next tick
        }
    };

    private final Runnable rebuildQuickRunnable = () -> {
        if (isOverlayVisible && isExpanded && overlayView.findFocus() == null) {
            rebuildQuickSelectRows();
        }
    };

    private final Runnable rebuildQuickStartRunnable = () -> {
        if (isOverlayVisible && isExpanded) rebuildQuickStartRows();
    };

    private static final int NOTIF_ID = 1001;
    private static final String CHANNEL_ID = "timetracker_channel";
    private static final long PULSE_INTERVAL_SECONDS = 30 * 60; // speed up every 30 min
    private static final long BASE_PULSE_MS = 3000; // 1500ms each way at start

    // Drag state
    private int initialX, initialY;
    private float initialTouchX, initialTouchY;
    private boolean isDragging = false;
    private static final int DRAG_THRESHOLD = 10;

    // Long-press state for buttons with a press-and-hold action
    private final Handler longPressHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingLongPress;
    private boolean longPressFired = false;

    static final String EXTRA_SHOW_OVERLAY = "show_overlay";

    @Override
    public void onCreate() {
        super.onCreate();
        dbHelper = new DatabaseHelper(this);
        timerHandler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        // Crash recovery heartbeat (saves running activity state every 5s)
        heartbeatHandler = new Handler(Looper.getMainLooper());
        heartbeatRunnable = () -> {
            if (!currentActivityName.isEmpty()) {
                new OverlayPreferences(this).updateCrashHeartbeat(getElapsedSeconds());
            }
            heartbeatHandler.postDelayed(heartbeatRunnable, HEARTBEAT_INTERVAL_MS);
        };

        // Recover activity from previous crash (if any), before setupOverlay
        // so the recovered entry appears in the timeline
        OverlayPreferences crashPrefs = new OverlayPreferences(this);
        if (crashPrefs.hasCrashRecovery()) {
            recoverCrashedActivity(crashPrefs);
        }

        createNotificationChannel(this);
        startForeground(NOTIF_ID, buildNotification(this));
        isServiceRunning = true;

        // Live-update: re-apply prefs whenever settings change
        SharedPreferences sp = getSharedPreferences("overlay_prefs", MODE_PRIVATE);
        prefsListener = (sharedPreferences, key) -> {
            timerHandler.removeCallbacks(applyPrefsRunnable);
            timerHandler.postDelayed(applyPrefsRunnable, 100); // debounce
            // The shortcut list can change outside the overlay (the app's
            // Import, for example). Rebuild the rows so a later
            // collapse does not save the stale rows over the new list. Skipped
            // while something in the overlay is being typed in, when the rows on
            // screen are the truth.
            if (OverlayPreferences.KEY_QUICK_ACTIVITIES.equals(key)) {
                timerHandler.removeCallbacks(rebuildQuickRunnable);
                timerHandler.postDelayed(rebuildQuickRunnable, 150);
            }
            if (OverlayPreferences.KEY_QUICK_START.equals(key)) {
                timerHandler.removeCallbacks(rebuildQuickStartRunnable);
                timerHandler.postDelayed(rebuildQuickStartRunnable, 150);
            }
        };
        sp.registerOnSharedPreferenceChangeListener(prefsListener);
    }

    private void setupOverlay() {
        if (isOverlayVisible) return;
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_layout, null);

        content = overlayView.findViewById(R.id.content);
        timerText = overlayView.findViewById(R.id.timerText);
        separator = overlayView.findViewById(R.id.separator);
        editText = overlayView.findViewById(R.id.activityInput);
        addBtn = overlayView.findViewById(R.id.addBtn);
        openAppBtn = overlayView.findViewById(R.id.openAppBtn);
        closeBtn = overlayView.findViewById(R.id.closeBtn);
        timelineBar = overlayView.findViewById(R.id.timelineBar);
        quickSelectContainer = overlayView.findViewById(R.id.quickSelectContainer);
        quickStartRows = overlayView.findViewById(R.id.quickStartRows);
        // The buttons share the overlay's width, which changes with the activity
        quickStartRows.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
            v.post(this::fitQuickStartLetters));

        float density = getResources().getDisplayMetrics().density;

        params = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = (int) (16 * density);
        params.y = (int) (100 * density);

        // Before applyPreferences, so a task-color background starts in the
        // restored activity's color
        restoreLastActivity();
        applyPreferences();
        setupTouchHandlers();
        setupEditText();
        loadTodaySegments();

        windowManager.addView(overlayView, params);
        isOverlayVisible = true;
    }

    // ---- Visual preferences (opacity applies to both background and border) ----

    private static final int BASE_PADDING_DP = 5;

    /** Adjust a color's brightness: positive shift brightens toward white, negative darkens toward black. */
    private static int adjustColorBrightness(int color, int brightnessPercent) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        float shift = brightnessPercent / 100f; // -1.0 to +1.0
        if (shift > 0) {
            r = r + (int) ((255 - r) * shift);
            g = g + (int) ((255 - g) * shift);
            b = b + (int) ((255 - b) * shift);
        } else {
            float factor = 1f + shift; // 0.0 to 1.0
            r = (int) (r * factor);
            g = (int) (g * factor);
            b = (int) (b * factor);
        }
        return 0xFF000000 | (Math.min(255, Math.max(0, r)) << 16)
                          | (Math.min(255, Math.max(0, g)) << 8)
                          | Math.min(255, Math.max(0, b));
    }

    private void applyPreferences() {
        OverlayPreferences prefs = new OverlayPreferences(this);
        float density = getResources().getDisplayMetrics().density;

        int bgColor;
        if (prefs.isUseTaskColorBg() && currentActivityColor != 0) {
            // Use task's color adjusted by brightness
            bgColor = adjustColorBrightness(currentActivityColor, prefs.getTaskColorBrightness()) & 0x00FFFFFF;
        } else {
            bgColor = prefs.getBgColor();
        }
        int bgOpacity = prefs.getOpacity();
        int bgWithAlpha = (bgOpacity << 24) | (bgColor & 0x00FFFFFF);

        int borderWidth = prefs.getBorderWidth();
        int borderWidthPx = (int) (borderWidth * density);
        // Android limits the radius to half the size, so the dot becomes a circle
        int cornerRadiusPx = (int) ((isMini ? 1000 : 10) * density);

        // Background fill (no stroke on this drawable, avoids stroke/fill overlap)
        overlayBgFill = new GradientDrawable();
        overlayBgFill.setShape(GradientDrawable.RECTANGLE);
        overlayBgFill.setCornerRadius(cornerRadiusPx);
        overlayBgFill.setColor(bgWithAlpha);

        Drawable background;
        if (borderWidth > 0) {
            int accentColor = prefs.getAccentColor();
            int borderOpacity = prefs.getBorderOpacity();
            int borderColor = (borderOpacity << 24) | (accentColor & 0x00FFFFFF);

            // Stroke-only layer: transparent fill, just the border line
            // Corner radius set so inner edge of stroke matches bg fill's radius
            overlayBorderDrawable = new GradientDrawable();
            overlayBorderDrawable.setShape(GradientDrawable.RECTANGLE);
            overlayBorderDrawable.setCornerRadius(cornerRadiusPx + borderWidthPx / 2f);
            overlayBorderDrawable.setColor(0x00000000);
            overlayBorderDrawable.setStroke(borderWidthPx, borderColor);

            LayerDrawable layered = new LayerDrawable(
                new GradientDrawable[]{ overlayBgFill, overlayBorderDrawable });
            // Inset bg fill by border width so it sits inside the stroke, no overlap
            layered.setLayerInset(0, borderWidthPx, borderWidthPx,
                borderWidthPx, borderWidthPx);
            background = layered;
        } else {
            overlayBorderDrawable = null;
            background = overlayBgFill;
        }
        if (!isMini) overlayView.setBackground(background);

        // Border grows outward: add border width to padding so content area stays the same
        int basePad = (int) (BASE_PADDING_DP * density);
        int pad = basePad + borderWidthPx;
        overlayView.setPadding(pad, pad, pad, pad);

        // Text: always fully opaque
        int textColor = prefs.getTextColor();
        int uiOpacity = prefs.getUiElementsOpacity();

        timerText.setTextColor(textColor);
        separator.setTextColor((textColor & 0x00FFFFFF) | (uiOpacity << 24));
        editText.setTextColor(textColor);
        editText.setHintTextColor((textColor & 0x00FFFFFF) | (uiOpacity << 24));
        // Force EditText to redraw after color change (needed for stroke updates)
        editText.invalidate();

        // Icon button tints (use UI elements opacity)
        addBtn.setImageTintList(ColorStateList.valueOf((textColor & 0x00FFFFFF) | (uiOpacity << 24)));
        openAppBtn.setImageTintList(ColorStateList.valueOf((textColor & 0x00FFFFFF) | (uiOpacity << 24)));
        closeBtn.setImageTintList(ColorStateList.valueOf((textColor & 0x00FFFFFF) | (uiOpacity << 24)));

        // Text stroke (TV subtitle style with auto-contrast)
        boolean strokeEnabled = prefs.isTextStrokeEnabled();
        int strokeWidth = prefs.getStrokeWidth();
        float strokeWidthScale = strokeWidth / 4f; // 4px = default = 1.0x scale for icons
        timerText.setStrokeEnabled(strokeEnabled);
        timerText.setStrokeWidth(strokeWidth);
        editText.setStrokeEnabled(strokeEnabled);
        editText.setStrokeWidth(strokeWidth);
        separator.setStrokeEnabled(strokeEnabled);
        separator.setStrokeWidth(strokeWidth);
        addBtn.setStrokeEnabled(strokeEnabled);
        addBtn.setStrokeWidthScale(strokeWidthScale);
        openAppBtn.setStrokeEnabled(strokeEnabled);
        openAppBtn.setStrokeWidthScale(strokeWidthScale);
        closeBtn.setStrokeEnabled(strokeEnabled);
        closeBtn.setStrokeWidthScale(strokeWidthScale);

        // Timeline bar corner radius (not affected by opacity)
        timelineBar.setCornerRadius(2 * density);

        // Live-update quick-select row colors + stroke
        for (int i = 0; i < quickSelectContainer.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) quickSelectContainer.getChildAt(i);
            StrokeTextView playBtn = (StrokeTextView) row.getChildAt(0);
            StrokeEditText nameField = (StrokeEditText) row.getChildAt(1);
            StrokeImageView removeBtn = (StrokeImageView) row.getChildAt(2);
            playBtn.setTextColor((textColor & 0x00FFFFFF) | (uiOpacity << 24));
            playBtn.setStrokeEnabled(strokeEnabled);
            playBtn.setStrokeWidth(strokeWidth);
            nameField.setTextColor(textColor);
            nameField.setHintTextColor((textColor & 0x00FFFFFF) | (uiOpacity << 24));
            // Force EditText to redraw after color change (needed for stroke updates)
            nameField.invalidate();
            nameField.setStrokeEnabled(strokeEnabled);
            nameField.setStrokeWidth(strokeWidth);
            removeBtn.setImageTintList(ColorStateList.valueOf((textColor & 0x00FFFFFF) | (uiOpacity << 24)));
            removeBtn.setStrokeEnabled(strokeEnabled);
            removeBtn.setStrokeWidthScale(strokeWidthScale);
        }

        applySize();
        applyDot(isMini ? background : null);
    }

    /** The Size setting while collapsed, Size when expanded while the buttons and shortcuts show. */
    private float currentTextSize(OverlayPreferences prefs) {
        return isExpanded ? prefs.getExpandedTextSize() : prefs.getTextSize();
    }

    /**
     * Text and icon sizes for the current state. Runs with every
     * applyPreferences and on each expand and collapse, since the two states
     * can have different sizes.
     */
    private void applySize() {
        float density = getResources().getDisplayMetrics().density;
        float textSize = currentTextSize(new OverlayPreferences(this));

        // Main button icon sizes: baseline 24dp at large (20sp) = 1.2x multiplier
        // Perfect for large, scales down for small/medium, scales up for extra large
        int iconSize = (int) (textSize * 1.2f * density);
        LinearLayout.LayoutParams addBtnParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        addBtnParams.setMargins((int) (6 * density), 0, 0, 0);
        addBtn.setLayoutParams(addBtnParams);

        LinearLayout.LayoutParams openAppBtnParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        openAppBtnParams.setMargins((int) (8 * density), 0, 0, 0);
        openAppBtn.setLayoutParams(openAppBtnParams);

        LinearLayout.LayoutParams closeBtnParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        closeBtnParams.setMargins((int) (6 * density), 0, 0, 0);
        closeBtn.setLayoutParams(closeBtnParams);
        timerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        separator.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);

        // Quick-select rows: same text and icon size as the main row
        for (int i = 0; i < quickSelectContainer.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) quickSelectContainer.getChildAt(i);
            ((StrokeTextView) row.getChildAt(0)).setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
            ((StrokeEditText) row.getChildAt(1)).setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
            LinearLayout.LayoutParams removeBtnParams = new LinearLayout.LayoutParams(iconSize, iconSize);
            removeBtnParams.setMargins((int) (6 * density), 0, 0, 0);
            row.getChildAt(2).setLayoutParams(removeBtnParams);
        }

        styleQuickStartRows();
    }

    /**
     * Gives the dot its size, which follows the size of the overlay, and a
     * see-through edge around this background. Null when there is no dot.
     */
    private void applyDot(Drawable background) {
        int size = 0;
        if (background != null) {
            content.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int collapsedHeight = content.getMeasuredHeight()
                + overlayView.getPaddingTop() + overlayView.getPaddingBottom();
            int dot = (int) (collapsedHeight * MINI_HEIGHT);
            int touch = (int) (MINI_TOUCH_DP * getResources().getDisplayMetrics().density);
            int edge = Math.max(0, (touch - dot) / 2);
            size = dot + 2 * edge;
            overlayView.setBackground(new InsetDrawable(background, edge));
            overlayView.setPadding(0, 0, 0, 0);
        }
        overlayView.setMinimumWidth(size);
        overlayView.setMinimumHeight(size);
    }

    // ---- Mini mode ----

    /**
     * Long press on the collapsed overlay: it becomes a dot under the finger.
     * Tap on the dot: the overlay comes back, as far from the dot as it was
     * before, so in its old place when the dot was not dragged.
     */
    private void toggleMini() {
        if (!isOverlayVisible) return; // stopped while the finger was down
        if (!isMini) overlayView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        int[] corner = new int[2];
        overlayView.getLocationOnScreen(corner);
        int oldX = params.x, oldY = params.y;

        isMini = !isMini;
        content.setVisibility(isMini ? View.GONE : View.VISIBLE);
        applyPreferences();
        overlayView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = overlayView.getMeasuredWidth(), h = overlayView.getMeasuredHeight();
        if (isMini) {
            params.x += (int) initialTouchX - corner[0] - w / 2;
            params.y += (int) initialTouchY - corner[1] - h / 2;
            clampToScreen(w, h);
            miniDx = params.x - oldX;
            miniDy = params.y - oldY;
        } else {
            params.x -= miniDx;
            params.y -= miniDy;
            clampToScreen(w, h);
        }
        windowManager.updateViewLayout(overlayView, params);
    }

    // ---- Touch handling: each child handles drag + its own tap action ----

    private boolean handleDragTouch(MotionEvent event, Runnable onTap) {
        return handleDragTouch(event, onTap, null);
    }

    private boolean handleDragTouch(MotionEvent event, Runnable onTap, Runnable onLongPress) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                initialX = params.x;
                initialY = params.y;
                initialTouchX = event.getRawX();
                initialTouchY = event.getRawY();
                isDragging = false;
                longPressFired = false;
                if (onLongPress != null) {
                    pendingLongPress = () -> {
                        pendingLongPress = null;
                        if (!isDragging) {
                            longPressFired = true;
                            onLongPress.run();
                        }
                    };
                    longPressHandler.postDelayed(pendingLongPress,
                        ViewConfiguration.getLongPressTimeout());
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (longPressFired) return true; // gesture already consumed
                int dx = (int) (event.getRawX() - initialTouchX);
                int dy = (int) (event.getRawY() - initialTouchY);
                if (Math.abs(dx) > DRAG_THRESHOLD || Math.abs(dy) > DRAG_THRESHOLD) {
                    isDragging = true;
                }
                if (isDragging) {
                    cancelPendingLongPress();
                    params.x = initialX + dx;
                    params.y = initialY + dy;
                    clampToScreen();
                    windowManager.updateViewLayout(overlayView, params);
                }
                return true;
            case MotionEvent.ACTION_UP:
                cancelPendingLongPress();
                if (!isDragging && !longPressFired && onTap != null) {
                    onTap.run();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelPendingLongPress();
                return true;
        }
        return false;
    }

    private void cancelPendingLongPress() {
        if (pendingLongPress != null) {
            longPressHandler.removeCallbacks(pendingLongPress);
            pendingLongPress = null;
        }
    }

    private void setupTouchHandlers() {
        // EditText: behavior depends on expanded + focused state
        editText.setOnTouchListener((v, event) -> {
            if (isExpanded && isOverlayFocusable()) return false; // native handling
            if (isExpanded) {
                // Expanded but unfocused: tap to re-gain focus
                return handleDragTouch(event, () -> gainFocus(editText));
            }
            // Collapsed: tap to expand
            return handleDragTouch(event, this::expandOverlay, collapsedLongPress());
        });

        // Timer: drag or tap-to-pause
        timerText.setOnTouchListener((v, event) ->
            handleDragTouch(event, this::togglePause, collapsedLongPress()));

        // Add quick-select: drag, tap-to-add, or long-press to batch-add
        addBtn.setOnTouchListener((v, event) ->
            handleDragTouch(event, this::addQuickSelectRow, this::showBatchAddDialog));

        // Open app: release focus + open (keep expanded)
        openAppBtn.setOnTouchListener((v, event) ->
            handleDragTouch(event, this::openApp));

        // Collapse (−): drag or tap-to-collapse
        closeBtn.setOnTouchListener((v, event) ->
            handleDragTouch(event, this::collapseOverlay));

        // Background (root): outside touch releases focus; bg tap releases focus,
        // or brings the overlay back when it is a dot
        overlayView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
                if (isOverlayFocusable()) releaseFocus();
                return true;
            }
            return handleDragTouch(event, () -> {
                if (isMini) toggleMini();
                else if (isOverlayFocusable()) releaseFocus();
            }, collapsedLongPress());
        });
    }

    /** Only the collapsed overlay reacts to a long press, not the expanded one or the dot. */
    private Runnable collapsedLongPress() {
        return isExpanded || isMini ? null : this::toggleMini;
    }

    private void openApp() {
        releaseFocus();
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
    }

    private void clampToScreen() {
        clampToScreen(overlayView.getWidth(), overlayView.getHeight());
    }

    private void clampToScreen(int viewW, int viewH) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        if (viewW > 0 && viewH > 0) {
            params.x = Math.max(0, Math.min(params.x, dm.widthPixels - viewW));
            params.y = Math.max(0, Math.min(params.y, dm.heightPixels - viewH));
        }
    }

    private void togglePause() {
        if (currentActivityName.isEmpty()) return;
        if (isRunning) pauseTimer(); else resumeTimer();
    }

    // ---- Expanded / Focus management (independent states) ----

    /** Whether the overlay currently captures keyboard input. */
    private boolean isOverlayFocusable() {
        return (params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0;
    }

    private void setupEditText() {
        editText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                collapseOverlay(); // Enter on main text → save + collapse
                return true;
            }
            return false;
        });
    }

    /** Expand: show buttons + quick-select, gain focus, show keyboard. */
    private void expandOverlay() {
        isExpanded = true;
        applySize();
        addBtn.setVisibility(View.VISIBLE);
        openAppBtn.setVisibility(View.VISIBLE);
        closeBtn.setVisibility(View.VISIBLE);
        rebuildQuickStartRows();
        rebuildQuickSelectRows();
        gainFocus(editText);
    }

    /** Give the overlay keyboard focus on the specified view. */
    private void gainFocus(View target) {
        params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        params.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        windowManager.updateViewLayout(overlayView, params);
        target.requestFocus();
        if (target instanceof EditText) {
            ((EditText) target).setSelection(((EditText) target).getText().length());
        }
        target.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
        }, 200);
    }

    /** Release keyboard focus but keep expanded UI visible. */
    private void releaseFocus() {
        View focused = overlayView.findFocus();
        if (focused != null) focused.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(overlayView.getWindowToken(), 0);
        params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        params.flags &= ~WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        windowManager.updateViewLayout(overlayView, params);
    }

    /** Collapse: save activity if changed, save quick-select, release focus, hide expanded UI. */
    private void collapseOverlay() {
        String newText = editText.getText().toString().trim();
        if (!newText.isEmpty() && !ActivityEntry.normalizeName(newText).equals(
                ActivityEntry.normalizeName(currentActivityName))) {
            startNewActivity(newText);
        }
        isExpanded = false;
        saveQuickSelectNames();
        releaseFocus();
        addBtn.setVisibility(View.GONE);
        openAppBtn.setVisibility(View.GONE);
        closeBtn.setVisibility(View.GONE);
        quickStartRows.setVisibility(View.GONE);
        quickSelectContainer.setVisibility(View.GONE);
        applySize();
    }

    // ---- Timer (drift-proof) ----

    private Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            if (isRunning) {
                updateTimerDisplay();
                updateTimelineBar();
                updatePulseSpeed();
                // Refresh segments from DB every ~30s to pick up color changes from the app
                int elapsed = getElapsedSeconds();
                if (elapsed > 0 && elapsed % 30 == 0) loadTodaySegments();
                timerHandler.postDelayed(this, 500);
            }
        }
    };

    private int getElapsedSeconds() {
        if (isRunning && virtualStartTimestamp > 0) {
            return (int) ((System.currentTimeMillis() - virtualStartTimestamp) / 1000);
        }
        return (int) (accumulatedMs / 1000);
    }

    private void startTimer() {
        isRunning = true;
        virtualStartTimestamp = System.currentTimeMillis() - accumulatedMs;
        timerHandler.removeCallbacks(timerRunnable);
        timerHandler.post(timerRunnable);
        showTimerRunning();
    }

    private void pauseTimer() {
        accumulatedMs = System.currentTimeMillis() - virtualStartTimestamp;
        isRunning = false;
        timerHandler.removeCallbacks(timerRunnable);
        showTimerPaused();
        updateTimerDisplay();
        updateLiveStatics();
        // Snapshot paused duration to crash recovery (don't wait for next heartbeat)
        new OverlayPreferences(this).updateCrashHeartbeat(getElapsedSeconds());
    }

    private void resumeTimer() {
        isRunning = true;
        virtualStartTimestamp = System.currentTimeMillis() - accumulatedMs;
        // A pause within the first 10 tracked seconds usually means the name was
        // typed in advance as a reminder (the night before bed, for instance).
        // Slide the recorded start to this resume, minus the few seconds already
        // tracked, so the entry is dated when the work actually happened rather
        // than when the name was typed. Once an activity has 10 tracked seconds,
        // the same threshold that decides whether it is saved at all, its start
        // time is final.
        if (accumulatedMs < MIN_ACTIVITY_SECONDS * 1000L) {
            currentStartTime = virtualStartTimestamp;
            new OverlayPreferences(this).updateCrashStartTime(currentStartTime);
        }
        timerHandler.removeCallbacks(timerRunnable);
        timerHandler.post(timerRunnable);
        showTimerRunning();
        updateLiveStatics();
    }

    private void showTimerRunning() {
        timerText.setAlpha(1.0f);
        currentPulseDuration = 0; // force pulse recalculation on next tick
    }

    private void showTimerPaused() {
        int uiOpacity = new OverlayPreferences(this).getUiElementsOpacity();
        timerText.setAlpha(uiOpacity / 255f);
        stopProgressPulse();
        currentPulseDuration = 0; // force pulse recalculation on resume
        timelineBar.setPulseAlpha(1.0f); // fully opaque when paused
        updateTimelineBar();
    }

    // ---- Progressive pulse: starts immediately, 2x faster every 30min ----
    // Pulse affects the timeline bar's live segment AND (optionally) the border.
    // Border breathes from fully transparent (0) up to the user's opacity setting.

    /** Refresh cached pulse values from current preferences (called on pref change). */
    private void refreshPulseCache() {
        OverlayPreferences prefs = new OverlayPreferences(this);
        cachedOverlayPulseEnabled = prefs.isOverlayPulseEnabled();
        cachedUseTaskColorBg = prefs.isUseTaskColorBg();
        cachedTaskColorBrightness = prefs.getTaskColorBrightness();
        if (cachedUseTaskColorBg && currentActivityColor != 0) {
            cachedBgColor = adjustColorBrightness(currentActivityColor, cachedTaskColorBrightness) & 0x00FFFFFF;
        } else {
            cachedBgColor = prefs.getBgColor();
        }
        cachedBgOpacity = prefs.getOpacity();
        cachedBorderOpacity = prefs.getBorderOpacity();
        cachedAccentColor = prefs.getAccentColor();
        cachedBorderWidth = prefs.getBorderWidth();
        cachedBreathingTransparency = prefs.getBreathingTransparency();
        cachedBreathingBrightness = prefs.getBreathingBrightness();
        cachedBreathingGrayscale = prefs.getBreathingGrayscale();
        cachedDensity = getResources().getDisplayMetrics().density;
    }

    private void updatePulseSpeed() {
        if (!isRunning) return;

        int elapsed = getElapsedSeconds();
        // How many 30-min periods have passed?
        int periods = (int) (elapsed / PULSE_INTERVAL_SECONDS);
        // duration = BASE / 1.75^periods (each period 1.75x faster)
        long targetDuration = (long) (BASE_PULSE_MS / Math.pow(1.75, periods));
        if (targetDuration < 400) targetDuration = 400; // floor

        // Only restart animation if speed changed
        if (targetDuration != currentPulseDuration) {
            currentPulseDuration = targetDuration;
            stopProgressPulse();
            refreshPulseCache();

            ValueAnimator va = ValueAnimator.ofFloat(1.0f, 0.3f);
            va.setDuration(targetDuration / 2); // half-cycle
            va.setRepeatCount(ValueAnimator.INFINITE);
            va.setRepeatMode(ValueAnimator.REVERSE);
            va.addUpdateListener(animation -> {
                long now = System.currentTimeMillis();
                if (now - lastFrameTime < FRAME_INTERVAL_MS) return;
                lastFrameTime = now;
                float alpha = (float) animation.getAnimatedValue();
                timelineBar.setPulseAlpha(alpha);
                applyOverlayPulse(alpha);
            });
            pulseAnimator = va;
            va.start();
        }
    }

    /**
     * Animate border opacity + background color/opacity in sync with timeline pulse.
     *
     * Transparency slider (-50 to +50): controls opacity oscillation.
     *   Positive = more transparent at dim point, negative = more opaque.
     * Brightness slider (-50 to +50): controls color shift.
     *   Negative = darken toward black, positive = brighten toward white.
     */
    private void applyOverlayPulse(float pulseAlpha) {
        if (!cachedOverlayPulseEnabled) return;
        if (overlayBgFill == null) return;

        // Normalized factor: 0.0 (dim point) to 1.0 (resting/bright)
        float factor = (pulseAlpha - 0.3f) / 0.7f;
        if (factor < 0f) factor = 0f;
        if (factor > 1f) factor = 1f;
        float dimFactor = 1f - factor; // 1.0 at peak dim, 0.0 at rest

        // --- Border: always breathes from transparent → border opacity ---
        if (cachedBorderWidth > 0 && overlayBorderDrawable != null) {
            int borderAlpha = (int) (cachedBorderOpacity * factor); // 0 at dim, full at rest
            int borderWidthPx = (int) (cachedBorderWidth * cachedDensity);
            overlayBorderDrawable.setStroke(borderWidthPx,
                (borderAlpha << 24) | (cachedAccentColor & 0x00FFFFFF));
        }

        // --- Transparency slider: controls background opacity oscillation only ---
        float transAmount = cachedBreathingTransparency / 50f; // -1.0 to +1.0
        int bgAlphaChange = (int) (cachedBgOpacity * Math.abs(transAmount) * dimFactor * 0.3f);
        int newAlpha;
        if (transAmount >= 0) {
            newAlpha = Math.max(0, cachedBgOpacity - bgAlphaChange);
        } else {
            newAlpha = Math.min(255, cachedBgOpacity + bgAlphaChange);
        }

        // --- Brightness: color shift ---
        float maxShift = Math.abs(cachedBreathingBrightness) / 100f; // 0.0 to 0.5
        float shift = dimFactor * maxShift;

        int r = (cachedBgColor >> 16) & 0xFF;
        int g = (cachedBgColor >> 8) & 0xFF;
        int b = cachedBgColor & 0xFF;

        int dr, dg, db;
        if (cachedBreathingBrightness > 0) {
            // Brighten: blend toward white
            dr = r + (int) ((255 - r) * shift);
            dg = g + (int) ((255 - g) * shift);
            db = b + (int) ((255 - b) * shift);
        } else if (cachedBreathingBrightness < 0) {
            // Darken: blend toward black
            dr = (int) (r * (1 - shift));
            dg = (int) (g * (1 - shift));
            db = (int) (b * (1 - shift));
        } else {
            dr = r; dg = g; db = b;
        }

        // --- Grayscale: desaturate toward gray at dim point ---
        if (cachedBreathingGrayscale > 0) {
            float gsAmount = cachedBreathingGrayscale / 100f; // 0.0 to 1.0
            float gsBlend = dimFactor * gsAmount; // how much to desaturate right now
            // ITU BT.601 luminance
            int gray = (int) (0.299f * dr + 0.587f * dg + 0.114f * db);
            dr = dr + (int) ((gray - dr) * gsBlend);
            dg = dg + (int) ((gray - dg) * gsBlend);
            db = db + (int) ((gray - db) * gsBlend);
        }

        overlayBgFill.setColor((newAlpha << 24) | (dr << 16) | (dg << 8) | db);
    }

    private void stopProgressPulse() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        // Reset overlay bg to resting state
        if (overlayBgFill != null) {
            applyPreferences();
        }
    }

    private void updateTimerDisplay() {
        int elapsed = getElapsedSeconds();
        int h = elapsed / 3600;
        int m = (elapsed % 3600) / 60;
        int s = elapsed % 60;
        if (h > 0) {
            timerText.setText(String.format(Locale.US, "%d:%02d:%02d", h, m, s));
        } else {
            timerText.setText(String.format(Locale.US, "%02d:%02d", m, s));
        }


    }

    // ---- Timeline bar (day history as colored segments) ----

    private void loadTodaySegments() {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        List<ActivityEntry> entries = dbHelper.getEntriesByDate(today);
        Collections.reverse(entries); // DB returns DESC; we need chronological
        savedSegments.clear();
        for (ActivityEntry e : entries) {
            savedSegments.add(new TimelineBarView.Segment(e.getColor(), e.getDurationSeconds()));
        }
        // Refresh live segment color in case the user changed it via the app
        if (!currentActivityName.isEmpty()) {
            currentActivityColor = dbHelper.getColorForName(currentActivityName);
        }
        updateTimelineBar();
    }

    private void updateTimelineBar() {
        if (timelineBar == null) return;
        List<TimelineBarView.Segment> all = new ArrayList<>(savedSegments);
        // Add the currently-running activity as a live segment
        if (!currentActivityName.isEmpty()) {
            int elapsed = getElapsedSeconds();
            if (elapsed > 0) {
                all.add(new TimelineBarView.Segment(currentActivityColor, elapsed));
            }
        }
        if (!all.isEmpty()) {
            timelineBar.setVisibility(View.VISIBLE);
            int pulseIdx = (isRunning && !currentActivityName.isEmpty()) ? all.size() - 1 : -1;
            timelineBar.setSegments(all, pulseIdx);
        }
    }

    // ---- Activity tracking ----

    /**
     * Activities under this many tracked seconds are never saved. Public
     * because it is the one threshold the whole system shares: MainActivity
     * uses it to decide when the running activity joins the graphs, and any
     * other consumer of the crash-recovery checkpoint applies the same rule.
     */
    public static final int MIN_ACTIVITY_SECONDS = 10;

    private void saveCurrentActivity() {
        int elapsed = getElapsedSeconds();
        if (currentActivityName.isEmpty() || elapsed < MIN_ACTIVITY_SECONDS) {
            new OverlayPreferences(this).clearCrashRecovery();
            return;
        }
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .format(new Date(currentStartTime));

        int color = dbHelper.getColorForName(currentActivityName);

        ActivityEntry entry = new ActivityEntry(
            currentActivityName, elapsed, currentStartTime, date);
        entry.setColor(color);
        dbHelper.insertActivity(entry);
        new OverlayPreferences(this).clearCrashRecovery();
    }

    /** Recover an activity that was running when the service crashed. */
    private void recoverCrashedActivity(OverlayPreferences prefs) {
        String name = prefs.getCrashName();
        long startTime = prefs.getCrashStartTime();
        int elapsed = prefs.getCrashElapsedSeconds();
        prefs.clearCrashRecovery();
        if (name.isEmpty() || elapsed < MIN_ACTIVITY_SECONDS) return;
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .format(new Date(startTime));
        int color = dbHelper.getColorForName(name);
        ActivityEntry entry = new ActivityEntry(name, elapsed, startTime, date);
        entry.setColor(color);
        dbHelper.insertActivity(entry);
    }

    private void startNewActivity(String name) {
        saveCurrentActivity();
        loadTodaySegments(); // re-query DB now that previous activity is saved
        currentActivityName = name;
        editText.setText(name);
        currentActivityColor = dbHelper.getColorForName(name);
        currentStartTime = System.currentTimeMillis();
        accumulatedMs = 0;
        virtualStartTimestamp = -1;

        // Instantly update background if using task color mode
        OverlayPreferences taskPrefs = new OverlayPreferences(this);
        if (taskPrefs.isUseTaskColorBg()) {
            applyPreferences();
            refreshPulseCache();
        }

        timerText.setVisibility(View.VISIBLE);
        separator.setVisibility(View.VISIBLE);

        updateTimerDisplay();
        startTimer();
        updateLiveStatics();

        // Set crash recovery checkpoint and start heartbeat
        new OverlayPreferences(this).setCrashRecovery(name, currentStartTime);
        heartbeatHandler.removeCallbacks(heartbeatRunnable);
        heartbeatHandler.post(heartbeatRunnable);
        // Kept for the next overlay start, see restoreLastActivity
        new OverlayPreferences(this).setLastActivityName(name);
    }

    /**
     * Shows the last chosen activity again when the overlay starts, always
     * paused at 00:00, whether it was running or paused before. What it
     * tracked earlier was already saved (by the stop, or by crash recovery in
     * onCreate), so this is a new entry that only counts once the timer is
     * tapped. resumeTimer then moves its start time to that tap, the same
     * 10-second rule that dates a name typed in advance.
     */
    private void restoreLastActivity() {
        String name = new OverlayPreferences(this).getLastActivityName();
        if (name.isEmpty()) return;
        currentActivityName = name;
        editText.setText(name);
        currentActivityColor = dbHelper.getColorForName(name);
        currentStartTime = System.currentTimeMillis();
        accumulatedMs = 0;
        virtualStartTimestamp = -1;
        isRunning = false;

        timerText.setVisibility(View.VISIBLE);
        separator.setVisibility(View.VISIBLE);
        updateTimerDisplay();
        showTimerPaused();
        updateLiveStatics();

        // Same checkpoint and heartbeat as startNewActivity, so a crash after
        // the timer is resumed still recovers the entry
        new OverlayPreferences(this).setCrashRecovery(name, currentStartTime);
        heartbeatHandler.removeCallbacks(heartbeatRunnable);
        heartbeatHandler.post(heartbeatRunnable);
    }

    private void updateLiveStatics() {
        liveActivityName = currentActivityName;
        liveStartTime = currentStartTime;
        liveIsRunning = isRunning;
        livePaused = !isRunning && !currentActivityName.isEmpty();
        liveActivityColor = currentActivityColor;
        liveVirtualStart = virtualStartTimestamp;
        liveAccumulatedMs = accumulatedMs;
    }

    // ---- Notification (minimal, required by Android for foreground service) ----
    // Shared with ClockService, which needs the same one.

    static void createNotificationChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID, "TrackyTime", NotificationManager.IMPORTANCE_MIN);
        channel.setShowBadge(false);
        ((NotificationManager) context.getSystemService(NOTIFICATION_SERVICE))
            .createNotificationChannel(channel);
    }

    static Notification buildNotification(Context context) {
        return new Notification.Builder(context, CHANNEL_ID)
            .setContentTitle("TrackyTime")
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setOngoing(true)
            .build();
    }

    // ---- Quick-select activity shortcuts ----

    private void addQuickSelectRow() {
        addQuickSelectRowWithName("", true);
    }

    private void addQuickSelectRowWithName(String name, boolean requestFocus) {
        quickSelectContainer.setVisibility(View.VISIBLE);

        OverlayPreferences prefs = new OverlayPreferences(this);
        float density = getResources().getDisplayMetrics().density;
        float textSize = currentTextSize(prefs);
        int textColor = prefs.getTextColor();
        boolean strokeEnabled = prefs.isTextStrokeEnabled();
        int strokeWidthPref = prefs.getStrokeWidth();
        float strokeScalePref = strokeWidthPref / 4f;
        int uiOpacity = prefs.getUiElementsOpacity();

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, (int) (3 * density), 0, 0);

        // Play button ▶
        StrokeTextView playBtn = new StrokeTextView(this);
        playBtn.setText("▶");
        playBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        playBtn.setTextColor((textColor & 0x00FFFFFF) | (uiOpacity << 24));
        playBtn.setPadding(0, 0, (int) (6 * density), 0);
        playBtn.setIncludeFontPadding(false);
        playBtn.setStrokeEnabled(strokeEnabled);
        playBtn.setStrokeWidth(strokeWidthPref);

        // Activity name
        StrokeEditText nameField = new StrokeEditText(this);
        nameField.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        nameField.setTextColor(textColor);
        nameField.setHintTextColor((textColor & 0x00FFFFFF) | (uiOpacity << 24));
        nameField.setBackground(null);
        nameField.setSingleLine(true);
        nameField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        nameField.setInputType(InputType.TYPE_CLASS_TEXT);
        nameField.setPadding(0, 0, 0, 0);
        nameField.setHint("activity name");
        nameField.setMinWidth((int) (60 * density));
        nameField.setMaxWidth((int) (140 * density));
        if (!name.isEmpty()) nameField.setText(name);
        nameField.setStrokeEnabled(strokeEnabled);
        nameField.setStrokeWidth(strokeWidthPref);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        nameField.setLayoutParams(nameParams);

        // Remove button X icon
        StrokeImageView removeBtn = new StrokeImageView(this);
        removeBtn.setImageResource(R.drawable.ic_close);
        removeBtn.setImageTintList(ColorStateList.valueOf((textColor & 0x00FFFFFF) | (uiOpacity << 24)));
        removeBtn.setStrokeEnabled(strokeEnabled);
        removeBtn.setStrokeWidthScale(strokeScalePref);
        removeBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconSize = (int) (textSize * 1.2f * density);
        LinearLayout.LayoutParams removeBtnParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        removeBtnParams.setMargins((int) (6 * density), 0, 0, 0);
        removeBtn.setLayoutParams(removeBtnParams);

        row.addView(playBtn);
        row.addView(nameField);
        row.addView(removeBtn);
        quickSelectContainer.addView(row);

        // Play: switch to this activity, release focus (keep expanded)
        playBtn.setOnTouchListener((v, event) ->
            handleDragTouch(event, () -> {
                String actName = nameField.getText().toString().trim();
                if (!actName.isEmpty()) {
                    saveQuickSelectNames();
                    startNewActivity(actName);
                    releaseFocus();
                }
            }));

        // Done on keyboard: save the name, release focus (keep expanded)
        nameField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveQuickSelectNames();
                releaseFocus();
                return true;
            }
            return false;
        });

        // Tap name field when expanded but unfocused: re-gain focus
        nameField.setOnTouchListener((v, event) -> {
            if (isExpanded && !isOverlayFocusable()) {
                return handleDragTouch(event, () -> gainFocus(nameField));
            }
            return false; // native EditText handling when focused
        });

        // Remove: delete this row
        removeBtn.setOnTouchListener((v, event) ->
            handleDragTouch(event, () -> {
                quickSelectContainer.removeView(row);
                saveQuickSelectNames();
                if (quickSelectContainer.getChildCount() == 0) {
                    quickSelectContainer.setVisibility(View.GONE);
                }
            }));

        if (requestFocus) {
            gainFocus(nameField);
        }
    }

    /** The names in the rows on screen, blank ones skipped, in order. */
    private List<String> currentQuickNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < quickSelectContainer.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) quickSelectContainer.getChildAt(i);
            EditText nameField = (EditText) row.getChildAt(1);
            String name = nameField.getText().toString().trim();
            if (!name.isEmpty()) names.add(name);
        }
        return names;
    }

    private void saveQuickSelectNames() {
        new OverlayPreferences(this).setQuickActivities(currentQuickNames());
    }

    private void rebuildQuickSelectRows() {
        quickSelectContainer.removeAllViews();
        List<String> names = new OverlayPreferences(this).getQuickActivities();
        if (names.isEmpty()) {
            quickSelectContainer.setVisibility(View.GONE);
        } else {
            quickSelectContainer.setVisibility(View.VISIBLE);
            for (String name : names) {
                addQuickSelectRowWithName(name, false);
            }
        }
    }

    // ---- Quick buttons (rows below the timeline) ----

    private void rebuildQuickStartRows() {
        quickStartRows.removeAllViews();
        for (List<QuickStart> buttons : new OverlayPreferences(this).getQuickStart()) {
            LinearLayout row = new LinearLayout(this);
            for (QuickStart q : buttons) row.addView(quickStartButton(q));
            quickStartRows.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        quickStartRows.setVisibility(quickStartRows.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        styleQuickStartRows();
    }

    /** A frame that takes the taps and draws the background, with the letters or the icon in its middle. */
    private FrameLayout quickStartButton(QuickStart q) {
        FrameLayout button = new FrameLayout(this);
        button.setContentDescription(q.name);
        if (q.drawable() != 0) {
            StrokeImageView icon = new StrokeImageView(this);
            icon.setImageResource(q.drawable());
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            button.addView(icon);
        } else {
            StrokeTextView letters = new StrokeTextView(this);
            letters.setText(q.label);
            letters.setSingleLine(true);
            letters.setIncludeFontPadding(false);
            letters.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            button.addView(letters);
        }
        button.setOnTouchListener((v, event) ->
            handleDragTouch(event, () -> quickStart(q.name)));
        return button;
    }

    /** Colors and sizes of the quick buttons, for the current settings and state. */
    private void styleQuickStartRows() {
        OverlayPreferences prefs = new OverlayPreferences(this);
        float density = getResources().getDisplayMetrics().density;
        float textSize = currentTextSize(prefs);
        int textColor = prefs.getTextColor();
        int gap = (int) (3 * density);
        // Icons a little larger than the letters are tall, so both look the same size
        int iconSize = (int) (textSize * 1.1f * density);

        for (int r = 0; r < quickStartRows.getChildCount(); r++) {
            LinearLayout row = (LinearLayout) quickStartRows.getChildAt(r);
            for (int i = 0; i < row.getChildCount(); i++) {
                FrameLayout button = (FrameLayout) row.getChildAt(i);
                // An equal share each, so every row fills the overlay's width
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, (int) (textSize * 1.75f * density), 1);
                lp.setMargins(i == 0 ? 0 : gap, gap, 0, 0);
                button.setLayoutParams(lp);

                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(6 * density);
                bg.setColor((textColor & 0x00FFFFFF) | 0x2B000000);
                button.setBackground(bg);

                View face = button.getChildAt(0);
                if (face instanceof StrokeImageView) {
                    StrokeImageView icon = (StrokeImageView) face;
                    icon.setLayoutParams(new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
                    icon.setImageTintList(ColorStateList.valueOf(0xFF000000 | textColor));
                    icon.setStrokeEnabled(prefs.isTextStrokeEnabled());
                    icon.setStrokeWidthScale(prefs.getStrokeWidth() / 4f);
                } else {
                    StrokeTextView letters = (StrokeTextView) face;
                    letters.setLayoutParams(new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
                    letters.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                        quickStartLetterSize(prefs) * quickStartScale);
                    letters.setTextColor(textColor);
                    letters.setStrokeEnabled(prefs.isTextStrokeEnabled());
                    letters.setStrokeWidth(prefs.getStrokeWidth());
                }
            }
        }
    }

    /** The letters' size in pixels when they have all the room they need. */
    private float quickStartLetterSize(OverlayPreferences prefs) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
            currentTextSize(prefs) * 0.9f, getResources().getDisplayMetrics());
    }

    /**
     * Makes the letters smaller when the widest pair does not fit its button,
     * which depends on the phone's font. All letters in all rows get the same
     * size. The buttons keep theirs, so this never starts another round.
     */
    private void fitQuickStartLetters() {
        if (!isExpanded || quickStartRows.getChildCount() == 0) return;
        float density = getResources().getDisplayMetrics().density;
        float size = quickStartLetterSize(new OverlayPreferences(this));
        List<StrokeTextView> all = new ArrayList<>();
        float scale = 1;
        for (int r = 0; r < quickStartRows.getChildCount(); r++) {
            LinearLayout row = (LinearLayout) quickStartRows.getChildAt(r);
            for (int i = 0; i < row.getChildCount(); i++) {
                FrameLayout button = (FrameLayout) row.getChildAt(i);
                if (!(button.getChildAt(0) instanceof StrokeTextView)) continue;
                if (button.getWidth() == 0) return; // not laid out yet
                StrokeTextView letters = (StrokeTextView) button.getChildAt(0);
                all.add(letters);
                Paint paint = new Paint(letters.getPaint());
                paint.setTextSize(size);
                float room = button.getWidth() - 2 * density; // a thin margin, so letters stay large
                scale = Math.min(scale, room / paint.measureText(letters.getText().toString()));
            }
        }
        quickStartScale = Math.max(0.75f, scale); // smaller is hard to read
        for (StrokeTextView letters : all) {
            if (Math.abs(letters.getTextSize() - size * quickStartScale) > 0.5f) {
                letters.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * quickStartScale);
            }
        }
    }

    /**
     * A tap on a quick button does the same as the play button of a shortcut
     * row: the current activity is saved and this one starts at 00:00, also
     * when it is the same activity.
     */
    private void quickStart(String name) {
        saveQuickSelectNames();
        startNewActivity(name);
        releaseFocus();
    }

    // ---- Batch-add shortcuts (long-press on +) ----

    /**
     * A dialog for adding many shortcuts at once, one activity per line. New
     * rows are appended AFTER the existing rows, which are left exactly as they
     * are, including names typed but not yet saved.
     */
    private void showBatchAddDialog() {
        releaseFocus(); // hand keyboard focus over to the dialog window

        // A Service has no UI theme of its own, so borrow the device default.
        Context themed = new ContextThemeWrapper(this,
            android.R.style.Theme_DeviceDefault_Dialog_Alert);
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * density);

        LinearLayout box = new LinearLayout(themed);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);

        TextView hint = new TextView(themed);
        hint.setText("One activity per line. Lines are added to the end of the "
            + "shortcut list, existing shortcuts are not touched.");
        hint.setTextSize(13);
        box.addView(hint);

        EditText input = new EditText(themed);
        input.setHint("first activity\nsecond activity");
        input.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(3);
        input.setMaxLines(8); // grows until here, then scrolls inside itself
        input.setGravity(Gravity.TOP);
        box.addView(input);

        TextView preview = new TextView(themed);
        preview.setTextSize(12);
        preview.setTypeface(null, Typeface.ITALIC);
        preview.setMaxLines(3);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setPadding(0, (int) (8 * density), 0, 0);
        box.addView(preview);

        Button pasteBtn = new Button(themed);
        pasteBtn.setText("Paste clipboard");
        box.addView(pasteBtn);

        AlertDialog dialog = new AlertDialog.Builder(themed)
            .setTitle("Add multiple shortcuts")
            .setView(box)
            .setPositiveButton("Add", (d, w) ->
                appendBatchShortcuts(input.getText().toString()))
            .setNegativeButton("Cancel", null)
            .create();
        // Dialogs opened from a service need an overlay window type to show.
        if (dialog.getWindow() != null) {
            dialog.getWindow().setType(
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        }

        pasteBtn.setOnClickListener(v -> {
            String clip = readClipboardText();
            if (clip == null || clip.trim().isEmpty()) {
                preview.setText("Clipboard is empty or not text.");
                return;
            }
            String current = input.getText().toString();
            if (!current.isEmpty() && !current.endsWith("\n")) current += "\n";
            input.setText(current + clip.trim());
            input.setSelection(input.getText().length());
        });

        // Android only lets the focused app read the clipboard, so the preview
        // is filled in shortly after the dialog window has taken focus.
        dialog.setOnShowListener(d -> preview.postDelayed(() -> {
            String clip = readClipboardText();
            if (clip == null || clip.trim().isEmpty()) {
                preview.setText("Clipboard: empty or not text.");
            } else {
                String[] lines = clip.trim().split("\r?\n");
                preview.setText("Clipboard (" + lines.length
                    + (lines.length == 1 ? " line): " : " lines): ")
                    + clip.trim().replaceAll("\\r?\\n", " / "));
            }
        }, 200));

        dialog.show();
    }

    /** One shortcut per non-empty line, appended in order after everything else. */
    private void appendBatchShortcuts(String text) {
        if (text == null) return;
        int added = 0;
        for (String line : text.split("\n")) {
            String name = line.trim();
            if (!name.isEmpty()) {
                addQuickSelectRowWithName(name, false);
                added++;
            }
        }
        // Saving reads back every visible row, old and new alike, so this is
        // the same append-only path every other quick-select edit takes.
        if (added > 0) saveQuickSelectNames();
    }

    private String readClipboardText() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) return null;
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return null;
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        return text == null ? null : text.toString();
    }

    // ---- Lifecycle ----

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getBooleanExtra(EXTRA_SHOW_OVERLAY, false)) {
            setupOverlay();
            // Safeguard: the clock should already run if it is enabled, but a
            // force stop or a crash can leave it off until the next reboot.
            ClockService.sync(this);
        }
        // This service only exists for the pill (the clock has its own). A
        // restart by the system after it was killed brings no pill, so there
        // is nothing to do. The crash checkpoint was already saved in onCreate.
        if (!isOverlayVisible) stopSelf();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isServiceRunning = false;
        isOverlayVisible = false;
        liveActivityName = "";
        liveStartTime = 0;
        liveIsRunning = false;
        livePaused = false;
        liveActivityColor = 0;
        liveVirtualStart = 0;
        liveAccumulatedMs = 0;
        saveCurrentActivity();
        timerHandler.removeCallbacks(timerRunnable);
        timerHandler.removeCallbacks(applyPrefsRunnable);
        heartbeatHandler.removeCallbacks(heartbeatRunnable);
        stopProgressPulse();
        // Unregister pref listener
        getSharedPreferences("overlay_prefs", MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(prefsListener);
        if (overlayView != null && overlayView.isAttachedToWindow()) {
            windowManager.removeView(overlayView);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
