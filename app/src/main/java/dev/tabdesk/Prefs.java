package dev.tabdesk;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.text.format.DateFormat;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

import dev.tabdesk.gesture.GestureEngine.Action;

/** Everything a person can choose. Defaults follow the device; nothing is fixed to one country or model. */
public final class Prefs {
    /** Language tags with a translation in res/. Empty = follow the device. */
    public static final String[] LANGS = {"", "en", "ko", "ja", "zh-CN", "es", "fr", "de", "pt-BR"};
    public static final String[] LANG_NAMES = {"", "English", "한국어", "日本語", "简体中文", "Español", "Français", "Deutsch", "Português (Brasil)"};
    public static final int[] ACCENTS = {0xff4cc3ff, 0xff5fe6c2, 0xff9b7bff, 0xffff8fb0, 0xffff9f6b, 0xffe8c95a, 0xffb9c0cc};
    public static final String[] PAPERS = {"tide", "ember", "moss", "mist", "custom"}, DOCKS = {"bottom", "left", "right"}, HIDES = {"never", "smart", "always"},
            INPUTS = {"ko", "ja", "zh", "vi"}, INPUT_NAMES = {"한국어", "日本語", "中文 (拼音)", "Tiếng Việt"};

    public final SharedPreferences p;
    private final Context c;
    public Prefs(Context c) { this.c = c; p = c.getSharedPreferences("ui", Context.MODE_PRIVATE); }

    public boolean on(String k, boolean def) { return p.getBoolean(k, def); }
    public void set(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    public String get(String k, String def) { return p.getString(k, def); }
    public void set(String k, String v) { p.edit().putString(k, v).apply(); }
    public int num(String k, int def, int count) { int v = p.getInt(k, def); return v < 0 || v >= count ? def : v; }
    public void set(String k, int v) { p.edit().putInt(k, v).apply(); }

    /** The context in the chosen language; for the activity and the service alike. */
    public static Context localized(Context base) {
        String tag = base.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("lang", "");
        if (tag.isEmpty()) return base;
        Configuration conf = new Configuration(); // only the language: everything else keeps following the device
        conf.setLocale(Locale.forLanguageTag(tag));
        return base.createConfigurationContext(conf);
    }

    /** The desktop's locale name, e.g. ko_KR. Languages without a region get their usual one. */
    public static String posix(Locale l) {
        String lang = l.getLanguage(), region = l.getCountry();
        String[] known = java.util.Map.of("ko", "KR", "ja", "JP", "zh", "CN TW HK SG", "vi", "VN", "pt", "BR PT", "de", "DE AT CH BE LU LI IT", "fr", "FR CA BE CH LU",
                "en", "US GB CA AU IN IE NZ ZA SG PH HK NG", "es", "ES MX AR CO CL PE VE EC GT CU BO DO HN PY SV NI CR PA UY PR US").getOrDefault(lang, region).split(" ");
        // A Korean tablet can well be set to another region; Debian has no such locale, and everything would be English.
        if (!java.util.Arrays.asList(known).contains(region)) region = "";
        if (region.length() != 2) region = java.util.Map.of("ko", "KR", "ja", "JP", "zh", "CN", "es", "ES", "fr", "FR", "de", "DE", "pt", "BR", "en", "US", "vi", "VN").getOrDefault(lang, "");
        return lang.length() == 2 && region.length() == 2 ? lang + "_" + region : "en_US";
    }

    public String name() { return dev.tabdesk.linux.Account.clean(p.getString("name", "")); }
    public String login() { String l = p.getString("login", ""); return dev.tabdesk.linux.Account.valid(l) ? l : dev.tabdesk.linux.Account.suggest(name()); }

    /** 0 follow the device, 1 light, 2 dark */
    public boolean light() {
        int t = num("theme", 0, 3);
        return t == 1 || t == 0 && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
    }
    public int accent() { return ACCENTS[num("accent", 0, ACCENTS.length)]; }
    /** 0 follow the device, 1 = 12 hours, 2 = 24 hours */
    public boolean clock24() { int k = num("clock", 0, 3); return k == 2 || k == 0 && DateFormat.is24HourFormat(c); }
    public String inputs() {
        String own = p.getString("inputs", null);
        if (own != null) return own;
        String l = c.getResources().getConfiguration().getLocales().get(0).getLanguage();
        return java.util.Arrays.asList(INPUTS).contains(l) ? l : "";
    }
    public String paper() { return p.contains("paper") ? PAPERS[num("paper", 0, PAPERS.length)] : light() ? "mist" : "tide"; }

    /** What the person assigned to a gesture; null = nothing. */
    public Action mapped(Action natural) {
        String v = p.getString("g_" + natural.name(), natural.name());
        try { return v.isEmpty() ? null : Action.valueOf(v); } catch (IllegalArgumentException e) { return natural; }
    }

    /** Hands the appearance to the desktop; look.sh reads it. */
    public void writeDesktop(File run) throws IOException {
        String s = "theme=" + (light() ? "light" : "dark") + "\naccent=" + String.format(Locale.ROOT, "%06x", accent() & 0xffffff) + "\npaper=" + paper()
                + "\ndock=" + DOCKS[num("dock", 0, 3)] + "\ndockhide=" + HIDES[num("dockhide", 1, 3)] + "\nbuttons=" + (on("buttonsRight", false) ? "right" : "left")
                + "\neffects=" + (on("effects", true) ? 1 : 0) + "\nclock=" + (clock24() ? 24 : 12) + "\ninputs=" + inputs() + "\n";
        String b = dev.tabdesk.linux.LinuxService.batteryState(c.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)));
        if (b != null) s += "battery=" + b.replace(" ", "\ncharging=") + "\n";
        Files.write(new File(run, "settings").toPath(), s.getBytes(StandardCharsets.UTF_8));
    }
}
