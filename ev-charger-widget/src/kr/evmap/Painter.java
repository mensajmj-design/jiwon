package kr.evmap;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import java.util.Map;

/** Draws the plan, for the widget's picture and for the app's screen alike. */
final class Painter {
    /** Where the grid lies in the drawing. */
    static final class Frame {
        float cell, left, top;
        int x0, y0, cols, rows;

        float px(float x) { return left + (x - x0) * cell; }
        float py(float y) { return top + (y - y0) * cell; }
        int cellX(float px) { return clamp((int) Math.floor((px - left) / cell) + x0, Plan.COLS); }
        int cellY(float py) { return clamp((int) Math.floor((py - top) / cell) + y0, Plan.ROWS); }
        private static int clamp(int v, int n) { return Math.max(0, Math.min(n - 1, v)); }
    }

    private final float dp;
    private final int floor, road, building, buildingInk, ink, line, free, freeInk, busy, busyInk, other, otherInk, accent;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

    Painter(float density, boolean dark) {
        dp = density;
        floor = dark ? 0xFF232A32 : 0xFFEDF1F4;
        road = dark ? 0xFF343D47 : 0xFFD9E0E6;
        building = dark ? 0xFF465768 : 0xFFB9C7D4;
        buildingInk = dark ? 0xFFF2F6FA : 0xFF1B2A38;
        ink = dark ? 0xFFE6ECF2 : 0xFF2A3643;
        line = dark ? 0xFF3A444F : 0xFFD3DAE0;
        free = dark ? 0xFF4FD08B : 0xFF0B7A43;
        freeInk = dark ? 0xFF06341C : 0xFFFFFFFF;
        busy = dark ? 0xFFE0645C : 0xFFC4362E;
        busyInk = dark ? 0xFF2B0705 : 0xFFFFFFFF;
        other = dark ? 0xFF5D6874 : 0xFF77838F;
        otherInk = 0xFFFFFFFF;
        accent = dark ? 0xFF7DB7FF : 0xFF1261C9;
        stroke.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
    }

    /** The whole grid while editing, else only the part in use, as large as it fits. */
    Frame frame(float w, float h, Plan plan, boolean whole) {
        Frame f = new Frame();
        int x0 = 0, y0 = 0, x1 = Plan.COLS, y1 = Plan.ROWS;
        if (!whole && !plan.items.isEmpty()) {
            x0 = Plan.COLS; y0 = Plan.ROWS; x1 = 0; y1 = 0;
            for (Plan.Item i : plan.items) {
                x0 = Math.min(x0, i.x); y0 = Math.min(y0, i.y);
                x1 = Math.max(x1, i.x + i.w); y1 = Math.max(y1, i.y + i.h);
            }
        }
        f.x0 = x0; f.y0 = y0; f.cols = x1 - x0; f.rows = y1 - y0;
        float pad = whole ? 0 : 6 * dp;
        f.cell = Math.min((w - 2 * pad) / f.cols, (h - 2 * pad) / f.rows);
        if (!whole) f.cell = Math.min(f.cell, 48 * dp);
        f.left = (w - f.cell * f.cols) / 2;
        f.top = (h - f.cell * f.rows) / 2;
        return f;
    }

    void draw(Canvas c, float w, float h, Plan plan, Map<String, Charger> now, boolean edit, Plan.Item selected, int[] cursor) {
        Frame f = frame(w, h, plan, edit);
        fill.setColor(floor);
        c.drawRoundRect(new RectF(0, 0, w, h), 12 * dp, 12 * dp, fill);
        if (edit) grid(c, f);
        else if (plan.items.isEmpty()) words(c, new RectF(0, 0, w, h), "앱에서 배치도를 그려 주세요", ink, 15 * dp, false);
        for (String kind : new String[] {Plan.ROAD, Plan.BUILDING, Plan.LABEL, Plan.SLOT})
            for (Plan.Item i : plan.items) if (i.kind.equals(kind)) item(c, f, i, now);
        if (selected != null) outline(c, f, selected.x, selected.y, selected.w, selected.h, false);
        else if (edit && cursor != null) outline(c, f, cursor[0], cursor[1], 1, 1, true);
    }

