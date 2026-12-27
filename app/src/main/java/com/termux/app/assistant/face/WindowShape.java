package com.termux.app.assistant.face;

/** The terminal's window in the AI page's sheet: a rounded rectangle and the places round it. Pure; pixels. */
final class WindowShape {
    float x, y, w, h, r;

    void set(float x, float y, float w, float h, float r) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.r = Math.min(r, Math.min(w, h) / 2f);
    }

    /** This window {@code t} of the way from {@code a} to {@code b}. */
    void between(WindowShape a, WindowShape b, float t) {
        float u = 1f - t;
        set(u * a.x + t * b.x, u * a.y + t * b.y, u * a.w + t * b.w, u * a.h + t * b.h, u * a.r + t * b.r);
    }

    boolean same(WindowShape o) {
        return x == o.x && y == o.y && w == o.w && h == o.h && r == o.r;
    }

    float length() {
        return 2f * (w - 2 * r + h - 2 * r) + 2f * (float) Math.PI * r;
    }

    /** The point {@code share} (0 to 1) of the way round, clockwise from the top left, {@code out} px outside the outline. */
    void at(float share, float out, float[] point) {
        float arc = (float) Math.PI * r / 2f, across = w - 2 * r, along = h - 2 * r;
        float s = (share - (float) Math.floor(share)) * length();
        for (int side = 0; ; side++) {
            float line = (side & 1) == 0 ? across : along;
            // The outward direction of this side, and the corner it ends in.
            float nx = side == 1 ? 1f : side == 3 ? -1f : 0f, ny = side == 0 ? -1f : side == 2 ? 1f : 0f;
            float cx = side == 0 || side == 1 ? x + w - r : x + r, cy = side == 1 || side == 2 ? y + h - r : y + r;
            if (s <= line || side == 3 && s <= line + 1e-3f) {
                // The side runs a quarter turn clockwise of its outward direction.
                float back = line - s;
                point[0] = cx + nx * (r + out) + ny * back;
                point[1] = cy + ny * (r + out) - nx * back;
                return;
            }
            s -= line;
            if (s <= arc || side == 3) {
                double a = Math.min(1f, r == 0f ? 1f : s / arc) * Math.PI / 2;
                float c = (float) Math.cos(a), n = (float) Math.sin(a);
                point[0] = cx + (nx * c - ny * n) * (r + out);
                point[1] = cy + (ny * c + nx * n) * (r + out);
                return;
            }
            s -= arc;
        }
    }

    /** How far {@code (px, py)} is outside the outline; below 0 inside. */
    float distance(float px, float py) {
        float dx = Math.abs(px - (x + w / 2f)) - (w / 2f - r), dy = Math.abs(py - (y + h / 2f)) - (h / 2f - r);
        float ox = Math.max(dx, 0f), oy = Math.max(dy, 0f);
        return (float) Math.sqrt(ox * ox + oy * oy) + Math.min(Math.max(dx, dy), 0f) - r;
    }

    /** The point of the inner, sharp-cornered core nearest to this one: away from it is away from the window. */
    float coreX(float px) {
        return Math.max(x + r, Math.min(x + w - r, px));
    }

    float coreY(float py) {
        return Math.max(y + r, Math.min(y + h - r, py));
    }
}
