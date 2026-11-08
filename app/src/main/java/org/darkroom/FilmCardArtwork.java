/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** Original small illustrations for the built-in film cards. */
final class FilmCardArtwork {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    boolean draw(Canvas canvas, String art, float left, float top, float right, float bottom) {
        if (!"gold200".equals(art) && !"tmax400".equals(art) && !"portra400".equals(art)
                && !"cine800t".equals(art) && !"colorplus200".equals(art)
                && !"vista100".equals(art) && !"hp5plus400".equals(art)
                && !"ultramax400".equals(art)) return false;
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        canvas.translate(left, top);
        canvas.scale((right - left) / 100f, (bottom - top) / 60f);
        if ("gold200".equals(art)) {
            background(canvas, 0xFFE8B95B);
            circle(canvas, 0xFFFFE7AA, 69, 24, 16);
            polygon(canvas, 0xFFC67A35, 0, 49, 31, 31, 58, 60, 0, 60);
            polygon(canvas, 0xFF895136, 35, 60, 76, 35, 100, 48, 100, 60);
        } else if ("tmax400".equals(art)) {
            background(canvas, 0xFFD8D8D5);
            polygon(canvas, 0xFF9A9B9A, 0, 60, 0, 38, 42, 0, 58, 0);
            polygon(canvas, 0xFF55595B, 10, 60, 73, 0, 91, 0, 28, 60);
            polygon(canvas, 0xFF24282A, 48, 60, 100, 10, 100, 31, 69, 60);
        } else if ("portra400".equals(art)) {
            background(canvas, 0xFFF0D6CA);
            circle(canvas, 0xFFF8E9DB, 68, 21, 17);
            polygon(canvas, 0xFFD7978F, 0, 51, 24, 29, 52, 48, 71, 35, 100, 60, 0, 60);
            polygon(canvas, 0xFFB67978, 0, 60, 34, 45, 59, 60);
        } else if ("cine800t".equals(art)) {
            background(canvas, 0xFF193C50);
            circle(canvas, 0xFFE79168, 72, 17, 7);
            rect(canvas, 0xFF28586A, 0, 38, 100, 60);
            rect(canvas, 0xFF102B3B, 7, 24, 23, 60);
            rect(canvas, 0xFF102B3B, 30, 30, 47, 60);
            rect(canvas, 0xFF102B3B, 55, 22, 68, 60);
            rect(canvas, 0xFF102B3B, 79, 32, 96, 60);
            rect(canvas, 0xFFFFC58C, 13, 30, 16, 34);
            rect(canvas, 0xFF7EC5CB, 36, 36, 39, 40);
            rect(canvas, 0xFFFFC58C, 60, 29, 63, 33);
            rect(canvas, 0xFF7EC5CB, 85, 38, 88, 42);
        } else if ("colorplus200".equals(art)) {
            background(canvas, 0xFFE8CE8F);
            circle(canvas, 0xFFF6E7B8, 24, 18, 12);
            polygon(canvas, 0xFFDB8A52, 0, 52, 28, 35, 56, 60, 0, 60);
            polygon(canvas, 0xFF7D9B7E, 31, 60, 70, 29, 100, 49, 100, 60);
            rect(canvas, 0xFFC36548, 75, 12, 88, 20);
        } else if ("hp5plus400".equals(art)) {
            background(canvas, 0xFFE0E2DD);
            circle(canvas, 0xFFF4F4EF, 71, 16, 11);
            polygon(canvas, 0xFF9CA29D, 0, 49, 28, 27, 55, 52, 73, 33, 100, 54, 100, 60, 0, 60);
            polygon(canvas, 0xFF414B46, 0, 60, 30, 42, 59, 60);
        } else if ("ultramax400".equals(art)) {
            background(canvas, 0xFF8CC7D3);
            circle(canvas, 0xFFFFE598, 75, 16, 11);
            polygon(canvas, 0xFFDBA14D, 0, 48, 29, 29, 56, 52, 78, 35, 100, 50, 100, 60, 0, 60);
            polygon(canvas, 0xFF527D62, 0, 60, 29, 43, 58, 60);
        } else {
            background(canvas, 0xFFBFD4C2);
            circle(canvas, 0xFFFFE4B0, 75, 18, 10);
            polygon(canvas, 0xFF779D81, 0, 47, 33, 25, 68, 52, 100, 31, 100, 60, 0, 60);
            polygon(canvas, 0xFF4F775D, 0, 60, 26, 42, 53, 60);
            polygon(canvas, 0xFFDA8C64, 54, 60, 84, 43, 100, 50, 100, 60);
        }
        canvas.restore();
        return true;
    }

    private void background(Canvas c, int color) { rect(c, color, 0, 0, 100, 60); }
    private void rect(Canvas c, int color, float l, float t, float r, float b) {
        paint.setColor(color);
        c.drawRect(l, t, r, b, paint);
    }
    private void circle(Canvas c, int color, float x, float y, float radius) {
        paint.setColor(color);
        c.drawCircle(x, y, radius, paint);
    }
    private void polygon(Canvas c, int color, float... points) {
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        paint.setColor(color);
        c.drawPath(path, paint);
    }
}
