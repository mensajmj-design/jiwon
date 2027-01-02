package kr.evmap;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 한국환경공단 전기자동차 충전소 정보 (data.go.kr 15076352). */
final class Api {
    static String base = "https://apis.data.go.kr/B552584/EvCharger/getChargerInfo";
    static final String CITY = "28"; // Incheon
    /** Very large pages time out on the server. */
    static final int SEARCH_ROWS = 2000, DISTRICT_ROWS = 1000, MAX_PAGES = 60;

    /** A message that can be shown. It never holds the address, which has the key in it. */
    static final class ApiException extends Exception {
        ApiException(String m) { super(m); }
    }

    interface Progress { void at(int done, int all); }

    static final class Page {
        int total;
        final List<JSONObject> items = new ArrayList<>();
    }

    private final String key;
    private final Map<String, Page> seen = new HashMap<>();

    Api(String key) { this.key = key.trim(); }

    /** Every station in the city whose name or address holds the words. Apartment chargers first, then all. */
    List<Station> search(String words, Progress progress) throws ApiException {
        String q = squeeze(words);
        List<Station> found = scan(q, "&kind=H0", progress);
        return found.isEmpty() ? scan(q, "", progress) : found;
    }

    private List<Station> scan(String q, final String filter, Progress progress) throws ApiException {
        Map<String, Station> found = new LinkedHashMap<>();
        Page first = get("&zcode=" + CITY + filter, 1, SEARCH_ROWS);
        int pages = pages(first.total, SEARCH_ROWS);
        collect(first, q, found);
        progress.at(1, pages);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Future<Page>> jobs = new ArrayList<>();
            for (int n = 2; n <= pages; n++) {
                final int page = n;
                jobs.add(pool.submit(new Callable<Page>() {
                    public Page call() throws ApiException { return request("&zcode=" + CITY + filter, page, SEARCH_ROWS); }
                }));
            }
            for (int n = 0; n < jobs.size(); n++) {
                collect(jobs.get(n).get(), q, found);
                jobs.set(n, null);
                progress.at(n + 2, pages);
            }
        } catch (ExecutionException e) {
            if (e.getCause() instanceof ApiException) throw (ApiException) e.getCause();
            throw new ApiException("충전소 목록을 읽지 못했습니다.");
        } catch (InterruptedException e) {
            throw new ApiException("검색을 중단했습니다.");
        } finally {
            pool.shutdownNow();
        }
        return new ArrayList<>(found.values());
    }

    private static void collect(Page page, String q, Map<String, Station> found) {
        for (JSONObject o : page.items) {
            if (!squeeze(Charger.text(o, "statNm")).contains(q) && !squeeze(Charger.text(o, "addr")).contains(q)) continue;
            String id = Charger.text(o, "statId");
            Station s = found.get(id);
            if (s == null) {
                s = new Station();
                s.id = id;
                s.name = Charger.text(o, "statNm");
                s.address = Charger.text(o, "addr");
                s.operator = Charger.fromApi(o).operator;
                s.zscode = Charger.text(o, "zscode");
                s.kindDetail = Charger.text(o, "kindDetail");
                found.put(id, s);
            }
            s.count++;
        }
    }

    /** The chargers of these stations now. Writes down in each station where it was found. */
    List<Charger> load(List<Station> stations) throws ApiException {
        List<Charger> out = new ArrayList<>();
        for (Station s : stations) {
            Map<String, Charger> mine = new LinkedHashMap<>();
            if (s.direct || s.pages.isEmpty()) {
                // Ask for this station alone. A server that does not know the filter answers with others too.
                Page p = get("&zcode=" + CITY + "&statId=" + encode(s.id), 1, 100);
                take(p, s, mine);
                s.direct = !mine.isEmpty() && mine.size() == p.items.size() && p.total == p.items.size();
                if (!s.direct) mine.clear();
            }
            if (!s.direct) fromDistrict(s, mine);
            if (mine.isEmpty()) throw new ApiException("충전소 목록에서 " + s.name + "을(를) 찾지 못했습니다.");
            s.count = mine.size();
            out.addAll(mine.values());
        }
        return out;
    }

    private void fromDistrict(Station s, Map<String, Charger> mine) throws ApiException {
        String filter = "&zcode=" + CITY + (s.zscode.isEmpty() ? "" : "&zscode=" + encode(s.zscode))
                + (s.kindDetail.isEmpty() ? "" : "&kindDetail=" + encode(s.kindDetail));
        for (int page : s.pages) take(get(filter, page, DISTRICT_ROWS), s, mine);
        if (!mine.isEmpty() && mine.size() >= s.count) return;
        // New, or the list has shifted: look through all of it once.
        mine.clear();
        List<Integer> where = new ArrayList<>();
        int pages = 1;
        for (int n = 1; n <= pages; n++) {
            Page p = get(filter, n, DISTRICT_ROWS);
            pages = pages(p.total, DISTRICT_ROWS);
            int before = mine.size();
            take(p, s, mine);
            if (mine.size() > before) where.add(n);
            if (mine.size() >= s.count) break;
        }
        s.pages = where;
    }

    private static void take(Page p, Station s, Map<String, Charger> mine) {
        for (JSONObject o : p.items)
            if (s.id.equals(Charger.text(o, "statId"))) {
                Charger c = Charger.fromApi(o);
                mine.put(c.key(), c);
            }
    }

    private static int pages(int total, int rows) { return Math.max(1, Math.min(MAX_PAGES, (total + rows - 1) / rows)); }

    private Page get(String filter, int page, int rows) throws ApiException {
        String id = filter + "|" + page + "|" + rows;
        Page p = seen.get(id);
        if (p == null) seen.put(id, p = request(filter, page, rows));
        return p;
    }

    private Page request(String filter, int page, int rows) throws ApiException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(base + "?serviceKey=" + (key.contains("%") ? key : encode(key))
                    + "&pageNo=" + page + "&numOfRows=" + rows + "&dataType=JSON" + filter).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(40000);
            int code = c.getResponseCode();
            if (code == 401 || code == 403) throw new ApiException(BAD_KEY);
            if (code == 429) throw new ApiException("오늘 쓸 수 있는 조회 횟수를 넘었습니다.");
            if (code != 200) throw new ApiException("충전소 서버 오류입니다 (" + code + ").");
            return parse(read(c.getInputStream()));
        } catch (SocketTimeoutException e) {
            throw new ApiException("충전소 서버가 늦게 답합니다. 잠시 뒤 다시 눌러 주세요.");
        } catch (IOException e) {
            throw new ApiException("인터넷 연결을 확인해 주세요.");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static final String BAD_KEY = "인증키를 확인해 주세요. 방금 발급받았다면 적용까지 시간이 걸릴 수 있습니다.";

    static Page parse(String body) throws ApiException {
        String t = body.trim();
        try {
            if (t.startsWith("{")) return fromJson(new JSONObject(t));
        } catch (JSONException e) {
            throw new ApiException("충전소 서버의 답을 읽지 못했습니다.");
        }
        if (t.contains("SERVICE_KEY") || t.contains("SERVICE KEY") || t.contains("Unauthorized") || t.contains("ACCESS_DENIED"))
            throw new ApiException(BAD_KEY);
        if (t.contains("LIMITED_NUMBER")) throw new ApiException("오늘 쓸 수 있는 조회 횟수를 넘었습니다.");
        if (t.contains("<item>") || t.contains("<totalCount>")) return fromXml(t);
        throw new ApiException("충전소 서버의 답을 읽지 못했습니다.");
    }

    private static Page fromJson(JSONObject o) throws JSONException, ApiException {
        if (o.optJSONObject("response") != null) o = o.getJSONObject("response");
        JSONObject head = o.optJSONObject("header") != null ? o.getJSONObject("header") : o;
        String code = head.optString("resultCode", "00");
        if (code.equals("30") || code.equals("31") || code.equals("20")) throw new ApiException(BAD_KEY);
        if (code.equals("22")) throw new ApiException("오늘 쓸 수 있는 조회 횟수를 넘었습니다.");
        if (!code.equals("00") && !code.equals("0")) throw new ApiException("충전소 서버 오류입니다 (" + code + ").");
        JSONObject b = o.optJSONObject("body") != null ? o.getJSONObject("body") : o;
        Page p = new Page();
        p.total = b.optInt("totalCount");
        Object items = b.opt("items");
        if (items instanceof JSONObject) items = ((JSONObject) items).opt("item");
        if (items instanceof JSONArray) {
            JSONArray a = (JSONArray) items;
            for (int n = 0; n < a.length(); n++) p.items.add(a.getJSONObject(n));
        } else if (items instanceof JSONObject) {
            p.items.add((JSONObject) items);
        }
        return p;
    }

    private static final Pattern ITEM = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL);
    private static final Pattern FIELD = Pattern.compile("<(\\w+)>([^<]*)</\\1>");

    private static Page fromXml(String t) throws ApiException {
        Page p = new Page();
        Matcher total = Pattern.compile("<totalCount>(\\d+)<").matcher(t);
        if (total.find()) p.total = Integer.parseInt(total.group(1));
        Matcher item = ITEM.matcher(t);
        try {
            while (item.find()) {
                JSONObject o = new JSONObject();
                Matcher f = FIELD.matcher(item.group(1));
                while (f.find()) o.put(f.group(1), f.group(2).replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&"));
                p.items.add(o);
            }
        } catch (JSONException e) {
            throw new ApiException("충전소 서버의 답을 읽지 못했습니다.");
        }
        return p;
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        return out.toString("UTF-8");
    }

    private static String squeeze(String s) { return s.replaceAll("\\s+", "").toLowerCase(); }

    private static String encode(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (java.io.UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }
}
