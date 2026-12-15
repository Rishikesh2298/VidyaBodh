package in.vidyabodh.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

@SuppressLint("ViewConstructor") // This is instantiated in code with a decoded image.
final class CropView extends View {
    private final Bitmap image;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final RectF crop = new RectF(.06f, .06f, .94f, .94f);
    private final RectF area = new RectF();
    private final Path shade = new Path();
    private boolean left, top;

    CropView(Context context, Bitmap image) {
        super(context);
        this.image = image;
        setContentDescription("Photo crop. Drag a corner of the highlighted rectangle.");
    }

    RectF selection() {
        return new RectF(crop);
    }

    void fullFrame() {
        crop.set(0, 0, 1, 1);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float scale = Math.min(w / (float) image.getWidth(), h / (float) image.getHeight());
        float width = image.getWidth() * scale;
        float height = image.getHeight() * scale;
        bounds.set((w - width) / 2, (h - height) / 2, (w + width) / 2, (h + height) / 2);
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(StudyPalette.BRAND_INK);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawBitmap(image, null, bounds, paint);
        area.set(bounds.left + crop.left * bounds.width(), bounds.top + crop.top * bounds.height(),
                bounds.left + crop.right * bounds.width(), bounds.top + crop.bottom * bounds.height());
        shade.reset();
        shade.setFillType(Path.FillType.EVEN_ODD);
        shade.addRect(bounds, Path.Direction.CW);
        shade.addRect(area, Path.Direction.CW);
        paint.setColor(0x99000000);
        canvas.drawPath(shade, paint);
        paint.setColor(StudyPalette.BRAND_GOLD);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(getResources().getDisplayMetrics().density * 2);
        canvas.drawRect(area, paint);
        paint.setStyle(Paint.Style.FILL);
        float handle = getResources().getDisplayMetrics().density * 6;
        canvas.drawCircle(area.left, area.top, handle, paint);
        canvas.drawCircle(area.left, area.bottom, handle, paint);
        canvas.drawCircle(area.right, area.top, handle, paint);
        canvas.drawCircle(area.right, area.bottom, handle, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (bounds.isEmpty()) return false;
        float x = (event.getX() - bounds.left) / bounds.width();
        float y = (event.getY() - bounds.top) / bounds.height();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                left = x < crop.centerX();
                top = y < crop.centerY();
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (left) crop.left = clamp(x, 0, crop.right - .14f);
                else crop.right = clamp(x, crop.left + .14f, 1);
                if (top) crop.top = clamp(y, 0, crop.bottom - .14f);
                else crop.bottom = clamp(y, crop.top + .14f, 1);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default: return false;
        }
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
