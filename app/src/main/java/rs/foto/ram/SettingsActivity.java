package rs.foto.ram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ext.SdkExtensions;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

public final class SettingsActivity extends Activity {
    private static final int PICK = 100, PERMISSION = 1;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Prefs prefs;
    private LinearLayout page;
    private String picking;
    private volatile boolean cancelled;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        if (b != null) picking = b.getString("picking");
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

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("picking", picking);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelled = true;
        worker.shutdown();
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
        TextView title = text("Podešavanja", 26, 0xFFFFFFFF);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button done = new Button(this);
        done.setText("Prikaži slike");
        done.setAllCaps(false);
        done.setTextColor(0xFF1B1B1B);
        done.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        done.setOnClickListener(v -> finish());
        top.addView(done);
        page.addView(top);

        section("Izvori slika");
        galleryRow();
        pickRow(Sources.PHOTOS, "Google Photos", "com.google.android.apps.photos");
        pickRow(Sources.DRIVE, "Google Drive", "com.google.android.apps.docs");
        pickRow(Sources.DROPBOX, "Dropbox", "com.dropbox.android");
        pickRow(Sources.ONEDRIVE, "OneDrive", "com.microsoft.skydrive");
        smbRows();

        section("Redosled");
        choices(new String[]{"Nasumično", "Od starijih ka novijim", "Od novijih ka starijim", "Najmanje puta prikazane"},
                new int[]{Playlist.RANDOM, Playlist.OLDEST, Playlist.NEWEST, Playlist.LEAST_SHOWN}, prefs.order(), v -> prefs.set("order", v));

        section("Način prikaza");
        choices(new String[]{"Fade, cela slika sa zamućenom pozadinom", "Polaroid koji pada na sto, crna pozadina"},
                new int[]{Prefs.FADE, Prefs.POLAROID}, prefs.style(), v -> prefs.set("style", v));

        section("Trajanje slike");
        choices(new String[]{"10 sekundi", "20 sekundi", "30 sekundi"}, new int[]{10, 20, 30}, prefs.seconds(), v -> prefs.set("seconds", v));

