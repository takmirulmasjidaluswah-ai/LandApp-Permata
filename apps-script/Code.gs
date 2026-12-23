/**
 * SISTEM INFORMASI DESA - Google Apps Script + Spreadsheet
 * Langkah: tempel file ini sebagai Code.gs, jalankan setup() sekali, lalu Deploy > Web app.
 */
// ===== VERSI (harus sama dengan di Index.html; naik setiap build) =====
const APP_VERSION = '1.13.0';
const APP_BUILD = '20261223.2';
const SS = () => SpreadsheetApp.getActiveSpreadsheet();
// Link khusus: #beranda, #tema, #admin. Selain itu = URL biasa.
const NAV_DEF = [['Beranda', 'home', '#beranda'], ['Tema', 'palette', '#tema'], ['Admin', 'settings', '#admin']];

function doGet(e) {
  // Endpoint notifikasi untuk aplikasi Android: <link /exec>?api=notif
  if (e && e.parameter && e.parameter.api === 'notif') {
    let out;
    try { out = notifApi_(); } catch (err) { out = { ok: false, error: String(err.message), items: [] }; }
    return ContentService.createTextOutput(JSON.stringify(out)).setMimeType(ContentService.MimeType.JSON);
  }
  return HtmlService.createHtmlOutputFromFile('Index')
    .setTitle('Sistem Informasi Desa')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1, viewport-fit=cover')
    .setXFrameOptionsMode(HtmlService.XFrameOptionsMode.ALLOWALL);
}

/** Jalankan SEKALI (Run) untuk sheet Config yang sudah ada: menambah/mengisi github_repo & apk_nama bila belum ada atau masih kosong */
function tambahKonfigurasi() {
  const sh = SS().getSheetByName('Config');
  const v = sh.getDataRange().getValues();
  [['github_repo', 'takmirulmasjidaluswah-ai/LandApp-Permata'], ['apk_nama', 'SID-Permata.apk']].forEach(d => {
    const i = v.findIndex(r => String(r[0]) === d[0]);
    if (i < 0) sh.appendRow(d);
    else if (['', 'SID-Mustika.apk', 'takmirulmasjidaluswah-ai/LandApp-Mustika'].includes(String(v[i][1] || '').trim())) sh.getRange(i + 1, 2).setValue(d[1]);
  });
}

/** Jalankan SEKALI untuk membuat sheet & data awal */
function setup() {
  const ss = SS();
  usersSheet_();
  const mk = (name, head, rows) => {
    let sh = ss.getSheetByName(name) || ss.insertSheet(name);
    if (sh.getLastRow() === 0) {
      sh.getRange(1, 1, 1, head.length).setValues([head]).setFontWeight('bold').setBackground('#d9f2c0');
      if (rows.length) sh.getRange(2, 1, rows.length, head.length).setValues(rows);
      sh.setFrozenRows(1);
    }
  };
  mk('Config', ['Kunci', 'Nilai'], [
    ['nama_app', 'SISTEM INFORMASI DESA'],
    ['subtitle', 'Desa Permata, Paguyaman, Boalemo, Gorontalo'],
    ['logo', ''],
    ['info', 'SELAMAT DATANG DI SISTEM INFORMASI DESA   •   JAUHI NARKOBA!'],
    ['tema', 'hijau'],
    ['password', 'admin123'],
    ['notif_aktif', 'true'], ['notif_melayang', 'true'], ['notif_pengumuman', 'true'], ['notif_info', 'true'], ['notif_banner', 'false'], ['github_repo', 'takmirulmasjidaluswah-ai/LandApp-Permata'], ['apk_nama', 'SID-Permata.apk'],
    ['peta', JSON.stringify({ type: 'map', markers: [{ title: 'Molombulahe, Paguyaman, Boalemo, Gorontalo', address: 'Kec. Paguyaman, Kabupaten Boalemo, Gorontalo', lat: 0.640989, lng: 122.650893, is_center: true }], zoom: 13 })]
  ]);
  const m = [
    ['Profil Desa', 'landmark', ''], ['Statistik', 'chart', ''], ['IDM', 'thumb', ''], ['Informasi Publik', 'file', ''],
    ['Arsip Berita', 'archive', ''], ['Bansos', 'gift', ''], ['Produk Hukum', 'scale', ''], ['Peta Desa', 'map', '#peta'],
    ['Album Galeri', 'image', ''], ['Pengaduan', 'send', ''], ['Buku Tamu', 'book', ''], ['Surat Menyurat', 'mail', ''],
    ['Absensi', 'clipcheck', ''], ['Kinerja Aparat', 'award', ''], ['Informasi Kehadiran', 'usertime', ''], ['Tempat Ibadah', 'mosque', '']
  ].map((r, i) => [Utilities.getUuid().slice(0, 8), r[0], r[1], r[2], true, i + 1]);
  mk('Menu', ['ID', 'Label', 'Ikon', 'Link', 'Aktif', 'Urutan'], m);
  mk('Banner', ['Gambar'], []);
  mk('Notifikasi', ['ID', 'Judul', 'Isi', 'Link', 'Aktif'], []);
  mk('Pintasan', ['ID', 'Label', 'Ikon', 'Link', 'Aktif', 'Urutan'],
    NAV_DEF.map((n, i) => [Utilities.getUuid().slice(0, 8), n[0], n[1], n[2], true, i + 1]));
}

