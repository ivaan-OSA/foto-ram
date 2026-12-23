package rs.foto.ram;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Otvaranje slike, čitanje vremena i mesta slikanja i zamućena pozadina. */
final class Images {
    static final Locale SR = Locale.forLanguageTag("sr-Latn-RS");

    static final class Info {
        long taken;
        double lat = Double.NaN, lon = Double.NaN;
    }

    private Images() {}

    // ---- fajl ----

    /** Privremena kopija slike, iz koje se čitaju i slika i podaci o njoj. */
    static File fetch(Context c, Item item) throws IOException {
        File f = File.createTempFile("slika", ".tmp", c.getCacheDir());
        try {
            copy(openOriginal(c, Uri.parse(item.uri)), f);
            return f;
        } catch (IOException | RuntimeException e) {
            f.delete();
            throw e;
        }
    }

    static InputStream openOriginal(Context c, Uri uri) throws IOException {
        InputStream in = null;
        if (Build.VERSION.SDK_INT >= 29 && MediaStore.AUTHORITY.equals(uri.getAuthority())) {
            try {
                // bez ovoga Android 10+ uklanja mesto slikanja iz fajla
                in = c.getContentResolver().openInputStream(MediaStore.setRequireOriginal(uri));
            } catch (IOException | RuntimeException noPermission) {
                in = null;
            }
        }
        if (in == null) in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Slika ne može da se otvori");
        return in;
    }

    static void copy(InputStream from, File to) throws IOException {
        try (InputStream in = from; OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    // ---- slika ----

    /** Cela slika, ispravno okrenuta, smanjena tako da joj duža strana nije veća od max. */
    static Bitmap decode(File f, int max) throws IOException {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (d, info, src) -> {
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                float s = Math.min(1f, max / (float) Math.max(w, h));
                if (s < 1) d.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
            });
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int longest = Math.max(o.outWidth, o.outHeight);
        if (longest <= 0) throw new IOException("Fajl nije slika");
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (longest / (o.inSampleSize * 2) >= max) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) throw new IOException("Fajl nije slika");
        ExifInterface e = new ExifInterface(f.getPath());
        Matrix m = new Matrix();
        float s = Math.min(1f, max / (float) Math.max(b.getWidth(), b.getHeight()));
        m.postScale(s, s);
        if (e.isFlipped()) m.postScale(-1, 1);
        m.postRotate(e.getRotationDegrees());
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    /** Mala, jako zamućena kopija; rastegnuta preko celog ekrana popunjava prazan prostor. */
    static Bitmap blur(Bitmap src) {
        float s = 128f / Math.max(src.getWidth(), src.getHeight());
        int w = Math.max(8, Math.round(src.getWidth() * s)), h = Math.max(8, Math.round(src.getHeight() * s));
        // smanjivanje u koracima, da sitni detalji ne trepere
        Bitmap step = src;
        while (step.getWidth() > w * 2 && step.getHeight() > h * 2) step = scaled(step, step.getWidth() / 2, step.getHeight() / 2);
        Bitmap b = scaled(step, w, h);
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < 3; i++) {
            px = boxBlur(px, w, h, 5);
            px = boxBlur(px, h, w, 5);
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
        return b;
    }

    private static Bitmap scaled(Bitmap src, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF000000);
        c.drawBitmap(src, null, new android.graphics.Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        return b;
    }

    /** Zamuti po redovima i vrati transponovano, pa dva poziva zamute obe ose. */
    private static int[] boxBlur(int[] in, int w, int h, int r) {
        int[] out = new int[in.length];
        int n = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int red = 0, green = 0, blue = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[y * w + Math.min(w - 1, Math.max(0, i))];
                red += p >> 16 & 255;
                green += p >> 8 & 255;
                blue += p & 255;
            }
            for (int x = 0; x < w; x++) {
                out[x * h + y] = 0xFF000000 | red / n << 16 | green / n << 8 | blue / n;
                int a = in[y * w + Math.min(w - 1, x + r + 1)], d = in[y * w + Math.max(0, x - r)];
                red += (a >> 16 & 255) - (d >> 16 & 255);
                green += (a >> 8 & 255) - (d >> 8 & 255);
                blue += (a & 255) - (d & 255);
            }
        }
        return out;
    }

    // ---- vreme i mesto ----

    static Info info(ExifInterface e) {
        Info i = new Info();
        String t = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
        if (t == null) t = e.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED);
        i.taken = parseTime(t);
        double[] ll = e.getLatLong();
        // 0,0 upisuju aparati koji nisu našli lokaciju
        if (ll != null && !(ll[0] == 0 && ll[1] == 0)) {
            i.lat = ll[0];
            i.lon = ll[1];
        }
        return i;
    }

    static long parseTime(String exif) {
        if (exif == null || exif.startsWith("0000")) return 0;
        try {
            Date d = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(exif.trim());
            return d == null ? 0 : d.getTime();
        } catch (ParseException e) {
            return 0;
        }
    }

    static String formatTime(long taken) {
        return taken == 0 ? "" : new SimpleDateFormat("d. MMMM yyyy. HH:mm", SR).format(new Date(taken));
    }

    /** Naziv mesta, "" ako mesto nema naziv, null ako trenutno ne može da se sazna (nema interneta). */
    static String place(Context c, double lat, double lon) {
        if (!Geocoder.isPresent()) return null;
        try {
            List<Address> found = new Geocoder(c, SR).getFromLocation(lat, lon, 1);
            if (found == null || found.isEmpty()) return "";
            return placeName(found.get(0));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String placeName(Address a) {
        String town = a.getLocality();
        if (town == null) town = a.getSubLocality();
        if (town == null) town = a.getSubAdminArea();
        if (town == null) town = a.getAdminArea();
        String country = a.getCountryName();
        if (town == null) return country == null ? "" : country;
        return country == null || country.equals(town) ? town : town + ", " + country;
    }
}
