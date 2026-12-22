package rs.foto.ram;

/** Računanje veličine tako da se uvek vidi cela slika. */
final class Geometry {
    /** Polaroid: slika w×h u okviru W×H, okrenuta za ugao, sa centrom u (cx, cy). */
    static final class Polaroid {
        float w, h, side, bottom, frameW, frameH, cx, cy, angle;
    }

    private Geometry() {}

    /** Najveća razmera pri kojoj cela slika staje u prostor. */
    static float fit(float boxW, float boxH, float w, float h) {
        return Math.min(boxW / w, boxH / h);
    }

    /** rx i ry su od -1 do 1 i određuju nasumičan pomeraj unutar slobodnog prostora. */
    static Polaroid polaroid(float left, float top, float boxW, float boxH, float iw, float ih,
                             float angle, float rx, float ry) {
        float ref = (iw + ih) / 2;
        float side = ref * 0.05f, bottom = ref * 0.19f;
        float fw = iw + 2 * side, fh = ih + side + bottom;
        double a = Math.toRadians(Math.abs(angle));
        float bw = (float) (fw * Math.cos(a) + fh * Math.sin(a));
        float bh = (float) (fw * Math.sin(a) + fh * Math.cos(a));
        float s = fit(boxW * 0.96f, boxH * 0.96f, bw, bh);
        Polaroid p = new Polaroid();
        p.w = iw * s;
        p.h = ih * s;
        p.side = side * s;
        p.bottom = bottom * s;
        p.frameW = fw * s;
        p.frameH = fh * s;
        p.angle = angle;
        p.cx = left + boxW / 2 + rx * 0.5f * (boxW - bw * s) / 2;
        p.cy = top + boxH / 2 + ry * 0.5f * (boxH - bh * s) / 2;
        return p;
    }
}
