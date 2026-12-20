"""Makes up random apps and random edits to them, for EngineTest: fuzz.py <seed> <apps> <file>. `?` is what a fresh start of the same code gives."""
import random, sys

def family(r, steps):
    n = r.randint(4, 8)
    parent = {i: r.randrange(i) for i in range(1, n)}
    faces = {k: r.randrange(n) for k in ('i', 'j')}  # The one class that implements each interface.
    stay = set(range(n)) if r.random() < .5 else set(range(n)) - {n - 1}
    up = lambda c: [c] + (up(parent[c]) if c in parent else [])
    defs, has, fields, priv, gone = {}, {'i': True, 'j': True}, {}, {}, set()
    salt = 0
    def body(kind, i, c):
        nonlocal salt
        salt += 1
        return (salt, r.random() < .6, r.random() < .4, r.random() < .4, r.random() < .4, r.random() < .3, r.random() < .25)
    names = [('m', i) for i in range(4)] + [('i', 0), ('i', 1), ('j', 0)]
    owner = lambda k: None if k == 'm' else faces[k]
    for c in range(n):
        for k, i in names:
            if r.random() < (.9 if c == 0 and k == 'm' else .35) and (k == 'm' or owner(k) in up(c)): defs[c, k, i] = body(k, i, c)
        fields[c] = {f for f in range(3) if r.random() < .3}
        if r.random() < .5: priv[c] = body('p', 0, c)
    face = {(k, i): body(k, i, None) for k, i in names if k != 'm' and r.random() < .8}
    def exists(c, k, i):
        return any((a, k, i) in defs for a in up(c)) or (k != 'm' and owner(k) in up(c) and (k, i) in face)
    def above(c, k, i):
        return c in parent and exists(parent[c], k, i) or k != 'm' and owner(k) == c and (k, i) in face
    def text(b, c, k, i):
        salt, sup, call, fld, pr, lam, comp = b
        s = [f'"{k}{i}s{salt}"']
        if c is not None and k != 'p' and sup and above(c, k, i): s.append(f'super.{k}{i}()')
        lower = [x for x in names if names.index(x) < (names.index((k, i)) if k != 'p' else 0)]
        if call and lower:
            t = lower[salt % len(lower)]
            if (exists(c, *t) if c is not None else t[0] == k and t in face): s.append(f'{t[0]}{t[1]}()')
        if c is not None and fld:
            fs = sorted((a, f) for a in up(c) for f in fields[a])
            if fs: a, f = fs[salt % len(fs)]; s.append(f'v{a}_{f}')
        if c is not None and pr and k != 'p' and c in priv: s.append('p0()')
        e = ' + '.join(s)
        if lam: e = f'listOf(1, 2).map {{ x -> {e} + x }}.joinToString("")'
        if comp and c is not None and k != 'p': e = f'shared({e})'
        return e
    out = []
    for step in range(steps):
        src = []
        for k in 'ij': src.append(f'interface {k.upper()} {{ ' + '; '.join(f'fun {a}{i}(): String = {text(b, None, a, i)}' for (a, i), b in face.items() if a == k) + ' }')
        for c in range(n):
            if c in gone: continue
            sup = ([f'C{parent[c]}()'] if c in parent else []) + [k.upper() for k in 'ij' if faces[k] == c]
            ms = [f'val v{c}_{f}: String = "f{c}{f}"' if f else f'var v{c}_{f} = "f{c}{f}"' for f in sorted(fields[c])]
            for (a, k, i), b in sorted(defs.items()):
                if a == c: ms.append(('override' if above(c, k, i) else 'open') + f' fun {k}{i}(): String = {text(b, c, k, i)}')
            if c == 0: ms.append('fun all(): String = "all" + ' + ' + '.join(['""'] + [f'{k}{i}()' for k, i in names if exists(0, k, i)]))
            if c in priv: ms.append(f'private fun p0(): String = {text(priv[c], c, "p", 0)}')
            ms.append('companion object { fun shared(s: String) = "{" + s + "%d}" }' % (salt if r.random() < .2 else 0))
            src.append(f'open class C{c}{" : " + ", ".join(sup) if sup else ""} {{\n  ' + '\n  '.join(ms) + '\n}')
        calls = []
        for c in range(n):
            if c in gone: continue
            o = f'o{c}' if c in stay else f'C{c}()'
            for a in up(c):
                calls += [f'({o} as C{a}).{k}{i}()' for k, i in names if exists(a, k, i)]
            for k in 'ij':
                if faces[k] in up(c): calls += [f'({o} as {k.upper()}).{a}{i}()' for a, i in face if a == k]
        held = ' '.join(f'val o{c} = C{c}();' for c in sorted(stay))
        parts = [calls[x:x + 30] for x in range(0, len(calls), 30)]
        # Callbacks made by every version so far: all have to run the newest code, so they agree.
        keep = sorted(stay)[-3:]
        src.append('class Case {\n  ' + held + '\n  val grown = ArrayList<List<() -> String>>()\n' +
                   ''.join(f'  private fun part{x}() = listOf({", ".join(p)})\n' for x, p in enumerate(parts)) +
                   f'  fun run(): Any {{\n    grown += listOf({", ".join(f"{{ o{c}.all() }}, o{c}::all" for c in keep)})\n' +
                   f'    return listOf({", ".join(f"part{x}()" for x in range(len(parts)))}).flatten() + grown.map {{ g -> g.map {{ it() }} }}.toSet()\n  }}\n}}')
        out.append('\n'.join(src) + '\n')
        for _ in range(r.randint(1, 4)):
            c, (k, i), what = r.randrange(n), r.choice(names), r.random()
            if what < .65:
                if k != 'm' and owner(k) not in up(c): continue
                if (c, k, i) in defs and r.random() < .45: del defs[c, k, i]
                else: defs[c, k, i] = body(k, i, c)
            elif what < .75:
                fields[c] ^= {r.randrange(3)}
            elif what < .85:
                if c in priv and r.random() < .5: del priv[c]
                else: priv[c] = body('p', 0, c)
            elif what < .93 and k != 'm':
                if (k, i) in face and r.random() < .4: del face[k, i]
                else: face[k, i] = body(k, i, None)
            elif n - 1 not in stay and n - 1 not in parent.values(): gone ^= {n - 1}
    return out

