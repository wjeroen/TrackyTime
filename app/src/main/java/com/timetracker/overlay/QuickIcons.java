package com.timetracker.overlay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The icons a quick button can show instead of letters, in the order the icon
 * picker shows them. They come from Lucide (https://lucide.dev), license in
 * assets/lucide-license.txt. A button stores the Lucide name, so a name must
 * never change here once it was released.
 */
class QuickIcons {

    private static final Map<String, Integer> ICONS = new LinkedHashMap<>();
    static {
        ICONS.put("bot", R.drawable.lucide_bot);
        ICONS.put("radio", R.drawable.lucide_radio);
        ICONS.put("inbox", R.drawable.lucide_inbox);
        ICONS.put("mail", R.drawable.lucide_mail);
        ICONS.put("message-circle", R.drawable.lucide_message_circle);
        ICONS.put("phone", R.drawable.lucide_phone);
        ICONS.put("users", R.drawable.lucide_users);
        ICONS.put("user", R.drawable.lucide_user);
        ICONS.put("megaphone", R.drawable.lucide_megaphone);
        ICONS.put("calendar", R.drawable.lucide_calendar);
        ICONS.put("check", R.drawable.lucide_check);
        ICONS.put("list-checks", R.drawable.lucide_list_checks);
        ICONS.put("clipboard-list", R.drawable.lucide_clipboard_list);
        ICONS.put("search", R.drawable.lucide_search);
        ICONS.put("pen-line", R.drawable.lucide_pen_line);
        ICONS.put("file-text", R.drawable.lucide_file_text);
        ICONS.put("book-open", R.drawable.lucide_book_open);
        ICONS.put("graduation-cap", R.drawable.lucide_graduation_cap);
        ICONS.put("brain", R.drawable.lucide_brain);
        ICONS.put("lightbulb", R.drawable.lucide_lightbulb);
        ICONS.put("code", R.drawable.lucide_code);
        ICONS.put("monitor", R.drawable.lucide_monitor);
        ICONS.put("smartphone", R.drawable.lucide_smartphone);
        ICONS.put("wrench", R.drawable.lucide_wrench);
        ICONS.put("settings", R.drawable.lucide_settings);
        ICONS.put("briefcase", R.drawable.lucide_briefcase);
        ICONS.put("wallet", R.drawable.lucide_wallet);
        ICONS.put("receipt", R.drawable.lucide_receipt);
        ICONS.put("video", R.drawable.lucide_video);
        ICONS.put("film", R.drawable.lucide_film);
        ICONS.put("camera", R.drawable.lucide_camera);
        ICONS.put("mic", R.drawable.lucide_mic);
        ICONS.put("music", R.drawable.lucide_music);
        ICONS.put("headphones", R.drawable.lucide_headphones);
        ICONS.put("image", R.drawable.lucide_image);
        ICONS.put("scissors", R.drawable.lucide_scissors);
        ICONS.put("newspaper", R.drawable.lucide_newspaper);
        ICONS.put("globe", R.drawable.lucide_globe);
        ICONS.put("earth", R.drawable.lucide_earth);
        ICONS.put("eye-off", R.drawable.lucide_eye_off);
        ICONS.put("circle-pause", R.drawable.lucide_circle_pause);
        ICONS.put("hourglass", R.drawable.lucide_hourglass);
        ICONS.put("gamepad-2", R.drawable.lucide_gamepad_2);
        ICONS.put("tv", R.drawable.lucide_tv);
        ICONS.put("popcorn", R.drawable.lucide_popcorn);
        ICONS.put("house", R.drawable.lucide_house);
        ICONS.put("bed", R.drawable.lucide_bed);
        ICONS.put("shower-head", R.drawable.lucide_shower_head);
        ICONS.put("shirt", R.drawable.lucide_shirt);
        ICONS.put("washing-machine", R.drawable.lucide_washing_machine);
        ICONS.put("utensils", R.drawable.lucide_utensils);
        ICONS.put("cooking-pot", R.drawable.lucide_cooking_pot);
        ICONS.put("coffee", R.drawable.lucide_coffee);
        ICONS.put("shopping-cart", R.drawable.lucide_shopping_cart);
        ICONS.put("heart", R.drawable.lucide_heart);
        ICONS.put("heart-pulse", R.drawable.lucide_heart_pulse);
        ICONS.put("dumbbell", R.drawable.lucide_dumbbell);
        ICONS.put("footprints", R.drawable.lucide_footprints);
        ICONS.put("bike", R.drawable.lucide_bike);
        ICONS.put("sprout", R.drawable.lucide_sprout);
        ICONS.put("cat", R.drawable.lucide_cat);
        ICONS.put("dog", R.drawable.lucide_dog);
        ICONS.put("plane", R.drawable.lucide_plane);
        ICONS.put("train-front", R.drawable.lucide_train_front);
        ICONS.put("car", R.drawable.lucide_car);
        ICONS.put("luggage", R.drawable.lucide_luggage);
        ICONS.put("map-pin", R.drawable.lucide_map_pin);
        ICONS.put("gift", R.drawable.lucide_gift);
        ICONS.put("star", R.drawable.lucide_star);
        ICONS.put("flame", R.drawable.lucide_flame);
        ICONS.put("zap", R.drawable.lucide_zap);
        ICONS.put("moon", R.drawable.lucide_moon);
        ICONS.put("sun", R.drawable.lucide_sun);
        ICONS.put("archive", R.drawable.lucide_archive);
        ICONS.put("scale", R.drawable.lucide_scale);
        ICONS.put("gavel", R.drawable.lucide_gavel);
    }

    private QuickIcons() { }

    static List<String> names() { return new ArrayList<>(ICONS.keySet()); }

    /** The drawable for a Lucide name, or 0 when this version does not have it. */
    static int drawable(String name) {
        Integer id = name == null ? null : ICONS.get(name);
        return id == null ? 0 : id;
    }
}
