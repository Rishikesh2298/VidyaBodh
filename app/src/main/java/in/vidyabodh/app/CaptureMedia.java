package in.vidyabodh.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

final class CaptureMedia {
    private MediaRecorder recorder;
    private MediaPlayer player;

    static Bitmap openImage(Context context, Uri uri) throws IOException {
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        try (InputStream in = stream(context, uri)) {
            BitmapFactory.decodeStream(in, null, size);
        }
        if (size.outWidth <= 0 || size.outHeight <= 0) {
            if (Build.VERSION.SDK_INT >= 28) {
                return android.graphics.ImageDecoder.decodeBitmap(
                        android.graphics.ImageDecoder.createSource(context.getContentResolver(), uri),
                        (decoder, info, source) -> {
                            int width = info.getSize().getWidth();
                            int height = info.getSize().getHeight();
                            float scale = Math.min(1f, 2600f / Math.max(width, height));
                            decoder.setTargetSize(Math.max(1, Math.round(width * scale)),
                                    Math.max(1, Math.round(height * scale)));
                            decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
            }
            throw new IOException("This image format could not be opened. Try a JPG or PNG.");
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inSampleSize = 1;
        while (Math.max(size.outWidth, size.outHeight) / options.inSampleSize > 3000) options.inSampleSize *= 2;
        Bitmap bitmap;
        try (InputStream in = stream(context, uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) throw new IOException("This image could not be opened.");
        int orientation;
        try (InputStream in = stream(context, uri)) {
            orientation = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        } catch (IOException ignored) {
            return bitmap;
        }
        Matrix transform = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: transform.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: transform.setRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: transform.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: transform.setRotate(90); transform.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: transform.setRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: transform.setRotate(270); transform.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: transform.setRotate(270); break;
            default: return bitmap;
        }
        Bitmap corrected = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), transform, true);
        bitmap.recycle();
        return corrected;
    }

    private static InputStream stream(Context context, Uri uri) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Android could not read that image.");
        return in;
    }

    static Bitmap adjust(Bitmap bitmap, int rotation, boolean contrast) {
        if (rotation == 0 && !contrast) return bitmap;
        Bitmap rotated = bitmap;
        if (rotation != 0) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotation);
            rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        }
        if (!contrast) return rotated;
        Bitmap output = Bitmap.createBitmap(rotated.getWidth(), rotated.getHeight(), Bitmap.Config.ARGB_8888);
        ColorMatrix color = new ColorMatrix();
        color.setSaturation(0);
        color.postConcat(new ColorMatrix(new float[]{
                1.35f, 0, 0, 0, -35, 0, 1.35f, 0, 0, -35, 0, 0, 1.35f, 0, -35, 0, 0, 0, 1, 0
        }));
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new ColorMatrixColorFilter(color));
        new Canvas(output).drawBitmap(rotated, 0, 0, paint);
        if (rotated != bitmap) rotated.recycle();
        return output;
    }

    void start(Context context, File file, Runnable onLimit) throws IOException {
        stopPlayback();
        MediaRecorder next = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(context) : new MediaRecorder();
        try {
            next.setAudioSource(MediaRecorder.AudioSource.MIC);
            next.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            next.setAudioChannels(1);
            next.setAudioSamplingRate(16000);
            next.setAudioEncodingBitRate(48000);
            next.setMaxDuration(480_000);
            next.setOutputFile(file.getAbsolutePath());
            next.setOnInfoListener((r, what, extra) -> {
                if (r == recorder && what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    r.release();
                    recorder = null;
                    onLimit.run();
                }
            });
            next.prepare();
            next.start();
            recorder = next;
        } catch (IOException | RuntimeException e) {
            next.release();
            throw e;
        }
    }

    boolean recording() {
        return recorder != null;
    }

    int amplitude() {
        return recorder == null ? 0 : recorder.getMaxAmplitude();
    }

    boolean stop() {
        if (recorder == null) return false;
        try {
            recorder.stop();
            return true;
        } catch (RuntimeException e) {
            return false;
        } finally {
            recorder.release();
            recorder = null;
        }
    }

    void play(File file, Runnable onEnd, Runnable onFailure) throws IOException {
        stopPlayback();
        MediaPlayer next = new MediaPlayer();
        try {
            next.setDataSource(file.getAbsolutePath());
            next.setOnPreparedListener(p -> {
                if (p == player) p.start();
            });
            next.setOnCompletionListener(p -> {
                if (p == player) {
                    stopPlayback();
                    onEnd.run();
                }
            });
            next.setOnErrorListener((p, what, extra) -> {
                if (p == player) {
                    stopPlayback();
                    onFailure.run();
                }
                return true;
            });
            player = next;
            next.prepareAsync();
        } catch (IOException | RuntimeException e) {
            next.release();
            player = null;
            throw e;
        }
    }

    boolean playing() {
        return player != null;
    }

    void stopPlayback() {
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
