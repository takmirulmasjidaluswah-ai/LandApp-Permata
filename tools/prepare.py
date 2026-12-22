#!/usr/bin/env python3
"""Menyiapkan build APK dari app-config/config.json:
 - menulis android/generated.properties, strings.xml, colors.xml
 - membuat ikon launcher dari app-config/logo.png (atau logo server bila "logo_dari_server": true)
   (ukuran otomatis, maks 55%, seluruh logo muat di topeng bulat)
 - menentukan nomor versi dan menuliskannya ke $GITHUB_ENV
Bisa juga dijalankan di komputer: python tools/prepare.py
"""
import json, os, re, sys, time, shutil, html, io, base64
import urllib.request
from xml.sax.saxutils import escape
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CFG = os.path.join(ROOT, "app-config", "config.json")
LOGO = os.path.join(ROOT, "app-config", "logo.png")
RES = os.path.join(ROOT, "android", "app", "src", "main", "res")
LOGO_RATIO = 0.55          # batas atas ukuran logo (sisi terpanjang) dari kanvas ikon
CIRCLE_SAFE = 0.28         # seluruh logo harus muat dalam lingkaran berjari-jari 28% kanvas (aman untuk topeng bulat)
DENS = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}


def fail(msg):
    print("\n*** KESALAHAN KONFIGURASI ***\n" + msg + "\n", file=sys.stderr)
    sys.exit(1)


def color(v, name):
    v = str(v).strip()
    if not re.fullmatch(r"#[0-9a-fA-F]{6}", v):
        fail(f"'{name}' harus berformat #RRGGBB, contoh #3F8F12 (isi sekarang: {v})")
    return v.upper()


def main():
    try:
        cfg = json.load(open(CFG, encoding="utf-8"))
    except Exception as e:
        fail(f"app-config/config.json tidak dapat dibaca: {e}")

    exec_url = (os.environ.get("EXEC_URL_INPUT") or cfg.get("exec_url", "")).strip()
    if not re.fullmatch(r"https://script\.google\.com/(a/macros/[^/]+/)?macros/s/[\w-]+/exec", exec_url):
        fail("Isi 'exec_url' di app-config/config.json dengan link Web App Anda, "
             "bentuknya: https://script.google.com/macros/s/xxxxx/exec\n"
             f"(isi sekarang: {exec_url})")

    app_name = str(cfg.get("app_name", "SID Desa")).strip() or "SID Desa"
    pkg = str(cfg.get("package_id", "id.desa.sid")).strip()
    if not re.fullmatch(r"[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+", pkg):
        fail(f"'package_id' tidak valid: {pkg}. Contoh: id.desa.mutiara (huruf kecil, angka, titik)")
    theme = color(cfg.get("theme_color", "#3F8F12"), "theme_color")
    icon_bg = color(cfg.get("icon_background", theme), "icon_background")
    prefix = str(cfg.get("version_prefix", "1.0")).strip()
    if not re.fullmatch(r"\d+(\.\d+)*", prefix):
        fail(f"'version_prefix' harus angka bertitik, contoh 1.0 (isi sekarang: {prefix})")
    interval = max(15, int(cfg.get("notif_interval_minutes", 15)))

    run = int(os.environ.get("GITHUB_RUN_NUMBER", "1") or 1)
    version_name = f"{prefix}.{run}"
    version_code = max(1, int(time.time() // 60) - 29_000_000)   # selalu naik, aman walau repo dibuat ulang
    repo = os.environ.get("GITHUB_REPOSITORY", cfg.get("github_repo", ""))

    # ---- generated.properties
    props = {
        "package_id": pkg, "exec_url": exec_url, "version_name": version_name,
        "version_code": version_code, "github_repo": repo, "theme_color": theme,
        "notif_interval": interval, "keystore_password": "sidkeystore",
    }
    with open(os.path.join(ROOT, "android", "generated.properties"), "w", encoding="utf-8") as f:
        for k, v in props.items():
            f.write(f"{k}={v}\n")

    # ---- strings & colors
    os.makedirs(os.path.join(RES, "values"), exist_ok=True)
    with open(os.path.join(RES, "values", "strings.xml"), "w", encoding="utf-8") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
                f'    <string name="app_name">{escape(app_name).replace(chr(39), chr(92) + chr(39))}</string>\n</resources>\n')
    with open(os.path.join(RES, "values", "colors.xml"), "w", encoding="utf-8") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
                f'    <color name="ic_launcher_background">{icon_bg}</color>\n'
                f'    <color name="theme_color">{theme}</color>\n</resources>\n')

    # ---- ikon
    # Sumber logo ikon: default = app-config/logo.png. Isi "logo_dari_server": true di config.json
    # bila ingin memakai logo yang diatur admin di server (cadangan: logo.png).
    logo = None
    if cfg.get("logo_dari_server") is True or not os.path.exists(LOGO):
        logo = fetch_server_logo(exec_url)
    if logo is None:
        if not os.path.exists(LOGO):
            fail("File app-config/logo.png tidak ditemukan dan logo server tidak tersedia.")
        logo = Image.open(LOGO).convert("RGBA")
        print("OK  logo ikon: app-config/logo.png")
    bbox = logo.getchannel("A").getbbox()          # buang tepi transparan agar ukuran tepat 60%
    if bbox:
        logo = logo.crop(bbox)
    global LOGO_RATIO
    LOGO_RATIO = min(LOGO_RATIO, safe_ratio(logo))
    print(f"OK  ukuran logo = {LOGO_RATIO*100:.1f}% dari kanvas ikon (seluruh logo muat dalam topeng bulat)")
    make_icons(logo, icon_bg)
    pages_url = make_site(exec_url, app_name, theme, icon_bg, logo, repo)

    # ---- env untuk langkah workflow berikutnya
    envf = os.environ.get("GITHUB_ENV")
    if envf:
        with open(envf, "a") as f:
            f.write(f"VERSION_NAME={version_name}\nAPP_LABEL={app_name}\nPAGES_URL={pages_url}\n")
    print(f"OK  app='{app_name}' package={pkg} versi={version_name} (code {version_code}) repo={repo or '-'}")


