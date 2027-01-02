package kr.evmap;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.HashMap;
import java.util.Map;

/** The plan on the app's screen. While editing, a finger moves things from cell to cell. */
final class PlanView extends View {
    interface Listener {
        void tapped(Plan.Item item);
        void changed();
    }

    Plan plan = new Plan();
    Map<String, Charger> now = new HashMap<>();
    boolean edit;
    Plan.Item selected;
    int[] cursor = {0, 0};

    private final Painter painter;
    private final Listener listener;
    private final int slop;
    private Plan.Item held;
    private float downX, downY;
    private int grabX, grabY;
    private boolean moved;

    PlanView(Context c, Listener l) {
        super(c);
        listener = l;
        painter = new Painter(getResources().getDisplayMetrics().density, MapWidget.dark(c));
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    @Override protected void onMeasure(int w, int h) {
        int wide = MeasureSpec.getSize(w);
        setMeasuredDimension(wide, wide * Plan.ROWS / Plan.COLS);
    }

    @Override protected void onDraw(Canvas c) {
        painter.draw(c, getWidth(), getHeight(), plan, now, edit, edit ? selected : null, cursor);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        Painter.Frame f = painter.frame(getWidth(), getHeight(), plan, edit);
        int x = f.cellX(e.getX()), y = f.cellY(e.getY());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); moved = false;
                // What is selected stays in hand even if something else lies over it.
                held = edit && selected != null && selected.covers(x, y) ? selected : plan.at(x, y);
                if (held != null) { grabX = x - held.x; grabY = y - held.y; }
                if (edit && held != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!edit || held == null) return true;
                if (!moved && Math.hypot(e.getX() - downX, e.getY() - downY) < slop) return true;
                moved = true;
                selected = held;
                int oldX = held.x, oldY = held.y;
                held.x = x - grabX; held.y = y - grabY;
                held.clamp();
                if (held.isSlot() && plan.slotAt(held.x, held.y, held) != null) { held.x = oldX; held.y = oldY; }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if (moved) { listener.changed(); return true; }
                performClick();
                Plan.Item hit = plan.at(x, y);
                if (edit) {
                    selected = hit;
                    if (hit == null) cursor = new int[] {x, y};
                    invalidate();
                }
                listener.tapped(hit);
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (moved) listener.changed();
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() { return super.performClick(); }
}
