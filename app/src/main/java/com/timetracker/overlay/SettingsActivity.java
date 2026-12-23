package com.timetracker.overlay;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import java.util.List;
import java.util.StringJoiner;

/**
 * The settings: a list, and a page per topic that a tap on the list opens.
 * Every page is an instance of this activity, told by EXTRA_PAGE, so the back
 * button always goes one step back. Every change counts at once, and a running
 * overlay follows it live.
 *
 * To add a setting, add a row to its page. A new topic gets a page of its own
 * and a line in the list.
 */
public class SettingsActivity extends Activity {

    private static final String EXTRA_PAGE = "page";
    private static final String PAGE_SIZE = "size";
    private static final String PAGE_BACKGROUND = "background";
    private static final String PAGE_BREATHING = "breathing";
    private static final String PAGE_COLORS = "colors";
    private static final String PAGE_CLOCK = "clock";

    private static final String[] SIZES = {"Small", "Medium", "Large", "Extra large"};
    private static final int FIRST_FIXED_COLOR = 0xFF039BE5;

    private SettingsUi ui;
    private OverlayPreferences prefs;
    private LinearLayout content;
    private String page;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ui = new SettingsUi(this);
        prefs = new OverlayPreferences(this);
        page = getIntent().getStringExtra(EXTRA_PAGE);
        if (page == null) page = "";
        content = ui.screen(this, title());
    }

    /** Drawn here and not in onCreate, because the list shows what its pages changed. */
    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        content.removeAllViews();
        switch (page) {
            case PAGE_SIZE: showSize(); break;
            case PAGE_BACKGROUND: showBackground(); break;
            case PAGE_BREATHING: showBreathing(); break;
            case PAGE_COLORS: showColors(); break;
            case PAGE_CLOCK: showClock(); break;
            default: showList();
        }
    }

    private String title() {
        switch (page) {
            case PAGE_SIZE: return "Size and text";
            case PAGE_BACKGROUND: return "Background and border";
            case PAGE_BREATHING: return "Breathing";
            case PAGE_COLORS: return "Activity colors";
            case PAGE_CLOCK: return "Clock in full screen";
            default: return "Settings";
        }
    }

    private void open(String nextPage) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra(EXTRA_PAGE, nextPage));
    }

    // ---- The list ----

    private void showList() {
        ui.section(content, "Overlay");
        LinearLayout overlay = ui.card(content);
        ui.link(overlay, R.drawable.ic_quick_buttons, "Quick buttons", quickButtons(),
            v -> startActivity(new Intent(this, QuickStartActivity.class)));
        ui.link(overlay, R.drawable.ic_text_size, "Size and text",
            SIZES[prefs.getSize()] + (prefs.isSameSizeExpanded() ? ""
                : ", " + SIZES[prefs.getExpandedSize()].toLowerCase() + " when expanded"),
            v -> open(PAGE_SIZE));
        ui.link(overlay, R.drawable.ic_palette, "Background and border",
            (prefs.isUseTaskColorBg() ? "Color of the activity, " : "One color, ")
                + percentOf255(prefs.getOpacity()) + " opaque",
            v -> open(PAGE_BACKGROUND));
        ui.link(overlay, R.drawable.ic_breathing, "Breathing",
            prefs.isOverlayPulseEnabled() ? "On" : "Off", v -> open(PAGE_BREATHING));

        ui.section(content, "App");
        LinearLayout app = ui.card(content);
        ui.link(app, R.drawable.ic_droplet, "Activity colors",
            prefs.getDefaultTaskColor() == 0 ? "New activities get a random color"
                : "New activities get one fixed color",
            v -> open(PAGE_COLORS));
        ui.link(app, R.drawable.ic_clock, "Clock in full screen",
            prefs.isImmersiveClockEnabled() ? "On" : "Off", v -> open(PAGE_CLOCK));
    }

    private String quickButtons() {
        List<QuickStart> buttons = QuickStart.all(prefs.getQuickStart());
        if (buttons.isEmpty()) return "None yet";
        StringJoiner names = new StringJoiner(", ");
        for (QuickStart q : buttons) names.add(q.name);
        return names.toString();
    }

    // ---- The pages ----

    private void showSize() {
        LinearLayout size = ui.card(content);
        ui.choice(size, "Size", SIZES, prefs.getSize(), prefs::setSize);
        LinearLayout[] expanded = new LinearLayout[2]; // the group and its options
        ui.toggle(size, "Keep the same size when expanded",
            "Expanded: the overlay shows its buttons and shortcuts", prefs.isSameSizeExpanded(), same -> {
                prefs.setSameSizeExpanded(same);
                // The first time a separate size shows, it starts at the current one
                if (!same && !prefs.hasExpandedSize()) prefs.setExpandedSize(prefs.getSize());
                ui.markSegment(expanded[1], prefs.getExpandedSize());
                show(expanded[0], !same);
            });
        expanded[0] = ui.group(size, !prefs.isSameSizeExpanded());
        expanded[1] = ui.choice(expanded[0], "Size when expanded", SIZES,
            prefs.getExpandedSize(), prefs::setExpandedSize);

        ui.section(content, "Text and buttons");
        LinearLayout text = ui.card(content);
        ui.color(text, "Text color", prefs::getTextColor, prefs::setTextColor);
        LinearLayout[] outline = new LinearLayout[1];
        ui.toggle(text, "Text outline", "Like TV subtitles", prefs.isTextStrokeEnabled(), on -> {
            prefs.setTextStrokeEnabled(on);
            show(outline[0], on);
        });
        outline[0] = ui.group(text, prefs.isTextStrokeEnabled());
        ui.slider(outline[0], "Outline width", 1, 10, prefs.getStrokeWidth(),
            v -> v + " px", prefs::setStrokeWidth);
        ui.slider(text, "Opacity of buttons and hints", 25, 255, prefs.getUiElementsOpacity(),
            SettingsActivity::percentOf255, prefs::setUiElementsOpacity);
        ui.note(content, "This also sets the opacity of the separator dot and the paused clock.");
    }

    private void showBackground() {
        ui.section(content, "Background");
        LinearLayout background = ui.card(content);
        LinearLayout[] groups = new LinearLayout[2];
        ui.choice(background, "Color", new String[]{"One color", "Color of the activity"},
            prefs.isUseTaskColorBg() ? 1 : 0, i -> {
                prefs.setUseTaskColorBg(i == 1);
                show(groups[0], i == 0);
                show(groups[1], i == 1);
            });
        groups[0] = ui.group(background, !prefs.isUseTaskColorBg());
        ui.color(groups[0], "Background color", prefs::getBgColor, prefs::setBgColor);
        groups[1] = ui.group(background, prefs.isUseTaskColorBg());
        ui.slider(groups[1], "Brightness", -100, 100, prefs.getTaskColorBrightness(),
            SettingsActivity::signedPercent, prefs::setTaskColorBrightness);
        ui.slider(background, "Opacity", 50, 255, prefs.getOpacity(),
            SettingsActivity::percentOf255, prefs::setOpacity);

        ui.section(content, "Border");
        LinearLayout border = ui.card(content);
        LinearLayout[] details = new LinearLayout[1];
        ui.slider(border, "Width", 0, 6, prefs.getBorderWidth(),
            v -> v == 0 ? "Off" : v + " dp", v -> {
                prefs.setBorderWidth(v);
                show(details[0], v > 0);
            });
        details[0] = ui.group(border, prefs.getBorderWidth() > 0);
        ui.color(details[0], "Border color", prefs::getAccentColor, prefs::setAccentColor);
        ui.slider(details[0], "Border opacity", 10, 255, prefs.getBorderOpacity(),
            SettingsActivity::percentOf255, prefs::setBorderOpacity);
    }

    private void showBreathing() {
        ui.note(content, "While an activity runs, the background and the border slowly fade "
            + "and come back. The sliders set how they look at the weakest point.");
        LinearLayout card = ui.card(content);
        LinearLayout[] details = new LinearLayout[1];
        ui.toggle(card, "Breathing overlay", null, prefs.isOverlayPulseEnabled(), on -> {
            prefs.setOverlayPulseEnabled(on);
            show(details[0], on);
        });
        details[0] = ui.group(card, prefs.isOverlayPulseEnabled());
        ui.slider(details[0], "Transparency", -50, 50, prefs.getBreathingTransparency(),
            SettingsActivity::signedPercent, prefs::setBreathingTransparency);
        ui.slider(details[0], "Brightness", -50, 50, prefs.getBreathingBrightness(),
            SettingsActivity::signedPercent, prefs::setBreathingBrightness);
        ui.slider(details[0], "Grayscale", 0, 100, prefs.getBreathingGrayscale(),
            v -> v + "%", prefs::setBreathingGrayscale);
    }

    private void showColors() {
        LinearLayout card = ui.card(content);
        boolean isFixed = prefs.getDefaultTaskColor() != 0;
        ui.choice(card, "Color of a new activity", new String[]{"Random", "One color"},
            isFixed ? 1 : 0, i -> {
                if (isFixed == (i == 1)) return;
                prefs.setDefaultTaskColor(i == 0 ? 0 : FIRST_FIXED_COLOR);
                render(); // adds or removes the row below
            });
        if (isFixed) ui.color(card, "The color",
            prefs::getDefaultTaskColor, prefs::setDefaultTaskColor);
        ui.note(content, "To change the color of an activity you already tracked, tap the "
            + "palette next to it in the history.");
    }

    private void showClock() {
        LinearLayout card = ui.card(content);
        ui.toggle(card, "Clock in full screen",
            "Shows the time and the battery level while you watch a video or play a game",
            prefs.isImmersiveClockEnabled(), on -> {
                prefs.setImmersiveClockEnabled(on);
                ClockService.sync(this);
            });
    }

    // ---- Small helpers ----

    private static void show(LinearLayout group, boolean visible) {
        group.setVisibility(visible ? LinearLayout.VISIBLE : LinearLayout.GONE);
    }

    private static String percentOf255(int v) { return v * 100 / 255 + "%"; }

    private static String signedPercent(int v) { return (v > 0 ? "+" : "") + v + "%"; }
}
