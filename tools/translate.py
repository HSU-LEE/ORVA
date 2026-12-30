#!/usr/bin/env python3
"""Builds res/values-*/strings.xml from tools/translations/*.txt: line N translates string N of values/strings.xml."""
import html, os, re, sys
os.chdir(os.path.join(os.path.dirname(__file__), '..')); R = 'app/src/main/res/'
names = re.findall(r'<string name="(\w+)">(.*?)</string>', open(R + 'values/strings.xml').read())
esc = lambda s: html.escape(s, quote=False).replace("'", "\\'").replace('"', '\\"')
bad = 0
for f in sorted(os.listdir('tools/translations')):
    lines = open('tools/translations/' + f).read().rstrip('\n').split('\n')
    if len(lines) != len(names): print(f, 'has', len(lines), 'lines, expected', len(names)); bad = 1; continue
    for (n, en), t in zip(names, lines):
        if en.count('%1$s') != t.count('%1$s') or not t.strip(): print(f, n, 'placeholder or empty'); bad = 1
    d = R + 'values-' + f[:-4]; os.makedirs(d, exist_ok=True)
    open(d + '/strings.xml', 'w').write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + ''.join(f'    <string name="{n}">{esc(t)}</string>\n' for (n, _), t in zip(names, lines)) + '</resources>\n')
sys.exit(bad)
