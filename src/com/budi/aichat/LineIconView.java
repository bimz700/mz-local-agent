package com.budi.aichat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Ikon garis tipis yang digambar sendiri (Canvas/Path), gaya outline
 * konsisten. Menggantikan emoji sebagai ikon UI (de-slop v0.6).
 */
public class LineIconView extends View {
    public static final int MENU = 1;
    public static final int EDIT = 2;
    public static final int SLIDERS = 3;
    public static final int CHIP = 4;
    public static final int IMAGE = 5;
    public static final int AGENT = 6;
    public static final int CAMERA = 7;
    public static final int VIDEO = 8;
    public static final int FILE = 9;
    public static final int CLOSE = 10;
    public static final int PLUS = 11;
    public static final int ARROW_UP = 12;
    public static final int STOP = 13;
    public static final int DOTS = 14;
    public static final int CHEVRON = 15;
    public static final int INFO = 16;

    private final int type;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LineIconView(Context ctx, int type, int color) {
        super(ctx);
        this.type = type;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        fill.setColor(color);
        fill.setStyle(Paint.Style.FILL);
    }

    public void setIconColor(int color) {
        paint.setColor(color);
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float s = Math.min(w, h);
        float cx = w / 2f;
        float cy = h / 2f;
        float u = s / 24f; // grid desain 24
        paint.setStrokeWidth(Math.max(1.4f, 1.7f * u));
        Path p = new Path();
        switch (type) {
            case MENU:
                for (int i = -1; i <= 1; i++) {
                    canvas.drawLine(cx - 7 * u, cy + i * 5 * u,
                            cx + 7 * u, cy + i * 5 * u, paint);
                }
                break;
            case EDIT:
                // kotak dengan pensil diagonal
                p.moveTo(cx - 2 * u, cy - 8 * u);
                p.lineTo(cx - 8 * u, cy - 8 * u);
                p.lineTo(cx - 8 * u, cy + 8 * u);
                p.lineTo(cx + 8 * u, cy + 8 * u);
                p.lineTo(cx + 8 * u, cy + 2 * u);
                canvas.drawPath(p, paint);
                p.reset();
                p.moveTo(cx + 1 * u, cy + 5 * u);
                p.lineTo(cx + 7 * u, cy - 1 * u);
                p.lineTo(cx + 9 * u, cy - 3 * u);
                p.lineTo(cx + 6 * u, cy - 6 * u);
                p.lineTo(cx - 1 * u, cy + 1 * u);
                p.close();
                canvas.drawPath(p, paint);
                break;
            case SLIDERS:
                canvas.drawLine(cx - 8 * u, cy - 5 * u, cx + 8 * u, cy - 5 * u, paint);
                canvas.drawLine(cx - 8 * u, cy, cx + 8 * u, cy, paint);
                canvas.drawLine(cx - 8 * u, cy + 5 * u, cx + 8 * u, cy + 5 * u, paint);
                canvas.drawCircle(cx - 3 * u, cy - 5 * u, 2.2f * u, paint);
                canvas.drawCircle(cx + 4 * u, cy, 2.2f * u, paint);
                canvas.drawCircle(cx - 1 * u, cy + 5 * u, 2.2f * u, paint);
                break;
            case CHIP:
                canvas.drawRoundRect(new RectF(cx - 6 * u, cy - 6 * u, cx + 6 * u, cy + 6 * u),
                        2 * u, 2 * u, paint);
                canvas.drawRect(cx - 2.5f * u, cy - 2.5f * u, cx + 2.5f * u, cy + 2.5f * u, paint);
                for (int i = -1; i <= 1; i++) {
                    canvas.drawLine(cx + i * 4 * u, cy - 9 * u, cx + i * 4 * u, cy - 6 * u, paint);
                    canvas.drawLine(cx + i * 4 * u, cy + 6 * u, cx + i * 4 * u, cy + 9 * u, paint);
                    canvas.drawLine(cx - 9 * u, cy + i * 4 * u, cx - 6 * u, cy + i * 4 * u, paint);
                    canvas.drawLine(cx + 6 * u, cy + i * 4 * u, cx + 9 * u, cy + i * 4 * u, paint);
                }
                break;
            case IMAGE:
                canvas.drawRoundRect(new RectF(cx - 9 * u, cy - 7 * u, cx + 9 * u, cy + 7 * u),
                        2 * u, 2 * u, paint);
                canvas.drawCircle(cx - 4.5f * u, cy - 3 * u, 1.8f * u, paint);
                p.moveTo(cx - 9 * u, cy + 5 * u);
                p.lineTo(cx - 3 * u, cy - 1 * u);
                p.lineTo(cx + 1 * u, cy + 3 * u);
                p.lineTo(cx + 4 * u, cy);
                p.lineTo(cx + 9 * u, cy + 5 * u);
                canvas.drawPath(p, paint);
                break;
            case AGENT:
                canvas.drawCircle(cx, cy, 8 * u, paint);
                canvas.drawCircle(cx - 3 * u, cy - 1 * u, 1.1f * u, fill);
                canvas.drawCircle(cx + 3 * u, cy - 1 * u, 1.1f * u, fill);
                p.moveTo(cx - 3.5f * u, cy + 3.5f * u);
                p.quadTo(cx, cy + 5.5f * u, cx + 3.5f * u, cy + 3.5f * u);
                canvas.drawPath(p, paint);
                break;
            case CAMERA:
                canvas.drawRoundRect(new RectF(cx - 9 * u, cy - 6 * u, cx + 9 * u, cy + 7 * u),
                        2.5f * u, 2.5f * u, paint);
                p.moveTo(cx - 4 * u, cy - 6 * u);
                p.lineTo(cx - 2.5f * u, cy - 9 * u);
                p.lineTo(cx + 2.5f * u, cy - 9 * u);
                p.lineTo(cx + 4 * u, cy - 6 * u);
                canvas.drawPath(p, paint);
                canvas.drawCircle(cx, cy + 0.5f * u, 3.6f * u, paint);
                break;
            case VIDEO:
                canvas.drawRoundRect(new RectF(cx - 9 * u, cy - 6.5f * u, cx + 3 * u, cy + 6.5f * u),
                        2.5f * u, 2.5f * u, paint);
                p.moveTo(cx + 3 * u, cy - 2 * u);
                p.lineTo(cx + 9 * u, cy - 5.5f * u);
                p.lineTo(cx + 9 * u, cy + 5.5f * u);
                p.lineTo(cx + 3 * u, cy + 2 * u);
                p.close();
                canvas.drawPath(p, paint);
                break;
            case FILE:
                p.moveTo(cx - 6 * u, cy - 9 * u);
                p.lineTo(cx + 2 * u, cy - 9 * u);
                p.lineTo(cx + 7 * u, cy - 4 * u);
                p.lineTo(cx + 7 * u, cy + 9 * u);
                p.lineTo(cx - 6 * u, cy + 9 * u);
                p.close();
                canvas.drawPath(p, paint);
                p.reset();
                p.moveTo(cx + 2 * u, cy - 9 * u);
                p.lineTo(cx + 2 * u, cy - 4 * u);
                p.lineTo(cx + 7 * u, cy - 4 * u);
                canvas.drawPath(p, paint);
                break;
            case CLOSE:
                canvas.drawLine(cx - 6 * u, cy - 6 * u, cx + 6 * u, cy + 6 * u, paint);
                canvas.drawLine(cx + 6 * u, cy - 6 * u, cx - 6 * u, cy + 6 * u, paint);
                break;
            case PLUS:
                canvas.drawLine(cx - 7 * u, cy, cx + 7 * u, cy, paint);
                canvas.drawLine(cx, cy - 7 * u, cx, cy + 7 * u, paint);
                break;
            case ARROW_UP:
                canvas.drawLine(cx, cy + 7 * u, cx, cy - 7 * u, paint);
                p.moveTo(cx - 5 * u, cy - 2 * u);
                p.lineTo(cx, cy - 7 * u);
                p.lineTo(cx + 5 * u, cy - 2 * u);
                canvas.drawPath(p, paint);
                break;
            case STOP:
                canvas.drawRoundRect(new RectF(cx - 5 * u, cy - 5 * u, cx + 5 * u, cy + 5 * u),
                        1.5f * u, 1.5f * u, fill);
                break;
            case DOTS:
                for (int i = -1; i <= 1; i++) {
                    canvas.drawCircle(cx, cy + i * 5.5f * u, 1.5f * u, fill);
                }
                break;
            case CHEVRON:
                p.moveTo(cx - 3 * u, cy - 6 * u);
                p.lineTo(cx + 3 * u, cy);
                p.lineTo(cx - 3 * u, cy + 6 * u);
                canvas.drawPath(p, paint);
                break;
            case INFO:
                canvas.drawCircle(cx, cy, 8.5f * u, paint);
                canvas.drawCircle(cx, cy - 4 * u, 1.3f * u, fill);
                canvas.drawLine(cx, cy - 0.5f * u, cx, cy + 4.5f * u, paint);
                break;
            default:
                canvas.drawCircle(cx, cy, 6 * u, paint);
        }
    }
}
