package com.rr6.recomp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the page the app shows before there is a game, like the window of the
 * Mac app (macos/app.mm, SetupView): same sizes, colours and texts' places. All
 * measures are in that window's points, 760 x 500; a wider screen makes the
 * page wider.
 */
final class SetupPainter {
    static final int LIME = 0xFFBFF52E;
    static final int INK = 0xFF16191D;
    static final int ROW = 0xFF2C333A;
    static final int QUIET = 0xFF9EA8AD;
    static final int WHITE = 0xFFFFFFFF;

    enum State { OPEN, BUSY, DONE, PROBLEM }

    static final class Line {
        final String text;
        final String detail;
        final State state;
        final double fraction;  // while busy; negative = unknown

        Line(String text, String detail, State state) {
            this(text, detail, state, -1);
        }

        Line(String text, String detail, State state, double fraction) {
            this.text = text;
            this.detail = detail;
            this.state = state;
            this.fraction = fraction;
        }
    }

    String heading = "";
    String message = "";
    List<Line> lines = new ArrayList<>();

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint type = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface semibold;

    SetupPainter(Typeface semibold) {
        this.semibold = semibold;
        stroke.setStyle(Paint.Style.STROKE);
    }

    /** Pixels per point. */
    static float unit(int width, int height) {
        return Math.min(width / 760f, height / 500f);
    }

    void draw(Canvas canvas, int pixelWidth, int pixelHeight) {
        canvas.drawColor(INK);
        float u = unit(pixelWidth, pixelHeight);
        canvas.save();
        canvas.scale(u, u);
        float page = pixelWidth / u;
        float bottom = pixelHeight / u;

        // The honeycomb of the game's menus, barely visible.
        int rows = (int) Math.ceil(bottom / 76) + 1;
        for (int column = 0; column < 7; column++) {
            stroke.setColor((Math.round(255 * 0.012f * (column + 1)) << 24) | (LIME & 0xFFFFFF));
            stroke.setStrokeWidth(1);
            for (int row = 0; row < rows; row++) {
                canvas.drawPath(hexagon(page - 330 + column * 66,
                        -10 + row * 76 + (column % 2) * 38, 40), stroke);
            }
        }

        float width = page - 80;
        text(canvas, heading, 40, 38, 28, WHITE, true);
        fill.setColor(LIME);
        canvas.drawRect(40, 80, 150, 84, fill);
        float y = 100;
        for (String part : wrap(message, 15, width, 3)) {
            text(canvas, part, 40, y, 15, QUIET, false);
            y += 19;
        }

        y = 176;
        for (Line line : lines) {
            boolean active = line.state == State.BUSY || line.state == State.PROBLEM;
            fill.setColor(active ? ROW : (Math.round(255 * 0.45f) << 24) | (ROW & 0xFFFFFF));
            canvas.drawRoundRect(40, y, 40 + width, y + 56, 6, 6, fill);
            mark(canvas, line.state, 70, y + 28);
            boolean percent = line.state == State.BUSY && line.fraction >= 0;
            text(canvas, line.text, 98, y + 9, 16, WHITE, true);
            text(canvas, wrap(line.detail, 12.5f, width - 76, 1).get(0), 98, y + 31, 12.5f, QUIET,
                    false);
            if (percent) {
                String value = Math.round(100 * Math.min(line.fraction, 1)) + "%";
                setType(16, LIME, true);
                text(canvas, value, page - 54 - type.measureText(value), y + 9, 16, LIME, true);
                fill.setColor(LIME);
                canvas.drawRect(40, y + 53, 40 + (float) (width * Math.min(line.fraction, 1)),
                        y + 56, fill);
            }
            y += 64;
        }
        canvas.restore();
    }

    private void mark(Canvas canvas, State state, float x, float y) {
        Path hexagon = hexagon(x, y, 13);
        int colour = state == State.OPEN ? QUIET : LIME;
        if (state == State.DONE) {
            fill.setColor(colour);
            canvas.drawPath(hexagon, fill);
            Path tick = new Path();
            tick.moveTo(x - 5, y);
            tick.lineTo(x - 1, y + 4);
            tick.lineTo(x + 6, y - 5);
            stroke.setColor(INK);
            stroke.setStrokeWidth(2.5f);
            canvas.drawPath(tick, stroke);
            return;
        }
        stroke.setColor(colour);
        stroke.setStrokeWidth(2);
        canvas.drawPath(hexagon, stroke);
        if (state == State.PROBLEM) {
            setType(15, LIME, true);
            text(canvas, "!", x - type.measureText("!") / 2, y - 9, 15, LIME, true);
        }
    }

    private static Path hexagon(float x, float y, float radius) {
        Path path = new Path();
        for (int i = 0; i < 6; i++) {
            float px = x + radius * (float) Math.cos(i * Math.PI / 3);
            float py = y + radius * (float) Math.sin(i * Math.PI / 3);
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.close();
        return path;
    }

    private void setType(float size, int colour, boolean bold) {
        type.setTextSize(size);
        type.setColor(colour);
        type.setTypeface(bold ? semibold : regular);
    }

    /** With the top of the line at y, as the Mac places it. */
    private void text(Canvas canvas, String text, float x, float y, float size, int colour,
                      boolean bold) {
        setType(size, colour, bold);
        canvas.drawText(text, x, y + size * 0.97f, type);
    }

    private List<String> wrap(String text, float size, float width, int most) {
        setType(size, QUIET, false);
        List<String> result = new ArrayList<>();
        String current = "";
        for (String word : text.split("\\s+")) {
            String longer = current.isEmpty() ? word : current + " " + word;
            if (type.measureText(longer) <= width || current.isEmpty()) {
                current = longer;
            } else if (result.size() == most - 1) {
                result.add(current + "\u2026");
                return result;
            } else {
                result.add(current);
                current = word;
            }
        }
        result.add(current);
        return result;
    }
}
