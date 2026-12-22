package app.sid.desa;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONObject;

/**
 * Cangkang aplikasi: menampilkan web app Apps Script (/exec) di dalam iframe,
 * sehingga spanduk "Aplikasi ini dibuat oleh pengguna Google Apps Script" tidak tampil.
 * Semua tautan /exec lain juga dibuka dengan cara yang sama.
 */
public class MainActivity extends Activity {
    static final int REQ_FILE = 1, REQ_PERM = 2, REQ_GEO = 3, REQ_NOTIF = 4, REQ_SELFIE = 5, REQ_CAM = 6;
    static final String BASE = "https://sid.app/";

    WebView web;
    FrameLayout root;
    WebView splash;
    long splashT0;
    final Handler ui = new Handler(Looper.getMainLooper());
    WebChromeClient.FileChooserParams pendingChooser;
    boolean camFront = true;
    boolean wrapperMode;
    ValueCallback<Uri[]> fileCb;
    PermissionRequest pendingReq;
    GeolocationPermissions.Callback geoCb;
    String geoOrigin;

    // ---------- helper tautan ----------
    static boolean isExec(String u) {
        if (u == null) return false;
        try {
            Uri p = Uri.parse(u);
            return "script.google.com".equals(p.getHost()) && u.contains("/macros/");
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isExternal(String u) {
        if (u == null) return false;
        String l = u.toLowerCase();
        return l.startsWith("tel:") || l.startsWith("mailto:") || l.startsWith("sms:") || l.startsWith("geo:")
                || l.startsWith("market:") || l.startsWith("intent:") || l.startsWith("whatsapp:")
                || l.startsWith("https://wa.me/") || l.startsWith("https://api.whatsapp.com/")
                || l.startsWith("https://maps.app.goo.gl/") || l.startsWith("https://www.google.com/maps")
                || l.startsWith("https://maps.google.com");
    }

    static boolean trusted(String origin) {
        if (origin == null) return false;
        try {
            Uri u = Uri.parse(origin);
            String h = u.getHost();
            return h != null && (h.equals("sid.app") || "https".equalsIgnoreCase(u.getScheme()));
        } catch (Exception e) {
            return false;
        }
    }

    static String wrapper(String url) {
        String u = url.replace("&", "&amp;").replace("\"", "&quot;");
        return "<!doctype html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<style>html,body{margin:0;height:100%;background:#f4f6f4}"
                + "iframe{border:0;width:100%;height:100%;display:block}</style></head><body>"
                + "<iframe src=\"" + u + "\" allow=\"geolocation *; camera *; clipboard-write *; fullscreen *\" allowfullscreen></iframe>"
                + "</body></html>";
    }

    boolean has(String perm) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    /** Mengembalikan true jika tautan sudah ditangani (dibuka di luar / Activity baru). */
    boolean handle(String url) {
        if (url == null || url.equals("about:blank")) return true;
        if (isExternal(url)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception ignored) {
            }
            return true;
        }
        if (wrapperMode) {
            Intent i = new Intent(this, MainActivity.class);
            i.putExtra("url", url);
            startActivity(i);
            return true;
        }
        return false;
    }

    // ---------- siklus hidup ----------
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            getWindow().setStatusBarColor(Color.parseColor(BuildConfig.THEME_COLOR));
        } catch (Exception ignored) {
        }
        String link = getIntent().getStringExtra("url");
        boolean linkMode = link != null && link.length() > 0;
        wrapperMode = !linkMode || isExec(link);

        web = new WebView(this);
        root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        setup(web, wrapperMode);

