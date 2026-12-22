package rs.foto.ram;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

final class Prefs {
    static final int FADE = 0, POLAROID = 1;
    /** Posebne oznake u izboru albuma. */
    static final String CAMERA = "camera", ALL = "all";

    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("podesavanja", Context.MODE_PRIVATE);
    }

    int order() { return p.getInt("order", Playlist.RANDOM); }
    int style() { return p.getInt("style", FADE); }
    int seconds() { return p.getInt("seconds", 10); }
    boolean enabled(String source) { return p.getBoolean("on_" + source, true); }
    Set<String> albums() { return new HashSet<>(p.getStringSet("albums", new HashSet<>(Arrays.asList(CAMERA)))); }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }
    void setEnabled(String source, boolean v) { p.edit().putBoolean("on_" + source, v).apply(); }
    void setAlbums(Set<String> v) { p.edit().putStringSet("albums", new HashSet<>(v)).apply(); }
}
