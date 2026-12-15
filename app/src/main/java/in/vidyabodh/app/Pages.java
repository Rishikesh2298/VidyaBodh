package in.vidyabodh.app;

import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognizer;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

final class Pages {
    static final int LIMIT = 16, FILE_MB = 20;
    final ArrayList<Bundle> list = new ArrayList<>();
    int index;
    Bundle current() { return list.get(index); }
    static File file(Bundle page) { return new File(page.getString("file")); }
    static void remove(Bundle page) {
        file(page).delete();
        new File(file(page)+".txt").delete();
    }
    void clear() {
        for(Bundle page:list) remove(page);
        list.clear();
        index=0;
    }
    List<Bundle> prepare(Context context,List<Uri> input,Consumer<String> status) throws Exception {
        List<Bundle> batch=new ArrayList<>();
        Set<String> hashes=new HashSet<>();
        for(Bundle page:list) hashes.add(page.getString("hash"));
        File dir=new File(context.getCacheDir(),"pages");
        if(!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Storage unavailable.");
        File[] expired=dir.listFiles(f -> f.lastModified()<System.currentTimeMillis()-86400000L);
        if(expired!=null) for(File old:expired) {
            boolean active=false;
            for(Bundle item:list) if(old.getPath().startsWith(file(item).getPath())) active=true;
            if(!active) old.delete();
        }
        try {
            int n=0;
            for(Uri uri:input) {
                status.accept("File "+(++n)+" of "+input.size());
                File temp=File.createTempFile("input-", ".bin",dir);
                try {
                    boolean pdf;
                    try(InputStream stream=context.getContentResolver().openInputStream(uri);
                        FileOutputStream out=new FileOutputStream(temp)) {
                        if(stream==null) throw new IOException("Cannot read selection.");
                        byte[] buf=new byte[16384];
                        int total=0,count;
                        while((count=stream.read(buf))!=-1) {
                            if((total+=count)>FILE_MB*1024*1024) throw new IOException("Choose files up to "+FILE_MB+" MB each.");
                            out.write(buf,0,count);
                        }
                    }
                    try(DataInputStream in=new DataInputStream(new FileInputStream(temp))) {
                        pdf=in.readInt()==0x25504446 && in.readByte()=='-';
                    }
                    if(pdf) {
                        try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(temp,ParcelFileDescriptor.MODE_READ_ONLY);
                            PdfRenderer renderer=new PdfRenderer(fd)) {
                            int size=renderer.getPageCount();
                            check(batch.size()+size);
                            for(int i=0;i<size;i++) try(PdfRenderer.Page page=renderer.openPage(i)) {
                                status.accept("PDF page "+(i+1)+" of "+size);
                                if(page.getWidth()<=0 || page.getHeight()<=0) throw new IOException("Invalid page dimensions.");
                                float scale=2000f/Math.max(page.getWidth(),page.getHeight());
                                Bitmap bitmap=Bitmap.createBitmap(Math.max(1,Math.round(scale*page.getWidth())),
                                    Math.max(1,Math.round(scale*page.getHeight())),Bitmap.Config.ARGB_8888);
                                bitmap.eraseColor(Color.WHITE);
                                page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                StringBuilder text=new StringBuilder();
                                if(Build.VERSION.SDK_INT>=35) {
                                    try {
                                        for(android.graphics.pdf.content.PdfPageTextContent line:page.getTextContents()) {
                                            text.append(line.getText()).append('\n');
                                            if(text.length()>StudyService.MAX_SOURCE) break;
                                        }
                                    } catch(RuntimeException ignored) { text.setLength(0); }
                                }
                                save(dir,bitmap,text.toString().trim(),hashes,batch);
                            }
                        }
                    } else {
                        check(batch.size()+1);
                        BitmapFactory.Options bounds=new BitmapFactory.Options();
                        bounds.inJustDecodeBounds=true;
                        BitmapFactory.decodeFile(temp.getPath(),bounds);
                        if(bounds.outWidth<1 || bounds.outHeight<1 || (long)bounds.outWidth*bounds.outHeight>100000000L)
                            throw new IOException("Choose a valid image under 100 megapixels or an unlocked PDF.");
                        save(dir,CaptureMedia.openImage(context,Uri.fromFile(temp)),"",hashes,batch);
                    }
                } finally { temp.delete(); }
            }
            if(batch.isEmpty()) throw new IOException("No pages found.");
            return batch;
        } catch(Exception failure) {
            for(Bundle page:batch) remove(page);
            throw failure instanceof IOException ? failure : new IOException("Cannot open this selection. Check for damaged or locked files.");
        }
    }
    private void check(int extra) throws IOException {
        if(list.size()+extra>LIMIT) throw new IOException("Choose up to "+LIMIT+" pages per study session.");
    }
    private static void save(File dir,Bitmap bitmap,String text,Set<String> hashes,List<Bundle> batch) throws Exception {
        File target=File.createTempFile("page-", ".jpg",dir);
        Bundle item=new Bundle();
        item.putString("file",target.getPath());
        batch.add(item);
        java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
        try(OutputStream out=new java.security.DigestOutputStream(new FileOutputStream(target),digest)) {
            if(!bitmap.compress(Bitmap.CompressFormat.JPEG,94,out)) throw new IOException("Could not store page.");
        } finally { bitmap.recycle(); }
        String hash=Base64.encodeToString(digest.digest(),Base64.NO_WRAP);
        if(!hashes.add(hash)) throw new IOException("Duplicate page detected. Select each page once and retry.");
        item.putString("hash",hash);
        if(!text.isEmpty()) java.nio.file.Files.write(new File(target+".txt").toPath(),text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    JSONObject extract(Context context,TextRecognizer reader,boolean visual,Consumer<String> status) throws Exception {
        StringBuilder source=new StringBuilder();
        JSONArray images=new JSONArray();
        int i=0,bytes=0;
        for(Bundle page:list) {
            status.accept("Reading page "+(++i)+" of "+list.size());
            File nativeFile=new File(file(page)+".txt");
            String text=nativeFile.exists()?new String(java.nio.file.Files.readAllBytes(nativeFile.toPath()),java.nio.charset.StandardCharsets.UTF_8):"";
            if(text.isEmpty() || visual) {
                Bitmap base=CaptureMedia.openImage(context,Uri.fromFile(file(page)));
                Bitmap image=CaptureMedia.adjust(base,page.getInt("rotation"),page.getBoolean("contrast"));
                if(text.isEmpty()) text=Tasks.await(reader.process(InputImage.fromBitmap(image,0))).getText().trim();
                if(visual) {
                    float ratio=Math.min(1,1280f/Math.max(image.getWidth(),image.getHeight()));
                    Bitmap small=Bitmap.createScaledBitmap(image,Math.max(1,(int)(ratio*image.getWidth())),Math.max(1,(int)(ratio*image.getHeight())),true);
                    ByteArrayOutputStream out=new ByteArrayOutputStream();
                    small.compress(Bitmap.CompressFormat.JPEG,78,out);
                    if((bytes+=out.size())>5200000) throw new IOException("Use fewer pages for visual analysis.");
                    images.put(Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP));
                    small.recycle();
                }
                image.recycle();
                base.recycle();
            }
            if(text.isEmpty()&&!visual) throw new IOException("Page "+i+" is unreadable. Adjust or remove it and retry.");
            source.append("[Page ").append(i).append("]\n").append(text).append("\n\n");
            if(source.length()>StudyService.MAX_SOURCE) throw new IOException("Use fewer pages. Text exceeds "+StudyService.MAX_SOURCE+" characters.");
        }
        return new JSONObject().put("source",source.toString().trim()).put("images",images);
    }
}
