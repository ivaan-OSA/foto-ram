package rs.foto.ram;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;

/** Crta tekuću sliku i prelaz na sledeću. Slika se nikad ne seče. */
final class SlideView extends View {
    static final int FADE_MS = 1200, DROP_MS = 1000;

    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint info = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF r = new RectF();
    private final Rect safe = new Rect(); // delovi koje zaklanja izrez za kameru

    private int style = Prefs.FADE;
    private boolean cyrillic;
    private Slide current, previous;
    private float progress = 1;
    private String message = "";
    private ValueAnimator anim;

    SlideView(Context c) {
        super(c);
        setBackgroundColor(Color.BLACK);
        info.setTypeface(Typeface.createFromAsset(c.getAssets(), "fonts/podaci.ttf"));
        info.setColor(Color.WHITE);
        pen.setTypeface(Typeface.createFromAsset(c.getAssets(), "fonts/rukopis.ttf"));
        pen.setColor(0xFF2B2F45);
        pen.setTextAlign(Paint.Align.CENTER);
    }

    void setStyle(int s) {
        if (style == s) return;
        style = s;
        endAnimation();
    }

    void setCyrillic(boolean on) {
        cyrillic = on;
        if (current != null) describe();
        invalidate();
    }

    private void describe() {
        setContentDescription((current.time(cyrillic) + " " + current.place(cyrillic)).trim());
    }

    void setMessage(String m) {
        message = Script.of(cyrillic, m);
        setContentDescription(message);
        invalidate();
    }