def _drive_direct(url):
    """Ubah tautan berbagi Google Drive menjadi tautan unduh langsung."""
    m = (re.search(r"drive\.google\.com/file/d/([\w-]+)", url)
         or re.search(r"drive\.google\.com/(?:open|uc|thumbnail)\?[^#]*?id=([\w-]+)", url)
         or re.search(r"docs\.google\.com/uc\?[^#]*?id=([\w-]+)", url))
    return f"https://drive.google.com/uc?export=download&id={m.group(1)}" if m else url


def fetch_server_logo(exec_url):
    """Ambil logo yang diatur admin di server (Config 'logo'); None bila tidak ada/gagal."""
    ua = {"User-Agent": "Mozilla/5.0 (SID-Build)"}
    try:
        req = urllib.request.Request(exec_url + "?api=notif", headers=ua)
        data = json.loads(urllib.request.urlopen(req, timeout=40).read().decode("utf-8"))
    except Exception as e:
        print(f"PERINGATAN: tidak bisa membaca server ({e}).")
        return None
    url = str(data.get("logo") or "").strip()
    if not url:
        print("Info: server belum punya logo (Pengaturan > URL logo kosong atau Code.gs belum diperbarui).")
        return None
    try:
        if url.startswith("data:image"):
            raw = base64.b64decode(url.split(",", 1)[1])
        else:
            req = urllib.request.Request(_drive_direct(url), headers=ua)
            raw = urllib.request.urlopen(req, timeout=40).read()
        img = Image.open(io.BytesIO(raw)).convert("RGBA")
        print(f"OK  logo server dipakai: {url[:80]} ({img.width}x{img.height})")
        return img
    except Exception as e:
        print(f"PERINGATAN: logo server gagal dibaca ({e}); memakai logo cadangan.")
        return None