        if (!linkMode) {
            showSplash();
            web.loadDataWithBaseURL(BASE, wrapper(BuildConfig.EXEC_URL), "text/html", "utf-8", null);
            Notif.channels(this);
            Notif.schedule(this);
            askNotifPerm();
            Notif.pollAsync(this);
        } else if (wrapperMode) {
            web.loadDataWithBaseURL(BASE, wrapper(link), "text/html", "utf-8", null);
        } else {
            web.loadUrl(link);
        }
    }

    @SuppressWarnings("SetJavaScriptEnabled")
    void setup(WebView w, boolean withBridge) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setGeolocationEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setAllowFileAccess(false);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(w, true);

        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (!r.isForMainFrame()) return false;
                return handle(r.getUrl().toString());
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                WebView tmp = new WebView(MainActivity.this);
                tmp.setWebViewClient(new WebViewClient() {
                    boolean done = false;

                    void go(WebView v, String u) {
                        if (done || u == null || u.equals("about:blank")) return;
                        done = true;
                        if (!handle(u)) web.loadUrl(u);
                        v.stopLoading();
                        v.destroy();
                    }

                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                        go(v, r.getUrl().toString());
                        return true;
                    }

                    @Override
                    public void onPageStarted(WebView v, String u, android.graphics.Bitmap f) {
                        go(v, u);
                    }
                });
                WebView.WebViewTransport t = (WebView.WebViewTransport) resultMsg.obj;
                t.setWebView(tmp);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                pendingChooser = p;
                startChooser(p);
                return true;
            }

            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        boolean wantsVideo = false;
                        for (String r : req.getResources()) {
                            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) wantsVideo = true;
                        }
                        if (!wantsVideo || !trusted(req.getOrigin().toString())) {
                            req.deny();
                            return;
                        }
                        if (has(Manifest.permission.CAMERA)) {
                            req.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                        } else {
                            pendingReq = req;
                            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_PERM);
                        }
                    }
                });
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(final String origin, final GeolocationPermissions.Callback cb) {
                if (!trusted(origin)) {
                    cb.invoke(origin, false, false);
                    return;
                }
                if (has(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    cb.invoke(origin, true, false);
                } else {
                    geoCb = cb;
                    geoOrigin = origin;
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_GEO);
                }
            }
        });

        w.setDownloadListener((url, ua, cd, mime, len) -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception ignored) {
            }
        });

        if (withBridge) w.addJavascriptInterface(new Bridge(), "AndroidApp");
    }

    // ---------- layar pembuka (halaman assets/splash.html; tampilannya sama dengan di web) ----------
    void showSplash() {
        try {
            CharSequence name = getApplicationInfo().loadLabel(getPackageManager());
            // warna tema terakhir yang dipakai aplikasi (dikirim halaman lewat themeColor); cadangan: warna dari config.json
            String hex = Notif.sp(this).getString("theme_color", BuildConfig.THEME_COLOR);
            int base;
            try {
                base = Color.parseColor(hex);
            } catch (Exception e) {
                hex = "#3F8F12";
                base = Color.parseColor(hex);
            }
            int dark = Color.rgb((int) (Color.red(base) * 0.3f), (int) (Color.green(base) * 0.3f), (int) (Color.blue(base) * 0.3f));
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(dark));
            final WebView sw = new WebView(this);
            sw.setBackgroundColor(dark);
            sw.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
            sw.setVerticalScrollBarEnabled(false);
            sw.setHorizontalScrollBarEnabled(false);
            sw.setClickable(true); // jangan teruskan sentuhan ke halaman di bawahnya
            sw.setWebViewClient(new WebViewClient());
            WebSettings st = sw.getSettings();
            st.setJavaScriptEnabled(true);
            st.setAllowFileAccess(true);
            st.setAllowContentAccess(false);
            sw.loadUrl("file:///android_asset/splash.html?n=" + Uri.encode(String.valueOf(name))
                    + "&c=" + Uri.encode(hex)
                    + "&l=" + Uri.encode("file:///android_res/drawable/splash_logo.png"));
            root.addView(sw, new FrameLayout.LayoutParams(-1, -1));
            splash = sw;
            splashT0 = System.currentTimeMillis();
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    hideSplash();
                }
            }, 15000); // batas waktu (jaringan lambat); halaman memanggil ready() lebih awal bila data sudah tampil
        } catch (Throwable t) {
            splash = null;
        }
    }

    /** Selesaikan bilah progres, lalu pudar sambil membesar (minimal tampil 2,2 detik agar efeknya terlihat). */
    void hideSplash() {
        final WebView s = splash;
        if (s == null) return;
        splash = null;
        long wait = Math.max(0L, 2200L - (System.currentTimeMillis() - splashT0));
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    s.evaluateJavascript("splashDone()", null);
                } catch (Throwable ignored) {
                }
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        s.animate().alpha(0f).scaleX(1.15f).scaleY(1.15f).setDuration(600)
                                .withEndAction(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (root != null) root.removeView(s);
                                        try {
                                            s.destroy();
                                        } catch (Throwable ignored) {
                                        }
                                    }
                                }).start();
                    }
                }, 380);
            }
        }, wait);
    }

    // ---------- pilih foto: kamera (depan/belakang) atau galeri ----------
    static boolean acceptsImage(WebChromeClient.FileChooserParams p) {
        String[] a = p.getAcceptTypes();
        if (a == null || a.length == 0) return true;
        boolean blank = true;
        for (String t : a) {
            if (t == null) continue;
            t = t.trim().toLowerCase();
            if (t.length() == 0) continue;
            blank = false;
            if (t.startsWith("image") || t.equals("*/*") || t.endsWith(".jpg") || t.endsWith(".jpeg")
                    || t.endsWith(".png") || t.endsWith(".webp") || t.endsWith(".heic")) return true;
        }
        return blank;
    }

    void startChooser(final WebChromeClient.FileChooserParams p) {
        if (!acceptsImage(p)) {
            openGallery(p); // bukan foto (mis. PDF/video): pilih berkas biasa
            return;
        }
        if (p.isCaptureEnabled()) {
            openCamera(true); // atribut capture: langsung kamera, depan lebih dulu (selfie)
            return;
        }
        try {
            new AlertDialog.Builder(this)
                    .setTitle("Ambil foto dari")
                    .setItems(new String[]{"Kamera", "Galeri / Berkas"}, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int which) {
                            if (which == 0) openCamera(false);
                            else openGallery(p);
                        }
                    })
                    .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
                        @Override
                        public void onCancel(android.content.DialogInterface d) {
                            cancelChooser();
                        }
                    })
                    .show();
        } catch (Exception e) {
            openGallery(p);
        }
    }

    void openCamera(boolean front) {
        camFront = front;
        if (!has(Manifest.permission.CAMERA)) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
            return;
        }
        launchSelfie();
    }

    void launchSelfie() {
        try {
            startActivityForResult(new Intent(this, SelfieActivity.class).putExtra("facing", camFront ? "front" : "back"), REQ_SELFIE);
        } catch (Exception e) {
            if (pendingChooser != null) openGallery(pendingChooser);
            else cancelChooser();
        }
    }

    void openGallery(WebChromeClient.FileChooserParams p) {
        try {
            startActivityForResult(p.createIntent(), REQ_FILE);
        } catch (Exception e) {
            cancelChooser();
        }
    }

    void cancelChooser() {
        if (fileCb != null) {
            fileCb.onReceiveValue(null);
            fileCb = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Notif.pollSoon(this);
    }

    void askNotifPerm() {
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && Notif.enabled(this)) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        boolean ok = res.length > 0;
        for (int r : res) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        if (code == REQ_PERM && pendingReq != null) {
            if (ok) pendingReq.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
            else pendingReq.deny();
            pendingReq = null;
        }
        if (code == REQ_GEO && geoCb != null) {
            geoCb.invoke(geoOrigin, ok, false);
            geoCb = null;
        }
        if (code == REQ_NOTIF && ok) Notif.pollAsync(this);
        if (code == REQ_CAM) {
            if (ok) {
                launchSelfie();
            } else {
                Toast.makeText(this, "Izin kamera ditolak. Pilih foto dari galeri.", Toast.LENGTH_LONG).show();
                if (pendingChooser != null) openGallery(pendingChooser);
                else cancelChooser();
            }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE && fileCb != null) {
            fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCb = null;
        }
        if (req == REQ_SELFIE && fileCb != null) {
            Uri u = (res == RESULT_OK && data != null) ? data.getData() : null;
            fileCb.onReceiveValue(u != null ? new Uri[]{u} : null);
            fileCb = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }

    // ---------- jembatan ke halaman web (window.AndroidApp) ----------
    class Bridge {
        @JavascriptInterface
        public String info() {
            try {
                JSONObject o = new JSONObject();
                o.put("app", true);
                o.put("versionName", BuildConfig.VERSION_NAME);
                o.put("versionCode", BuildConfig.VERSION_CODE);
                o.put("repo", BuildConfig.GITHUB_REPO);
                o.put("notifOn", Notif.enabled(MainActivity.this));
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                boolean perm = Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS);
                o.put("permOk", perm && nm.areNotificationsEnabled());
                o.put("lastOk", Notif.sp(MainActivity.this).getLong("last_ok", 0L));
                o.put("lastErr", Notif.sp(MainActivity.this).getString("last_err", ""));
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                o.put("batteryOk", pm != null && pm.isIgnoringBatteryOptimizations(getPackageName()));
                return o.toString();
            } catch (Exception e) {
                return "{\"app\":true}";
            }
        }

        @JavascriptInterface
        public void setNotif(boolean on) {
            Notif.setEnabled(MainActivity.this, on);
            if (on) runOnUiThread(new Runnable() {
                public void run() {
                    askNotifPerm();
                }
            });
        }

        @JavascriptInterface
        public void requestPermission() {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                    } else {
                        try {
                            Intent i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                            startActivity(i);
                        } catch (Exception ignored) {
                        }
                    }
                }
            });
        }

        @JavascriptInterface
        public void test() {
            Notif.channels(MainActivity.this);
            Notif.show(MainActivity.this, "test", "Uji notifikasi", "Notifikasi melayang berfungsi dengan baik.", "", true);
        }

        /** Minta HP tidak membatasi baterai untuk aplikasi ini agar pemeriksaan notifikasi di latar belakang tidak dihentikan. */
        @JavascriptInterface
        public void batteryHelp() {
            runOnUiThread(new Runnable() {
                public void run() {
                    Uri pkg = Uri.parse("package:" + getPackageName());
                    try {
                        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                        if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg));
                        } else {
                            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
                        }
                    } catch (Exception e) {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
                        } catch (Exception ignored) {
                        }
                    }
                }
            });
        }

        /** Dipanggil halaman web setelah data awal tampil: layar pembuka boleh ditutup. */
        /** Halaman memberi tahu warna tema yang sedang dipakai; disimpan agar launcher berikutnya mengikuti tema. */
        @JavascriptInterface
        public void themeColor(String hex) {
            if (hex != null && hex.matches("#[0-9a-fA-F]{6}")) {
                Notif.sp(MainActivity.this).edit().putString("theme_color", hex).apply();
            }
        }

        @JavascriptInterface
        public void ready() {
            runOnUiThread(new Runnable() {
                public void run() {
                    hideSplash();
                }
            });
        }

        @JavascriptInterface
        public void pollNow() {
            Notif.pollAsync(MainActivity.this);
        }

        /** Membuka tautan (mis. unduhan APK terbaru) di peramban/pengunduh bawaan HP. */
        @JavascriptInterface
        public void openUrl(final String u) {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                    } catch (Exception ignored) {
                    }
                }
            });
        }
    }
}