function rows_(name) {
  const sh = SS().getSheetByName(name);
  if (!sh) return [];
  const v = sh.getDataRange().getValues();
  const h = v.shift();
  return v.filter(r => r[0] !== '').map(r => Object.fromEntries(h.map((k, i) => [k, r[i]])));
}
function cfg_() { const o = {}; rows_('Config').forEach(r => o[r.Kunci] = r.Nilai); return o; }
function isOn_(a) { return a === true || String(a).toUpperCase() === 'TRUE'; }

/** Data untuk halaman publik */
function getData() {
  const errs = [];
  const safe = (label, fn, fb) => { try { return fn(); } catch (e) { errs.push(label + ': ' + e.message); return fb; } };
  if (!SS()) errs.push('Script tidak terikat ke Spreadsheet (buka Apps Script lewat menu Ekstensi di Spreadsheet Anda)');
  else ['Config', 'Menu'].forEach(n => { if (!SS().getSheetByName(n)) errs.push("Sheet '" + n + "' tidak ditemukan, jalankan setup()"); });
  return {
    v: APP_VERSION + ' · ' + APP_BUILD,
    config: safe('Config', () => { const o = cfg_(); delete o.password; return o; }, {}),
    menu: safe('Menu', () => rows_('Menu').filter(m => isOn_(m.Aktif)).sort((a, b) => a.Urutan - b.Urutan), []),
    banner: safe('Banner', () => rows_('Banner').map(b => norm_(b.Gambar)), []),
    nav: safe('Pintasan', () => nav_(true), []),
    errs: errs
  };
}
/** Jalankan manual dari editor (Run > diagnosa) lalu lihat Execution log: memeriksa koneksi ke Spreadsheet */
function diagnosa() {
  const ss = SS(), out = ['Versi: ' + APP_VERSION + ' · ' + APP_BUILD, ss ? 'Spreadsheet: ' + ss.getName() : 'TIDAK TERIKAT KE SPREADSHEET'];
  ['Config', 'Menu', 'Banner', 'Pintasan', 'Users', 'MOU'].forEach(n => {
    const sh = ss && ss.getSheetByName(n);
    out.push(n + ': ' + (sh ? Math.max(sh.getLastRow() - 1, 0) + ' baris' : 'TIDAK ADA'));
  });
  Logger.log(out.join('\n'));
  return out.join('\n');
}

function nav_(onlyActive) {
  let n = rows_('Pintasan').sort((a, b) => a.Urutan - b.Urutan);
  if (!n.length && onlyActive) return NAV_DEF.map((x, i) => ({ ID: 'd' + i, Label: x[0], Ikon: x[1], Link: x[2], Aktif: true, Urutan: i + 1 }));
  return onlyActive ? n.filter(x => isOn_(x.Aktif)) : n;
}

