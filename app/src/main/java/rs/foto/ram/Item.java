package rs.foto.ram;

/** Jedna slika sa uređaja. */
final class Item {
    final String key;      // stabilna oznaka, po njoj se broje prikazivanja
    final String uri;      // content:// adresa u galeriji
    final long modified;
    long taken;            // vreme slikanja, 0 ako nije poznato
    int shown;

    Item(String key, String uri, long modified, long taken) {
        this.key = key;
        this.uri = uri;
        this.modified = modified;
        this.taken = taken;
    }

    long sortTime() {
        return taken != 0 ? taken : modified;
    }
}
