package mg.tuto.recorder;

import android.content.Context;
import android.graphics.Canvas;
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

    public DrawView(Context c) {
        super(c);
    }

    void undo() {
        if (!shapes.isEmpty()) shapes.remove(shapes.size() - 1);
        invalidate();
    }

    void clear() {
        shapes.clear();
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                current = new Shape();
                current.paint.setStyle(Paint.Style.STROKE);
                current.paint.setStrokeWidth(5 * getResources().getDisplayMetrics().density);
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
                if (current != null) update(x, y);
                break;
            default:
                break;
        }
        invalidate();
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
            p.moveTo(startX, startY);
            p.lineTo(x, y);
            double angle = Math.atan2(y - startY, x - startX);
            float head = 22 * getResources().getDisplayMetrics().density;
            for (double side : new double[]{-0.5, 0.5}) {
                p.moveTo(x, y);
                p.lineTo((float) (x - head * Math.cos(angle + side)),
                        (float) (y - head * Math.sin(angle + side)));
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (Shape s : shapes) canvas.drawPath(s.path, s.paint);
    }
}
