"""Adds ORVA's defaults to VS Code's settings without touching anything the person set."""
import json, os, re
G = os.path.dirname(os.path.abspath(__file__)); f = os.path.expanduser('~/.config/Code/User/settings.json')
new = json.load(open(G + '/home/.config/Code/User/settings.json')); old = {}
if os.path.exists(f):
    text = open(f, encoding='utf-8').read()
    try: old = json.loads(re.sub(r',(\s*[}\]])', r'\1', re.sub(r'^\s*//.*$', '', text, flags=re.M)) or '{}')
    except ValueError: raise SystemExit  # hand written in a way we cannot keep: leave it alone
if old.get('editor.fontFamily') == 'NanumGothicCoding, monospace': del old['editor.fontFamily']
os.makedirs(os.path.dirname(f), exist_ok=True)
json.dump({**new, **old}, open(f, 'w', encoding='utf-8'), indent=2, ensure_ascii=False)
# The keys our gestures use. Added once; other bindings stay as they are.
k = os.path.expanduser('~/.config/Code/User/keybindings.json'); ours = json.load(open(G + '/home/.config/Code/User/keybindings.json')); have = []
if os.path.exists(k):
    try: have = json.loads(re.sub(r',(\s*[}\]])', r'\1', re.sub(r'^\s*//.*$', '', open(k, encoding='utf-8').read(), flags=re.M)) or '[]')
    except ValueError: raise SystemExit
json.dump(have + [b for b in ours if b not in have], open(k, 'w', encoding='utf-8'), indent=2, ensure_ascii=False)
