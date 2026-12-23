package rs.foto.ram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Bira sledeću sliku po izabranom redosledu i pamti istoriju, da bi moglo da se vrati unazad. */
final class Playlist {
    static final int RANDOM = 0, OLDEST = 1, NEWEST = 2, LEAST_SHOWN = 3;
    private static final int MAX_HISTORY = 300;

    private final Random rnd;
    private final List<Item> history = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private Map<String, Item> byKey = new HashMap<>();
    private List<Item> sorted = new ArrayList<>();
    private int pos = -1;
    private int order;
    private boolean restart = true;

    Playlist(int order, Random rnd) {
        this.order = order;
        this.rnd = rnd;
    }

    int size() {
        return sorted.size();
    }

    void setOrder(int newOrder) {
        if (order == newOrder) return;
        order = newOrder;
        restart = true;
        seen.clear();
        dropFuture();
        sort();
    }

    void setItems(List<Item> items) {
        Map<String, Item> map = new HashMap<>();
        for (Item i : items) map.put(i.key, i);
        byKey = map;
        sorted = new ArrayList<>(map.values());
        dropFuture();
        for (int i = history.size() - 1; i >= 0; i--) {
            Item fresh = map.get(history.get(i).key);
            if (fresh != null) {
                history.set(i, fresh);
            } else if (i != pos) {
                history.remove(i);
                if (i < pos) pos--;
            }
        }
        seen.retainAll(map.keySet());
        sort();
    }

    /** Ponovo poređaj, npr. kad se sazna pravo vreme slikanja. */
    void sort() {
        Comparator<Item> c = Comparator.comparingLong(Item::sortTime).thenComparing(i -> i.key);
        if (order == NEWEST) c = c.reversed();
        Collections.sort(sorted, c);
    }

    void dropFuture() {
        while (history.size() > pos + 1) history.remove(history.size() - 1);
    }

    Item current() {
        return pos >= 0 && pos < history.size() ? history.get(pos) : null;
    }

    boolean isCurrentListed() {
        Item i = current();
        return i != null && byKey.containsKey(i.key);
    }

    /** Slika koja je sledeća na redu (ne pomera se). */
    Item peekNext() {
        if (pos + 1 >= history.size()) {
            Item i = pick(1);
            if (i == null) return null;
            history.add(i);
        }
        return history.get(pos + 1);
    }

    Item next() {
        Item i = peekNext();
        if (i == null) return null;
        pos++;
        while (history.size() > MAX_HISTORY && pos > 0) {
            history.remove(0);
            pos--;
        }
        return i;
    }

    Item previous() {
        if (pos > 0) {
            pos--;
            return history.get(pos);
        }
        Item i = pick(-1);
        if (i == null) return null;
        history.add(0, i);
        pos = 0;
        return i;
    }

    /** Slika ne može da se otvori: izbaci je do sledećeg čitanja izvora. */
    void remove(Item bad) {
        byKey.remove(bad.key);
        sorted.removeIf(i -> i.key.equals(bad.key));
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i).key.equals(bad.key)) {
                history.remove(i);
                if (i <= pos) pos--;
            }
        }
    }

    private Item pick(int step) {
        int n = sorted.size();
        if (n == 0) return null;
        Item anchor = history.isEmpty() ? null : step > 0 ? history.get(history.size() - 1) : history.get(0);
        if (order == OLDEST || order == NEWEST) {
            if (restart || anchor == null) {
                restart = false;
                return sorted.get(step > 0 ? 0 : n - 1);
            }
            for (int i = 0; i < n; i++) {
                if (sorted.get(i).key.equals(anchor.key)) return sorted.get(Math.floorMod(i + step, n));
            }
            return sorted.get(0);
        }
        restart = false;
        List<Item> pool = new ArrayList<>();
        if (order == LEAST_SHOWN) {
            int min = Integer.MAX_VALUE;
            for (Item i : sorted) {
                if (n > 1 && isAnchor(i, anchor)) continue;
                if (i.shown < min) {
                    min = i.shown;
                    pool.clear();
                }
                if (i.shown == min) pool.add(i);
            }
        } else {
            for (Item i : sorted) if (!seen.contains(i.key) && !(n > 1 && isAnchor(i, anchor))) pool.add(i);
            if (pool.isEmpty()) {
                seen.clear();
                for (Item i : sorted) if (!(n > 1 && isAnchor(i, anchor))) pool.add(i);
            }
        }
        Item chosen = pool.get(rnd.nextInt(pool.size()));
        seen.add(chosen.key);
        return chosen;
    }

    private static boolean isAnchor(Item i, Item anchor) {
        return anchor != null && i.key.equals(anchor.key);
    }
}
