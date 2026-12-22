package app.sid.desa;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Kamera foto sederhana untuk unggahan dari halaman web (absensi selfie, laporan kinerja).
 * Kamera depan menjadi bawaan, tombol di kanan atas membaliknya ke kamera belakang.
 * Hasil: berkas JPEG di cache aplikasi (sisi terpanjang maks. 1600 px), dikembalikan lewat Intent.getData().
 */
@SuppressWarnings("deprecation")
public class SelfieActivity extends Activity implements TextureView.SurfaceTextureListener {
    static final int MAX_SIDE = 1600;

    private FrameLayout root;
    private TextureView tv;
    private ImageView review;
    private FrameLayout liveBar, reviewBar;
    private TextView hint;
    private Camera cam;
    private final Camera.CameraInfo info = new Camera.CameraInfo();
    private SurfaceTexture surface;
    private boolean front = true, previewing = false, busy = false, reviewing = false;
    private File lastFile;
    private Bitmap shown;

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        front = !"back".equals(getIntent().getStringExtra("facing"));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Izin kamera belum diberikan", Toast.LENGTH_LONG).show();
            cancel();
            return;
        }
        cleanOld();
        buildUi();
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        tv = new TextureView(this);
        tv.setSurfaceTextureListener(this);
        root.addView(tv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        review = new ImageView(this);
        review.setBackgroundColor(Color.BLACK);
        review.setScaleType(ImageView.ScaleType.FIT_CENTER);
        review.setVisibility(View.GONE);
        root.addView(review, new FrameLayout.LayoutParams(-1, -1));

        hint = new TextView(this);
        hint.setText("Posisikan wajah di tengah layar");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(14);
        hint.setShadowLayer(6, 0, 2, 0xAA000000);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        hp.topMargin = dp(28);
        hp.leftMargin = dp(72);
        hp.rightMargin = dp(72);
        root.addView(hint, hp);

        // tombol balik kamera
        ImageView flip = new ImageView(this);
        flip.setImageResource(android.R.drawable.ic_menu_rotate);
        flip.setColorFilter(Color.WHITE);
        flip.setPadding(dp(11), dp(11), dp(11), dp(11));
        flip.setBackground(circle(0x66000000, 0, 0));
        flip.setContentDescription("Balik kamera");
        flip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (busy || reviewing) return;
                front = !front;
                releaseCamera();
                openCamera();
            }
        });
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END);
        fp.topMargin = dp(20);
        fp.rightMargin = dp(16);
        root.addView(flip, fp);

        // bilah bawah saat membidik: Batal | tombol rana
        liveBar = new FrameLayout(this);
        liveBar.setBackgroundColor(0x66000000);
        TextView cancelT = label("Batal", false);
        cancelT.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancel();
            }
        });
        liveBar.addView(cancelT, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START));
        FrameLayout shutter = new FrameLayout(this);
        shutter.setBackground(circle(Color.TRANSPARENT, Color.WHITE, dp(4)));
        View inner = new View(this);
        inner.setBackground(circle(Color.WHITE, 0, 0));
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER);
        shutter.addView(inner, ip);
        shutter.setContentDescription("Ambil foto");
        shutter.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                capture();
            }
        });
        liveBar.addView(shutter, new FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER));
        root.addView(liveBar, new FrameLayout.LayoutParams(-1, dp(120), Gravity.BOTTOM));

        // bilah bawah saat meninjau: Ulangi | Gunakan foto
        reviewBar = new FrameLayout(this);
        reviewBar.setBackgroundColor(0x99000000);
        reviewBar.setVisibility(View.GONE);
        TextView again = label("Ulangi", false);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                retake();
            }
        });
        reviewBar.addView(again, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START));
        TextView use = label("Gunakan foto", true);
        use.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                useIt();
            }
        });
        reviewBar.addView(use, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.END));
        root.addView(reviewBar, new FrameLayout.LayoutParams(-1, dp(120), Gravity.BOTTOM));

        setContentView(root);
    }

    private TextView label(String s, boolean primary) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(dp(22), dp(12), dp(22), dp(12));
        if (primary) {
            t.setBackground(circle(0xFF2E7D32, 0, 0, dp(26)));
        }
        return t;
    }

    private GradientDrawable circle(int fill, int stroke, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    private GradientDrawable circle(int fill, int stroke, int strokeW, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(radius);
        g.setColor(fill);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    // ---------- kamera ----------
    private int rotationDegrees() {
        switch (getWindowManager().getDefaultDisplay().getRotation()) {
            case Surface.ROTATION_90:
                return 90;
            case Surface.ROTATION_180:
                return 180;
            case Surface.ROTATION_270:
                return 270;
            default:
                return 0;
        }
    }

    private int findCamera(boolean wantFront) {
        Camera.CameraInfo ci = new Camera.CameraInfo();
        int n = Camera.getNumberOfCameras();
        for (int i = 0; i < n; i++) {
            Camera.getCameraInfo(i, ci);
            if ((ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) == wantFront) return i;
        }
        return n > 0 ? 0 : -1;
    }

    private static Camera.Size pick(List<Camera.Size> l, double ratio, long maxPixels) {
        Camera.Size best = null;
        double bestDiff = 1e9;
        for (Camera.Size s : l) {
            long px = (long) s.width * s.height;
            if (px > maxPixels) continue;
            double d = Math.abs((double) s.width / s.height - ratio);
            if (best == null || d < bestDiff - 0.001
                    || (Math.abs(d - bestDiff) <= 0.001 && px > (long) best.width * best.height)) {
                best = s;
                bestDiff = d;
            }
        }
        if (best == null) {
            for (Camera.Size s : l) {
                if (best == null || (long) s.width * s.height < (long) best.width * best.height) best = s;
            }
        }
        return best;
    }

    private void openCamera() {
        if (surface == null || cam != null || reviewing) return;
        try {
            int id = findCamera(front);
            if (id < 0) {
                Toast.makeText(this, "Kamera tidak tersedia", Toast.LENGTH_LONG).show();
                cancel();
                return;
            }
            cam = Camera.open(id);
            Camera.getCameraInfo(id, info);
            front = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT;
            int degrees = rotationDegrees();
            int display = front ? (360 - (info.orientation + degrees) % 360) % 360
                    : (info.orientation - degrees + 360) % 360;
            Camera.Parameters p = cam.getParameters();
            Camera.Size ps = pick(p.getSupportedPreviewSizes(), 4.0 / 3.0, 1300000L);
            p.setPreviewSize(ps.width, ps.height);
            Camera.Size pic = pick(p.getSupportedPictureSizes(), (double) ps.width / ps.height, 2600000L);
            p.setPictureSize(pic.width, pic.height);
            List<String> fm = p.getSupportedFocusModes();
            if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            p.setJpegQuality(90);
            p.setRotation(front ? (info.orientation - degrees + 360) % 360 : (info.orientation + degrees) % 360);
            try {
                cam.setParameters(p);
            } catch (Exception ignored) {
                // sebagian HP menolak kombinasi parameter; lanjut dengan bawaan kamera
            }
            cam.setDisplayOrientation(display);
            boolean swap = display % 180 == 90;
            fitPreview(swap ? ps.height : ps.width, swap ? ps.width : ps.height);
            cam.setPreviewTexture(surface);
            cam.startPreview();
            previewing = true;
            busy = false;
        } catch (Exception e) {
            releaseCamera();
            Toast.makeText(this, "Kamera tidak bisa dibuka (mungkin sedang dipakai aplikasi lain)", Toast.LENGTH_LONG).show();
            cancel();
        }
    }

    /** Ukuran tampilan pratinjau mengikuti rasio kamera agar tidak gepeng. */
    private void fitPreview(int vw, int vh) {
        int rw = root.getWidth(), rh = root.getHeight();
        if (rw <= 0 || rh <= 0 || vw <= 0 || vh <= 0) return;
        int w = rw, h = (int) ((long) rw * vh / vw);
        if (h > rh) {
            h = rh;
            w = (int) ((long) rh * vw / vh);
        }
        tv.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
    }

    private void releaseCamera() {
        previewing = false;
        if (cam != null) {
            try {
                cam.stopPreview();
            } catch (Exception ignored) {
            }
            try {
                cam.release();
            } catch (Exception ignored) {
            }
            cam = null;
        }
    }

    private void capture() {
        if (cam == null || busy || !previewing) return;
        busy = true;
        try {
            cam.takePicture(null, null, new Camera.PictureCallback() {
                @Override
                public void onPictureTaken(byte[] data, Camera c) {
                    previewing = false;
                    process(data);
                }
            });
        } catch (Exception e) {
            busy = false;
            Toast.makeText(this, "Gagal mengambil foto", Toast.LENGTH_SHORT).show();
        }
    }

    /** Putar sesuai EXIF, kecilkan, simpan ulang sebagai JPEG tegak (tanpa tag orientasi). */
    private void process(final byte[] data) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap out = null;
                File f = null;
                try {
                    File dir = new File(getCacheDir(), "selfie");
                    dir.mkdirs();
                    f = new File(dir, "foto_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg");
                    FileOutputStream o = new FileOutputStream(f);
                    o.write(data);
                    o.close();
                    int ori = new ExifInterface(f.getAbsolutePath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    int deg = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                            : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
                    BitmapFactory.Options bo = new BitmapFactory.Options();
                    bo.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getAbsolutePath(), bo);
                    int sample = 1;
                    while (Math.max(bo.outWidth, bo.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = sample;
                    Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
                    if (bm == null) throw new Exception("decode");
                    Matrix m = new Matrix();
                    if (deg != 0) m.postRotate(deg);
                    float sc = Math.min(1f, (float) MAX_SIDE / Math.max(bm.getWidth(), bm.getHeight()));
                    if (sc < 1f) m.postScale(sc, sc);
                    out = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
                    if (out != bm) bm.recycle();
                    FileOutputStream fo = new FileOutputStream(f);
                    out.compress(Bitmap.CompressFormat.JPEG, 88, fo);
                    fo.close();
                } catch (Throwable t) {
                    out = null;
                }
                final Bitmap fb = out;
                final File ff = f;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        if (fb == null) {
                            Toast.makeText(SelfieActivity.this, "Gagal memproses foto, coba lagi", Toast.LENGTH_SHORT).show();
                            if (cam != null) {
                                try {
                                    cam.startPreview();
                                    previewing = true;
                                } catch (Exception ignored) {
                                }
                            }
                            return;
                        }
                        lastFile = ff;
                        shown = fb;
                        review.setImageBitmap(fb);
                        setReview(true);
                    }
                });
            }
        }).start();
    }

    private void setReview(boolean on) {
        reviewing = on;
        review.setVisibility(on ? View.VISIBLE : View.GONE);
        reviewBar.setVisibility(on ? View.VISIBLE : View.GONE);
        liveBar.setVisibility(on ? View.GONE : View.VISIBLE);
        hint.setVisibility(on ? View.GONE : View.VISIBLE);
    }

    private void retake() {
        if (lastFile != null) lastFile.delete();
        lastFile = null;
        review.setImageDrawable(null);
        if (shown != null) {
            shown.recycle();
            shown = null;
        }
        setReview(false);
        if (cam != null) {
            try {
                cam.startPreview();
                previewing = true;
                return;
            } catch (Exception ignored) {
            }
            releaseCamera();
        }
        openCamera();
    }

    private void useIt() {
        if (lastFile == null) return;
        Intent r = new Intent();
        r.setData(Uri.fromFile(lastFile));
        setResult(RESULT_OK, r);
        finish();
    }

    private void cancel() {
        setResult(RESULT_CANCELED);
        finish();
    }

    private void cleanOld() {
        try {
            File[] fs = new File(getCacheDir(), "selfie").listFiles();
            if (fs == null) return;
            long limit = System.currentTimeMillis() - 2L * 24 * 3600 * 1000;
            for (File f : fs) if (f.lastModified() < limit) f.delete();
        } catch (Exception ignored) {
        }
    }

    // ---------- TextureView ----------
    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        surface = st;
        openCamera();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        surface = null;
        releaseCamera();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }

    @Override
    protected void onPause() {
        releaseCamera();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (surface != null && !reviewing) openCamera();
    }

    @Override
    public void onBackPressed() {
        cancel();
    }

    @Override
    protected void onDestroy() {
        releaseCamera();
        super.onDestroy();
    }
}
