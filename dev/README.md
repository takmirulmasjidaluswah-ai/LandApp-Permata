# dev/ : membangun Index.html

`Index.src.html` adalah sumber yang bisa dibaca. `apps-script/Index.html` yang ditempel ke Apps Script adalah HASIL BUILD
(CSS dipadatkan, template literal/backtick diubah ke string biasa, JavaScript dipadatkan).

```
cd dev
npm install
node build.js        # menulis ../apps-script/Index.html
```
Setelah build, tempel isi `apps-script/Index.html` ke file `Index` di Apps Script lalu Deploy > New version.