/** ===== ADMIN ===== */
function adminLogin(pw) {
  const me = auth_(pw);
  const st = {
    me: { user: me.user, role: me.role, can: can_(me.role) },
    menu: rows_('Menu').sort((a, b) => a.Urutan - b.Urutan),
    config: (() => { const c = cfg_(); delete c.password; return c; })(),
    banner: rows_('Banner').map(b => norm_(b.Gambar)),
    nav: nav_(false)
  };
  st.notif = (() => { try { return rows_('Notifikasi').map(r => ({ ID: String(r.ID), Judul: String(r.Judul), Isi: String(r.Isi), Link: String(r.Link), Aktif: isOn_(r.Aktif) })); } catch (e) { return []; } })();
  if (PERM.users.includes(me.role)) st.users = users_().map(r => ({ Username: r.Username, Role: r.Role, Aktif: isOn_(r.Aktif) }));
  return st;
}

function saveMenu(pw, m) {
  auth_(pw, m.ID ? 'menu_edit' : 'menu_add');
  const sh = SS().getSheetByName('Menu');
  const v = sh.getDataRange().getValues();
  const row = [m.ID || Utilities.getUuid().slice(0, 8), m.Label, m.Ikon, m.Link, m.Aktif !== false, Number(m.Urutan) || v.length];
  const i = m.ID ? v.findIndex(r => r[0] === m.ID) : -1;
  if (i > 0) sh.getRange(i + 1, 1, 1, 6).setValues([row]); else sh.appendRow(row);
  return adminLogin(pw);
}

function deleteMenu(pw, id) {
  auth_(pw, 'menu_delete');
  const sh = SS().getSheetByName('Menu');
  const i = sh.getDataRange().getValues().findIndex(r => r[0] === id);
  if (i > 0) sh.deleteRow(i + 1);
  return adminLogin(pw);
}

function saveConfig(pw, obj, banner) {
  auth_(pw, 'config');
  const sh = SS().getSheetByName('Config');
  const v = sh.getDataRange().getValues();
  Object.keys(obj).forEach(k => {
    if (k === 'password') return;
    const i = v.findIndex(r => r[0] === k);
    if (i > 0) sh.getRange(i + 1, 2).setValue(obj[k]); else sh.appendRow([k, obj[k]]);
  });
  if (Array.isArray(banner)) writeBanners_(banner);
  return adminLogin(pw);
}

/** Tombol pintasan (menu bawah) */
function saveNav(pw, m) {
  auth_(pw, m.ID ? 'nav_edit' : 'nav_add');
  const sh = SS().getSheetByName('Pintasan') || (setup(), SS().getSheetByName('Pintasan'));
  const v = sh.getDataRange().getValues();
  const row = [m.ID || Utilities.getUuid().slice(0, 8), m.Label, m.Ikon, m.Link, m.Aktif !== false, Number(m.Urutan) || v.length];
  const i = m.ID ? v.findIndex(r => r[0] === m.ID) : -1;
  if (i > 0) sh.getRange(i + 1, 1, 1, 6).setValues([row]); else sh.appendRow(row);
  return adminLogin(pw);
}

function deleteNav(pw, id) {
  auth_(pw, 'nav_delete');
  const sh = SS().getSheetByName('Pintasan');
  const i = sh.getDataRange().getValues().findIndex(r => r[0] === id);
  if (i > 0) sh.deleteRow(i + 1);
  return adminLogin(pw);
}

