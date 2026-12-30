package dev.tabdesk;

import android.app.AlertDialog;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import dev.tabdesk.ui.KeyStrip;
import dev.tabdesk.ui.SettingsView;
import dev.tabdesk.ui.SetupView;
import dev.tabdesk.ui.Ui;

/** The settings pages about typing: modifier keys, repeat, shortcuts, short forms and the key row. */
final class KeyboardPages {
    private final MainActivity a;
    private final Prefs set;
    private final SettingsView v;
    KeyboardPages(MainActivity a, Prefs set, SettingsView v) { this.a = a; this.set = set; this.v = v; }
    private String s(int id) { return a.getString(id); }

    /** Reads what the person chose into the desktop view. */
    static void apply(Prefs set, DesktopView d) {
        for (Keys.Mod m : Keys.Mod.values()) d.keys.set(m, Keys.Role.values()[set.num("mod_" + m.name(), 0, Keys.Role.values().length)]);
        // Defaults first: a shortcut the person moved then wins over the command it was taken from.
        for (Keys.Cmd c : Keys.Cmd.values()) if (!set.p.contains("k_" + c.name())) d.keys.set(c, c.chord);
        for (Keys.Cmd c : Keys.Cmd.values()) if (set.p.contains("k_" + c.name())) d.keys.set(c, set.p.getInt("k_" + c.name(), 0));
        d.repeatDelay = DELAYS[set.num("keydelay", 1, DELAYS.length)];
        d.repeatEvery = 1000 / RATES[set.num("keyrate", 1, RATES.length)];
        d.snippets.load(set.get("snippets", ""));
    }

