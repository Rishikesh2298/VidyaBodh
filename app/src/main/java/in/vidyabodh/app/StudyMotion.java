package in.vidyabodh.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

final class StudyMotion {
    enum Work {
        OPEN("Opening your material", "Getting the source ready to review."),
        IMAGE("Preparing the page", "Getting a clear view of your notes."),
        SCAN("Reading the page", "Looking for lines and letters on this device."),
        AUDIO("Listening to your recording", "Turning speech into an editable transcript."),
        GUIDE("Building your study guide", "Organising the key ideas and practice questions."),
        FEEDBACK("Checking your explanation", "Comparing your response with the lesson reference."),
        CONNECTION("Checking your connection", "Reaching the study service securely.");

        final String title;
        final String detail;

        Work(String title, String detail) {
            this.title = title;
            this.detail = detail;
        }
    }

    private StudyMotion() {}

    static boolean enabled() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    static void intro(FrameLayout stage, View screen, StudyUi ui, StudyPalette palette) {
        if (!enabled()) return;
        Context context = stage.getContext();
        FrameLayout curtain = new FrameLayout(context);
        curtain.setBackgroundColor(palette.background);
        curtain.setClickable(true);
        curtain.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout lockup = ui.column();
        lockup.setGravity(Gravity.CENTER);
        lockup.setPadding(ui.dp(24), 0, ui.dp(24), 0);
        FrameLayout.LayoutParams center = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        curtain.addView(lockup, center);
        android.widget.ImageView mark = new android.widget.ImageView(context);
        mark.setImageResource(R.drawable.vidyabodh_logo);
        mark.setContentDescription("VidyaBodh");
        mark.setBackground(ui.shape(context.getColor(R.color.brand_paper), Color.TRANSPARENT, 36));
        mark.setClipToOutline(true);
        mark.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int size=Math.min(ui.dp(268), Math.min(context.getResources().getDisplayMetrics().widthPixels,
                context.getResources().getDisplayMetrics().heightPixels)-ui.dp(48));
        lockup.addView(mark, new LinearLayout.LayoutParams(size,size));

        stage.addView(curtain, new FrameLayout.LayoutParams(-1, -1));
        screen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        mark.setScaleX(.7f);
        mark.setScaleY(.7f);
        mark.setRotation(-10f);
        mark.setAlpha(0f);
        mark.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(0).setDuration(420)
                .setInterpolator(new DecelerateInterpolator(1.4f)).start();
        curtain.animate().alpha(0f).setStartDelay(600).setDuration(200)
                .withEndAction(() -> {
                    stage.removeView(curtain);
                    screen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
                }).start();
    }

    static View progress(Context context, StudyUi ui, StudyPalette palette, Work work) {
        LinearLayout panel = ui.surface(palette.surface, palette.outline, 18);
        Scene scene = new Scene(context, palette, work);
        scene.setBackground(ui.shape(palette.tint, Color.TRANSPARENT, 21));
        scene.setClipToOutline(true);
        panel.addView(scene, new LinearLayout.LayoutParams(-1, ui.dp(140)));
        TextView title = ui.display(work.title, 21);
        title.setGravity(Gravity.CENTER);
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(panel, title, 14);
        TextView detail = ui.text(work.detail, 14, palette.secondary, false);
        detail.setTag("detail");
        detail.setGravity(Gravity.CENTER);
        ui.add(panel, detail, 5);
        return panel;
    }

    private static final class Scene extends View {
        private final StudyPalette palette;
        private final Work work;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private ValueAnimator loop;
        private float phase;

