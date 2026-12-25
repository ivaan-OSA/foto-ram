package rs.foto.ram;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.location.Address;
import android.net.Uri;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.exifinterface.media.ExifInterface;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w960dp-h600dp-land-xhdpi")
public class ScreensTest {
    private Activity app;
    private final File out = new File("build/snimci");

    @Before
    public void setUp() {
        app = Robolectric.buildActivity(Activity.class).get();
        out.mkdirs();
    }

    /** Prizor sa crvenim ivicama: ako bi se slika sekla, neka ivica bi nestala. */
    private static Bitmap photo(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF2E6FA8, 0xFFF3B27A, 0xFF35604A, 0xFF1D3A2C}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(0xFFFFF1C9);
        c.drawCircle(w * .7f, h * .3f, Math.min(w, h) * .09f, p);
        p.setColor(Color.RED);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(w, h) * .02f);
        c.drawRect(0, 0, w, h, p);
        return b;
    }

    private static Slide slide(int w, int h, String time, String place, float angle, float rx, float ry) {
        Bitmap b = photo(w, h);
        return new Slide(new Item("t", "", 0, 0), b, Images.blur(b), time, new Place(place, Script.toCyrillic(place)), angle, rx, ry);
    }

    private Bitmap render(View v, int w, int h, String name) throws Exception {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return b;
    }

    private static boolean red(int c) {
        return Color.red(c) > 200 && Color.green(c) < 70 && Color.blue(c) < 70;
    }

    @Test
    public void fadeShowsWholePhoto() throws Exception {
        SlideView v = new SlideView(app);
        v.show(slide(900, 1600, "14. avgust 2024. 18:32", "Vrnjačka Banja, Srbija", 3, 0, 0));
        v.setProgress(1);
        Bitmap b = render(v, 1920, 1200, "fade-uspravna");
        int half = Math.round(1200 * 900 / 1600f / 2);
        assertTrue(red(b.getPixel(960 - half + 5, 900)) && red(b.getPixel(960 + half - 5, 900)));
        assertTrue(red(b.getPixel(960, 4)) && red(b.getPixel(960, 1195)));
        assertNotEquals(Color.BLACK, b.getPixel(100, 1000)); // zamućena pozadina, ne crno
        v.setCyrillic(true);
        v.show(slide(320, 200, "3. maj 2019. 09:05", "Ćuprija, Srbija", 3, 0, 0));
        v.setProgress(1);
        b = render(v, 1200, 1920, "fade-mala-polozena");
        assertTrue(red(b.getPixel(4, 960)) && red(b.getPixel(1195, 960))); // mala slika je povećana
    }

    @Test
    public void polaroidShowsWholePhotoOnBlack() throws Exception {
        SlideView v = new SlideView(app);
        v.setStyle(Prefs.POLAROID);
        v.show(slide(1600, 1200, "14. avgust 2024. 18:32", "Vrnjačka Banja, Srbija", -4, .6f, .2f));
        v.setProgress(1);
        Bitmap b = render(v, 1920, 1200, "polaroid-polozena");
        for (int x = 0; x < 1920; x++) assertEquals(Color.BLACK, b.getPixel(x, 0));
        v.show(slide(900, 1600, "3. maj 2019. 09:05", "Ljubovija, Srbija", 5, -.8f, .1f));
        v.setCyrillic(true);
        v.setProgress(.35f);
        render(v, 1920, 1200, "polaroid-pad");
        v.setProgress(1);
        b = render(v, 1920, 1200, "polaroid-uspravna");
        for (int y = 0; y < 1200; y++) assertEquals(Color.BLACK, b.getPixel(0, y));
    }

    private void idleUntil(java.util.function.BooleanSupplier done) throws Exception {
        for (int i = 0; i < 400 && !done.getAsBoolean(); i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(20);
        }
        assertTrue(done.getAsBoolean());
    }

    private static void swipe(View v, float dx) {
        long t = SystemClock.uptimeMillis();
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 900, 500, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_MOVE, 900 + dx / 2, 500, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 100, MotionEvent.ACTION_UP, 900 + dx, 500, 0));
    }

    /** Ceo tok: uvezene slike, prikaz, automatska promena, prevlačenje, dodir. */
    @Test
    public void slideshowRuns() throws Exception {
        Store store = Store.get(app);
        Gallery g = gallery();
        for (int i = 0; i < 3; i++) g.add(i + 1, "cam", "Camera", "DCIM/Camera/", photoFile("s" + i, "202" + i + ":08:14 18:32:00"));
        // pokvarena slika se preskače, a slika iz drugog foldera se ne prikazuje
        File bad = new File(app.getFilesDir(), "bad.jpg");
        try (FileOutputStream o = new FileOutputStream(bad)) { o.write(1); }
        g.add(4, "cam", "Camera", "DCIM/Camera/", bad);
        store.saveInfo("g:4", Images.parseTime("2020:12:01 10:00:00"), Double.NaN, Double.NaN);
        g.add(5, "viber", "Viber", "Pictures/Viber/", photoFile("v", "2019:01:01 10:00:00"));
        Sources.indexTimes(app, Sources.scan(app));
        new Prefs(app).set("order", Playlist.OLDEST);

        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        View v = ((android.view.ViewGroup) c.get().findViewById(android.R.id.content)).getChildAt(0);
        idleUntil(() -> "14. avgust 2020. 18:32".contentEquals(v.getContentDescription()));
        Thread.sleep(700);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(9, TimeUnit.SECONDS);
        assertEquals("14. avgust 2020. 18:32", v.getContentDescription().toString());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS);
        idleUntil(() -> "14. avgust 2021. 18:32".contentEquals(v.getContentDescription()));
        swipe(v, -400);
        idleUntil(() -> "14. avgust 2022. 18:32".contentEquals(v.getContentDescription()));
        swipe(v, 400);
        idleUntil(() -> "14. avgust 2021. 18:32".contentEquals(v.getContentDescription()));
        idleUntil(() -> store.meta("g:2").shown == 2);
        swipe(v, 2);
        Intent i = Shadows.shadowOf(c.get()).getNextStartedActivity();
        assertNotNull(i);
        assertEquals(SettingsActivity.class.getName(), i.getComponent().getClassName());
        c.pause().stop().destroy();
    }

    @Test
    public void scripts() {
        assertEquals("Подешавања Љубовија Ниш Џеп Ђурђевац Њиве", Script.toCyrillic("Podešavanja Ljubovija Niš Džep Đurđevac Njive"));
        assertEquals("Ljubovija, LJUBAV, Džep, Srbija", Script.toLatin("Љубовија, ЉУБАВ, Џеп, Србија"));
        assertEquals("14. август 2024. 18:32", Script.toCyrillic("14. avgust 2024. 18:32"));
        assertEquals("New York", Script.toCyrillic("New York"));
    }

    private static Address address(String code, String town, String country) {
        Address a = new Address(Locale.ROOT);
        a.setCountryCode(code);
        a.setLocality(town);
        a.setCountryName(country);
        return a;
    }

    /** Naša mesta prate pismo, a strana ostaju u originalu umesto prevoda. */
    @Test
    public void foreignPlacesStayOriginal() throws Exception {
        Place p = Place.find(l -> address("RS", "Врњачка Бања", "Србија"));
        assertEquals("Vrnjačka Banja, Srbija|Врњачка Бања, Србија", p.latin + "|" + p.cyrillic);
        p = Place.find(l -> l.getLanguage().equals("de") ? address("AT", "Wien", "Österreich") : address("AT", "Беч", "Аустрија"));
        assertEquals("Wien, Österreich|Wien, Österreich", p.latin + "|" + p.cyrillic);
        p = Place.find(l -> l.getLanguage().equals("hr") ? address("HR", "Zagreb", "Hrvatska") : address("HR", "Загреб", "Хрватска"));
        assertEquals("Zagreb, Hrvatska|Zagreb, Hrvatska", p.latin + "|" + p.cyrillic);
        p = Place.find(l -> l.getLanguage().equals("bg") ? address("BG", "София", "България")
                : l.getLanguage().equals("en") ? address("BG", "Sofia", "Bulgaria") : address("BG", "Софија", "Бугарска"));
        assertEquals("Sofia, Bulgaria|София, България", p.latin + "|" + p.cyrillic);
        p = Place.find(l -> l.getLanguage().equals("en") ? address("GR", "Thessaloniki", "Greece") : address("GR", "Солун", "Грчка"));
        assertEquals("Thessaloniki, Greece|Thessaloniki, Greece", p.latin + "|" + p.cyrillic);
        assertEquals("", Place.find(l -> null).cyrillic);
    }

    @Test
    public void readsTimeAndPlaceFromPhoto() throws Exception {
        File f = new File(app.getFilesDir(), "exif.jpg");
        try (FileOutputStream o = new FileOutputStream(f)) {
            photo(600, 400).compress(Bitmap.CompressFormat.JPEG, 90, o);
        }
        ExifInterface e = new ExifInterface(f.getPath());
        e.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2024:08:14 18:32:10");
        e.setAttribute(ExifInterface.TAG_ORIENTATION, "6");
        e.setLatLong(43.62, 20.89);
        e.saveAttributes();
        Images.Info i = Images.info(new ExifInterface(f.getPath()));
        assertEquals("14. avgust 2024. 18:32", Images.formatTime(i.taken));
        assertEquals(43.62, i.lat, .001);
        assertTrue(Sources.isCamera("DCIM/Camera/") && !Sources.isCamera("DCIM/Screenshots/") && !Sources.isCamera("Pictures/Viber/"));
    }

    /** Na ćirilici ne sme da ostane nijedan latinični tekst. */
    private static void assertNoLatin(View v) {
        if (v instanceof TextView) {
            String t = ((TextView) v).getText().toString();
            assertTrue(t, !t.matches("(?s).*[A-Za-zčćžšđČĆŽŠĐ].*"));
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) assertNoLatin(((ViewGroup) v).getChildAt(i));
    }

    /** Podrazumevano se vidi samo kamera; ostalo tek kad se izabere. */
    @Test
    public void onlyChosenFolders() throws Exception {
        Gallery g = gallery();
        File f = photoFile("x", "2021:01:01 10:00:00");
        g.add(1, "cam", "Camera", "DCIM/Camera/", f);
        g.add(2, "shot", "Screenshots", "DCIM/Screenshots/", f);
        g.add(3, "viber", "Viber", "Pictures/Viber/", f);
        assertEquals("g:1", keys());
        Prefs p = new Prefs(app);
        p.setFolders(new HashSet<>(Arrays.asList("viber")));
        assertEquals("g:3", keys());
        p.setFolders(new HashSet<>(Arrays.asList("viber", Prefs.CAMERA)));
        assertEquals("g:1 g:3", keys());
        p.setFolders(new HashSet<>());
        assertEquals("g:1", keys());
        List<Sources.Folder> other = Sources.otherFolders(app);
        assertEquals(2, other.size());
        assertEquals("Pictures/Viber/", other.get(1).path);
    }

    private String keys() {
        StringBuilder b = new StringBuilder();
        for (Item i : Sources.scan(app)) b.append(i.key).append(' ');
        return b.toString().trim();
    }

    private File photoFile(String name, String taken) throws Exception {
        File f = new File(app.getFilesDir(), name + ".jpg");
        try (FileOutputStream o = new FileOutputStream(f)) {
            photo(400, 300).compress(Bitmap.CompressFormat.JPEG, 90, o);
        }
        ExifInterface e = new ExifInterface(f.getPath());
        e.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, taken);
        e.saveAttributes();
        return f;
    }

    private Gallery gallery() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Sources.galleryPermissions());
        ProviderInfo info = new ProviderInfo();
        info.authority = "media";
        info.grantUriPermissions = true;
        return Robolectric.buildContentProvider(Gallery.class).create(info).get();
    }

    /** Mala zamena za Android galeriju. */
    public static class Gallery extends ContentProvider {
        private final Map<Long, String[]> rows = new LinkedHashMap<>();

        void add(long id, String bucket, String name, String path, File file) {
            rows.put(id, new String[]{String.valueOf(id), bucket, name, path, file.getPath()});
        }

        @Override
        public Cursor query(Uri uri, String[] cols, String where, String[] args, String sort) {
            MatrixCursor c = new MatrixCursor(cols);
            for (String[] r : rows.values()) {
                Object[] v = new Object[cols.length];
                for (int i = 0; i < cols.length; i++) {
                    switch (cols[i]) {
                        case "_id": v[i] = r[0]; break;
                        case "bucket_id": v[i] = r[1]; break;
                        case "bucket_display_name": v[i] = r[2]; break;
                        case "relative_path": v[i] = r[3]; break;
                        case "datetaken": v[i] = null; break;
                        default: v[i] = 1000;
                    }
                }
                c.addRow(v);
            }
            return c;
        }

        @Override
        public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            return ParcelFileDescriptor.open(new File(rows.get(ContentUris.parseId(uri))[4]), ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return "image/jpeg"; }
        @Override public Uri insert(Uri uri, ContentValues v) { return null; }
        @Override public int delete(Uri uri, String w, String[] a) { return 0; }
        @Override public int update(Uri uri, ContentValues v, String w, String[] a) { return 0; }
    }

    @Test
    @Config(qualifiers = "w411dp-h1100dp-port-xhdpi")
    public void settingsScreen() throws Exception {
        gallery().add(1, "viber", "Viber", "Pictures/Viber/", photoFile("x", "2021:01:01 10:00:00"));
        SettingsActivity a = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        root.setBackgroundColor(0xFF14161A);
        render(root, 822, 2600, "podesavanja");
        new Prefs(app).set("script", 1);
        a = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        root = a.findViewById(android.R.id.content);
        root.setBackgroundColor(0xFF14161A);
        render(root, 822, 2600, "podesavanja-cirilica");
        assertNoLatin(root);
    }
}