/** ===== BANNER (upload / link Google Drive) ===== */
const MAX_BANNER = 10;
const thumb_ = id => 'https://drive.google.com/thumbnail?id=' + id + '&sz=w1600';
function driveId_(u) {
  const m = String(u).match(/\/d\/([\w-]{15,})/) || String(u).match(/[?&]id=([\w-]{15,})/);
  return m ? m[1] : null;
}
function norm_(u) { const id = driveId_(u); return id ? thumb_(id) : String(u); }
function bannerFolder_() {
  const it = DriveApp.getFoldersByName('Banner Desa');
  return it.hasNext() ? it.next() : DriveApp.createFolder('Banner Desa');
}
function writeBanners_(list) {
  const sh = SS().getSheetByName('Banner') || (setup(), SS().getSheetByName('Banner'));
  if (sh.getLastRow() > 1) sh.getRange(2, 1, sh.getLastRow() - 1, 1).clearContent();
  if (list.length) sh.getRange(2, 1, list.length, 1).setValues(list.map(x => [x]));
}
function addBanner_(url) {
  const list = rows_('Banner').map(b => b.Gambar);
  if (list.length >= MAX_BANNER) throw new Error('Maksimal ' + MAX_BANNER + ' banner');
  list.push(url);
  writeBanners_(list);
}
/** Upload gambar dari perangkat -> folder "Banner Desa" di Google Drive */
function uploadBanner(pw, name, mime, b64) {
  auth_(pw, 'banner_add');
  const blob = Utilities.newBlob(Utilities.base64Decode(b64), mime || 'image/jpeg', name || 'banner.jpg');
  const f = bannerFolder_().createFile(blob);
  f.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);
  addBanner_(thumb_(f.getId()));
  return adminLogin(pw);
}
/** Tambah banner dari link Google Drive atau URL gambar */
function addBannerUrl(pw, url) {
  auth_(pw, 'banner_add');
  url = String(url).trim();
  if (!/^https?:\/\//.test(url)) throw new Error('Link tidak valid');
  const id = driveId_(url);
  if (id) {
    try { DriveApp.getFileById(id).setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW); } catch (e) {}
    url = thumb_(id);
  }
  addBanner_(url);
  return adminLogin(pw);
}
/** Ganti gambar pada satu banner (urutan tetap) */
function replaceBanner(pw, i, old, name, mime, b64) {
  auth_(pw, 'banner_edit');
  const list = rows_('Banner').map(b => b.Gambar);
  if (!list[i] || norm_(list[i]) !== old) throw new Error('Daftar banner sudah berubah, buka ulang Pengaturan');
  const f = bannerFolder_().createFile(Utilities.newBlob(Utilities.base64Decode(b64), mime || 'image/jpeg', name || 'banner.jpg'));
  f.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);
  list[i] = thumb_(f.getId());
  writeBanners_(list);
  return adminLogin(pw);
}
/** Teks berjalan: daftar kalimat, disimpan di Config 'info' dipisah " • " */
function saveInfo(pw, list) {
  list = (list || []).map(x => String(x).replace(/•/g, '-').trim()).filter(String);
  const sh = SS().getSheetByName('Config');
  const v = sh.getDataRange().getValues();
  const i = v.findIndex(r => r[0] === 'info');
  const n = i > 0 ? String(v[i][1]).split('•').filter(x => x.trim()).length : 0;
  auth_(pw, list.length > n ? 'info_add' : list.length < n ? 'info_delete' : 'info_edit');
  if (i > 0) sh.getRange(i + 1, 2).setValue(list.join(' • ')); else sh.appendRow(['info', list.join(' • ')]);
  return adminLogin(pw);
}
/** Simpan urutan / hapus banner */
function saveBanners(pw, list) {
  list = (list || []).slice(0, MAX_BANNER);
  const cur = rows_('Banner').map(b => norm_(b.Gambar));
  const removed = cur.some(x => list.indexOf(x) < 0);   // ada yang dihapus?
  auth_(pw, removed ? 'banner_delete' : 'banner_edit');
  writeBanners_(list);
  return adminLogin(pw);
}