def screen(r, steps):
    uid = 0
    def node(d):
        nonlocal uid
        uid += 1
        k = r.choice(['label', 'mem', 'mem', 'button', 'button', 'call', 'if', 'column', 'state', 'loop', 'key', 'effect'] if d < 3 else ['label', 'mem', 'button', 'state', 'call'])
        return [k, uid, uid, [node(d + 1) for _ in range(r.randint(1, 3))] if k in ('if', 'column', 'loop', 'key') else [], r.random() < .5, r.randrange(3)]
    funs = [[node(1) for _ in range(r.randint(2, 4))] for _ in range(4)]
    def draw(x, f):
        k, u, v, kids, flag, to = x
        inner = '; '.join(draw(y, f) for y in kids)
        if k == 'label': return f'Label("l{u}v{v}" + a)'
        if k == 'mem': return f'val r{u} = remember {{ "r{u}" }}; Label(r{u})'
        if k == 'state': return f'var s{u} by remember {{ mutableStateOf("s{u}") }}; Label(s{u} + "{v}")'
        if k == 'button': return f'Button("b{u}") {{ log += "b{u}v{v}" + a + ' + ('d + n' if flag else '"-"') + ' }'
        if k == 'effect': return f'DisposableEffect(Unit) {{ onDispose {{ }} }}; Label("e{v}")'
        if k == 'call': return f'F{f + 1 + to % (3 - f)}("c{v if flag else u}"' + ['', ', "d%d"' % v, ', n = a.length', ', "e", a.length + %d' % (v % 5)][v % 4] + ')' if f < 3 else f'Label("x{v}")'
        if k == 'if': return f'if (a.length {">" if flag else "<"} 1) {{ {inner} }}' + (f' else {{ Label("else{v}") }}' if to else '')
        if k == 'column': return f'Column {{ {inner} }}'
        if k == 'loop': return f'for (i in 0..{to}) {{ {inner} }}'
        return f'key({v % 3}) {{ {inner} }}'
    def lists():
        found = []
        def walk(l):
            found.append(l)
            for x in l:
                if x[0] in ('if', 'column', 'loop', 'key'): walk(x[3])
        for f in funs: walk(f)
        return found
    out = []
    for _ in range(steps):
        src = 'import androidx.compose.runtime.*\nimport host.*\nval log = ArrayList<String>()\n'
        for f in range(4): src += f'@Composable fun F{f}(a: String, d: String = "d", n: Int = 3) {{ Label(d + n); ' + '; '.join(draw(x, f) for x in funs[f]) + ' }\n'
        src += 'class Case { val t = Tree { F0("") ; F1("aa") }; fun run(): Any { log.clear(); t.clickAll(); return "$t $log" } }\n'
        out.append(src)
        for _ in range(r.randint(1, 3)):
            l, what = r.choice(lists()), r.random()
            if what < .35: l.insert(r.randint(0, len(l)), node(2))
            elif what < .5 and len(l) > 1: l.pop(r.randrange(len(l)))
            elif what < .6: r.shuffle(l)
            elif what < .7: l[:] = [['column' if r.random() < .5 else 'if', (uid := uid + 1), uid, l[:], True, 1]]
            elif l: uid += 1; r.choice(l)[2] = uid
    return out

seed, count, to = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
with open(to, 'w', encoding='utf8', newline='\n') as f:
    for a in range(count):
        kind = screen if a % 2 else family
        f.write(f'## fuzz {kind.__name__} {seed}/{a}\n' + ''.join(f'=== {i + 1} expect ?\n{s}' for i, s in enumerate(kind(random.Random(f'{seed}/{a}'), 6))) + '\n')
