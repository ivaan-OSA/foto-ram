package rs.foto.ram;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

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
import java.io.FileOutputStream;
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
        return new Slide(new Item("t", Item.FILE, "", 0, 0, 0), b, Images.blur(b), time, place, angle, rx, ry);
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
        v.show(slide(320, 200, "3. мај 2019. 09:05", "Ћуприја, Србија", 3, 0, 0));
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
        v.show(slide(900, 1600, "3. мај 2019. 09:05", "Ђурђевац, Хрватска", 5, -.8f, .1f));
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
        for (int i = 0; i < 3; i++) {
            File f = new File(app.getFilesDir(), "s" + i + ".jpg");
            try (FileOutputStream o = new FileOutputStream(f)) {
                photo(400 + i, 300).compress(Bitmap.CompressFormat.JPEG, 90, o);
            }
            store.addPick("drive:" + i, Sources.DRIVE, f.getPath());
            store.saveInfo("drive:" + i, Images.parseTime("202" + i + ":08:14 18:32:00"), Double.NaN, Double.NaN);
        }
        // pokvarena slika se preskače
        File bad = new File(app.getFilesDir(), "bad.jpg");
        try (FileOutputStream o = new FileOutputStream(bad)) { o.write(1); }
        store.addPick("drive:bad", Sources.DRIVE, bad.getPath());
        store.saveInfo("drive:bad", Images.parseTime("2020:12:01 10:00:00"), Double.NaN, Double.NaN);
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
        idleUntil(() -> store.meta("drive:1").shown == 2);
        swipe(v, 2);
        Intent i = Shadows.shadowOf(c.get()).getNextStartedActivity();
        assertNotNull(i);
        assertEquals(SettingsActivity.class.getName(), i.getComponent().getClassName());
        c.pause().stop().destroy();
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
        assertEquals("nas|Slike|Leto\\2024", key(SettingsActivity.parse("\\\\nas\\Slike\\Leto\\2024", "")));
        assertEquals("192.168.1.10|Slike|", key(SettingsActivity.parse("192.168.1.10", "Slike")));
        assertEquals("nas|Slike|Leto", key(SettingsActivity.parse("smb://nas/", "/Slike/Leto/")));
    }

    private static String key(Smb.Folder f) {
        return f.host + "|" + f.share + "|" + f.path;
    }

    @Test
    @Config(qualifiers = "w411dp-h1500dp-port-xhdpi")
    public void settingsScreen() throws Exception {
        SettingsActivity a = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        root.setBackgroundColor(0xFF14161A);
        render(root, 822, 3000, "podesavanja");
    }
}
