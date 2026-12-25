package rs.foto.ram;

/** Srpska latinica i ćirilica. Tekstovi u aplikaciji su pisani latinicom i po potrebi se preslovljavaju. */
final class Script {
    private static final String CYR = "абвгдђежзијклљмнњопрстћуфхцчџш";
    private static final String[] LAT = {"a", "b", "v", "g", "d", "đ", "e", "ž", "z", "i", "j", "k", "l", "lj", "m", "n", "nj",
            "o", "p", "r", "s", "t", "ć", "u", "f", "h", "c", "č", "dž", "š"};

    private Script() {}

    static String of(boolean cyrillic, String latin) {
        return cyrillic ? toCyrillic(latin) : latin;
    }

    /** Preslovljava reč po reč. Reč sa slovom kog nema u srpskoj latinici je strana i ostaje kakva jeste. */
    static String toCyrillic(String s) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int from = i;
            while (i < s.length() && Character.isLetter(s.charAt(i))) i++;
            if (i > from) out.append(wordToCyrillic(s.substring(from, i)));
            else out.append(s.charAt(i++));
        }
        return out.toString();
    }

    private static String wordToCyrillic(String w) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < w.length(); ) {
            int k = i + 1 < w.length() ? letter(w.substring(i, i + 2)) : -1;
            int used = 2;
            if (k < 0) {
                k = letter(w.substring(i, i + 1));
                used = 1;
            }
            if (k < 0) return w;
            char c = CYR.charAt(k);
            out.append(Character.isUpperCase(w.charAt(i)) ? Character.toUpperCase(c) : c);
            i += used;
        }
        return out.toString();
    }

    private static int letter(String s) {
        for (int i = 0; i < LAT.length; i++) if (LAT[i].equalsIgnoreCase(s)) return i;
        return -1;
    }

    static String toLatin(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int k = CYR.indexOf(Character.toLowerCase(c));
            if (k < 0) {
                out.append(c);
                continue;
            }
            String l = LAT[k];
            if (Character.isUpperCase(c)) {
                boolean allCaps = i + 1 < s.length() && Character.isUpperCase(s.charAt(i + 1));
                l = allCaps ? l.toUpperCase(java.util.Locale.ROOT) : Character.toUpperCase(l.charAt(0)) + l.substring(1);
            }
            out.append(l);
        }
        return out.toString();
    }
}