        TextView help = text("Tokom prikaza: dodir otvara podešavanja, prevlačenje ulevo prikazuje sledeću sliku, a udesno prethodnu.", 14, 0xFF9AA0AA);
        help.setPadding(0, dp(24), 0, 0);
        page.addView(help);
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private void section(String s) {
        TextView t = text(s, 15, getColor(R.color.accent));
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

    private void toggle(LinearLayout row, String source, String name) {
        Switch s = new Switch(this);
        s.setChecked(prefs.enabled(source));
        s.setContentDescription(name);
        s.setPadding(dp(12), dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((v, on) -> prefs.setEnabled(source, on));
        row.addView(s);
    }

    private void choices(String[] names, int[] values, int selected, IntConsumer save) {
        List<RadioButton> all = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            LinearLayout row = row();
            row.setMinimumHeight(dp(52));
            labels(row, names[i], null);
            RadioButton r = new RadioButton(this);
            r.setChecked(values[i] == selected);
            r.setClickable(false);
            r.setFocusable(false);
            row.addView(r);
            all.add(r);
            int value = values[i];
            row.setContentDescription(names[i]);
            row.setOnClickListener(v -> {
                for (RadioButton x : all) x.setChecked(x == r);
                save.accept(value);
            });
        }
    }

    // ---- galerija ----

    private void galleryRow() {
        LinearLayout row = row();
        String detail;
        if (!Sources.canReadGallery(this)) {
            detail = "Potrebna je dozvola za slike. Dodirni da je daš.";
        } else {
            Set<String> a = prefs.albums();
            if (a.contains(Prefs.ALL)) {
                detail = "Sve slike";
            } else {
                List<String> names = new ArrayList<>();
                if (a.contains(Prefs.CAMERA)) names.add("Kamera");
                for (Sources.Album x : Sources.albums(this)) if (a.contains(x.id)) names.add(x.name);
                detail = names.isEmpty() ? "Nijedan album nije izabran" : String.join(", ", names);
            }
        }
        labels(row, "Galerija uređaja", detail);
        toggle(row, Sources.GALLERY, "Galerija uređaja");
        row.setOnClickListener(v -> {
            if (Sources.canReadGallery(this)) chooseAlbums();
            else requestPermissions(Sources.galleryPermissions(), PERMISSION);
        });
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

    private void chooseAlbums() {
        List<Sources.Album> albums = Sources.albums(this);
        String[] ids = new String[albums.size() + 2], names = new String[ids.length];
        ids[0] = Prefs.CAMERA;
        names[0] = "Kamera (podrazumevano)";
        ids[1] = Prefs.ALL;
        names[1] = "Sve slike";
        for (int i = 0; i < albums.size(); i++) {
            ids[i + 2] = albums.get(i).id;
            names[i + 2] = albums.get(i).name + " (" + albums.get(i).count + ")";
        }
        Set<String> chosen = prefs.albums();
        boolean[] on = new boolean[ids.length];
        for (int i = 0; i < ids.length; i++) on[i] = chosen.contains(ids[i]);
        new AlertDialog.Builder(this).setTitle("Koje slike da prikazujem?")
                .setMultiChoiceItems(names, on, (d, i, checked) -> {
                    if (checked) chosen.add(ids[i]);
                    else chosen.remove(ids[i]);
                })
                .setPositiveButton("Sačuvaj", (d, w) -> {
                    prefs.setAlbums(chosen);
                    build();
                })
                .setNegativeButton("Odustani", null).show();
    }

    // ---- Google Photos, Drive, Dropbox, OneDrive ----

    private void pickRow(String source, String name, String app) {
        int n = Store.get(this).picks(source).size();
        LinearLayout row = row();
        labels(row, name, n == 0 ? "Dodirni da izabereš slike" : "Broj izabranih slika: " + n);
        toggle(row, source, name);
        row.setOnClickListener(v -> {
            if (n == 0) {
                pick(source, name, app);
                return;
            }
            new AlertDialog.Builder(this).setTitle(name)
                    .setItems(new String[]{"Dodaj još slika", "Ukloni sve izabrane"}, (d, i) -> {
                        if (i == 0) {
                            pick(source, name, app);
                        } else {
                            new AlertDialog.Builder(this).setMessage("Ukloniti sve slike dodate iz izvora " + name + "? Originali ostaju netaknuti.")
                                    .setPositiveButton("Ukloni", (d2, w) -> {
                                        Sources.removePicks(this, source);
                                        build();
                                    })
                                    .setNegativeButton("Odustani", null).show();
                        }
                    }).show();
        });
    }

    private boolean installed(String app) {
        try {
            getPackageManager().getPackageInfo(app, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void pick(String source, String name, String app) {
        if (!installed(app)) {
            new AlertDialog.Builder(this).setTitle(name)
                    .setMessage("Aplikacija " + name + " nije na ovom uređaju. Instaliraj je i prijavi se, pa ponovo dodirni ovaj izvor.")
                    .setPositiveButton("Otvori Play prodavnicu", (d, w) -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + app)));
                        } catch (ActivityNotFoundException e) {
                            toast("Prodavnica nije dostupna");
                        }
                    })
                    .setNegativeButton("Zatvori", null).show();
            return;
        }
        picking = source;
        Intent i;
        if (source.equals(Sources.PHOTOS)) {
            i = photosIntent(app);
        } else {
            i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            toast("U meniju sa strane izaberi " + name + ", pa označi slike");
        }
        try {
            startActivityForResult(i, PICK);
        } catch (ActivityNotFoundException e) {
            toast("Na ovom uređaju nema programa za izbor slika");
        }
    }

