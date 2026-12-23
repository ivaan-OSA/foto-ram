package rs.foto.ram;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.exifinterface.media.ExifInterface;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Slike koje se nalaze na uređaju, po folderima. */
final class Sources {
    static final class Folder {
        final String id, name, path;
        int count;

        Folder(String id, String name, String path) {
            this.id = id;
            this.name = name;
            this.path = path;
        }
    }

    private Sources() {}

    static boolean canReadGallery(Context c) {
        if (Build.VERSION.SDK_INT >= 34 && granted(c, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)) return true;
        return granted(c, Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    static String[] galleryPermissions() {
        if (Build.VERSION.SDK_INT >= 34) return new String[]{Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED, Manifest.permission.ACCESS_MEDIA_LOCATION};
        if (Build.VERSION.SDK_INT >= 33) return new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.ACCESS_MEDIA_LOCATION};
        if (Build.VERSION.SDK_INT >= 29) return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.ACCESS_MEDIA_LOCATION};
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private static boolean granted(Context c, String p) {
        return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private static Uri images() {
        return Build.VERSION.SDK_INT >= 29 ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
    }

    private static final String PATH = Build.VERSION.SDK_INT >= 29 ? "relative_path" : "_data";

    /** DCIM je sistemski folder za kameru; snimci ekrana se kod nekih telefona čuvaju u njemu, pa se izuzimaju. */
    static boolean isCamera(String path) {
        if (path == null) return false;
        String p = "/" + path.toLowerCase(java.util.Locale.ROOT);
        return p.contains("/dcim/") && !p.contains("screenshot");
    }

    /** Sve slike iz izabranih foldera. */
    static List<Item> scan(Context c) {
        List<Item> out = new ArrayList<>();
        if (!canReadGallery(c)) return out;
        Set<String> folders = new Prefs(c).folders();
        Map<String, Store.Meta> meta = Store.get(c).allMeta();
        String[] cols = {"_id", "bucket_id", PATH, "datetaken", "date_modified"};
        try (Cursor q = c.getContentResolver().query(images(), cols, null, null, null)) {
            while (q != null && q.moveToNext()) {
                boolean use = folders.contains(q.getString(1)) || folders.contains(Prefs.CAMERA) && isCamera(q.getString(2));
                if (!use) continue;
                long id = q.getLong(0);
                Item i = new Item("g:" + id, ContentUris.withAppendedId(images(), id).toString(), q.getLong(4) * 1000, q.getLong(3));
                Store.Meta m = meta.get(i.key);
                if (m != null) {
                    i.shown = m.shown;
                    if (m.taken != 0) i.taken = m.taken;
                }
                out.add(i);
            }
        }
        return out;
    }

    /** Za redosled po vremenu: galerija često ne zna vreme slikanja za kopirane slike, iako ono piše u samoj slici. */
    static boolean indexTimes(Context c, List<Item> items) {
        Store store = Store.get(c);
        boolean changed = false;
        for (Item i : items) {
            if (i.taken != 0 || store.meta(i.key).indexed) continue;
            if (Thread.currentThread().isInterrupted()) return changed;
            Images.Info info = new Images.Info();
            try (InputStream in = Images.openOriginal(c, Uri.parse(i.uri))) {
                info = Images.info(new ExifInterface(in));
            } catch (IOException | RuntimeException noExif) {
                // slika bez podataka ostaje na vremenu fajla
            }
            store.saveInfo(i.key, info.taken, info.lat, info.lon);
            i.taken = info.taken;
            changed |= info.taken != 0;
        }
        return changed;
    }

    /** Svi folderi sa slikama, osim onih koje već pokriva Kamera. */
    static List<Folder> otherFolders(Context c) {
        Map<String, Folder> map = new LinkedHashMap<>();
        if (!canReadGallery(c)) return new ArrayList<>();
        try (Cursor q = c.getContentResolver().query(images(), new String[]{"bucket_id", "bucket_display_name", PATH}, null, null,
                "bucket_display_name COLLATE NOCASE")) {
            while (q != null && q.moveToNext()) {
                String id = q.getString(0), path = q.getString(2);
                if (id == null || isCamera(path)) continue;
                Folder f = map.get(id);
                if (f == null) {
                    if (path != null && Build.VERSION.SDK_INT < 29) path = path.substring(0, path.lastIndexOf('/') + 1);
                    String name = q.getString(1);
                    map.put(id, f = new Folder(id, name == null ? "Bez naziva" : name, path == null ? "" : path));
                }
                f.count++;
            }
        }
        return new ArrayList<>(map.values());
    }

    /** Verzija 1.0 je čuvala kopije slika iz drugih izvora i lozinku za mrežu; više nisu potrebne. */
    static void removeOldCopies(Context c) {
        deleteTree(new java.io.File(c.getFilesDir(), "izabrane"));
        deleteTree(new java.io.File(c.getCacheDir(), "slike"));
        try {
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias("smb")) ks.deleteEntry("smb");
        } catch (java.security.GeneralSecurityException | IOException e) {
            // ključ bez lozinke ništa ne otkriva
        }
    }

    private static void deleteTree(java.io.File f) {
        java.io.File[] in = f.listFiles();
        if (in != null) for (java.io.File x : in) deleteTree(x);
        f.delete();
    }
}
