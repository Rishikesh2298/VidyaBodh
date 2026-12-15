package in.vidyabodh.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class StudyUi {
    private final Context context;
    private final StudyPalette palette;

    StudyUi(Context context, StudyPalette palette) {
        this.context = context;
        this.palette = palette;
    }

    int dp(float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    LinearLayout column() {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    TextView text(CharSequence value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(dp(3), 1);
        view.setFontFeatureSettings("kern");
        view.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return view;
    }

    TextView display(String value, int size) {
        TextView view = text(value, size, palette.text, true);
        view.setTypeface(Typeface.create("serif", Typeface.BOLD));
        view.setLetterSpacing(-0.035f);
        view.setLineSpacing(0, 0.96f);
        return view;
    }

    void add(LinearLayout parent, View view, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        parent.addView(view, p);
    }

    void weight(LinearLayout parent, View view, int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.leftMargin = dp(left);
        parent.addView(view, p);
    }

    LinearLayout surface(int fill, int stroke, int padding) {
        LinearLayout card = column();
        card.setBackground(shape(fill, stroke, 22));
        card.setPadding(dp(padding), dp(padding), dp(padding), dp(padding));
        return card;
    }

    GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    @SuppressLint("ClickableViewAccessibility")
    void clickable(View view, int fill, int stroke, int radius, Runnable action) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.dark ? 0x30FFD45B : 0x292D1905),
                shape(fill, stroke, radius), shape(Color.WHITE, Color.TRANSPARENT, radius)));
        view.setOnClickListener(v -> action.run());
        view.setFocusable(true);
        view.setOnHoverListener((v,event)->{
            if(v.isEnabled()) v.setAlpha(event.getActionMasked()==MotionEvent.ACTION_HOVER_EXIT?1f:.86f);
            return false;
        });
        view.setOnTouchListener((v, event) -> {
            if (!StudyMotion.enabled()) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: press(v, .975f, 95); break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP: press(v, 1f, 175); break;
            }
            return false;
        });
    }

    private static void press(View view, float scale, long duration) {
        view.animate().scaleX(scale).scaleY(scale).setDuration(duration)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    TextView action(String label, int fill, Runnable click) {
        boolean plain = fill == palette.surface || fill == palette.background;
        int foreground = fill == palette.gold ? StudyPalette.BRAND_INK
                : fill == palette.text ? palette.background : palette.text;
        TextView button = text(label, 14, foreground, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(9), dp(12), dp(9));
        clickable(button, fill, plain ? palette.outline : Color.TRANSPARENT, 15, click);
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Button");
            }
        });
        return button;
    }

    ImageView brandMark() {
        ImageView image = new ImageView(context);
        image.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int w=r-l, h=b-t;
            android.graphics.Matrix transform=new android.graphics.Matrix();
            float scale=Math.min(w,h)/746f;
            transform.setScale(scale,scale);
            transform.postTranslate(w/2f-624*scale,h/2f-470*scale);
            image.setImageMatrix(transform);
        });
        image.setImageResource(R.drawable.vidyabodh_logo);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        image.setClipToOutline(true);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    TextView badge(String value, int fill, int foreground) {
        TextView tag = text(value, 12, foreground, true);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(dp(10), dp(4), dp(10), dp(4));
        tag.setBackground(shape(fill, Color.TRANSPARENT, 20));
        return tag;
    }

    EditText field(String hint, String value, int lines) {
        EditText field = new EditText(context);
        field.setTextColor(palette.text);
        field.setHintTextColor(palette.secondary);
        field.setTextSize(16);
        field.setHint(hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (lines > 1
                ? InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES : 0));
        field.setGravity((lines == 1 ? Gravity.CENTER_VERTICAL : Gravity.TOP) | Gravity.START);
        field.setMinLines(lines);
        field.setMaxLines(Math.max(lines, 11));
        field.setSingleLine(lines == 1);
        field.setText(value);
        field.setPadding(dp(14), dp(12), dp(14), dp(12));
        field.setBackground(shape(palette.surface, palette.outline, 15));
        return field;
    }

    View icon(String name, int color, int size) {
        View view = new View(context) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                canvas.save();
                int edge = dp(size);
                canvas.translate((getWidth() - edge) / 2f, (getHeight() - edge) / 2f);
                canvas.scale(edge / 24f, edge / 24f);
                paint.setColor(color);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                switch (name) {
                    case "buddy":
                        canvas.drawRoundRect(3,4,21,18,6,6,paint);
                        lines(canvas, 7,18,6,22,12,18);
                        canvas.drawLine(9,10,9,12,paint);
                        canvas.drawLine(15,10,15,12,paint);
                        break;
                    case "library":
                        canvas.drawRoundRect(3, 6, 21, 20, 3, 3, paint);
                        lines(canvas, 5, 6, 6.5f, 3.5f, 17.5f, 3.5f, 19, 6);
                        canvas.drawLine(9, 11, 15, 11, paint);
                        break;
                    case "document":
                        lines(canvas, 14, 3, 6, 3, 4, 5, 4, 20, 19, 20, 20, 18, 20, 9, 14, 3, 14, 9, 20, 9);
                        canvas.drawLine(8, 13, 16, 13, paint);
                        canvas.drawLine(8, 16, 13, 16, paint);
                        break;
                    case "profile":
                        canvas.drawCircle(12, 8, 4, paint);
                        canvas.drawArc(4, 14, 20, 28, 180, 180, false, paint);
                        break;
                    case "appearance":
                        canvas.drawCircle(12, 12, 8, paint);
                        canvas.drawArc(4, 4, 20, 20, -90, 180, false, paint);
                        canvas.drawLine(12, 4, 12, 20, paint);
                        canvas.drawLine(15, 8, 15, 16, paint);
                        break;
                    case "chevron":
                        lines(canvas, 9, 6, 15, 12, 9, 18);
                        break;
                    case "home":
                        lines(canvas, 2.5f, 10.5f, 12, 3, 21.5f, 10.5f);
                        lines(canvas, 5, 10, 5, 21, 19, 21, 19, 10);
                        canvas.drawCircle(12, 13, 2.2f, paint);
                        break;
                    case "scan":
                        lines(canvas, 3, 8, 3, 3, 8, 3);
                        lines(canvas, 16, 3, 21, 3, 21, 8);
                        lines(canvas, 3, 16, 3, 21, 8, 21);
                        lines(canvas, 16, 21, 21, 21, 21, 16);
                        canvas.drawRoundRect(8, 7, 16, 17, 1, 1, paint);
                        canvas.drawLine(5, 12, 19, 12, paint);
                        break;
                    case "mic":
                        canvas.drawRoundRect(9, 2, 15, 15, 3, 3, paint);
                        canvas.drawArc(6, 5, 18, 18, 0, 180, false, paint);
                        lines(canvas, 12, 18, 12, 22);
                        canvas.drawLine(9, 22, 15, 22, paint);
                        break;
                    case "settings":
                        for (int y = 6; y <= 18; y += 6) {
                            int x = y == 12 ? 8 : 16;
                            canvas.drawLine(3, y, x - 2, y, paint);
                            canvas.drawCircle(x, y, 2, paint);
                            canvas.drawLine(x + 2, y, 21, y, paint);
                        }
                        break;
                    case "review":
                        canvas.drawRoundRect(3, 5, 21, 21, 3, 3, paint);
                        canvas.drawLine(3, 10, 21, 10, paint);
                        canvas.drawLine(8, 3, 8, 7, paint);
                        canvas.drawLine(16, 3, 16, 7, paint);
                        lines(canvas, 8.5f, 15.5f, 11, 18, 15.5f, 13.5f);
                        break;
                    case "map":
                        lines(canvas, 7, 7, 17, 7, 12, 18, 7, 7);
                        canvas.drawCircle(5, 6, 2, paint);
                        canvas.drawCircle(19, 6, 2, paint);
                        canvas.drawCircle(12, 20, 2, paint);
                        break;
                    case "back":
                        lines(canvas, 13, 5, 6, 12, 13, 19);
                        canvas.drawLine(6, 12, 21, 12, paint);
                        break;
                    case "arrow":
                        lines(canvas, 11, 5, 18, 12, 11, 19);
                        canvas.drawLine(3, 12, 18, 12, paint);
                        break;
                    default: lines(canvas, 4, 12, 20, 12, 12, 4, 12, 20);
                }
                canvas.restore();
            }

            private void lines(Canvas canvas, float... points) {
                Path path = new Path();
                path.moveTo(points[0], points[1]);
                for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
                canvas.drawPath(path, paint);
            }
        };
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    View heroArt() {
        View view = new View(context) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            android.animation.ValueAnimator motion;
            float phase = 1;
            @Override protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                if (!StudyMotion.enabled()) return;
                phase = 0;
                motion=android.animation.ValueAnimator.ofFloat(0,1);
                motion.setDuration(2100);
                motion.setStartDelay(850);
                motion.addUpdateListener(a -> { phase = (float)a.getAnimatedValue(); invalidate(); });
                motion.start();
            }
            @Override protected void onDetachedFromWindow() {
                if(motion!=null) { motion.cancel(); motion.removeAllUpdateListeners(); }
                super.onDetachedFromWindow();
            }
            @Override protected void onDraw(Canvas c) {
                float scale = Math.min(getWidth()/310f, getHeight()/146f);
                c.translate(getWidth()/2f, getHeight()/2f+4*scale);
                c.scale(scale,scale);
                paint.setColor(0x44FFAF39);
                c.drawCircle(85,-5,61,paint);
                paint.setColor(0xffdd7932);
                paint.setStrokeWidth(2);
                c.drawLine(-75,0,75,0,paint);
                String[] notes = {"v = d/t", "p = mv", "E = ½mv²"};
                String[] tags = {"Speed","Momentum","Energy"};
                for(int i=0;i<3;i++) {
                    c.save();
                    c.translate((i-1)*(111-17*phase), (1-phase)*(i==1?-13:10));
                    c.rotate((1-phase)*(i==1?9:-12+i*10));
                    paint.setColor(0x242D1800);
                    c.drawRoundRect(-39,-41,43,51,6,6,paint);
                    paint.setColor(0xfffffcf1);
                    c.drawRoundRect(-41,-46,41,46,6,6,paint);
                    paint.setStrokeWidth(.65f);
                    paint.setColor(0xffc2d4da);
                    for(int y=-23;y<=35;y+=14) c.drawLine(-36,y,36,y,paint);
                    paint.setColor(0xffffc14c);
                    c.drawRoundRect(-15,-51,15,-41,2,2,paint);
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setTypeface(Typeface.create("serif",Typeface.ITALIC));
                    paint.setColor(0xff30251d);
                    paint.setTextSize(16);
                    c.drawText(notes[i],0,3,paint);
                    paint.setTypeface(Typeface.DEFAULT_BOLD);
                    paint.setTextSize(12);
                    paint.setColor(0xff984014);
                    paint.setAlpha((int)(255*phase));
                    c.drawText(tags[i],0,30,paint);
                    c.drawCircle(0,-24,4,paint);
                    c.restore();
                }
            }
        };
        view.setContentDescription("From speed to momentum and energy");
        return view;
    }
}
