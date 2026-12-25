package rs.foto.ram;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.WindowManager;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Slajdšou preko celog ekrana. Dodir: podešavanja. Prevlačenje levo/desno: sledeća/prethodna slika. */
public final class MainActivity extends Activity {
    private static final long RESCAN_MS = 15 * 60 * 1000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();
    private ExecutorService loader, scanner, geocoder;
    private Prefs prefs;
    private Playlist playlist;
    private SlideView view;

    private boolean active, scanning, scanAgain, asked;
    private volatile int request;        // broj poslednjeg zahteva; stariji rezultati se odbacuju
    private Slide ready;        // unapred učitana sledeća slika
    private boolean loading, showing;

    private final Runnable advance = () -> go(true);
    private final Runnable rescan = this::scan;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        playlist = new Playlist(prefs.order(), rnd);
        loader = Executors.newSingleThreadExecutor();
        scanner = Executors.newSingleThreadExecutor();
        geocoder = Executors.newSingleThreadExecutor();
        scanner.execute(() -> Sources.removeOldCopies(this));
        view = new SlideView(this);
        view.setFocusable(true);
        view.setOnTouchListener(new Touch());
        view.setOnClickListener(v -> openSettings());
        setContentView(view);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            // slika se sama sklanja od izreza za kameru, a pozadina ide do ivice
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        view.setCyrillic(prefs.cyrillic());
        view.setMessage("Učitavam slike…");
    }

    @Override
    protected void onStart() {
        super.onStart();
        active = true;
        playlist.setOrder(prefs.order());
        view.setStyle(prefs.style());
        view.setCyrillic(prefs.cyrillic());
        if (!Sources.canReadGallery(this) && !asked) {
            asked = true;
            requestPermissions(Sources.galleryPermissions(), 1);
        }
        scan();
        if (playlist.current() != null) scheduleNext();
    }

    @Override
    protected void onStop() {
        super.onStop();
        active = false;
        request++;
        loading = false;
        main.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loader.shutdownNow();
        scanner.shutdownNow();
        geocoder.shutdownNow();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (active) scan();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    // ---- spisak slika ----

    private void scan() {
        main.removeCallbacks(rescan);
        if (scanning) {
            scanAgain = true;
            return;
        }
        scanning = true;
        scanAgain = false;
        scanner.execute(() -> {
            List<Item> items = new ArrayList<>();
            try {
                items = Sources.scan(this);
            } catch (RuntimeException e) {
                android.util.Log.w("FotoRam", "Galerija nije pročitana", e);
            }
            List<Item> result = items;
            post(() -> {
                scanning = false;
                if (!active) return;
                if (scanAgain) {
                    scan();
                    return;
                }
                onItems(result);
                main.postDelayed(rescan, result.isEmpty() ? 30000 : RESCAN_MS);
            });
        });
    }

    private void onItems(List<Item> items) {
        playlist.setItems(items);
        if (items.isEmpty()) {
            showEmpty();
            return;
        }
        int order = prefs.order();
        if (order == Playlist.OLDEST || order == Playlist.NEWEST) {
            scanner.execute(() -> {
                if (Sources.indexTimes(this, items)) post(() -> {
                    playlist.dropFuture();
                    playlist.sort();
                });
            });
        }
        // slika iz foldera koji više nije izabran odmah se sklanja
        if (!showing || !playlist.isCurrentListed()) go(true);
        else preload();
    }

    private void showEmpty() {
        showing = false;
        request++;
        loading = false;
        ready = null;
        main.removeCallbacks(advance);
        view.clear();
        String text = "Nema slika u izabranim folderima.\nDodirni ekran i izaberi folder.";
        if (!Sources.canReadGallery(this)) {
            text = "Nema dozvole za slike na uređaju.\nDodirni ekran da je daš.";
        }
        view.setMessage(text);
    }

    private void post(Runnable r) {
        main.post(() -> {
            if (!isDestroyed()) r.run();
        });
    }

    // ---- prikaz ----

    private void go(boolean forward) {
        main.removeCallbacks(advance);
        Item item = forward ? playlist.next() : playlist.previous();
        if (item == null) {
            showEmpty();
            return;
        }
        if (ready != null && ready.item.key.equals(item.key)) {
            Slide s = ready;
            ready = null;
            show(s);
            return;
        }
        load(item, true, forward);
    }

    private void preload() {
        Item item = playlist.peekNext();
        if (item == null || loading || ready != null && ready.item.key.equals(item.key)) return;
        load(item, false, true);
    }

    private void load(Item item, boolean showNow, boolean forward) {
        int id = ++request;
        loading = true;
        loader.execute(() -> {
            if (id != request) return;
            Slide s = null;
            try {
                s = prepare(item);
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("FotoRam", "Slika nije otvorena: " + item.key, e);
            }
            Slide result = s;
            post(() -> {
                if (id != request || !active) return;
                loading = false;
                if (result == null) {
                    onFailed(item, showNow, forward);
                } else if (showNow) {
                    show(result);
                } else {
                    ready = result;
                }
            });
        });
    }

    private void onFailed(Item item, boolean showNow, boolean forward) {
        playlist.remove(item);
        if (playlist.size() == 0) {
            showEmpty();
        } else if (!showNow) {
            preload();
        } else if (forward || playlist.current() == null) {
            go(forward);
        } else {
            load(playlist.current(), true, false);
        }
    }

    private void show(Slide s) {
        showing = true;
        s.item.shown++;
        String key = s.item.key;
        inBackground(() -> Store.get(this).countShown(key));
        view.show(s);
        scheduleNext();
    }

    private void inBackground(Runnable r) {
        if (!loader.isShutdown()) loader.execute(r);
    }

    private void scheduleNext() {
        main.removeCallbacks(advance);
        int transition = prefs.style() == Prefs.FADE ? SlideView.FADE_MS : SlideView.DROP_MS;
        main.postDelayed(advance, prefs.seconds() * 1000L + transition);
        preload();
    }

    /** Učitaj sliku, vreme i mesto (radi u pozadini). */
    private Slide prepare(Item item) throws Exception {
        Store store = Store.get(this);
        File f = Images.fetch(this, item);
        Bitmap image;
        Store.Meta m;
        try {
            DisplayMetrics d = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(d);
            image = Images.decode(f, Math.min(3200, Math.max(d.widthPixels, d.heightPixels)));
            m = store.meta(item.key);
            // čita se ponovo dok nema mesta, jer dozvola za lokaciju može da stigne kasnije
            if (!m.hasLocation()) {
                Images.Info i = new Images.Info();
                try {
                    i = Images.info(new ExifInterface(f.getPath()));
                } catch (Exception noExif) {
                    // slika bez podataka
                }
                store.saveInfo(item.key, i.taken, i.lat, i.lon);
                m = store.meta(item.key);
            }
        } finally {
            f.delete();
        }
        if (m.taken != 0) item.taken = m.taken;
        Place place = m.place;
        if (place == null && m.hasLocation()) {
            place = findPlace(item.key, m.lat, m.lon);
        }
        float angle = (2 + rnd.nextFloat() * 5) * (rnd.nextBoolean() ? 1 : -1);
        return new Slide(item, image, Images.blur(image), Images.formatTime(item.taken), place,
                angle, rnd.nextFloat() * 2 - 1, rnd.nextFloat() * 2 - 1);
    }

    /** Traženje mesta ne zadržava sliku duže od 4 sekunde; ako naziv stigne kasnije, čeka sledeći prikaz. */
    private Place findPlace(String key, double lat, double lon) throws InterruptedException {
        Future<Place> f = geocoder.submit(() -> {
            Place p = Place.find(this, lat, lon);
            if (p != null) Store.get(this).savePlace(key, p);
            return p;
        });
        try {
            return f.get(4, TimeUnit.SECONDS);
        } catch (TimeoutException | ExecutionException e) {
            return null;
        }
    }

    // ---- upravljanje ----

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private final class Touch implements View.OnTouchListener {
        private float x, y;
        private VelocityTracker speed;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            float dp = getResources().getDisplayMetrics().density;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x = e.getX();
                    y = e.getY();
                    if (speed != null) speed.recycle();
                    speed = VelocityTracker.obtain();
                    speed.addMovement(e);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (speed != null) speed.addMovement(e);
                    return true;
                case MotionEvent.ACTION_UP:
                    float dx = e.getX() - x, dy = e.getY() - y, vx = 0;
                    if (speed != null) {
                        speed.addMovement(e);
                        speed.computeCurrentVelocity(1000);
                        vx = speed.getXVelocity();
                        speed.recycle();
                        speed = null;
                    }
                    boolean sideways = Math.abs(dx) > 1.5f * Math.abs(dy);
                    boolean fast = Math.abs(vx) > 400 * dp && Math.signum(vx) == Math.signum(dx);
                    if (sideways && (Math.abs(dx) > 70 * dp || Math.abs(dx) > 24 * dp && fast)) {
                        go(dx < 0);
                    } else if (Math.hypot(dx, dy) < 16 * dp) {
                        v.performClick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (speed != null) speed.recycle();
                    speed = null;
                    return true;
                default:
                    return true;
            }
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            go(true);
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
            go(false);
            return true;
        }
        return super.onKeyDown(code, e);
    }
}
