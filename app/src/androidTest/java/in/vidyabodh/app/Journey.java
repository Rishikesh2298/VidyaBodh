package in.vidyabodh.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.util.Arrays;

public class Journey extends Instrumentation {
    Activity app;
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            Context c=getTargetContext();
            if(!c.getPackageName().endsWith(".journey")) throw new AssertionError("Use -PisolatedTest");
            File image=new File(c.getCacheDir(),"one.png"), pdf=new File(c.getCacheDir(),"two.pdf");
            Bitmap bitmap=Bitmap.createBitmap(1100,400,Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            pen.setTextSize(48);
            new Canvas(bitmap).drawText("Speed equals distance over time",48,150,pen);
            try(FileOutputStream out=new FileOutputStream(image)) { bitmap.compress(Bitmap.CompressFormat.PNG,100,out); }
            PdfDocument doc=new PdfDocument();
            try(FileOutputStream out=new FileOutputStream(pdf)) {
                PdfDocument.Page page=doc.startPage(new PdfDocument.PageInfo.Builder(1100,400,1).create());
                page.getCanvas().drawText("Momentum equals mass times velocity",40,180,pen);
                doc.finishPage(page);
                doc.writeTo(out);
            } finally { doc.close(); }
            Pages pages=new Pages();
            pages.list.addAll(pages.prepare(c,Arrays.asList(Uri.fromFile(image),Uri.fromFile(pdf)),s->{}));
            try { pages.prepare(c,Arrays.asList(Uri.fromFile(image)),s->{}); throw new AssertionError("Duplicate"); }
            catch(IOException expected) { if(!expected.getMessage().contains("Duplicate")) throw expected; }
            java.util.Collections.reverse(pages.list);
            try(var reader=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)) {
                String source=pages.extract(c,reader,false,s->{}).getString("source");
                if(!source.contains("Momentum") || source.indexOf("Speed")<source.indexOf("Momentum")) throw new AssertionError(source);
                if(StudyService.offlineGuide(source).getJSONArray("concepts").length()<2) throw new AssertionError("Guide");
            }
            pages.clear();
            result.putString("documents","Mixed OCR + PDF, order, duplicate detection and offline guide passed");
            app=startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            SystemClock.sleep(3200);
            snapshot("home");
            for(String label:new String[]{"Capture","Revision","Buddy","History","Library"}) click(label);
            click("Capture");
            runOnMainSync(()->((EditText)find(app.getWindow().getDecorView(),"input")).setText("Plants use sunlight to make glucose. Oxygen is released during photosynthesis."));
            click("Create on device");
            SystemClock.sleep(1200);
            click("Ask Study Buddy");
            snapshot("buddy");
            click("Home");
            result.putString("screens","Tabs, create lesson, attach lesson and return home passed");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable t) {
            result.putString("failure",android.util.Log.getStackTraceString(t));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
    void snapshot(String name) throws IOException {
        SystemClock.sleep(500);
        Bitmap[] image=new Bitmap[1];
        runOnMainSync(()->{
            View root=app.getWindow().getDecorView();
            Bitmap shot=Bitmap.createBitmap(420,Math.max(1,420*root.getHeight()/Math.max(1,root.getWidth())),Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(shot);
            float scale=420f/Math.max(1,root.getWidth());
            canvas.scale(scale,scale);
            root.draw(canvas);
            image[0]=shot;
        });
        try(FileOutputStream out=new FileOutputStream(new File(getTargetContext().getCacheDir(),name+".png"))) {
            image[0].compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }
    View find(View v,String label) {
        if(v instanceof EditText && "input".equals(label)) return v;
        if(label.contentEquals(String.valueOf(v.getContentDescription())) || v instanceof TextView && label.contentEquals(((TextView)v).getText())) return v;
        if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++) {
            View child=find(((ViewGroup)v).getChildAt(i),label);
            if(child!=null) return child;
        }
        return null;
    }
    void click(String label) {
        boolean[] ok={false};
        runOnMainSync(()->{
            View view=find(app.getWindow().getDecorView(),label);
            if(view!=null) ok[0]=view.performClick();
        });
        if(!ok[0]) throw new AssertionError(label);
        waitForIdleSync();
    }
}
