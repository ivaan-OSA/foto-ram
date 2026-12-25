package rs.foto.ram;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

final class Prefs {
    static final int FADE = 0, POLAROID = 1;
    /** Oznaka za sistemski folder kamere; ostalo su oznake foldera iz galerije. */
    static final String CAMERA = "camera";

    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("podesavanja", Context.MODE_PRIVATE);
    }

    int order() { return p.getInt("order", Playlist.RANDOM); }
    boolean cyrillic() { return p.getInt("script", 0) == 1; }
    int style() { return p.getInt("style", FADE); }
    int seconds() { return p.getInt("seconds", 10); }

    /** Folderi čije se slike prikazuju. Bez izbora je to samo kamera. */
    Set<String> folders() {
        Set<String> s = new HashSet<>(p.getStringSet("albums", new HashSet<>()));
        s.remove("all"); // iz verzije 1.0
        if (s.isEmpty()) s.add(CAMERA);
        return s;
    }

    boolean onlyCamera() {
        Set<String> s = folders();
        return s.size() == 1 && s.contains(CAMERA);
    }

    void set(String key, int v) { p.edit().putInt(key, v).apply(); }
    void setFolders(Set<String> v) { p.edit().putStringSet("albums", new HashSet<>(v)).apply(); }
}