        Scene(Context context, StudyPalette palette, Work work) {
            super(context);
            this.palette = palette;
            this.work = work;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!enabled()) return;
            loop = ValueAnimator.ofFloat(0, 1);
            loop.setDuration(1800);
            loop.setRepeatCount(ValueAnimator.INFINITE);
            loop.setInterpolator(new LinearInterpolator());
            loop.addUpdateListener(value -> {
                phase = (float) value.getAnimatedValue();
                invalidate();
            });
            loop.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (loop != null) loop.cancel();
            loop = null;
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth() / 240f, getHeight() / 135f);
            canvas.save();
            canvas.translate((getWidth() - 240 * scale) / 2f, (getHeight() - 135 * scale) / 2f);
            canvas.scale(scale, scale);
            float wave = (float) Math.sin(phase * Math.PI * 2);
            paint.setColor(palette.dark ? 0xFF593A2A : 0xFFFFE3BD);
            canvas.drawCircle(92, 67, 51, paint);
            paint.setColor(palette.outline);
            canvas.drawOval(52, 104, 127, 113, paint);
            canvas.save();
            canvas.translate(0, -3f * wave);
            mascot(canvas);
            canvas.restore();
            switch (work) {
                case AUDIO: waveform(canvas); break;
                case IMAGE:
                case SCAN: document(canvas, true, false); break;
                case GUIDE: document(canvas, false, true); break;
                case FEEDBACK: document(canvas, false, false); break;
                case CONNECTION: signal(canvas); break;
                default: document(canvas, false, true); break;
            }
            canvas.restore();
        }

        private void mascot(Canvas canvas) {
            paint.setColor(StudyPalette.BRAND_GOLD);
            path.rewind();
            path.moveTo(91, 24);
            path.cubicTo(117, 34, 126, 53, 122, 75);
            path.cubicTo(119, 95, 104, 107, 87, 107);
            path.cubicTo(64, 107, 51, 91, 54, 70);
            path.cubicTo(57, 50, 70, 32, 91, 24);
            canvas.drawPath(path, paint);
            paint.setColor(StudyPalette.BRAND_INK);
            float blink = phase > .89f && phase < .94f ? 1f : 2.8f;
            canvas.drawOval(75, 64 - blink, 80, 64 + blink, paint);
            canvas.drawOval(95, 64 - blink, 100, 64 + blink, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawArc(82, 66, 93, 75, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFE86A24);
            canvas.drawCircle(69, 71, 3, paint);
            canvas.drawCircle(106, 71, 3, paint);
        }

        private void document(Canvas canvas, boolean scan, boolean stack) {
            canvas.save();
            if (stack) canvas.translate(0, (float) Math.sin(phase * 2 * Math.PI) * 4f);
            if (stack) {
                paint.setColor(palette.orange);
                canvas.drawRoundRect(149, 44, 193, 94, 8, 8, paint);
            }
            paint.setColor(palette.surface);
            canvas.drawRoundRect(140, 35, 184, 88, 8, 8, paint);
            paint.setColor(palette.outline);
            for (int i = 0; i < 3; i++) {
                canvas.drawRoundRect(149, 48 + 8 * i, 174 - 4 * i, 51 + 8 * i, 2, 2, paint);
            }
            paint.setColor(palette.accent);
            if (scan) {
                float y = 43 + (1f - Math.abs(2f * phase - 1f)) * 35;
                canvas.drawRoundRect(135, y, 189, y + 2, 1, 1, paint);
            } else if (!stack) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(2.8f);
                path.rewind();
                path.moveTo(159, 75);
                path.lineTo(164, 80);
                path.lineTo(175, 70);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            canvas.restore();
        }

        private void waveform(Canvas canvas) {
            for (int i = 0; i < 8; i++) {
                float height = 6 + 13 * Math.abs((float) Math.sin(phase * Math.PI * 2 + i * .81f));
                paint.setColor(i % 3 == 0 ? palette.orange : palette.accent);
                int x = 135 + 9 * i;
                canvas.drawRoundRect(x, 67 - height, x + 4, 67 + height, 2, 2, paint);
            }
        }

        private void signal(Canvas canvas) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(3);
            paint.setColor(palette.accent);
            for (int i = 0; i < 3; i++) {
                int radius = 12 + i * 9;
                paint.setAlpha(i <= (int) (phase * 4) ? 255 : 90);
                canvas.drawArc(164 - radius, 83 - radius, 164 + radius, 83 + radius, 220, 100, false, paint);
            }
            paint.setAlpha(255);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(164, 83, 4, paint);
        }
    }
}
