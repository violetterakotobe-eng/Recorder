package mg.tuto.recorder;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class DrawView extends View {
    static final int BRUSH = 0, RECT = 1, CIRCLE = 2, ARROW = 3;

    private static class Shape {
        final Path path = new Path();
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    }

    private final List<Shape> shapes = new ArrayList<>();
    private Shape current;
    private float startX, startY;
    int tool = BRUSH;
    int color = 0xFFE53935;
    Runnable onChange;
    private boolean drawn;

    public DrawView(Context c) {
        super(c);
    }

    void undo() {
        if (!shapes.isEmpty()) shapes.remove(shapes.size() - 1);
        changed();
    }

    void clear() {
        shapes.clear();
        changed();
    }

    boolean isEmpty() {
        return shapes.isEmpty();
    }

    private void changed() {
        invalidate();
        if (onChange != null) onChange.run();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                current = new Shape();
                current.paint.setStyle(tool == ARROW ? Paint.Style.FILL : Paint.Style.STROKE);
                current.paint.setStrokeWidth((tool == BRUSH ? 5 : 8)
                        * getResources().getDisplayMetrics().density);
                drawn = false;
                current.paint.setStrokeCap(Paint.Cap.ROUND);
                current.paint.setStrokeJoin(Paint.Join.ROUND);
                current.paint.setColor(color);
                startX = x;
                startY = y;
                current.path.moveTo(x, y);
                shapes.add(current);
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (current == null) break;
                if (Math.hypot(x - startX, y - startY) > 6 * getResources().getDisplayMetrics().density) {
                    drawn = true;
                }
                if (drawn) update(x, y);
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    // A simple tap draws nothing: do not keep an invisible shape.
                    if (!drawn) shapes.remove(current);
                    current = null;
                }
                break;
            default:
                break;
        }
        changed();
        return true;
    }

    private void update(float x, float y) {
        Path p = current.path;
        if (tool == BRUSH) {
            p.lineTo(x, y);
            return;
        }
        p.reset();
        float l = Math.min(startX, x), t = Math.min(startY, y);
        float r = Math.max(startX, x), b = Math.max(startY, y);
        if (tool == RECT) {
            p.addRect(l, t, r, b, Path.Direction.CW);
        } else if (tool == CIRCLE) {
            p.addOval(l, t, r, b, Path.Direction.CW);
        } else {
            // Thick solid arrow, built horizontally then rotated towards the finger.
            float density = getResources().getDisplayMetrics().density;
            float length = (float) Math.hypot(x - startX, y - startY);
            float head = Math.min(length * 0.6f, 48 * density);
            float wing = head * 0.75f, shaft = head * 0.3f;
            p.moveTo(0, -shaft);
            p.lineTo(length - head, -shaft);
            p.lineTo(length - head, -wing);
            p.lineTo(length, 0);
            p.lineTo(length - head, wing);
            p.lineTo(length - head, shaft);
            p.lineTo(0, shaft);
            p.close();
            Matrix m = new Matrix();
            m.setRotate((float) Math.toDegrees(Math.atan2(y - startY, x - startX)));
            m.postTranslate(startX, startY);
            p.transform(m);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (Shape s : shapes) canvas.drawPath(s.path, s.paint);
    }
}
