"""Adds ORVA's defaults to VS Code's settings without touching anything the person set."""
import json, os, re
G = os.path.dirname(os.path.abspath(__file__)); U = os.path.expanduser('~/.config/Code/User/')

def read(path, empty):
    """The content, or None if it is written in a way that we cannot keep."""
    if not os.path.exists(path): return empty
    text = open(path, encoding='utf-8').read()
    if not text.strip(): return empty
    try: return json.loads(text)
    except ValueError: pass
    # VS Code allows comments and trailing commas. Strings are matched first, so nothing inside them is changed.
    plain = re.sub(r'("(?:\\.|[^"\\])*")|//[^\n]*|/\*.*?\*/', lambda m: m.group(1) or '', text, flags=re.S)
    plain = re.sub(r'("(?:\\.|[^"\\])*")|,(\s*[}\]])', lambda m: m.group(1) or m.group(2), plain, flags=re.S)
    try: return json.loads(plain)
    except ValueError: return None

def write(path, data):
    """Complete or not at all. What had comments is kept beside it."""
    os.makedirs(U, exist_ok=True)
    if os.path.exists(path):
        text = open(path, encoding='utf-8').read()
        try: json.loads(text or '{}')
        except ValueError: open(path + '.before-orva', 'w', encoding='utf-8').write(text)
    with open(path + '.new', 'w', encoding='utf-8') as f: json.dump(data, f, indent=2, ensure_ascii=False)
    os.replace(path + '.new', path)

new = json.load(open(G + '/home/.config/Code/User/settings.json')); old = read(U + 'settings.json', {})
if isinstance(old, dict):
    ours = old.get('editor.fontFamily') == 'NanumGothicCoding, monospace'
    if ours: del old['editor.fontFamily']
    if ours or any(k not in old for k in new): write(U + 'settings.json', {**new, **old})
# The keys our gestures use. Added once; other bindings stay as they are.
keys = json.load(open(G + '/home/.config/Code/User/keybindings.json')); have = read(U + 'keybindings.json', [])
if isinstance(have, list) and any(b not in have for b in keys): write(U + 'keybindings.json', have + [b for b in keys if b not in have])
