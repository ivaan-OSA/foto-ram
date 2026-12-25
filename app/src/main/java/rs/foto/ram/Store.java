package rs.foto.ram;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.HashMap;
import java.util.Map;

/** Lokalna baza: broj prikazivanja, vreme i mesto slikanja, da se svaka slika čita samo jednom. */
final class Store extends SQLiteOpenHelper {
    static final class Meta {
        int shown;
        long taken;
        double lat = Double.NaN, lon = Double.NaN;
        Place place;       // null: još nije traženo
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
        super(c, "foto.db", null, 3);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, shown INTEGER NOT NULL DEFAULT 0, taken INTEGER NOT NULL DEFAULT 0,"
                + " lat REAL, lon REAL, place TEXT, place_cyr TEXT, indexed INTEGER NOT NULL DEFAULT 0)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int from, int to) {
        // 1.0 je imala i izvore van uređaja
        db.execSQL("DROP TABLE IF EXISTS picks");
        db.execSQL("DROP TABLE IF EXISTS smb");
        db.execSQL("DELETE FROM meta WHERE k NOT LIKE 'g:%'");
        // do 1.2 su i strana mesta bila prevedena, pa se nazivi traže ponovo
        db.execSQL("ALTER TABLE meta ADD COLUMN place_cyr TEXT");
        db.execSQL("UPDATE meta SET place=NULL");
    }

    // ---- podaci o slikama ----

    Map<String, Meta> allMeta() {
        Map<String, Meta> out = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT k,shown,taken,lat,lon,place,indexed,place_cyr FROM meta", null)) {
            while (c.moveToNext()) out.put(c.getString(0), read(c));
        }
        return out;
    }

    Meta meta(String key) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT k,shown,taken,lat,lon,place,indexed,place_cyr FROM meta WHERE k=?", new String[]{key})) {
            return c.moveToNext() ? read(c) : new Meta();
        }
    }

    private static Meta read(Cursor c) {
        Meta m = new Meta();
        m.shown = c.getInt(1);
        m.taken = c.getLong(2);
        if (!c.isNull(3)) m.lat = c.getDouble(3);
        if (!c.isNull(4)) m.lon = c.getDouble(4);
        if (!c.isNull(5) && !c.isNull(7)) m.place = new Place(c.getString(5), c.getString(7));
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

    void savePlace(String key, Place place) {
        ensure(key);
        ContentValues v = new ContentValues();
        v.put("place", place.latin);
        v.put("place_cyr", place.cyrillic);
        getWritableDatabase().update("meta", v, "k=?", new String[]{key});
    }
}