/** ===== MOU KERJASAMA (hanya untuk admin) ===== */
const MOU_FIELDS = {
  nomor: '', tanggal: '', tempat: '',
  p1_nama: '', p1_jabatan: 'Pembuat Aplikasi', p1_alamat: '', p1_kontak: '',
  p2_nama: '', p2_desa: '', p2_kecamatan: '', p2_kabupaten: '', p2_alamat: '',
  biaya_utama: '1000000', biaya_tambah_min: '250000', biaya_tambah_max: '1000000',
  pembayaran: '', masa_berlaku: ''
};
// Format: "# " judul | "## " judul pasal | "- " butir | "1. " ayat | ">> " rata tengah | [[TTD]] kolom tanda tangan
const MOU_TEMPLATE = `# MEMORANDUM OF UNDERSTANDING (MOU)
# KERJASAMA PENGGUNAAN APLIKASI SISTEM INFORMASI DESA (SID)
>> Nomor: {{nomor}}

Pada hari ini, {{tanggal_lengkap}}, bertempat di {{tempat}}, yang bertanda tangan di bawah ini:
1. {{p1_nama}}, selaku {{p1_jabatan}}, beralamat di {{p1_alamat}}, nomor kontak {{p1_kontak}}, selanjutnya disebut PIHAK PERTAMA.
2. {{p2_nama}}, selaku Kepala Desa {{p2_desa}}, Kecamatan {{p2_kecamatan}}, Kabupaten {{p2_kabupaten}}, beralamat di {{p2_alamat}}, bertindak untuk dan atas nama Pemerintah Desa {{p2_desa}}, selanjutnya disebut PIHAK KEDUA.

PIHAK PERTAMA dan PIHAK KEDUA secara bersama-sama disebut PARA PIHAK. PARA PIHAK sepakat membuat Memorandum of Understanding (MOU) kerjasama penggunaan Aplikasi Sistem Informasi Desa dengan ketentuan sebagai berikut:

## PASAL 1 - APLIKASI
Aplikasi SID (Sistem Informasi Desa) yang menjadi objek kerjasama ini berisi:
- E-Kinerja;
- SIAP (Sistem Informasi Absensi Pegawai);
- Fitur tambahan lainnya.

## PASAL 2 - KEUNGGULAN APLIKASI E-KINERJA
- Mencatat kegiatan dengan mudah, kapan saja dan di mana saja;
- Kegiatan tercatat secara online, dapat diakses di mana saja;
- Laporan kegiatan tinggal dicetak dan ditandatangani;
- Laporan kegiatan yang diinput pada bulan sebelumnya dapat dicetak kembali;
- Kegiatan tidak akan hilang/terhapus meskipun HP rusak atau aplikasi terhapus;
- Kegiatan dapat diinput melalui perangkat orang lain, jika tidak memiliki perangkat HP;
- Aplikasi dapat dibuka melalui HP/Tablet/Laptop/Komputer;
- Pencetakan laporan wajib menggunakan Laptop/Komputer.

## PASAL 3 - KEUNGGULAN APLIKASI ABSENSI (SIAP)
- Absensi tidak lagi manual;
- Absensi menggunakan PIN untuk masing-masing pegawai;
- Absensi dilengkapi foto selfie saat masuk dan pulang;
- Absensi memiliki fitur pencatat lokasi;
- Absensi memiliki fitur tolak absensi jika tidak berada di lokasi Kantor Desa;
- Absensi dapat mengatur waktu masuk dan pulang;
- Absensi memiliki fitur riwayat dan rekapitulasi;
- Laporan absensi dapat dicetak;
- Terdapat notifikasi saat absensi masuk/pulang.

## PASAL 4 - BIAYA
1. Biaya penggunaan Aplikasi (khusus Aplikasi E-Kinerja dan Absensi) sebesar {{biaya_utama}} per Desa.
2. Apabila terdapat penambahan fitur pada Aplikasi, dikenakan biaya sebesar {{biaya_tambah_min}} sampai dengan {{biaya_tambah_max}}, disesuaikan dengan tingkat kerumitan fitur yang diminta.
3. Biaya sebagaimana dimaksud pada ayat (1) dan ayat (2) merupakan Biaya Jasa Pembuatan, bukan Biaya Layanan.
4. Waktu dan tata cara pembayaran: {{pembayaran}}.

## PASAL 5 - HAK DAN KEWAJIBAN
PIHAK KEDUA (Desa):
1. Berhak menggunakan Aplikasi sesuai kebutuhan Desa;
2. Wajib menggunakan Aplikasi hanya untuk kepentingan Desa, tidak untuk pihak lainnya.
PIHAK PERTAMA (Pembuat Aplikasi):
1. Berhak meminta biaya tambahan sesuai ketentuan Pasal 4 apabila terdapat permintaan penambahan fitur baru;
2. Wajib memastikan Aplikasi dapat digunakan oleh PIHAK KEDUA.

## PASAL 6 - LARANGAN DAN SANKSI
1. PIHAK KEDUA dilarang menjual/mengkomersilkan kembali penggunaan Aplikasi kepada pihak lain.
2. PIHAK PERTAMA dapat memutuskan kerjasama apabila terdapat pelanggaran terhadap penggunaan Aplikasi.

## PASAL 7 - JANGKA WAKTU
MOU ini berlaku selama {{masa_berlaku}}, dihitung sejak tanggal ditandatangani.

## PASAL 8 - PENYELESAIAN PERSELISIHAN
Apabila terjadi perselisihan dalam pelaksanaan MOU ini, PARA PIHAK sepakat menyelesaikannya secara musyawarah untuk mufakat.

## PASAL 9 - PENUTUP
Demikian MOU ini dibuat dalam rangkap 2 (dua) bermaterai cukup, masing-masing mempunyai kekuatan hukum yang sama, dan ditandatangani oleh PARA PIHAK tanpa paksaan dari pihak mana pun.

[[TTD]]`;

