package kr.evmap;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.widget.RemoteViews;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MapWidget extends AppWidgetProvider {
    static final String REFRESH = "kr.evmap.REFRESH";

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RefreshJob.schedule(c);
        drawAll(c, false);
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        m.updateAppWidget(id, views(c, options, false));
    }

    @Override public void onDisabled(Context c) { RefreshJob.cancel(c); }

    @Override public void onReceive(Context context, Intent intent) {
        if (!REFRESH.equals(intent.getAction())) {
            super.onReceive(context, intent);
            return;
        }
        final Context c = context.getApplicationContext();
        drawAll(c, true);
        final PendingResult result = goAsync();
        new Thread(() -> {
            try { Refresher.run(c); } finally { if (result != null) result.finish(); }
        }).start();
    }

    static void drawAll(Context c, boolean loading) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, MapWidget.class)))
            m.updateAppWidget(id, views(c, m.getAppWidgetOptions(id), loading));
    }

    static RemoteViews views(Context c, Bundle options, boolean loading) {
        Store store = new Store(c);
        Plan plan = store.plan();
        List<Charger> chargers = store.chargers();
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);

        // The widget in portrait is as wide as the least width and as high as the greatest height.
        int wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int high = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        if (wide <= 0 || high <= 0) { wide = 340; high = 260; }

        int[] n = count(chargers);
        v.setTextViewText(R.id.free, chargers.isEmpty() ? "충전소" : "비었음 " + n[0]);
        String info;
        if (loading) info = "조회 중…";
        else if (!store.error().isEmpty()) info = store.loadedAt() == 0 ? store.error() : "갱신 실패 · " + store.loadedWords();
        else if (chargers.isEmpty()) info = "앱에서 충전소를 연결해 주세요";
        else if (wide < 320) info = "충전 중 " + n[1] + " · " + store.loadedWords();
        else info = "충전 중 " + n[1] + (n[2] > 0 ? " · 기타 " + n[2] : "") + " · " + store.loadedWords();
        v.setTextViewText(R.id.info, info);

        float density = Math.min(c.getResources().getDisplayMetrics().density, 1400f / Math.max(wide, high));
        int w = Math.round(Math.max(120, wide - 16) * density), h = Math.round(Math.max(60, high - 48) * density);
        if (Build.VERSION.SDK_INT >= 31) {
            v.setIcon(R.id.map, "setImageIcon", Icon.createWithBitmap(picture(plan, chargers, w, h, density, false)),
                    Icon.createWithBitmap(picture(plan, chargers, w, h, density, true)));
        } else {
            v.setImageViewBitmap(R.id.map, picture(plan, chargers, w, h, density, dark(c)));
        }
        v.setContentDescription(R.id.map, spoken(plan, chargers));

        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), flags));
        v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(c, 0, new Intent(c, MapWidget.class).setAction(REFRESH), flags));
        return v;
    }

    private static Bitmap picture(Plan plan, List<Charger> chargers, int w, int h, float density, boolean dark) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Painter(density, dark).draw(new Canvas(b), w, h, plan, byKey(chargers), false, null, null);
        return b;
    }

    private static String spoken(Plan plan, List<Charger> chargers) {
        Map<String, Charger> now = byKey(chargers);
        StringBuilder s = new StringBuilder();
        for (Plan.Item i : plan.slots()) {
            Charger c = now.get(i.charger);
            if (c != null && c.state() == Charger.FREE) s.append(s.length() > 0 ? ", " : "").append(i.name);
        }
        return s.length() == 0 ? "배치도, 빈 자리 없음" : "배치도, 빈 자리 " + s;
    }

    static boolean dark(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    static int[] count(List<Charger> chargers) {
        int[] n = new int[3];
        for (Charger c : chargers) n[c.state()]++;
        return n;
    }

    static Map<String, Charger> byKey(List<Charger> chargers) {
        Map<String, Charger> m = new HashMap<>();
        for (Charger c : chargers) m.put(c.key(), c);
        return m;
    }
}
