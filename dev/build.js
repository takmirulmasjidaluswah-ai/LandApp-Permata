// Membangun apps-script/Index.html (versi siap tempel) dari dev/Index.src.html:
//  1) CSS dipadatkan (csso)
//  2) JavaScript: template literal (backtick) diubah menjadi string biasa (Babel), lalu dipadatkan (Terser)
// Pemakaian:  npm install   lalu   node build.js            (hasil: ../apps-script/Index.html)
const babel = require('@babel/core'), fs = require('fs'), path = require('path');
const { minify } = require('terser'), csso = require('csso');
const SRC = path.join(__dirname, 'Index.src.html');
const OUT = path.join(__dirname, '..', 'apps-script', 'Index.html');
(async () => {
  let html = fs.readFileSync(SRC, 'utf8');
  html = html.replace(/<style>([\s\S]*?)<\/style>/g, (m, css) => '<style>' + csso.minify(css).css + '</style>');
  const re = /<script>([\s\S]*?)<\/script>/g; let m, last = 0, out = '';
  while ((m = re.exec(html))) {
    out += html.slice(last, m.index); last = re.lastIndex;
    let code = m[1];
    if (code.includes('`')) {
      code = babel.transformSync(code, { plugins: [['@babel/plugin-transform-template-literals', { loose: true }]],
        compact: false, comments: false, configFile: false, babelrc: false }).code;
    }
    const r = await minify(code, { compress: { passes: 1 }, mangle: { toplevel: false }, format: { comments: false, ascii_only: false } });
    if (r.error) throw r.error;
    out += '<script>' + r.code + '</script>';
  }
  out += html.slice(last);
  out = out.replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n');
  if (out.includes('`')) throw new Error('Masih ada backtick di hasil build');
  fs.writeFileSync(OUT, out);
  console.log('OK', OUT, Buffer.byteLength(out), 'bytes');
})();