function mouPut_(sh, k, val) {
  const v = sh.getDataRange().getValues();
  const i = v.findIndex(r => r[0] === k);
  if (i > 0) sh.getRange(i + 1, 2).setValue(val); else sh.appendRow([k, val]);
}
function mouSheet_() {
  let sh = SS().getSheetByName('MOU');
  if (!sh) {
    sh = SS().insertSheet('MOU');
    sh.getRange('B:B').setNumberFormat('@');
    sh.getRange(1, 1, 1, 2).setValues([['Kunci', 'Nilai']]).setFontWeight('bold').setBackground('#d9f2c0');
    const rows = Object.keys(MOU_FIELDS).map(k => [k, MOU_FIELDS[k]]);
    rows.push(['template', MOU_TEMPLATE]);
    sh.getRange(2, 1, rows.length, 2).setValues(rows);
    sh.setColumnWidth(2, 500);
  }
  return sh;
}
function getMou(pw) {
  auth_(pw, 'mou_view'); mouSheet_();
  const f = {}; let t = '';
  rows_('MOU').forEach(r => { if (r.Kunci === 'template') t = String(r.Nilai); else f[r.Kunci] = String(r.Nilai == null ? '' : r.Nilai); });
  Object.keys(MOU_FIELDS).forEach(k => { if (!(k in f)) f[k] = MOU_FIELDS[k]; });
  return { fields: f, template: t || MOU_TEMPLATE };
}
function saveMou(pw, fields, template) {
  auth_(pw, 'mou_edit');
  const sh = mouSheet_();
  Object.keys(fields).forEach(k => mouPut_(sh, k, fields[k]));
  mouPut_(sh, 'template', template);
  return getMou(pw);
}
function resetMouTemplate(pw) {
  auth_(pw, 'mou_edit');
  mouPut_(mouSheet_(), 'template', MOU_TEMPLATE);
  return getMou(pw);
}
/** Simpan MOU sebagai PDF ke folder "MOU Desa" di Google Drive */
function exportMouPdf(pw, html, name) {
  auth_(pw, 'mou_view');
  const it = DriveApp.getFoldersByName('MOU Desa');
  const fo = it.hasNext() ? it.next() : DriveApp.createFolder('MOU Desa');
  const doc = '<html><head><meta charset="utf-8"></head><body style="font-family:Times New Roman,serif;font-size:12pt;line-height:1.5">' + html + '</body></html>';
  const blob = Utilities.newBlob(doc, 'text/html', 'mou.html').getAs('application/pdf').setName((name || 'MOU Kerjasama SID') + '.pdf');
  const f = fo.createFile(blob);
  return { url: f.getUrl(), name: f.getName() };
}

/** ===== USER, PERAN & HAK AKSES ===== */
// Atur hak akses di sini: siapa saja yang boleh melakukan tiap aksi.
const PERM = {
  menu_add: ['admin', 'superadmin'], menu_edit: ['admin', 'superadmin'], menu_delete: ['superadmin'],
  nav_add: ['admin', 'superadmin'], nav_edit: ['admin', 'superadmin'], nav_delete: ['superadmin'],
  banner_add: ['admin', 'superadmin'], banner_edit: ['admin', 'superadmin'], banner_delete: ['superadmin'],
  info_add: ['admin', 'superadmin'], info_edit: ['admin', 'superadmin'], info_delete: ['superadmin'],
  mou_view: ['admin', 'superadmin'], mou_edit: ['superadmin'],
  notif_add: ['admin', 'superadmin'], notif_edit: ['admin', 'superadmin'], notif_delete: ['superadmin'],
  config: ['superadmin'], users: ['superadmin']
};
const can_ = role => Object.keys(PERM).filter(k => PERM[k].includes(role));
const salt_ = () => 's' + Utilities.getUuid().replace(/-/g, '').slice(0, 12);
const hash_ = (salt, pw) => Utilities.base64Encode(Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, salt + ':' + pw, Utilities.Charset.UTF_8));

