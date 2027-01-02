package kr.evmap;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONException;

public final class MainActivity extends Activity implements PlanView.Listener {
    private Store store;
    private PlanView map;
    private TextView head, info, hint;
    private LinearLayout tools, list;
    private Button editButton;
    private float dp;
    private boolean loading;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        dp = getResources().getDisplayMetrics().density;

        LinearLayout page = column();
        page.setPadding(px(16), px(16), px(16), px(32));
        head = text(24, R.color.ink, true);
        info = text(14, R.color.soft, false);
        page.addView(head);
        page.addView(info);

        map = new PlanView(this, this);
        LinearLayout.LayoutParams room = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        room.setMargins(0, px(12), 0, px(8));
        page.addView(map, room);
        hint = text(13, R.color.soft, false);
        page.addView(hint);
        tools = column();
        page.addView(tools);

        LinearLayout bar = row();
        bar.addView(button("새로고침", v -> refresh()), even());
        editButton = button("배치도 편집", v -> { map.edit = !map.edit; map.selected = null; show(); });
        bar.addView(editButton, even());
        bar.addView(button("설정", v -> settings()), even());
        page.addView(bar);
        list = column();
        page.addView(list);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.ground));
        scroll.setFitsSystemWindows(true);
        scroll.addView(page);
        setContentView(scroll);
        map.plan = store.plan();
        map.edit = saved != null && saved.getBoolean("edit");
        show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("edit", map.edit);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!store.apiKey().isEmpty() && !store.stations().isEmpty()) refresh();
    }

    // ---- What is on the screen

    private void show() {
        List<Charger> chargers = store.chargers();
        int[] n = MapWidget.count(chargers);
        map.now = MapWidget.byKey(chargers);
        map.invalidate();
        head.setText(chargers.isEmpty() ? "충전소 배치도" : "비었음 " + n[0] + " / " + chargers.size());
        info.setText(loading ? "조회 중…" : !store.error().isEmpty() && !store.stations().isEmpty() ? store.error()
                : chargers.isEmpty() ? "설정에서 인증키를 넣고 충전소를 검색해 주세요."
                : "충전 중 " + n[1] + " · 기타 " + n[2] + " · " + store.loadedWords());
        editButton.setText(map.edit ? "편집 끝내기" : "배치도 편집");
        showTools();
        showList(chargers);
    }

    private void showTools() {
        tools.removeAllViews();
        hint.setVisibility(map.edit || map.plan.items.isEmpty() ? View.VISIBLE : View.GONE);
        if (!map.edit) {
            hint.setText("아직 배치도가 비어 있습니다. '배치도 편집'을 눌러 그려 주세요.");
            return;
        }
        Plan.Item i = map.selected;
        if (i == null) {
            hint.setText("빈 칸을 누른 다음 넣을 것을 고르세요. 넣은 것은 끌어서 옮깁니다.");
            strip(button("+ 충전기", v -> add(Plan.SLOT)), button("+ 건물(동)", v -> add(Plan.BUILDING)),
                    button("+ 통로", v -> add(Plan.ROAD)), button("+ 글자", v -> add(Plan.LABEL)));
            if (!store.chargers().isEmpty())
                strip(button("남은 충전기 모두 놓기", v -> placeRest()), button("같은 번호끼리 연결", v -> linkSameNumbers()));
            return;
        }
        Charger c = map.now.get(i.charger);
        hint.setText(!i.isSlot() ? "'" + i.name + "' 선택됨"
                : "충전기 자리 " + i.name + " · " + (c == null ? "아직 연결 안 됨" : c.number() + "번 충전기에 연결됨"));
        if (i.isSlot()) {
            strip(button("충전기 연결", v -> link(i)), button("이름", v -> rename(i)), button("삭제", v -> remove(i)));
        } else {
            strip(button("이름", v -> rename(i)), button("가로 +", v -> size(i, 1, 0)), button("가로 −", v -> size(i, -1, 0)),
                    button("세로 +", v -> size(i, 0, 1)), button("세로 −", v -> size(i, 0, -1)), button("삭제", v -> remove(i)));
        }
    }

    private void showList(List<Charger> chargers) {
        list.removeAllViews();
        if (map.edit) return;
        Map<String, String> names = slotNames();
        for (int state : new int[] {Charger.FREE, Charger.BUSY, Charger.OTHER})
            for (Charger c : chargers) {
                if (c.state() != state) continue;
                TextView t = text(15, state == Charger.FREE ? R.color.free : R.color.ink, state == Charger.FREE);
                t.setText(describe(c, names.get(c.key())));
                t.setPadding(0, px(10), 0, px(10));
                list.addView(t);
            }
    }

    private Map<String, String> slotNames() {
        Map<String, String> names = new java.util.HashMap<>();
        for (Plan.Item i : map.plan.slots()) if (!i.charger.isEmpty()) names.put(i.charger, i.name);
        return names;
    }

    private String describe(Charger c, String slot) {
        StringBuilder s = new StringBuilder(slot == null ? "" : "[" + slot + "] ");
        s.append(c.number()).append("번 충전기 · ").append(c.words());
        if (c.state() == Charger.BUSY && !Charger.when(c.since).isEmpty()) s.append(" (").append(Charger.when(c.since)).append("부터)");
        else if (!Charger.when(c.updated).isEmpty()) s.append(" (").append(Charger.when(c.updated)).append(" 보고)");
        if (!c.place.isEmpty()) s.append("\n").append(c.place);
        if (store.stations().size() > 1) s.append("\n").append(c.station).append(" ").append(c.operator);
        return s.toString();
    }

    // ---- The plan

    @Override public void tapped(Plan.Item item) {
        if (map.edit) { showTools(); return; }
        if (item == null || !item.isSlot()) return;
        Charger c = map.now.get(item.charger);
        new AlertDialog.Builder(this).setTitle("자리 " + item.name)
                .setMessage(c == null ? "아직 충전기와 연결되지 않은 자리입니다." : describe(c, null))
                .setPositiveButton("확인", null).show();
    }

    @Override public void changed() {
        store.plan(map.plan);
        show();
        MapWidget.drawAll(this, false);
    }

    private void add(String kind) {
        int[] at = map.plan.emptyFrom(map.cursor[0], map.cursor[1]);
        if (at == null) { say("빈 칸이 없습니다."); return; }
        if (kind.equals(Plan.SLOT)) {
            put(new Plan.Item(kind, at[0], at[1], 1, 1, map.plan.nextNumber()));
            return;
        }
        boolean building = kind.equals(Plan.BUILDING), road = kind.equals(Plan.ROAD);
        ask(building ? "건물 이름 (예: 101동)" : road ? "통로 이름 (비워도 됩니다)" : "글자 (예: 입구, 승강기)", "", road, name -> {
            Plan.Item i = new Plan.Item(kind, at[0], at[1], building ? 4 : road ? 6 : 3, building ? 3 : 1, name);
            put(i);
            map.selected = i;
            show();
        });
    }

    private void put(Plan.Item i) {
        map.plan.items.add(i);
        // The next one goes beside it.
        map.cursor = new int[] {Math.min(Plan.COLS - 1, i.x + i.w), i.y};
        changed();
    }

    private void placeRest() {
        Map<String, String> names = slotNames();
        int n = 0;
        for (Charger c : store.chargers()) {
            if (names.containsKey(c.key())) continue;
            int[] at = map.plan.emptyFrom(map.cursor[0], map.cursor[1]);
            if (at == null) break;
            Plan.Item i = new Plan.Item(Plan.SLOT, at[0], at[1], 1, 1, c.number());
            i.charger = c.key();
            map.plan.items.add(i);
            n++;
        }
        changed();
        say(n == 0 ? "모든 충전기가 이미 배치도에 있습니다." : n + "기를 놓았습니다. 실제 위치로 끌어서 옮겨 주세요.");
    }

    /** Only on a tap, since the numbers on the wall can differ from those in the data. */
    private void linkSameNumbers() {
        Map<String, String> names = slotNames();
        List<Charger> rest = new ArrayList<>();
        for (Charger c : store.chargers()) if (!names.containsKey(c.key())) rest.add(c);
        int n = 0;
        for (Plan.Item i : map.plan.slots()) {
            if (!i.charger.isEmpty()) continue;
            for (Charger c : rest) if (c.number().equals(i.name)) {
                i.charger = c.key();
                rest.remove(c);
                n++;
                break;
            }
        }
        changed();
        say(n == 0 ? "번호가 같은 자리와 충전기가 없습니다." : n + "자리를 같은 번호의 충전기와 연결했습니다.");
    }

    private void link(Plan.Item i) {
        List<Charger> chargers = store.chargers();
        if (chargers.isEmpty()) { say("먼저 설정에서 충전소를 연결해 주세요."); return; }
        Map<String, String> names = slotNames();
        String[] rows = new String[chargers.size()];
        for (int n = 0; n < rows.length; n++) rows[n] = describe(chargers.get(n), names.get(chargers.get(n).key()));
        new AlertDialog.Builder(this).setTitle("이 자리의 충전기").setItems(rows, (d, n) -> {
            String key = chargers.get(n).key();
            for (Plan.Item other : map.plan.slots()) if (other.charger.equals(key)) other.charger = "";
            i.charger = key;
            changed();
        }).setNeutralButton("연결 끊기", (d, n) -> { i.charger = ""; changed(); }).setNegativeButton("취소", null).show();
    }

    private void rename(Plan.Item i) { ask("이름", i.name, true, s -> { i.name = s; changed(); }); }

    private void size(Plan.Item i, int w, int h) { i.w += w; i.h += h; i.clamp(); changed(); }

    private void remove(Plan.Item i) { map.plan.items.remove(i); map.selected = null; changed(); }

    // ---- Settings

    private void settings() {
        new AlertDialog.Builder(this).setTitle("설정").setItems(new String[] {
                "1. 인증키 " + (store.apiKey().isEmpty() ? "넣기" : "바꾸기"), "2. 충전소 검색", "인증키 신청 페이지 열기",
                "배치도 복사 (보관용)", "배치도 붙여넣기"}, (d, n) -> {
            if (n == 0) askKey();
            else if (n == 1) search();
            else if (n == 2) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.data.go.kr/data/15076352/openapi.do")));
            else if (n == 3) copyPlan();
            else pastePlan();
        }).show();
    }

    private void askKey() {
        EditText e = field("", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        new AlertDialog.Builder(this).setTitle("공공데이터포털 인증키").setMessage("이 폰에만 저장됩니다.").setView(boxed(e))
                .setPositiveButton("저장", (d, n) -> {
                    if (e.getText().toString().trim().isEmpty()) return;
                    store.apiKey(e.getText().toString());
                    if (store.stations().isEmpty()) search(); else refresh();
                }).setNegativeButton("취소", null).show();
    }

    private void search() {
        if (store.apiKey().isEmpty()) { askKey(); return; }
        ask("아파트 이름이나 도로명 주소 (인천)", "", false, words -> {
            AlertDialog wait = new AlertDialog.Builder(this).setTitle("검색 중").setMessage("인천 전체에서 찾습니다. 1~2분 걸릴 수 있습니다.")
                    .setCancelable(false).show();
            new Thread(() -> {
                List<Station> found = null;
                String error = null;
                try {
                    found = new Api(store.apiKey()).search(words, (done, all) ->
                            runOnUiThread(() -> wait.setMessage("인천 전체에서 찾는 중 " + done + "/" + all)));
                } catch (Api.ApiException e) {
                    error = e.getMessage();
                } catch (RuntimeException e) {
                    error = "충전소 서버의 답을 읽지 못했습니다.";
                }
                final List<Station> result = found;
                final String why = error;
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    wait.dismiss();
                    if (why != null) tell("검색하지 못했습니다", why);
                    else if (result.isEmpty()) tell("결과 없음", "'" + words + "'에 맞는 충전소가 없습니다. 이름을 짧게 줄여 다시 찾아보세요.");
                    else pick(result);
                });
            }).start();
        });
    }

    private void pick(List<Station> found) {
        String[] rows = new String[found.size()];
        for (int n = 0; n < rows.length; n++) {
            Station s = found.get(n);
            rows[n] = s.name + " · " + s.count + "기\n" + s.operator + "\n" + s.address;
        }
        Set<Integer> on = new HashSet<>();
        boolean[] ticks = new boolean[rows.length];
        if (rows.length == 1) { ticks[0] = true; on.add(0); }
        new AlertDialog.Builder(this).setTitle("우리 충전소를 고르세요")
                .setMultiChoiceItems(rows, ticks, (d, n, yes) -> { if (yes) on.add(n); else on.remove(n); })
                .setPositiveButton("연결", (d, n) -> {
                    List<Station> mine = new ArrayList<>();
                    for (int k = 0; k < found.size(); k++) if (on.contains(k)) mine.add(found.get(k));
                    if (mine.isEmpty()) return;
                    store.stations(mine);
                    refresh();
                }).setNegativeButton("취소", null).show();
    }

    private void refresh() {
        if (loading) return;
        if (store.stations().isEmpty()) { settings(); return; }
        loading = true;
        show();
        new Thread(() -> {
            Refresher.run(getApplicationContext());
            runOnUiThread(() -> { loading = false; if (!isDestroyed()) show(); });
        }).start();
    }

    private void copyPlan() {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("배치도", map.plan.toJson()));
        say("배치도를 복사했습니다. 메모장 등에 붙여 두세요.");
    }

    private void pastePlan() {
        EditText e = field("", InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMaxLines(6);
        new AlertDialog.Builder(this).setTitle("배치도 붙여넣기").setMessage("지금 배치도를 대신합니다.").setView(boxed(e))
                .setPositiveButton("적용", (d, n) -> {
                    try {
                        map.plan = Plan.fromJson(e.getText().toString());
                        map.selected = null;
                        changed();
                    } catch (JSONException x) { tell("적용하지 못했습니다", "배치도 글이 아닙니다. 지금 배치도는 그대로입니다."); }
                }).setNegativeButton("취소", null).show();
    }

    // ---- Small parts

    private interface Answer { void is(String s); }

    private void ask(String title, String old, boolean emptyOk, Answer then) {
        EditText e = field(old, 0);
        new AlertDialog.Builder(this).setTitle(title).setView(boxed(e)).setPositiveButton("확인", (d, n) -> {
            String s = e.getText().toString().trim();
            if (!s.isEmpty() || emptyOk) then.is(s);
        }).setNegativeButton("취소", null).show();
    }

    private EditText field(String old, int type) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | type);
        e.setText(old);
        e.setSelection(old.length());
        return e;
    }

    private View boxed(View v) {
        LinearLayout l = column();
        l.setPadding(px(20), px(8), px(20), 0);
        l.addView(v);
        return l;
    }

    private void tell(String title, String words) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(words).setPositiveButton("확인", null).show();
    }

    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int px(float n) { return Math.round(n * dp); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams even() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1); }

    private void strip(Button... buttons) {
        LinearLayout l = row();
        for (Button b : buttons) l.addView(b);
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.addView(l);
        tools.addView(s);
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private TextView text(int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(getColor(color));
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }
}
