package rs.foto.ram;

/** Jedna slika iz bilo kog izvora. */
final class Item {
    static final int GALLERY = 0, FILE = 1, SMB = 2;

    final String key;      // stabilna oznaka, po njoj se broje prikazivanja
    final int kind;
    final String location;  // content:// adresa, putanja fajla ili putanja na mreži
    final long folderId;    // mrežni folder (samo SMB)
    final long modified;
    long taken;             // vreme slikanja, 0 ako nije poznato
    int shown;

    Item(String key, int kind, String location, long folderId, long modified, long taken) {
        this.key = key;
        this.kind = kind;
        this.location = location;
        this.folderId = folderId;
        this.modified = modified;
        this.taken = taken;
    }

    long sortTime() {
        return taken != 0 ? taken : modified;
    }
}
