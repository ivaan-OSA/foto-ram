package rs.foto.ram;

import android.graphics.Bitmap;

/** Slika spremna za prikaz. */
final class Slide {
    final Item item;
    final Bitmap image, blur;
    private final String time;
    private final Place place;
    // nasumičnost polaroida: ugao u stepenima i pomeraj od -1 do 1
    final float angle, rx, ry;

    Slide(Item item, Bitmap image, Bitmap blur, String time, Place place, float angle, float rx, float ry) {
        this.item = item;
        this.image = image;
        this.blur = blur;
        this.time = time;
        this.place = place;
        this.angle = angle;
        this.rx = rx;
        this.ry = ry;
    }

    String time(boolean cyrillic) {
        return Script.of(cyrillic, time);
    }

    String place(boolean cyrillic) {
        return place == null ? "" : cyrillic ? place.cyrillic : place.latin;
    }
}
