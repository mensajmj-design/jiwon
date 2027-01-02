package kr.evmap;

import org.json.JSONException;
import org.json.JSONObject;

/** One charger as the public API last reported it. */
final class Charger {
    static final int FREE = 0, BUSY = 1, OTHER = 2;

    String statId = "", chgerId = "", station = "", place = "", operator = "";
    String stat = "", updated = "", since = "";
    boolean limited;

    String key() { return statId + "/" + chgerId; }

    /** "01" -> "1" */
    String number() {
        String n = chgerId.replaceFirst("^0+(?=.)", "");
        return n.isEmpty() ? "?" : n;
    }

    int state() {
        if ("2".equals(stat)) return FREE;
        if ("3".equals(stat)) return BUSY;
        return OTHER;
    }

    String words() {
        switch (stat) {
            case "1": return "통신 이상";
            case "2": return "비었음";
            case "3": return "충전 중";
            case "4": return "운영 중지";
            case "5": return "점검 중";
            case "6": return "예약 중";
            case "9": return "상태 미확인";
            default: return stat.isEmpty() ? "상태 없음" : "알 수 없음(" + stat + ")";
        }
    }

    static Charger fromApi(JSONObject o) {
        Charger c = new Charger();
        c.statId = text(o, "statId");
        c.chgerId = text(o, "chgerId");
        c.station = text(o, "statNm");
        c.operator = text(o, "busiNm").isEmpty() ? text(o, "bnm") : text(o, "busiNm");
        String detail = text(o, "addrDetail"), location = text(o, "location");
        c.place = detail.equals(location) ? detail : (detail + " " + location).trim();
        c.stat = text(o, "stat");
        c.updated = text(o, "statUpdDt");
        c.since = text(o, "nowTsdt");
        c.limited = "Y".equals(text(o, "limitYn"));
        return c;
    }

    /** The API writes missing values as "", "null" or null. */
    static String text(JSONObject o, String name) {
        String s = o.isNull(name) ? "" : o.optString(name, "").trim();
        return "null".equals(s) ? "" : s;
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject().put("statId", statId).put("chgerId", chgerId).put("statNm", station)
                .put("busiNm", operator).put("addrDetail", place).put("location", place).put("stat", stat)
                .put("statUpdDt", updated).put("nowTsdt", since).put("limitYn", limited ? "Y" : "N");
    }

    /** "20270102094500" -> "1/2 09:45" */
    static String when(String t) {
        if (!t.matches("\\d{12,14}")) return "";
        return Integer.parseInt(t.substring(4, 6)) + "/" + Integer.parseInt(t.substring(6, 8))
                + " " + t.substring(8, 10) + ":" + t.substring(10, 12);
    }
}
