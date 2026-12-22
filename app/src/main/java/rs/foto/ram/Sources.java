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

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Spisak slika iz svih uključenih izvora. */
final class Sources {
    static final String GALLERY = "gallery", PHOTOS = "photos", DRIVE = "drive", DROPBOX = "dropbox", ONEDRIVE = "onedrive", SMB = "smb";
    static final String[] PICKED = {PHOTOS, DRIVE, DROPBOX, ONEDRIVE};

    interface Progress {
        /** Poziva se posle svakog izvora, da slike sa uređaja krenu odmah. */
        void onItems(List<Item> soFar, boolean finished);
    }

    static final class Album {
        final String id;
        String name;
        int count;

        Album(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private static final Map<String, List<Item>> lastSeen = new java.util.concurrent.ConcurrentHashMap<>();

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

    /** Čita sve izvore. Vraća opis poslednje greške ili null. */
    static String scan(Context c, Progress progress) {
        Prefs prefs = new Prefs(c);
        Store store = Store.get(c);
        Map<String, Store.Meta> meta = store.allMeta();
        List<Item> items = new ArrayList<>();
        String error = null;
        if (prefs.enabled(GALLERY) && canReadGallery(c)) {
            try {
                gallery(c, prefs.albums(), items);
            } catch (RuntimeException e) {
                error = "Galerija ne može da se pročita";
            }
        }
        for (String s : PICKED) {
            if (!prefs.enabled(s)) continue;
            for (String[] p : store.picks(s)) items.add(new Item(p[0], Item.FILE, p[1], 0, Long.parseLong(p[2]), 0));
        }
        fill(items, meta, 0);
        List<Smb.Folder> folders = prefs.enabled(SMB) ? store.smbFolders() : new ArrayList<>();
        progress.onItems(new ArrayList<>(items), folders.isEmpty());
        for (int i = 0; i < folders.size(); i++) {
            Smb.Folder f = folders.get(i);
            int from = items.size();
            try (Smb smb = new Smb(f)) {
                List<Item> found = new ArrayList<>();
                for (Smb.Entry e : smb.list(f.path)) {
                    found.add(new Item("smb:" + f.id + ":" + e.path, Item.SMB, e.path, f.id, e.modified, 0));
                }
                lastSeen.put(f.title(), found);
                items.addAll(found);
            } catch (IOException | RuntimeException e) {
                error = f.title() + ": " + explain(e);
                // kratak prekid mreže ne prazni spisak; već preuzete slike rade iz keša
                List<Item> old = lastSeen.get(f.title());
                if (old != null) items.addAll(old);
            }
            fill(items, meta, from);
            progress.onItems(new ArrayList<>(items), i == folders.size() - 1);
        }
        return error;
    }

    private static void fill(List<Item> items, Map<String, Store.Meta> meta, int from) {
        for (int i = from; i < items.size(); i++) {
            Store.Meta m = meta.get(items.get(i).key);
            if (m == null) continue;
            items.get(i).shown = m.shown;
            if (m.taken != 0) items.get(i).taken = m.taken;
        }
    }

    /** Za redosled po vremenu: pročitaj vreme slikanja iz slika za koje još nije poznato. */
    static boolean indexTimes(Context c, List<Item> items) {
        Store store = Store.get(c);
        boolean changed = false;
        // galerija često ne zna vreme slikanja za kopirane slike, iako ono piše u samoj slici
        for (Item i : items) {
            if (i.kind != Item.GALLERY || i.taken != 0 || store.meta(i.key).indexed) continue;
            if (Thread.currentThread().isInterrupted()) return changed;
            Images.Info info = new Images.Info();
            try (java.io.InputStream in = Images.openOriginal(c, Uri.parse(i.location))) {
                info = Images.info(new ExifInterface(in));
            } catch (IOException | RuntimeException noExif) {
                // slika bez podataka ostaje na vremenu fajla
            }
            store.saveInfo(i.key, info.taken, info.lat, info.lon);
            i.taken = info.taken;
            changed |= info.taken != 0;
        }
        for (Smb.Folder f : store.smbFolders()) {
            List<Item> todo = new ArrayList<>();
            for (Item i : items) {
                if (i.kind == Item.SMB && i.folderId == f.id && i.taken == 0 && !store.meta(i.key).indexed) todo.add(i);
            }
            if (todo.isEmpty()) continue;
            try (Smb smb = new Smb(f)) {
                for (Item i : todo) {
                    if (Thread.currentThread().isInterrupted()) return changed;
                    byte[] head = smb.head(i.location, 256 << 10);
                    Images.Info info = new Images.Info();
                    try {
                        info = Images.info(new ExifInterface(new ByteArrayInputStream(head)));
                    } catch (IOException | RuntimeException noExif) {
                        // slika bez podataka ostaje na vremenu fajla
                    }
                    store.saveInfo(i.key, info.taken, info.lat, info.lon);
                    i.taken = info.taken;
                    changed |= info.taken != 0;
                }
            } catch (IOException | RuntimeException e) {
                // mreža je pala; nastavlja se pri sledećem čitanju
            }
        }
        return changed;
    }

    static String explain(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = String.valueOf(t.getMessage());
            if (m.contains("LOGON_FAILURE")) return "pogrešno korisničko ime ili lozinka";
            if (m.contains("ACCESS_DENIED")) return "nema dozvole za ovaj folder";
            if (m.contains("BAD_NETWORK_NAME")) return "deljeni folder ne postoji";
            if (m.contains("OBJECT_NAME_NOT_FOUND") || m.contains("OBJECT_PATH_NOT_FOUND")) return "podfolder ne postoji";
            if (t instanceof java.net.UnknownHostException) return "server nije pronađen";
            if (t instanceof java.net.ConnectException || t instanceof java.net.SocketTimeoutException
                    || t instanceof java.net.NoRouteToHostException) return "server ne odgovara";
        }
        return "povezivanje nije uspelo";
    }