    /** Two ways to a working command key: Android's switch for it, or another key that Android leaves alone. */
    void commandHelp() {
        if (!CommandKey.POSSIBLE) {
            new AlertDialog.Builder(a).setTitle(R.string.s_command_keys).setMessage(s(R.string.s_command_only_caps)).setPositiveButton(R.string.s_command_caps, (d, i) -> useCaps()).setNegativeButton(R.string.t_later, null).show();
            return;
        }
        if (CommandKey.on) { a.open(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); return; }
        String more = android.os.Build.VERSION.SDK_INT >= 33 ? "\n\n" + s(R.string.s_command_blocked) : "";
        new AlertDialog.Builder(a).setTitle(R.string.s_command_keys).setMessage(s(R.string.s_command_help) + "\n\n" + s(R.string.s_command_about) + more)
                .setPositiveButton(R.string.s_command_open, (d, i) -> a.open(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNeutralButton(R.string.s_command_caps, (d, i) -> useCaps())
                .setNegativeButton(R.string.t_later, null).show();
    }

    private void useCaps() { set.set("mod_CAPS", Keys.Role.META.ordinal()); a.applyPrefs(); a.toast(s(R.string.s_command_caps_done)); a.refillSettings(); }

    static final int[] DELAYS = {250, 400, 600, 900}, RATES = {15, 30, 50};
    void main() {
        a.settingsPage = 3;
        v.begin(s(R.string.t_keyboard), a::fillSettings);
        v.section(s(R.string.s_command_keys));
        v.with(R.drawable.i_keyboard).value(s(R.string.s_command_keys), s(R.string.s_command_why), s(CommandKey.works(set) ? R.string.s_on : R.string.s_off), this::commandHelp);
        v.section(s(R.string.s_mod_keys));
        String[] roles = {s(R.string.s_unchanged), s(R.string.s_command) + " ⌘", "Ctrl", "Alt", "Esc", s(R.string.s_switch_input), s(R.string.t_nothing)}, names = {"Caps Lock", "Ctrl", "Alt", "⌘ (Windows, Cmd)"};
        for (Keys.Mod m : Keys.Mod.values()) v.choice(names[m.ordinal()], m == Keys.Mod.CAPS ? s(R.string.s_mod_why) : null, roles, set.num("mod_" + m.name(), 0, roles.length), i -> { set.set("mod_" + m.name(), i); a.applyPrefs(); });
        v.section(s(R.string.s_repeat));
        v.choice(s(R.string.s_repeat_delay), null, new String[]{s(R.string.s_short), s(R.string.s_normal), s(R.string.s_long), s(R.string.s_longest)}, set.num("keydelay", 1, 4), i -> { set.set("keydelay", i); a.applyPrefs(); });
        v.choice(s(R.string.s_repeat_rate), null, new String[]{s(R.string.s_slow), s(R.string.s_normal), s(R.string.s_fast)}, set.num("keyrate", 1, 3), i -> { set.set("keyrate", i); a.applyPrefs(); });
        v.section(s(R.string.s_typing_help));
        v.with(R.drawable.i_keyboard).action(s(R.string.s_shortcuts), s(R.string.s_shortcuts_why), this::shortcuts);
        v.with(R.drawable.i_text).action(s(R.string.s_snippets), s(R.string.s_snippets_why), this::snippets);
        v.with(R.drawable.i_buttons).action(s(R.string.s_strip), s(R.string.s_strip_why), this::strip);
        v.with(R.drawable.i_globe).action(s(R.string.t_input_languages), a.inputNames() + "\n" + s(R.string.s_switch_input) + ": Shift Space", a::chooseInputs);
    }

    void shortcuts() {
        a.settingsPage = 2;
        v.begin(s(R.string.s_shortcuts), this::main);
        int[] titles = {R.string.s_find_open, R.string.t_windows, R.string.s_desktops, R.string.s_editing, R.string.s_tools};
        Keys.Cmd[] from = {Keys.Cmd.SEARCH, Keys.Cmd.SWITCHER, Keys.Cmd.SPACE_NEXT, Keys.Cmd.COPY, Keys.Cmd.CLIPS};
        Keys k = keys();
        for (Keys.Cmd c : Keys.Cmd.values()) {
            for (int i = 0; i < from.length; i++) if (from[i] == c) v.section(s(titles[i]));
            String now = Keys.label(k.chordOf(c));
            v.value(a.cmdName(c), null, now.isEmpty() ? s(R.string.t_nothing) : now, () -> record(c));
        }
        v.section(s(R.string.t_manage));
        v.action(s(R.string.t_restore_defaults), null, () -> {
            android.content.SharedPreferences.Editor e = set.p.edit();
            for (Keys.Cmd c : Keys.Cmd.values()) e.remove("k_" + c.name());
            e.apply();
            a.applyPrefs();
            shortcuts();
        });
    }
    private Keys keys() { return a.desktop.keys; }

    /** Waits for the new shortcut to be pressed. */
    private void record(Keys.Cmd c) {
        TextView t = Ui.bold(a, Keys.label(keys().chordOf(c)), 26);
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(0, Ui.dp(a, 24), 0, Ui.dp(a, 12));
        t.setFocusableInTouchMode(true);
        AlertDialog d = new AlertDialog.Builder(a).setTitle(a.cmdName(c)).setMessage(s(R.string.s_press_shortcut)).setView(t)
                .setNeutralButton(R.string.s_default, (x, i) -> { set.p.edit().remove("k_" + c.name()).apply(); a.applyPrefs(); shortcuts(); })
                .setPositiveButton(R.string.t_nothing, (x, i) -> store(c, 0)).setNegativeButton(R.string.t_cancel, null).create();
        Keys k = keys();
        k.release();
        d.setOnKeyListener((x, code, e) -> {
            if (e.getRepeatCount() == 0) k.track(code, e.getAction() == KeyEvent.ACTION_DOWN);
            if (code == KeyEvent.KEYCODE_BACK || e.getAction() != KeyEvent.ACTION_DOWN) return code != KeyEvent.KEYCODE_BACK;
            int key = k.map(code), mods = k.mods(e.isMetaPressed(), e.isCtrlPressed(), e.isAltPressed(), e.isShiftPressed()), chord = Keys.chord(mods, key);
            if (mods == 0 && !Keys.usable(chord)) return false; // Tab, Enter and Esc still work the buttons
            if (Keys.usable(chord)) { d.dismiss(); store(c, chord); }
            else t.setText(Keys.label(mods << 16 | KeyEvent.KEYCODE_SPACE).replace("Space", "…"));
            return true;
        });
        d.setOnDismissListener(x -> k.release());
        d.show();
        t.requestFocus();
    }
    private void store(Keys.Cmd c, int chord) {
        Keys.Cmd loser = keys().set(c, chord);
        android.content.SharedPreferences.Editor e = set.p.edit().putInt("k_" + c.name(), chord);
        if (loser != null) { e.putInt("k_" + loser.name(), 0); a.toast(a.getString(R.string.s_shortcut_taken, a.cmdName(loser))); }
        e.apply();
        shortcuts();
    }

    void snippets() {
        a.settingsPage = 4;
        v.begin(s(R.string.s_snippets), this::main);
        v.section(s(R.string.s_snippets_how));
        for (String k : new ArrayList<>(a.desktop.snippets.all().keySet())) v.action(k, a.desktop.snippets.all().get(k), () -> edit(k));
        v.with(R.drawable.i_add).action(s(R.string.s_add), null, () -> edit(null));
    }
    private void edit(String old) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 24), Ui.dp(a, 8), Ui.dp(a, 24), 0);
        String[] t = {old == null ? "" : old, old == null ? "" : a.desktop.snippets.all().get(old)};
        box.addView(Ui.text(a, s(R.string.s_short_form), 14, Ui.SOFT));
        box.addView(SetupView.edit(a, t[0], ";mail", x -> t[0] = x.trim()), new LinearLayout.LayoutParams(-1, Ui.dp(a, 50)));
        TextView l = Ui.text(a, s(R.string.s_full_text), 14, Ui.SOFT);
        l.setPadding(0, Ui.dp(a, 14), 0, 0);
        box.addView(l);
        EditText full = SetupView.edit(a, t[1], "", x -> t[1] = x);
        full.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        full.setSingleLine(false);
        full.setMaxLines(5);
        box.addView(full, new LinearLayout.LayoutParams(-1, -2));
        TextView rule = Ui.text(a, s(R.string.s_short_rule), 13, Ui.SOFT);
        rule.setPadding(0, Ui.dp(a, 8), 0, 0);
        box.addView(rule);
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(R.string.s_snippets).setView(box).setPositiveButton(R.string.t_ok, null).setNegativeButton(R.string.t_cancel, null);
        if (old != null) b.setNeutralButton(R.string.s_delete, (d, i) -> { a.desktop.snippets.all().remove(old); saved(); });
        AlertDialog d = b.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener((View x) -> {
            if (!Snippets.valid(t[0]) || t[1].isEmpty()) { rule.setTextColor(0xffe5484d); return; }
            if (old != null) a.desktop.snippets.all().remove(old);
            a.desktop.snippets.all().put(t[0], t[1]);
            d.dismiss();
            saved();
        });
    }
    private void saved() { set.set("snippets", a.desktop.snippets.save()); snippets(); }

    private void strip() {
        List<String> now = new ArrayList<>(Arrays.asList(set.get("strip", KeyStrip.DEFAULT).split(" ")));
        String[] all = KeyStrip.KEYS.keySet().toArray(new String[0]);
        boolean[] on = new boolean[all.length];
        for (int i = 0; i < all.length; i++) on[i] = now.contains(all[i]);
        new AlertDialog.Builder(a).setTitle(R.string.s_strip).setMultiChoiceItems(all, on, (d, i, x) -> on[i] = x)
                .setPositiveButton(R.string.t_ok, (d, x) -> {
                    List<String> out = new ArrayList<>();
                    for (int i = 0; i < all.length; i++) if (on[i]) out.add(all[i]);
                    set.set("strip", String.join(" ", out));
                    a.applyPrefs();
                }).setNeutralButton(R.string.s_default, (d, x) -> { set.p.edit().remove("strip").apply(); a.applyPrefs(); }).setNegativeButton(R.string.t_cancel, null).show();
    }
}