    private void grid(Canvas c, Frame f) {
        stroke.setColor(line);
        stroke.setStrokeWidth(Math.max(1, dp / 2));
        for (int x = 0; x <= Plan.COLS; x++) c.drawLine(f.px(x), f.py(0), f.px(x), f.py(Plan.ROWS), stroke);
        for (int y = 0; y <= Plan.ROWS; y++) c.drawLine(f.px(0), f.py(y), f.px(Plan.COLS), f.py(y), stroke);
    }

    private void outline(Canvas c, Frame f, int x, int y, int w, int h, boolean dashed) {
        stroke.setColor(accent);
        stroke.setStrokeWidth(2.5f * dp);
        stroke.setPathEffect(dashed ? new DashPathEffect(new float[] {4 * dp, 3 * dp}, 0) : null);
        c.drawRoundRect(new RectF(f.px(x), f.py(y), f.px(x + w), f.py(y + h)), 4 * dp, 4 * dp, stroke);
        stroke.setPathEffect(null);
    }

    private void item(Canvas c, Frame f, Plan.Item i, Map<String, Charger> now) {
        float gap = f.cell * 0.06f;
        RectF r = new RectF(f.px(i.x) + gap, f.py(i.y) + gap, f.px(i.x + i.w) - gap, f.py(i.y + i.h) - gap);
        if (i.isSlot()) {
            slot(c, r, i, now.get(i.charger));
        } else if (i.kind.equals(Plan.LABEL)) {
            words(c, r, i.name, ink, 0.62f * f.cell, false);
        } else {
            boolean b = i.kind.equals(Plan.BUILDING);
            fill.setColor(b ? building : road);
            float round = b ? 5 * dp : 2 * dp;
            c.drawRoundRect(r, round, round, fill);
            words(c, r, i.name, b ? buildingInk : ink, (b ? 0.8f : 0.55f) * f.cell, b);
        }
    }

    /** Free is a green disc, in use a red square, the rest a grey square with a slash: never by color alone. */
    private void slot(Canvas c, RectF r, Plan.Item i, Charger now) {
        int state = now == null ? -1 : now.state();
        if (state == -1) {
            stroke.setColor(other);
            stroke.setStrokeWidth(1.2f * dp);
            stroke.setPathEffect(new DashPathEffect(new float[] {3 * dp, 2 * dp}, 0));
            c.drawRoundRect(r, r.width() * 0.2f, r.width() * 0.2f, stroke);
            stroke.setPathEffect(null);
            words(c, r, i.name, ink, 0.55f * r.width(), true);
            return;
        }
        fill.setColor(state == Charger.FREE ? free : state == Charger.BUSY ? busy : other);
        float round = state == Charger.FREE ? r.width() / 2 : r.width() * 0.18f;
        c.drawRoundRect(r, round, round, fill);
        int on = state == Charger.FREE ? freeInk : state == Charger.BUSY ? busyInk : otherInk;
        if (state == Charger.OTHER) {
            stroke.setColor((on & 0xFFFFFF) | 0x60000000);
            stroke.setStrokeWidth(1.5f * dp);
            float in = r.width() * 0.14f;
            c.drawLine(r.left + in, r.bottom - in, r.right - in, r.top + in, stroke);
        }
        words(c, r, i.name, on, 0.58f * r.width(), true);
    }

    private void words(Canvas c, RectF r, String s, int color, float size, boolean bold) {
        if (s.isEmpty()) return;
        text.setColor(color);
        text.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        size = Math.min(size, 20 * dp);
        text.setTextSize(size);
        float room = r.width() * 0.92f, wide = text.measureText(s);
        if (wide > room) text.setTextSize(Math.max(size * 0.6f, size * room / wide));
        CharSequence cut = TextUtils.ellipsize(s, text, r.width(), TextUtils.TruncateAt.END);
        c.drawText(cut.toString(), r.centerX(), r.centerY() - (text.ascent() + text.descent()) / 2, text);
    }
}