function usersSheet_() {
  let sh = SS().getSheetByName('Users');
  if (!sh) {
    sh = SS().insertSheet('Users');
    sh.getRange('A:D').setNumberFormat('@');
    sh.getRange(1, 1, 1, 5).setValues([['Username', 'Salt', 'Hash', 'Role', 'Aktif']]).setFontWeight('bold').setBackground('#d9f2c0');
    const pw = String(cfg_().password || 'admin123'), s = salt_();   // superadmin awal memakai password lama (default: admin123)
    sh.appendRow(['superadmin', s, hash_(s, pw), 'superadmin', true]);
    sh.setFrozenRows(1);
  }
  return sh;
}
function users_() { usersSheet_(); return rows_('Users'); }

function auth_(token, perm) {
  const s = CacheService.getScriptCache().get('s:' + token);
  if (!token || !s) throw new Error('Sesi berakhir, silakan login ulang');
  const ss = JSON.parse(s);
  const row = users_().find(r => String(r.Username) === ss.u && isOn_(r.Aktif));
  if (!row) throw new Error('Akun tidak aktif');
  if (perm && !(PERM[perm] || []).includes(row.Role)) throw new Error('Anda tidak memiliki izin untuk aksi ini');
  return { user: row.Username, role: row.Role };
}

function login(username, password) {
  const u = String(username || '').trim().toLowerCase(), cache = CacheService.getScriptCache();
  if (cache.get('lock:' + u)) throw new Error('Terlalu banyak percobaan. Coba lagi 5 menit lagi.');
  const row = users_().find(r => String(r.Username).toLowerCase() === u && isOn_(r.Aktif));
  if (!row || hash_(row.Salt, String(password)) !== row.Hash) {
    const n = Number(cache.get('fail:' + u) || 0) + 1;
    cache.put('fail:' + u, String(n), 600);
    if (n >= 5) cache.put('lock:' + u, '1', 300);
    throw new Error('Username atau password salah');
  }
  cache.remove('fail:' + u);
  const token = Utilities.getUuid() + Utilities.getUuid();
  cache.put('s:' + token, JSON.stringify({ u: row.Username }), 21600);   // sesi 6 jam
  return { token: token, state: adminLogin(token) };
}
function logout(token) { CacheService.getScriptCache().remove('s:' + token); return true; }

function changePassword(pw, oldPass, newPass) {
  const me = auth_(pw);
  if (String(newPass || '').length < 6) throw new Error('Password baru minimal 6 karakter');
  const sh = usersSheet_(), v = sh.getDataRange().getValues();
  const i = v.findIndex((r, ix) => ix > 0 && String(r[0]) === me.user);
  if (i < 0 || hash_(v[i][1], String(oldPass)) !== v[i][2]) throw new Error('Password lama salah');
  const s = salt_();
  sh.getRange(i + 1, 2, 1, 2).setValues([[s, hash_(s, String(newPass))]]);
  return true;
}

function otherSupers_(name) {
  return users_().filter(r => r.Role === 'superadmin' && isOn_(r.Aktif) && String(r.Username).toLowerCase() !== name).length;
}
function saveUser(pw, u) {
  auth_(pw, 'users');
  const name = String(u.Username || '').trim().toLowerCase();
  if (!/^[a-z0-9_.-]{3,30}$/.test(name)) throw new Error('Username 3-30 karakter (huruf, angka, titik, strip)');
  if (['admin', 'superadmin'].indexOf(u.Role) < 0) throw new Error('Peran tidak valid');
  const aktif = u.Aktif !== false, pass = String(u.Password || '');
  const sh = usersSheet_(), v = sh.getDataRange().getValues();
  const i = v.findIndex((r, ix) => ix > 0 && String(r[0]).toLowerCase() === name);
  if (i < 0) {
    if (pass.length < 6) throw new Error('Password minimal 6 karakter');
    const s = salt_();
    sh.appendRow([name, s, hash_(s, pass), u.Role, aktif]);
  } else {
    if (pass && pass.length < 6) throw new Error('Password minimal 6 karakter');
    const wasSuper = v[i][3] === 'superadmin' && isOn_(v[i][4]);
    if (wasSuper && !(u.Role === 'superadmin' && aktif) && otherSupers_(name) === 0) throw new Error('Harus ada minimal satu superadmin aktif');
    const s = pass ? salt_() : v[i][1], h = pass ? hash_(s, pass) : v[i][2];
    sh.getRange(i + 1, 1, 1, 5).setValues([[v[i][0], s, h, u.Role, aktif]]);
  }
  return adminLogin(pw);
}
function deleteUser(pw, username) {
  const me = auth_(pw, 'users');
  const name = String(username).toLowerCase();
  if (name === String(me.user).toLowerCase()) throw new Error('Tidak bisa menghapus akun sendiri');
  const sh = usersSheet_(), v = sh.getDataRange().getValues();
  const i = v.findIndex((r, ix) => ix > 0 && String(r[0]).toLowerCase() === name);
  if (i > 0) {
    if (v[i][3] === 'superadmin' && isOn_(v[i][4]) && otherSupers_(name) === 0) throw new Error('Harus ada minimal satu superadmin aktif');
    sh.deleteRow(i + 1);
  }
  return adminLogin(pw);
}

