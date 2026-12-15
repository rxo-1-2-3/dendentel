#!/usr/bin/env python3
"""index.html に style.css・sdbk.js・app.js を埋め込んで 1 枚の HTML にする。"""
import pathlib
import sys

here = pathlib.Path(__file__).parent
out_dir = here / 'dist'
out_dir.mkdir(exist_ok=True)

html = (here / 'index.html').read_text(encoding='utf-8')
style = (here / 'style.css').read_text(encoding='utf-8')
sdbk = (here / 'sdbk.js').read_text(encoding='utf-8')
app = (here / 'app.js').read_text(encoding='utf-8')

# 埋め込む JS に </script> があると途中で閉じてしまう
for name, src in (('sdbk.js', sdbk), ('app.js', app)):
    if '</script' in src.lower():
        sys.exit(f'{name} に </script> が入っています')

sdbk = sdbk.replace("if (typeof module !== 'undefined') module.exports = SDBK;", '')
html = html.replace('/*__STYLE__*/', style).replace('/*__SDBK__*/', sdbk).replace('/*__APP__*/', app)

out = out_dir / 'index.html'
out.write_text(html, encoding='utf-8')
print(f'{out} ({len(html.encode("utf-8")):,} bytes)')
