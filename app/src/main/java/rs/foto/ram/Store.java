package rs.foto.ram;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lokalna baza: broj prikazivanja, vreme i mesto slikanja, uvezene slike i mrežni folderi. */
final class Store extends SQLiteOpenHelper {
    static final class Meta {
        int shown;
        long taken;
        double lat = Double.NaN, lon = Double.NaN;
        String place;      // null: još nije traženo
        boolean indexed;   // podaci su već pročitani iz slike

        boolean hasLocation() {
            return !Double.isNaN(lat) && !Double.isNaN(lon);
        }
    }

    private static Store instance;

    static synchronized Store get(Context c) {
        if (instance == null) instance = new Store(c.getApplicationContext());
        return instance;
    }

    private Store(Context c) {
        super(c, "foto.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, shown INTEGER NOT NULL DEFAULT 0, taken INTEGER NOT NULL DEFAULT 0,"
                + " lat REAL, lon REAL, place TEXT, indexed INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE picks(k TEXT PRIMARY KEY, source TEXT NOT NULL, file TEXT NOT NULL, added INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE smb(id INTEGER PRIMARY KEY AUTOINCREMENT, host TEXT, share TEXT, path TEXT, user TEXT, password TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int from, int to) {}

    // ---- podaci o slikama ----

    Map<String, Meta> allMeta() {
        Map<String, Meta> out = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT k,shown,taken,lat,lon,place,indexed FROM meta", null)) {
            while (c.moveToNext()) out.put(c.getString(0), read(c));
        }
        return out;
    }

    Meta meta(String key) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT k,shown,taken,lat,lon,place,indexed FROM meta WHERE k=?", new String[]{key})) {
            return c.moveToNext() ? read(c) : new Meta();
        }
    }

    private static Meta read(Cursor c) {
        Meta m = new Meta();
        m.shown = c.getInt(1);
        m.taken = c.getLong(2);
        if (!c.isNull(3)) m.lat = c.getDouble(3);
        if (!c.isNull(4)) m.lon = c.getDouble(4);
        m.place = c.getString(5);
        m.indexed = c.getInt(6) != 0;
        return m;
    }

    private void ensure(String key) {
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO meta(k) VALUES(?)", new Object[]{key});
    }

    void countShown(String key) {
        ensure(key);
        getWritableDatabase().execSQL("UPDATE meta SET shown=shown+1 WHERE k=?", new Object[]{key});
    }

    void saveInfo(String key, long taken, double lat, double lon) {
        ensure(key);
        ContentValues v = new ContentValues();
        v.put("taken", taken);
        if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
            v.put("lat", lat);
            v.put("lon", lon);
        }
        v.put("indexed", 1);
        getWritableDatabase().update("meta", v, "k=?", new String[]{key});
    }

    void savePlace(String key, String place) {
        ensure(key);
        ContentValues v = new ContentValues();
        v.put("place", place);
        getWritableDatabase().update("meta", v, "k=?", new String[]{key});
    }

    // ---- uvezene slike (Google Photos, Drive, Dropbox, OneDrive) ----

    boolean hasPick(String key) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM picks WHERE k=?", new String[]{key})) {
            return c.moveToNext();
        }
    }

    void addPick(String key, String source, String file) {
        ContentValues v = new ContentValues();
        v.put("k", key);
        v.put("source", source);
        v.put("file", file);
        v.put("added", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("picks", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** Vraća {ključ, fajl, vreme dodavanja}. */
    List<String[]> picks(String source) {
        List<String[]> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT k,file,added FROM picks WHERE source=?", new String[]{source})) {
            while (c.moveToNext()) out.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
        }
        return out;
    }

    void removePicks(String source) {
        getWritableDatabase().delete("picks", "source=?", new String[]{source});
    }

    // ---- mrežni folderi ----

    List<Smb.Folder> smbFolders() {
        List<Smb.Folder> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,host,share,path,user,password FROM smb ORDER BY id", null)) {
            while (c.moveToNext()) {
                Smb.Folder f = new Smb.Folder();
                f.id = c.getLong(0);
                f.host = c.getString(1);
                f.share = c.getString(2);
                f.path = c.getString(3);
                f.user = c.getString(4);
                f.password = Secret.decrypt(c.getString(5));
                out.add(f);
            }
        }
        return out;
    }

    void saveSmb(Smb.Folder f) {
        ContentValues v = new ContentValues();
        v.put("host", f.host);
        v.put("share", f.share);
        v.put("path", f.path);
        v.put("user", f.user);
        v.put("password", Secret.encrypt(f.password));
        if (f.id == 0) f.id = getWritableDatabase().insert("smb", null, v);
        else getWritableDatabase().update("smb", v, "id=?", new String[]{String.valueOf(f.id)});
    }

    void removeSmb(long id) {
        getWritableDatabase().delete("smb", "id=?", new String[]{String.valueOf(id)});
    }
}
