package kr.evmap;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The parking plan: items on a grid of cells. A charger always takes one cell, so that marks never overlap. */
final class Plan {
    static final int COLS = 20, ROWS = 14;
    static final String SLOT = "slot", BUILDING = "building", ROAD = "road", LABEL = "label";

    static final class Item {
        String kind, name = "", charger = "";
        int x, y, w = 1, h = 1;

        Item(String kind, int x, int y, int w, int h, String name) {
            this.kind = kind; this.x = x; this.y = y; this.w = w; this.h = h; this.name = name;
            clamp();
        }

        boolean isSlot() { return SLOT.equals(kind); }

        void clamp() {
            if (isSlot()) { w = 1; h = 1; }
            w = Math.max(1, Math.min(COLS, w));
            h = Math.max(1, Math.min(ROWS, h));
            x = Math.max(0, Math.min(COLS - w, x));
            y = Math.max(0, Math.min(ROWS - h, y));
        }

        boolean covers(int cx, int cy) { return cx >= x && cx < x + w && cy >= y && cy < y + h; }
    }

    final List<Item> items = new ArrayList<>();

    List<Item> slots() {
        List<Item> out = new ArrayList<>();
        for (Item i : items) if (i.isSlot()) out.add(i);
        return out;
    }

    Item slotAt(int x, int y, Item except) {
        for (Item i : items) if (i.isSlot() && i != except && i.covers(x, y)) return i;
        return null;
    }

    /** What a finger at this cell means: chargers first, then text, then the blocks below them. */
    Item at(int x, int y) {
        for (String kind : new String[] {SLOT, LABEL, BUILDING, ROAD})
            for (int n = items.size() - 1; n >= 0; n--) {
                Item i = items.get(n);
                if (i.kind.equals(kind) && i.covers(x, y)) return i;
            }
        return null;
    }

    /** The first cell with nothing on it, from (x, y) on in reading order, then from the top. Null if full. */
    int[] emptyFrom(int x, int y) {
        for (int n = 0, start = y * COLS + x; n < COLS * ROWS; n++) {
            int c = (start + n) % (COLS * ROWS);
            if (at(c % COLS, c / COLS) == null) return new int[] {c % COLS, c / COLS};
        }
        return null;
    }

    String nextNumber() {
        int max = 0;
        for (Item i : slots()) if (i.name.matches("\\d{1,4}")) max = Math.max(max, Integer.parseInt(i.name));
        return String.valueOf(max + 1);
    }

    String toJson() {
        try {
            JSONArray a = new JSONArray();
            for (Item i : items) {
                JSONObject o = new JSONObject().put("kind", i.kind).put("x", i.x).put("y", i.y);
                if (!i.isSlot()) o.put("w", i.w).put("h", i.h);
                o.put("name", i.name);
                if (!i.charger.isEmpty()) o.put("charger", i.charger);
                a.put(o);
            }
            return new JSONObject().put("plan", 1).put("items", a).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Throws on text that is no plan, so that a wrong paste never replaces a good plan. */
    static Plan fromJson(String text) throws JSONException {
        JSONArray a = new JSONObject(text).getJSONArray("items");
        Plan p = new Plan();
        for (int n = 0; n < a.length(); n++) {
            JSONObject o = a.getJSONObject(n);
            String kind = o.getString("kind");
            if (!kind.equals(SLOT) && !kind.equals(BUILDING) && !kind.equals(ROAD) && !kind.equals(LABEL))
                throw new JSONException("kind");
            Item i = new Item(kind, o.getInt("x"), o.getInt("y"), o.optInt("w", 1), o.optInt("h", 1), o.optString("name"));
            i.charger = o.optString("charger");
            if (i.isSlot() && p.slotAt(i.x, i.y, null) != null) throw new JSONException("overlap");
            p.items.add(i);
        }
        return p;
    }
}
