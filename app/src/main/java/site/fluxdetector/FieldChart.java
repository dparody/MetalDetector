package site.fluxdetector;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

final class FieldChart extends View {
    private static final int GRID = Color.rgb(44, 56, 43);
    private static final int PLOT = Color.rgb(19, 25, 19);
    private final Detector detector;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trace = new Path();
    private final Path area = new Path();
    private final Path diamond = new Path();
    private final float density;
    private final DashPathEffect dashes;
    private String overlay = "Waiting for a signal";
    private long endTime;

    FieldChart(Context context, Detector detector) {
        super(context);
        this.detector = detector;
        density = getResources().getDisplayMetrics().density;
        dashes = new DashPathEffect(new float[] {dp(4), dp(5)}, 0);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("Magnetic field in microteslas over 20 seconds. Amber diamonds mark possible metal.");
    }

    void render(long end, String message) {
        endTime = end;
        overlay = message;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        float top = dp(30);
        float right = width - dp(12);
        float bottom = height - dp(29);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(PLOT);
        canvas.drawRoundRect(0, 0, width, height, dp(8), dp(8), paint);
        if (bottom <= top || right <= dp(56)) return;

        long startTime = endTime - Detector.WINDOW_MS;
        float low = Float.POSITIVE_INFINITY;
        float high = 0;
        for (Detector.Point point : detector.points) {
            if (point.time < startTime) continue;
            low = Math.min(low, point.field);
            high = Math.max(high, point.field);
        }
        if (low == Float.POSITIVE_INFINITY) {
            low = 0;
            high = 100;
        } else {
            if (!Float.isNaN(detector.baseline)) {
                low = Math.min(low, detector.baseline);
                high = Math.max(high, detector.baseline);
            }
            float padding = Math.max(4, (high - low) * .15f);
            low = Math.max(0, low - padding);
            high += padding;
        }
        float step = niceStep((high - low) / 5);
        low = (float) Math.floor(low / step) * step;
        high = (float) Math.ceil(high / step) * step;
        float left = dp(high >= 1000 ? 52 : 40);
        float yScale = (bottom - top) / (high - low);
        float xScale = (right - left) / Detector.WINDOW_MS;

        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(dp(11));
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setStrokeWidth(dp(1));
        paint.setColor(MainActivity.SECONDARY);
        canvas.drawText("µT", left - dp(7), dp(17), paint);
        for (float tick = low; tick <= high; tick += step) {
            float y = bottom - (tick - low) * yScale;
            paint.setColor(GRID);
            canvas.drawLine(left, y, right, y, paint);
            paint.setColor(MainActivity.SECONDARY);
            canvas.drawText(Integer.toString(Math.round(tick)), left - dp(7), y + dp(4), paint);
        }
        int secondsPerTick = width >= dp(430) ? 5 : 10;
        for (int seconds = -20; seconds <= 0; seconds += secondsPerTick) {
            float x = right + seconds * 1000 * xScale;
            paint.setColor(GRID);
            canvas.drawLine(x, top, x, bottom, paint);
            paint.setColor(MainActivity.SECONDARY);
            paint.setTextAlign(seconds == -20 ? Paint.Align.LEFT :
                    seconds == 0 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            canvas.drawText(seconds == 0 ? "Now" : "−" + Math.abs(seconds) + " s", x, bottom + dp(18), paint);
        }

        if (overlay != null) {
            drawOverlay(canvas, (left + right) / 2, (top + bottom) / 2);
            return;
        }

        canvas.save();
        canvas.clipRect(left, top, right + dp(5), bottom);
        if (!Float.isNaN(detector.baseline)) {
            float y = bottom - (detector.baseline - low) * yScale;
            paint.setColor(Color.rgb(113, 137, 98));
            paint.setPathEffect(dashes);
            canvas.drawLine(left, y, right, y, paint);
            paint.setPathEffect(null);
        }

        trace.rewind();
        Detector.Point previous = null;
        float firstX = 0;
        float lastX = 0;
        float lastY = 0;
        boolean continuous = true;
        for (Detector.Point point : detector.points) {
            if (point.time < startTime) continue;
            float x = left + (point.time - startTime) * xScale;
            float y = bottom - (point.field - low) * yScale;
            if (previous == null) {
                firstX = x;
                trace.moveTo(x, y);
            } else if (point.time - previous.time > 750) {
                continuous = false;
                trace.moveTo(x, y);
            } else {
                trace.lineTo(x, y);
            }
            previous = point;
            lastX = x;
            lastY = y;
        }
        if (previous != null) {
            if (continuous) {
                area.set(trace);
                area.lineTo(lastX, bottom);
                area.lineTo(firstX, bottom);
                area.close();
                paint.setShader(new LinearGradient(0, top, 0, bottom,
                        0x48a5ec50, 0x08a5ec50, Shader.TileMode.CLAMP));
                canvas.drawPath(area, paint);
                paint.setShader(null);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(MainActivity.LIME);
            canvas.drawPath(trace, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(lastX, lastY, dp(3), paint);
        }

        for (Detector.Spike spike : detector.spikes) {
            if (spike.time < startTime) continue;
            float x = left + (spike.time - startTime) * xScale;
            float y = bottom - (spike.field - low) * yScale;
            float size = dp(5);
            paint.setColor(0xffba8b55);
            paint.setStrokeWidth(dp(1));
            paint.setPathEffect(dashes);
            canvas.drawLine(x, y, x, bottom, paint);
            paint.setPathEffect(null);
            paint.setColor(MainActivity.AMBER);
            diamond.rewind();
            diamond.moveTo(x, y - size);
            diamond.lineTo(x + size, y);
            diamond.lineTo(x, y + size);
            diamond.lineTo(x - size, y);
            diamond.close();
            canvas.drawPath(diamond, paint);
        }
        canvas.restore();
    }

    private void drawOverlay(Canvas canvas, float x, float y) {
        paint.setColor(PLOT);
        canvas.drawRoundRect(x - dp(103), y - dp(36), x + dp(103), y + dp(37), dp(12), dp(12), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(0xff638050);
        canvas.drawCircle(x, y - dp(13), dp(17), paint);
        canvas.drawCircle(x, y - dp(13), dp(10), paint);
        paint.setColor(MainActivity.LIME);
        canvas.drawLine(x, y - dp(13), x + dp(15), y - dp(20), paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(x, y - dp(13), dp(2), paint);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(dp(14));
        paint.setColor(MainActivity.TEXT);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(overlay, x, y + dp(25), paint);
    }

    private static float niceStep(float range) {
        float base = (float) Math.pow(10, Math.floor(Math.log10(range)));
        float value = range / base;
        return base * (value <= 1 ? 1 : value <= 2 ? 2 : value <= 5 ? 5 : 10);
    }

    private float dp(float value) {
        return density * value;
    }
}