    // ---- galerija ----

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

    private static void gallery(Context c, Set<String> albums, List<Item> out) {
        String[] cols = {"_id", "bucket_id", PATH, "datetaken", "date_modified"};
        try (Cursor q = c.getContentResolver().query(images(), cols, null, null, null)) {
            if (q == null) return;
            while (q.moveToNext()) {
                boolean use = albums.contains(Prefs.ALL)
                        || albums.contains(Prefs.CAMERA) && isCamera(q.getString(2))
                        || albums.contains(q.getString(1));
                if (!use) continue;
                Uri uri = ContentUris.withAppendedId(images(), q.getLong(0));
                out.add(new Item("g:" + q.getLong(0), Item.GALLERY, uri.toString(), 0, q.getLong(4) * 1000, q.getLong(3)));
            }
        }
    }

    static List<Album> albums(Context c) {
        Map<String, Album> map = new LinkedHashMap<>();
        if (!canReadGallery(c)) return new ArrayList<>();
        try (Cursor q = c.getContentResolver().query(images(), new String[]{"bucket_id", "bucket_display_name"}, null, null, "bucket_display_name")) {
            while (q != null && q.moveToNext()) {
                String id = q.getString(0);
                if (id == null) continue;
                Album a = map.get(id);
                if (a == null) map.put(id, a = new Album(id, q.getString(1) == null ? "Bez naziva" : q.getString(1)));
                a.count++;
            }
        }
        return new ArrayList<>(map.values());
    }

    // ---- uvoz ----

    /** Kopira izabranu sliku u aplikaciju, da radi i bez interneta. */
    static boolean importPick(Context c, String source, Uri uri) {
        Store store = Store.get(c);
        String key = source + ":" + Images.hash(uri.toString());
        if (store.hasPick(key)) return true;
        File dir = new File(c.getFilesDir(), "izabrane/" + source);
        dir.mkdirs();
        File tmp = null, file = new File(dir, key.substring(key.indexOf(':') + 1) + ".jpg");
        try {
            tmp = File.createTempFile("slika", ".tmp", c.getCacheDir());
            Images.copy(Images.openOriginal(c, uri), tmp);
            Images.Info info = new Images.Info();
            try {
                info = Images.info(new ExifInterface(tmp.getPath()));
            } catch (IOException | RuntimeException noExif) {
                // slika bez podataka
            }
            android.graphics.Bitmap b = Images.decode(tmp, 2560);
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(file)) {
                if (!b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, o)) throw new IOException("Nije sačuvano");
            }
            b.recycle();
            store.saveInfo(key, info.taken, info.lat, info.lon);
            store.addPick(key, source, file.getPath());
            return true;
        } catch (IOException | RuntimeException e) {
            file.delete();
            return false;
        } finally {
            if (tmp != null) tmp.delete();
        }
    }

    static void removePicks(Context c, String source) {
        Store store = Store.get(c);
        for (String[] p : store.picks(source)) new File(p[1]).delete();
        store.removePicks(source);
    }
}
