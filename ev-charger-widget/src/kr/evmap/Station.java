package kr.evmap;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** A station that the person picked, and where the API lists it. */
final class Station {
    String id = "", name = "", address = "", operator = "", zscode = "", kindDetail = "";
    int count;
    /** The API answers for this station alone. Else its pages in the district's list are remembered. */
    boolean direct;
    List<Integer> pages = new ArrayList<>();

    JSONObject toJson() {
        try {
            return new JSONObject().put("id", id).put("name", name).put("address", address).put("operator", operator)
                    .put("zscode", zscode).put("kindDetail", kindDetail).put("count", count).put("direct", direct)
                    .put("pages", new JSONArray(pages));
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static Station fromJson(JSONObject o) throws JSONException {
        Station s = new Station();
        s.id = o.getString("id"); s.name = o.optString("name"); s.address = o.optString("address");
        s.operator = o.optString("operator"); s.zscode = o.optString("zscode"); s.kindDetail = o.optString("kindDetail");
        s.count = o.optInt("count"); s.direct = o.optBoolean("direct");
        JSONArray a = o.optJSONArray("pages");
        for (int n = 0; a != null && n < a.length(); n++) s.pages.add(a.getInt(n));
        return s;
    }
}