    void show(Slide s) {
        endAnimation();
        previous = current;
        current = s;
        message = "";
        describe();
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(style == Prefs.FADE ? FADE_MS : DROP_MS);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> setProgress((float) a.getAnimatedValue()));
        progress = 0;
        anim.start();
    }

    void clear() {
        endAnimation();
        current = null;
        invalidate();
    }

    private void endAnimation() {
        if (anim != null) anim.cancel();
        anim = null;
        setProgress(1);
    }

    void setProgress(float p) {
        progress = p;
        if (p >= 1) previous = null;
        invalidate();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        safe.setEmpty();
        if (Build.VERSION.SDK_INT >= 28) {
            DisplayCutout d = in.getDisplayCutout();
            if (d != null) safe.set(d.getSafeInsetLeft(), d.getSafeInsetTop(), d.getSafeInsetRight(), d.getSafeInsetBottom());
        }
        invalidate();
        return in;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (current == null) {
            drawMessage(c);
            return;
        }
        if (style == Prefs.FADE) {
            float t = progress * progress * (3 - 2 * progress);
            if (previous != null) drawFade(c, previous, 1);
            drawFade(c, current, t);
        } else {
            // prethodna se povlači u crno dok nova pada
            if (previous != null) drawPolaroid(c, previous, 1, Math.max(0, 1 - progress * 1.4f));
            drawPolaroid(c, current, progress, 1);
        }
    }

    private float boxW() { return getWidth() - safe.left - safe.right; }
    private float boxH() { return getHeight() - safe.top - safe.bottom; }

    // ---- fade ----

    private void drawFade(Canvas c, Slide s, float alpha) {
        if (alpha <= 0) return;
        int layer = alpha < 1 ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(alpha * 255)) : -1;
        // zamućena pozadina prekriva ceo ekran
        Bitmap b = s.blur;
        float k = Math.max(getWidth() / (float) b.getWidth(), getHeight() / (float) b.getHeight());
        center(b.getWidth() * k, b.getHeight() * k, getWidth() / 2f, getHeight() / 2f);
        c.drawBitmap(b, null, r, bmp);
        c.drawColor(0x59000000);
        // cela slika, smanjena ili povećana da stane
        k = Geometry.fit(boxW(), boxH(), s.image.getWidth(), s.image.getHeight());
        center(s.image.getWidth() * k, s.image.getHeight() * k, safe.left + boxW() / 2, safe.top + boxH() / 2);
        c.drawBitmap(s.image, null, r, bmp);
        drawInfo(c, s);
        if (layer >= 0) c.restoreToCount(layer);
    }

    private void center(float w, float h, float cx, float cy) {
        r.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
    }

    private void drawInfo(Canvas c, Slide s) {
        float unit = Math.min(getWidth(), getHeight());
        float pad = unit * 0.045f, x = safe.left + pad, y = safe.top + pad;
        float room = boxW() - 2 * pad;
        info.setTextAlign(Paint.Align.LEFT);
        info.setShadowLayer(unit * 0.012f, 0, unit * 0.002f, 0xE6000000);
        y = infoLine(c, s.time(cyrillic), x, y, unit * 0.048f, room);
        infoLine(c, s.place(cyrillic), x, y, unit * 0.040f, room);
        info.clearShadowLayer();
    }

    private float infoLine(Canvas c, String t, float x, float y, float size, float room) {
        if (t.isEmpty()) return y;
        fitText(info, t, size, room);
        float base = y - info.ascent() * 0.85f;
        c.drawText(t, x, base, info);
        return base + info.getTextSize() * 0.55f;
    }

    private static void fitText(Paint p, String t, float size, float room) {
        p.setTextSize(size);
        float w = p.measureText(t);
        if (w > room) p.setTextSize(size * room / w);
    }

    // ---- polaroid ----

    private void drawPolaroid(Canvas c, Slide s, float t, float alpha) {
        if (alpha <= 0) return;
        Geometry.Polaroid p = Geometry.polaroid(safe.left, safe.top, boxW(), boxH(),
                s.image.getWidth(), s.image.getHeight(), s.angle, s.rx, s.ry);
        // pad: ubrzava ka stolu do 0.62, zatim kratko odskoči i smiri se
        float height, land = 0.62f;
        if (t < land) {
            float u = t / land;
            height = 1 - u * u;
        } else {
            float u = (t - land) / (1 - land);
            height = 0.05f * (float) Math.sin(Math.PI * u) * (1 - u);
        }
        float a = alpha * Math.min(1, t * 5);
        int layer = a < 1 ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(a * 255)) : -1;
        int save = c.save();
        c.translate(p.cx, p.cy);
        c.rotate(p.angle + height * (s.angle < 0 ? 22 : -22));
        float scale = 1 + height * 0.55f;
        c.scale(scale, scale);
        float fw = p.frameW, fh = p.frameH, left = -fw / 2, top = -fh / 2;
        // senka se vidi preko prethodne slike, i skuplja se pri padu
        float spread = p.side * (0.35f + 2.2f * height);
        for (int i = 6; i > 0; i--) {
            float e = spread * i / 6;
            fill.setColor(0x14000000);
            r.set(left - e, top - e + spread * 0.4f, left + fw + e, top + fh + e + spread * 0.4f);
            c.drawRoundRect(r, e, e, fill);
        }
        float round = p.side * 0.12f;
        fill.setColor(0xFFF7F4EC);
        r.set(left, top, left + fw, top + fh);
        c.drawRoundRect(r, round, round, fill);
        float px = left + p.side, py = top + p.side;
        r.set(px, py, px + p.w, py + p.h);
        c.drawBitmap(s.image, null, r, bmp);
        fill.setColor(0x30000000);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(Math.max(1, p.side * 0.03f));
        c.drawRect(r, fill);
        fill.setStyle(Paint.Style.FILL);
        drawCaption(c, s, py + p.h, p);
        c.restoreToCount(save);
        if (layer >= 0) c.restoreToCount(layer);
    }

    private void drawCaption(Canvas c, Slide s, float top, Geometry.Polaroid p) {
        String time = s.time(cyrillic), place = s.place(cyrillic);
        float room = p.w * 0.97f, one = p.bottom * 0.52f;
        if (time.isEmpty() || place.isEmpty()) {
            String t = time + place;
            if (t.isEmpty()) return;
            fitText(pen, t, one, room);
            c.drawText(t, 0, middle(top + p.bottom / 2), pen);
            return;
        }
        String joined = time + "  ·  " + place;
        pen.setTextSize(one);
        if (pen.measureText(joined) <= room) {
            c.drawText(joined, 0, middle(top + p.bottom / 2), pen);
            return;
        }
        fitText(pen, time, p.bottom * 0.42f, room);
        c.drawText(time, 0, middle(top + p.bottom * 0.29f), pen);
        fitText(pen, place, p.bottom * 0.42f, room);
        c.drawText(place, 0, middle(top + p.bottom * 0.70f), pen);
    }

    private float middle(float y) {
        return y - (pen.ascent() + pen.descent()) / 2;
    }

    // ---- poruka ----

    private void drawMessage(Canvas c) {
        if (message.isEmpty()) return;
        String[] lines = message.split("\n");
        float size = Math.min(getWidth(), getHeight()) * 0.05f;
        info.setTextAlign(Paint.Align.CENTER);
        float y = getHeight() / 2f - (lines.length - 1) * size * 0.8f;
        for (String l : lines) {
            fitText(info, l, size, getWidth() * 0.88f);
            c.drawText(l, getWidth() / 2f, y, info);
            y += size * 1.6f;
        }
    }
}