/** ===== NOTIFIKASI (dibaca aplikasi Android lewat ?api=notif) ===== */
function notifApi_() {
  const c = cfg_();
  const flag = (k, d) => {
    const v = c[k];
    if (v === undefined || v === '') return d;
    return v === true || ['true', '1', 'ya', 'on'].indexOf(String(v).toLowerCase()) >= 0;
  };
  const h = s => Utilities.base64EncodeWebSafe(Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, String(s), Utilities.Charset.UTF_8)).slice(0, 10);
  const items = [];
  if (flag('notif_pengumuman', true)) {
    rows_('Notifikasi').filter(r => isOn_(r.Aktif)).forEach(r =>
      items.push({ id: 'n' + r.ID, title: String(r.Judul || 'Pemberitahuan'), body: String(r.Isi || ''), link: String(r.Link || '') }));
  }
  if (flag('notif_info', true) && c.info) items.push({ id: 'info-' + h(c.info), title: 'Info ' + (c.subtitle || 'Desa'), body: String(c.info), link: '' });
  if (flag('notif_banner', false)) {
    const b = rows_('Banner').map(x => x.Gambar).join('|');
    if (b) items.push({ id: 'bn-' + h(b), title: 'Banner baru', body: 'Ada pembaruan banner di aplikasi.', link: '' });
  }
  return { ok: true, v: APP_VERSION, aktif: flag('notif_aktif', true), melayang: flag('notif_melayang', true), versi: flag('notif_versi', true), repo: String(c.github_repo || '').trim(), logo: String(c.logo || '').trim(), nama: String(c.nama_app || ''), items: items };
}
function saveNotif(pw, n) {
  auth_(pw, n.ID ? 'notif_edit' : 'notif_add');
  let sh = SS().getSheetByName('Notifikasi');
  if (!sh) {
    sh = SS().insertSheet('Notifikasi');
    sh.getRange(1, 1, 1, 5).setValues([['ID', 'Judul', 'Isi', 'Link', 'Aktif']]).setFontWeight('bold').setBackground('#d9f2c0');
    sh.setFrozenRows(1);
  }
  const judul = String(n.Judul || '').trim();
  if (!judul) throw new Error('Judul wajib diisi');
  const row = [n.ID || Utilities.getUuid().slice(0, 8), judul, String(n.Isi || '').trim(), String(n.Link || '').trim(), n.Aktif !== false];
  const v = sh.getDataRange().getValues();
  const i = n.ID ? v.findIndex((r, ix) => ix > 0 && String(r[0]) === String(n.ID)) : -1;
  if (i > 0) sh.getRange(i + 1, 1, 1, 5).setValues([row]); else sh.appendRow(row);
  return adminLogin(pw);
}
function deleteNotif(pw, id) {
  auth_(pw, 'notif_delete');
  const sh = SS().getSheetByName('Notifikasi');
  if (sh) {
    const i = sh.getDataRange().getValues().findIndex((r, ix) => ix > 0 && String(r[0]) === String(id));
    if (i > 0) sh.deleteRow(i + 1);
  }
  return adminLogin(pw);
}
