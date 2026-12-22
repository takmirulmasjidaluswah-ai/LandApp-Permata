package app.sid.desa;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;

/** Notifikasi: mengambil daftar pesan dari Apps Script (?api=notif) lalu menampilkannya. */
public final class Notif {
    static final String CH_HEADS = "sid_melayang";
    static final String CH_INFO = "sid_biasa";
    static final int JOB_ID = 4101;

    private Notif() {
    }

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("sid", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return sp(c).getBoolean("notif_on", true);
    }

    static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("notif_on", on).apply();
    }

    static void channels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel a = new NotificationChannel(CH_HEADS, "Notifikasi melayang", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("Pesan penting yang muncul melayang di layar");
        NotificationChannel b = new NotificationChannel(CH_INFO, "Notifikasi biasa", NotificationManager.IMPORTANCE_DEFAULT);
        b.setDescription("Pesan informasi tanpa tampilan melayang");
        nm.createNotificationChannel(a);
        nm.createNotificationChannel(b);
    }

    /** Pemeriksaan berkala di latar belakang (minimal 15 menit, batas dari Android). */
    static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js.getPendingJob(JOB_ID) != null) return;
            long iv = Math.max(15, BuildConfig.NOTIF_INTERVAL) * 60L * 1000L;
            JobInfo info = new JobInfo.Builder(JOB_ID, new ComponentName(c, NotifJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(iv)
                    .setPersisted(true)
                    .build();
            js.schedule(info);
        } catch (Exception ignored) {
        }
    }

    private static long lastAsync = 0;

    /** Notifikasi boleh tampil? (izin Android 13+ dan pengaturan notifikasi aplikasi). */
    static boolean allowed(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                return false;
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm == null || nm.areNotificationsEnabled();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Periksa pesan baru bila belum diperiksa dalam 15 detik terakhir (dipakai saat aplikasi dibuka kembali). */
    static void pollSoon(Context c) {
        synchronized (Notif.class) {
            if (System.currentTimeMillis() - lastAsync < 15000) return;
        }
        pollAsync(c);
    }

    static void pollAsync(final Context c) {
        synchronized (Notif.class) {
            lastAsync = System.currentTimeMillis();
        }
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    poll(app);
                } catch (Throwable ignored) {
                }
            }
        }).start();
    }

    /** Satu kali pemeriksaan; hasilnya (waktu sukses / pesan galat) dicatat agar bisa dilihat di layar Notifikasi. */
    static synchronized void poll(Context c) throws Exception {
        if (!enabled(c)) return;
        SharedPreferences p = sp(c);
        if (!allowed(c)) {
            // jangan tandai pesan sebagai "sudah dilihat" bila notifikasi belum boleh tampil
            p.edit().putString("last_err", "Izin notifikasi belum aktif").apply();
            return;
        }
        try {
            doPoll(c);
            p.edit().putLong("last_ok", System.currentTimeMillis()).putString("last_err", "").apply();
        } catch (Exception e) {
            String m = e.getMessage();
            if (m == null) m = e.getClass().getSimpleName();
            if (m.contains("<")) m = "Server mengembalikan halaman, bukan data. Pastikan Apps Script di-deploy untuk 'Siapa saja'.";
            p.edit().putString("last_err", m).apply();
            throw e;
        }
    }

    static void doPoll(Context c) throws Exception {
        String base = BuildConfig.EXEC_URL;
        String url = base + (base.contains("?") ? "&" : "?") + "api=notif";
        JSONObject o = new JSONObject(http(url));
        if (!o.optBoolean("aktif", true)) return;
        boolean heads = o.optBoolean("melayang", true);
        JSONArray items = o.optJSONArray("items");
        if (items == null) return;

        SharedPreferences sp = sp(c);
        Set<String> seen = new HashSet<String>(sp.getStringSet("seen", new HashSet<String>()));
        boolean seeded = sp.getBoolean("seeded", false);
        Set<String> current = new HashSet<String>();
        channels(c);
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            String id = it.optString("id");
            if (id.length() == 0) continue;
            current.add(id);
            if (seen.contains(id)) continue;
            seen.add(id);
            if (seeded) show(c, id, it.optString("title", "Pemberitahuan"), it.optString("body", ""), it.optString("link", ""), heads);
        }

        // Info "Versi Aplikasi Terbaru" (versi server + versi APK di GitHub) sebagai notifikasi
        if (o.optBoolean("versi", true)) {
            String vid = null, vbody = null, vtitle = "Versi Aplikasi Terbaru";
            boolean upd = false;
            try {
                String repo = repoOf(o.optString("repo", ""));
                if (repo.length() == 0) repo = repoOf(BuildConfig.GITHUB_REPO);
                String tag = repo.length() == 0 ? "" : new JSONObject(http("https://api.github.com/repos/" + repo + "/releases/latest")).optString("tag_name", "");
                String sv = o.optString("v", "");
                if (sv.length() > 0 && tag.length() > 0) {
                    String inst = BuildConfig.VERSION_NAME;
                    if (vcmp(tag, inst) > 0) {
                        // ada versi APK yang lebih baru dari yang terpasang: ingatkan (sekali per hari selama belum diperbarui)
                        upd = true;
                        vid = "upd-" + tag + "-" + (System.currentTimeMillis() / 86400000L);
                        vtitle = "Update Aplikasi";
                        vbody = "Segera Update Aplikasinya, versi terinstall saat ini " + vtag(inst) + ", versi terbaru " + vtag(tag);
                    } else {
                        vid = "ver-" + sv + "-" + tag;
                        vbody = "Server " + vtag(sv) + " \u00b7 APK " + vtag(tag);
                    }
                }
            } catch (Exception ignored) {
            }
            if (vid != null) {
                current.add(vid);
                if (!seen.contains(vid)) {
                    seen.add(vid);
                    if (seeded || upd) show(c, vid, vtitle, vbody, "", heads);
                }
                sp.edit().putString("ver_id", vid).apply();
            } else {
                String prev = sp.getString("ver_id", "");
                if (prev.length() > 0) current.add(prev); // gagal membaca GitHub: jangan anggap versi ini hilang
            }
        }
        seen.retainAll(current);
        sp.edit().putStringSet("seen", seen).putBoolean("seeded", true).apply();
    }

    /** Bandingkan nomor versi bertitik, mis. "v1.0.10" dan "1.0.9": hasil &gt;0 bila a lebih baru dari b. */
    static int vcmp(String a, String b) {
        int[] x = vnums(a), y = vnums(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
            if (p != q) return p > q ? 1 : -1;
        }
        return 0;
    }

    static int[] vnums(String s) {
        String[] p = (s == null ? "" : s).replaceFirst("^[^0-9]*", "").split("[^0-9]+");
        int[] r = new int[p.length];
        for (int i = 0; i < p.length; i++) {
            try {
                r[i] = Integer.parseInt(p[i]);
            } catch (Exception e) {
                r[i] = 0;
            }
        }
        return r;
    }

    static String vtag(String s) {
        s = s.trim();
        return s.toLowerCase().startsWith("v") ? s : "v" + s;
    }

    /** Terima "pemilik/nama" atau tautan repo GitHub lengkap; hasil kosong bila tidak valid. */
    static String repoOf(String s) {
        s = s == null ? "" : s.trim().replaceAll("^(https?://)?(www\\.)?github\\.com/", "").replaceAll("^/+|/+$", "").replaceAll("\\.git$", "");
        String[] p = s.split("/");
        if (p.length < 2) return "";
        String r = p[0] + "/" + p[1];
        return r.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+") ? r : "";
    }

    static void show(Context c, String id, String title, String body, String link, boolean heads) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Intent i = new Intent(c, MainActivity.class);
        if (link != null && link.length() > 0) i.putExtra("url", link);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, id.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(c, heads ? CH_HEADS : CH_INFO);
        } else {
            b = new Notification.Builder(c);
            b.setPriority(heads ? Notification.PRIORITY_HIGH : Notification.PRIORITY_DEFAULT);
            b.setDefaults(Notification.DEFAULT_ALL);
        }
        b.setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi);
        try {
            b.setColor(Color.parseColor(BuildConfig.THEME_COLOR));
            Bitmap big = BitmapFactory.decodeResource(c.getResources(), R.drawable.logo);
            if (big != null) b.setLargeIcon(big);
        } catch (Exception ignored) {
        }
        nm.notify(id.hashCode(), b.build());
    }

    static String http(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(20000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("Accept", "application/json");
        int code = h.getResponseCode();
        if (code >= 400) throw new IOException("HTTP " + code);
        InputStream in = h.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }
}