def make_site(exec_url, app_name, theme, icon_bg, logo, repo):
    """Halaman pembungkus untuk GitHub Pages: membuka /exec di dalam bingkai tanpa spanduk Google."""
    out = os.path.join(ROOT, "_site")
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    tpl = open(os.path.join(ROOT, "web", "index.html"), encoding="utf-8").read()
    page = (tpl.replace("{{EXEC_URL}}", exec_url).replace("{{THEME}}", theme)
               .replace("{{APP_NAME}}", html.escape(app_name, quote=True)))
    open(os.path.join(out, "index.html"), "w", encoding="utf-8").write(page)
    bg = tuple(int(icon_bg[i:i + 2], 16) for i in (1, 3, 5)) + (255,)
    for size in (192, 512):                      # ikon "tambahkan ke layar utama": logo 60%
        paste_center(Image.new("RGBA", (size, size), bg), fit(logo, size * LOGO_RATIO)).save(os.path.join(out, f"icon-{size}.png"))
    icons = []
    for size in (192, 512):
        for purpose in ("any", "maskable"):
            icons.append({"src": f"icon-{size}.png", "sizes": f"{size}x{size}", "type": "image/png", "purpose": purpose})
    manifest = {"name": app_name, "short_name": app_name[:12], "start_url": ".", "scope": ".",
                "display": "standalone", "background_color": "#F4F6F4", "theme_color": theme, "icons": icons}
    json.dump(manifest, open(os.path.join(out, "manifest.webmanifest"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    if "/" in repo:
        owner, name = repo.split("/", 1)
        return f"https://{owner.lower()}.github.io/{name}/"
    return ""


def safe_ratio(logo):
    """Rasio sisi-terpanjang logo agar titik terjauhnya tetap di dalam lingkaran aman ikon bulat."""
    t = logo.copy()
    t.thumbnail((256, 256))
    px = t.getchannel("A").load()
    w, h = t.size
    cx, cy = w / 2.0, h / 2.0
    far = 0.0
    for y in range(h):
        for x in range(w):
            if px[x, y] > 20:
                d = ((x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2) ** 0.5
                if d > far:
                    far = d
    if far <= 0:
        return LOGO_RATIO
    return CIRCLE_SAFE * max(w, h) / far


def fit(img, box):
    """Skalakan logo agar sisi terpanjangnya = box piksel."""
    s = box / max(img.size)
    return img.resize((max(1, round(img.width * s)), max(1, round(img.height * s))), Image.LANCZOS)


def paste_center(canvas, img):
    canvas.alpha_composite(img, ((canvas.width - img.width) // 2, (canvas.height - img.height) // 2))
    return canvas


def make_icons(logo, bg_hex):
    bg = tuple(int(bg_hex[i:i + 2], 16) for i in (1, 3, 5)) + (255,)
    for name, d in DENS.items():
        folder = os.path.join(RES, f"mipmap-{name}")
        os.makedirs(folder, exist_ok=True)
        # lapisan depan ikon adaptif: kanvas 108dp, logo 60%
        S = round(108 * d)
        fg = paste_center(Image.new("RGBA", (S, S), (0, 0, 0, 0)), fit(logo, S * LOGO_RATIO))
        fg.save(os.path.join(folder, "ic_launcher_foreground.png"))
        # ikon lama (Android < 8): kotak membulat & lingkaran, logo 60%
        L = round(48 * d)
        sq = Image.new("RGBA", (L, L), (0, 0, 0, 0))
        ImageDraw.Draw(sq).rounded_rectangle([0, 0, L - 1, L - 1], radius=round(L * 0.2), fill=bg)
        paste_center(sq, fit(logo, L * LOGO_RATIO)).save(os.path.join(folder, "ic_launcher.png"))
        rd = Image.new("RGBA", (L, L), (0, 0, 0, 0))
        ImageDraw.Draw(rd).ellipse([0, 0, L - 1, L - 1], fill=bg)
        paste_center(rd, fit(logo, L * LOGO_RATIO)).save(os.path.join(folder, "ic_launcher_round.png"))
    # logo untuk ikon besar pada notifikasi
    nd = os.path.join(RES, "drawable-nodpi")
    os.makedirs(nd, exist_ok=True)
    big = fit(logo, 192)
    sq = Image.new("RGBA", (256, 256), bg)
    paste_center(sq, big).save(os.path.join(nd, "logo.png"))
    # logo transparan untuk layar pembuka (di atas piringan putih)
    paste_center(Image.new("RGBA", (512, 512), (0, 0, 0, 0)), fit(logo, 420)).save(os.path.join(nd, "splash_logo.png"))


if __name__ == "__main__":
    main()
