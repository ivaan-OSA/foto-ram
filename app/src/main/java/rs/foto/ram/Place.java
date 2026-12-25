package rs.foto.ram;

import android.content.Context;
import android.icu.util.ULocale;
import android.location.Address;
import android.location.Geocoder;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Naziv mesta slikanja u oba pisma. Naša mesta prate izabrano pismo, a strana ostaju u originalu. */
final class Place {
    /** Države u kojima su nazivi mesta zvanični i na našoj ćirilici. */
    private static final List<String> OURS = Arrays.asList("RS", "ME", "BA", "XK");

    final String latin, cyrillic;

    Place(String latin, String cyrillic) {
        this.latin = latin;
        this.cyrillic = cyrillic;
    }

    /** Traži naziv na zadatom jeziku; null ako mesto nema naziv. */
    interface Lookup {
        Address find(Locale language) throws IOException;
    }

    /** Prazan naziv ako ga mesto nema, null ako trenutno ne može da se sazna (nema interneta). */
    static Place find(Context c, double lat, double lon) {
        if (!Geocoder.isPresent()) return null;
        try {
            return find(language -> {
                List<Address> found = new Geocoder(c, language).getFromLocation(lat, lon, 1);
                return found == null || found.isEmpty() ? null : found.get(0);
            });
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static Place find(Lookup lookup) throws IOException {
        Address a = lookup.find(new Locale("sr", "RS"));
        if (a == null) return new Place("", "");
        String country = a.getCountryCode();
        if (country == null || OURS.contains(country.toUpperCase(Locale.ROOT))) {
            String name = name(a);
            return new Place(Script.toLatin(name), Script.toCyrillic(name));
        }
        // strano mesto: naziv na jeziku te države, a ne naš prevod (Wien, ne Beč)
        ULocale local = ULocale.addLikelySubtags(new ULocale("und_" + country));
        if (local.getScript().equals("Latn")) {
            String name = original(lookup, new Locale(local.getLanguage(), country), a);
            return new Place(name, name);
        }
        // pismo koje nije latinica: međunarodni naziv, osim ćirilice kad je i aplikacija na ćirilici
        String international = original(lookup, Locale.ENGLISH, a);
        if (!local.getScript().equals("Cyrl")) return new Place(international, international);
        return new Place(international, original(lookup, new Locale(local.getLanguage(), country), a));
    }

    private static String original(Lookup lookup, Locale language, Address fallback) throws IOException {
        Address a = lookup.find(language);
        return name(a == null ? fallback : a);
    }

    static String name(Address a) {
        String town = a.getLocality();
        if (town == null) town = a.getSubLocality();
        if (town == null) town = a.getSubAdminArea();
        if (town == null) town = a.getAdminArea();
        String country = a.getCountryName();
        if (town == null) return country == null ? "" : country;
        return country == null || country.equals(town) ? town : town + ", " + country;
    }
}
