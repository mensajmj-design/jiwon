package kr.evmap;

import android.content.Context;
import java.util.List;

/** Loads the state of the chargers and redraws the widgets. Call it off the main thread. */
final class Refresher {
    /** Null if it went well, else what to tell the person. The last good state stays. */
    static synchronized String run(Context c) {
        Store store = new Store(c);
        String error = null;
        List<Station> stations = store.stations();
        if (store.apiKey().isEmpty() || stations.isEmpty()) {
            error = "앱에서 충전소를 연결해 주세요.";
        } else {
            try {
                List<Charger> now = new Api(store.apiKey()).load(stations);
                // The person may have picked other stations meanwhile: then this answer is for the old ones.
                if (same(stations, store.stations())) {
                    store.stations(stations);
                    store.loaded(now, System.currentTimeMillis());
                }
            } catch (Api.ApiException e) {
                error = e.getMessage();
            } catch (RuntimeException e) {
                error = "충전소 서버의 답을 읽지 못했습니다.";
            }
        }
        if (error != null) store.failed(error);
        MapWidget.drawAll(c, false);
        return error;
    }

    private static boolean same(List<Station> a, List<Station> b) {
        if (a.size() != b.size()) return false;
        for (int n = 0; n < a.size(); n++) if (!a.get(n).id.equals(b.get(n).id)) return false;
        return true;
    }
}