    private Intent photosIntent(String app) {
        // Google Photos sam nudi izbor više slika; ako to ne podržava, tu je sistemski izbor
        Intent direct = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true).setPackage(app);
        boolean system = Build.VERSION.SDK_INT >= 33
                || Build.VERSION.SDK_INT >= 30 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2;
        if (!system) return direct;
        Intent i = new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit());
        try {
            // noviji Android: zatraži i mesto slikanja
            i.putExtra((String) MediaStore.class.getField("EXTRA_REQUEST_LOCATION_METADATA_ACCESS").get(null), true);
        } catch (ReflectiveOperationException olderAndroid) {
            // mesto slikanja se tada ne dobija
        }
        return i;
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code != PICK || result != RESULT_OK || data == null || picking == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        if (!uris.isEmpty()) importAll(picking, uris);
    }

    private void importAll(String source, List<Uri> uris) {
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(uris.size());
        bar.setPadding(dp(24), dp(20), dp(24), dp(8));
        cancelled = false;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Preuzimam slike").setView(bar).setCancelable(false)
                .setNegativeButton("Prekini", (d, w) -> cancelled = true).show();
        worker.execute(() -> {
            int ok = 0, tried = 0;
            for (Uri u : uris) {
                if (cancelled) break;
                tried++;
                if (Sources.importPick(getApplicationContext(), source, u)) ok++;
                int n = tried;
                runOnUiThread(() -> bar.setProgress(n));
            }
            int good = ok, bad = tried - ok;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                dialog.dismiss();
                prefs.setEnabled(source, true);
                toast(bad == 0 ? "Dodato slika: " + good : "Dodato slika: " + good + ", nije uspelo: " + bad);
                build();
            });
        });
    }

    // ---- mrežni folderi ----

    private void smbRows() {
        LinearLayout head = row();
        labels(head, "Mrežni folderi (SMB)", "Dodirni da dodaš folder sa računara ili NAS-a");
        toggle(head, Sources.SMB, "Mrežni folderi");
        head.setOnClickListener(v -> editSmb(new Smb.Folder()));
        for (Smb.Folder f : Store.get(this).smbFolders()) {
            LinearLayout row = row();
            ((LinearLayout.LayoutParams) row.getLayoutParams()).leftMargin = dp(20);
            labels(row, f.title(), f.user.isEmpty() ? "Bez prijave" : "Korisnik: " + f.user);
            row.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(f.title())
                    .setItems(new String[]{"Izmeni", "Ukloni iz aplikacije"}, (d, i) -> {
                        if (i == 0) {
                            editSmb(f);
                        } else {
                            Store.get(this).removeSmb(f.id);
                            build();
                        }
                    }).show());
        }
    }

    private EditText field(LinearLayout form, String label, String hint, String value, int type) {
        TextView t = text(label, 14, 0xFF9AA0AA);
        t.setPadding(dp(4), dp(10), 0, 0);
        form.addView(t);
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine();
        e.setInputType(type);
        form.addView(e);
        return e;
    }

    private void editSmb(Smb.Folder f) {
        int plain = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(4), dp(20), 0);
        EditText host = field(form, "Računar ili NAS", "npr. 192.168.1.10", f.host, plain | InputType.TYPE_TEXT_VARIATION_URI);
        EditText share = field(form, "Deljeni folder", "npr. Slike ili Slike\\Leto", f.path.isEmpty() ? f.share : f.share + "\\" + f.path, plain);
        EditText user = field(form, "Korisničko ime", "prazno ako nema prijave", f.user, plain);
        EditText pass = field(form, "Lozinka", "", f.password, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView status = text("", 14, getColor(R.color.accent));
        status.setPadding(dp(4), dp(10), dp(4), 0);
        form.addView(status);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Mrežni folder").setView(scroll)
                .setPositiveButton("Proveri i sačuvaj", null).setNegativeButton("Odustani", null).create();
        d.show();
        Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v -> {
            Smb.Folder n = parse(host.getText().toString(), share.getText().toString());
            if (n == null) {
                status.setText("Upiši računar i naziv deljenog foldera.");
                return;
            }
            n.id = f.id;
            n.user = user.getText().toString().trim();
            n.password = pass.getText().toString();
            ok.setEnabled(false);
            status.setText("Povezujem se…");
            worker.execute(() -> {
                String error = null;
                int count = 0;
                try (Smb smb = new Smb(n)) {
                    count = smb.list(n.path).size();
                    Store.get(getApplicationContext()).saveSmb(n);
                } catch (IOException | RuntimeException e) {
                    error = Sources.explain(e);
                }
                String err = error;
                int found = count;
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    ok.setEnabled(true);
                    if (err != null) {
                        status.setText("Nije uspelo: " + err + ".");
                        return;
                    }
                    d.dismiss();
                    prefs.setEnabled(Sources.SMB, true);
                    toast("Povezano. Pronađeno slika: " + found);
                    build();
                });
            });
        });
    }

    /** Prihvata i celu putanju nalepljenu iz Windows-a, npr. \\server\Slike\Leto. */
    static Smb.Folder parse(String host, String path) {
        String h = host.trim().replace('/', '\\').replaceFirst("(?i)^smb:", "");
        String p = path.trim().replace('/', '\\').replaceFirst("(?i)^smb:", "");
        if (p.startsWith("\\\\")) {
            h = p;
            p = "";
        }
        String all = (h + "\\" + p).replaceAll("\\\\+", "\\\\").replaceAll("^\\\\|\\\\$", "");
        String[] parts = all.split("\\\\", 3);
        if (parts.length < 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null;
        Smb.Folder f = new Smb.Folder();
        f.host = parts[0];
        f.share = parts[1];
        f.path = parts.length > 2 ? parts[2] : "";
        return f;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
