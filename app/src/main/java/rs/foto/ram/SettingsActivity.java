package rs.foto.ram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

public final class SettingsActivity extends Activity {
    private static final int PERMISSION = 1;

    private Prefs prefs;
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            }
            return in;
        });
        setContentView(scroll);
        build();
    }

    // ---- izgled ----

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void build() {
        page.removeAllViews();
        page.setPadding(dp(20), dp(12), dp(20), dp(28));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(t("Podešavanja"), 26, 0xFFFFFFFF);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button done = new Button(this);
        done.setText(t("Prikaži slike"));
        done.setAllCaps(false);
        done.setTextColor(0xFF1B1B1B);
        done.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        done.setOnClickListener(v -> finish());
        top.addView(done);
        page.addView(top);

        section("Koje slike se prikazuju");
        folderRows();

        section("Redosled");
        choices(new String[]{"Nasumično", "Od starijih ka novijim", "Od novijih ka starijim", "Najmanje puta prikazane"},
                new int[]{Playlist.RANDOM, Playlist.OLDEST, Playlist.NEWEST, Playlist.LEAST_SHOWN}, prefs.order(), v -> prefs.set("order", v));

        section("Način prikaza");
        choices(new String[]{"Pretapanje, cela slika sa zamućenom pozadinom", "Polaroid koji pada na sto, crna pozadina"},
                new int[]{Prefs.FADE, Prefs.POLAROID}, prefs.style(), v -> prefs.set("style", v));

        section("Trajanje slike");
        choices(new String[]{"10 sekundi", "20 sekundi", "30 sekundi"}, new int[]{10, 20, 30}, prefs.seconds(), v -> prefs.set("seconds", v));

        section("Pismo");
        choices(new String[]{"Latinica", "Ćirilica"}, new int[]{0, 1}, prefs.cyrillic() ? 1 : 0, v -> {
            prefs.set("script", v);
            build();
        });

        TextView help = text(t("Tokom prikaza: dodir otvara podešavanja, prevlačenje ulevo prikazuje sledeću sliku, a udesno prethodnu."), 14, 0xFF9AA0AA);
        help.setPadding(0, dp(24), 0, 0);
        page.addView(help);
    }

    /** Tekst aplikacije u izabranom pismu. Nazivi foldera ne prolaze kroz ovo. */
    private String t(String latin) {
        return Script.of(prefs.cyrillic(), latin);
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private void section(String s) {
        TextView t = text(t(s), 15, getColor(R.color.accent));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(26), 0, dp(8));
        page.addView(t);
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(dp(60));
        l.setPadding(dp(16), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF20242B);
        bg.setCornerRadius(dp(12));
        l.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, null));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(6);
        page.addView(l, p);
        return l;
    }

    private void labels(LinearLayout row, String title, String detail) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(text(title, 17, 0xFFFFFFFF));
        if (detail != null) l.addView(text(detail, 14, 0xFF9AA0AA));
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    private void choices(String[] names, int[] values, int selected, IntConsumer save) {
        List<RadioButton> all = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            LinearLayout row = row();
            row.setMinimumHeight(dp(52));
            labels(row, t(names[i]), null);
            RadioButton r = new RadioButton(this);
            r.setChecked(values[i] == selected);
            r.setClickable(false);
            r.setFocusable(false);
            row.addView(r);
            all.add(r);
            int value = values[i];
            row.setContentDescription(t(names[i]));
            row.setOnClickListener(v -> {
                for (RadioButton x : all) x.setChecked(x == r);
                save.accept(value);
            });
        }
    }

    // ---- folderi ----

    private void folderRows() {
        boolean access = Sources.canReadGallery(this);
        if (!access) {
            LinearLayout row = row();
            labels(row, t("Potrebna je dozvola za slike"), t("Dodirni da je daš"));
            row.setOnClickListener(v -> requestPermissions(Sources.galleryPermissions(), PERMISSION));
        }
        boolean camera = prefs.onlyCamera();
        LinearLayout first = row();
        labels(first, t("Kamera"), t("Podrazumevano: samo slike iz foldera kamere"));
        radio(first, camera);
        first.setOnClickListener(v -> {
            prefs.setFolders(new HashSet<>());
            build();
        });
        LinearLayout second = row();
        String detail = t("Dodirni da izabereš");
        if (!camera && access) {
            Set<String> chosen = prefs.folders();
            List<String> names = new ArrayList<>();
            if (chosen.contains(Prefs.CAMERA)) names.add(t("Kamera"));
            for (Sources.Folder f : Sources.otherFolders(this)) if (chosen.contains(f.id)) names.add(f.name);
            if (!names.isEmpty()) detail = String.join(", ", names);
        }
        labels(second, t("Izabrani folderi"), detail);
        radio(second, !camera);
        second.setOnClickListener(v -> {
            if (access) chooseFolders();
            else requestPermissions(Sources.galleryPermissions(), PERMISSION);
        });
    }

    private void radio(LinearLayout row, boolean on) {
        RadioButton r = new RadioButton(this);
        r.setChecked(on);
        r.setClickable(false);
        r.setFocusable(false);
        row.addView(r);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (!Sources.canReadGallery(this) && !shouldShowRequestPermissionRationale(Sources.galleryPermissions()[0])) {
            // Android više ne prikazuje pitanje; dozvola se daje u podešavanjima aplikacije
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
        build();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        build();
    }

    private void chooseFolders() {
        List<Sources.Folder> folders = Sources.otherFolders(this);
        String[] ids = new String[folders.size() + 1];
        CharSequence[] names = new CharSequence[ids.length];
        ids[0] = Prefs.CAMERA;
        names[0] = t("Kamera");
        for (int i = 0; i < folders.size(); i++) {
            Sources.Folder f = folders.get(i);
            ids[i + 1] = f.id;
            SpannableString s = new SpannableString(f.name + " (" + f.count + ")\n" + f.path);
            int line = s.length() - f.path.length();
            s.setSpan(new RelativeSizeSpan(0.75f), line, s.length(), 0);
            s.setSpan(new ForegroundColorSpan(0xFF9AA0AA), line, s.length(), 0);
            names[i + 1] = s;
        }
        Set<String> chosen = prefs.folders();
        boolean[] on = new boolean[ids.length];
        for (int i = 0; i < ids.length; i++) on[i] = chosen.contains(ids[i]);
        new AlertDialog.Builder(this).setTitle(t("Izaberi foldere"))
                .setMultiChoiceItems(names, on, (d, i, checked) -> on[i] = checked)
                .setPositiveButton(t("Sačuvaj"), (d, w) -> {
                    Set<String> result = new HashSet<>();
                    for (int i = 0; i < ids.length; i++) if (on[i]) result.add(ids[i]);
                    prefs.setFolders(result);
                    build();
                })
                .setNegativeButton(t("Odustani"), null).show();
    }
}
