#!/usr/bin/env python3
"""Writes the Naquadah quest chapter: the Nether Star Shard, the Naquadah Extractor and the other ways to naquadah.

    python3 tools/quests/gen_naquadah_chapter.py [--force]

Writes config/ftbquests/quests/chapters/naquadah_works.snbt and adds its texts to kubejs/assets/kubejs/lang/en_us.json.
The recipes are recipes/gen/GenNaquadahExtractor.java; every mB amount the texts name is checked against them at the end
of the run, so a changed recipe fails the run until its text is rewritten. The chapter is edited in game, so a second run
refuses to overwrite it (--force does).
"""
import hashlib
import json
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../..')
OUT = os.path.join(ROOT, 'config/ftbquests/quests/chapters/naquadah_works.snbt')
LANG = os.path.join(ROOT, 'kubejs/assets/kubejs/lang/en_us.json')
JAVA = os.path.join(ROOT, 'af9-core/src/main/java/com/af9/core/recipes/gen/GenNaquadahExtractor.java')
GROUP = '1DA67E79B40AB130'
P = 'af9.quest.naq.'


def hid(*parts):
    h = hashlib.md5('|'.join(parts).encode()).hexdigest()[:16].upper()
    return str(int(h[0], 16) & 7) + h[1:]  # first digit 0-7: FTB Quests reads 8-F as a negative long


def fl(name, amount=1000):
    return {'type': 'fluid', 'fluid': 'gtceu:' + name, 'amount': amount, 'icon': 'gtceu:%s_bucket' % name}


def it(name):
    return {'type': 'item', 'item': 'gtceu:' + name, 'icon': 'gtceu:' + name}


# key, x, y, deps, title, subtitle, task, [paragraphs], xp
Q = [
    ('star', 3, 0, ['intro'], 'Nether Star', 'A wither, and what it leaves',
     {'type': 'item', 'item': 'minecraft:nether_star', 'icon': 'minecraft:nether_star'},
     ["The raw material. Naquadah is no longer in the rock of the void miner: the star holds the matter the Naquadah Extractor strips down to it. "
      "Kill a wither (soul sand in a T, three wither skulls) in a place you do not mind losing."], 50),
    ('shard', 6, 0, ['star'], 'Nether Star Shards', 'The Cutter splits the star in four',
     {'type': 'item', 'item': 'af9:nether_star_shard', 'icon': 'af9:nether_star_shard'},
     ["The Cutter splits one Nether Star with 50 mB lubricant into four Nether Star Shards. HV, 480 EU/t, 400 ticks."], 50),
    ('extractor', 9, 0, ['shard'], 'Naquadah Extractor', 'A 3x3x5 tower round a tritanium frame', it('naquadah_extractor'),
     ["Stable titanium casings round a tritanium frame between two nichrome coil blocks, the controller in the middle of the front. Hatches go in the casings: "
      "up to two energy hatches, two item buses in and out, two fluid hatches in, a parallel hatch and a maintenance hatch.",
      "Craft: two IV circuits, an IV field generator, two IV emitters, an IV hull, two IV motors and an IV pump."], 100),
    ('naquadah', 12, 0, ['extractor'], 'Naquadah', 'Two shards and hydrogen', it('naquadah_dust'),
     ["Two Nether Star Shards (and circuit 1) with 4,000 mB hydrogen give two naquadah dust. IV, 7,680 EU/t, 600 ticks. It is a small amount on purpose: "
      "the void miner no longer gives naquadah and GT's veins are closed."], 100),
    ('others', 9, 3, ['intro'], 'The Other Ways', 'Elevator, dike and implosion', None,
     ["Three more sources remain. The Space Elevator's exotic asteroid (Mk-IV drone) holds naquadah veins; the upper Asteroid Field has a pure naquadah dike; "
      "and the Electric Implosion Compressor makes one naquadah dust of four uranium-235 dust and Lunar Acid Vapor (EV)."], 25),
]


class Chapter:
    def __init__(self):
        self.quests = []
        self.lang = {}

    def add(self, key, x, y, deps, title, sub, tsk, texts, xp, shape='square', size=1.5, icon=None):
        qid = hid('quest', 'naq', key)
        lines = ['\t\t{', '\t\t\tdescription: [']
        for i, t in enumerate(texts):
            k = '%s%s.%d' % (P, key, i + 1)
            self.lang[k] = t
            lines.append('\t\t\t\t"{%s}"' % k)
            if i < len(texts) - 1:
                lines.append('\t\t\t\t""')
        lines.append('\t\t\t]')
        if deps:
            lines.append('\t\t\tdependencies: [%s]' % ' '.join('"%s"' % hid('quest', 'naq', d) for d in deps))
        lines.append('\t\t\ticon: "%s"' % (icon or tsk['icon']))
        lines.append('\t\t\tid: "%s"' % qid)
        lines += ['\t\t\trewards: [{', '\t\t\t\tid: "%s"' % hid('reward', 'naq', key), '\t\t\t\ttype: "xp"', '\t\t\t\txp: %d' % xp, '\t\t\t}]']
        lines.append('\t\t\tshape: "%s"' % shape)
        lines.append('\t\t\tsize: %sd' % size)
        self.lang[P + key + '.subtitle'] = sub
        lines.append('\t\t\tsubtitle: "{%s%s.subtitle}"' % (P, key))
        lines += ['\t\t\ttasks: [', '\t\t\t\t{']
        tid = hid('task', 'naq', key)
        if tsk is None:
            lines += ['\t\t\t\t\tid: "%s"' % tid, '\t\t\t\t\ttype: "checkmark"']
        elif tsk['type'] == 'item':
            lines += ['\t\t\t\t\tid: "%s"' % tid, '\t\t\t\t\titem: "%s"' % tsk['item'], '\t\t\t\t\ttype: "item"']
        else:
            lines += ['\t\t\t\t\tamount: %dL' % tsk['amount'], '\t\t\t\t\tfluid: "%s"' % tsk['fluid'],
                      '\t\t\t\t\tid: "%s"' % tid, '\t\t\t\t\ttype: "fluid"']
        lines += ['\t\t\t\t}', '\t\t\t]']
        self.lang[P + key + '.title'] = title
        lines.append('\t\t\ttitle: "{%s%s.title}"' % (P, key))
        lines.append('\t\t\tx: %sd' % float(x))
        lines.append('\t\t\ty: %sd' % float(y))
        lines.append('\t\t}')
        self.quests.append('\n'.join(lines))


def check_amounts(lang):
    src = open(JAVA, encoding='utf-8').read()
    amounts = {int(a) for a in re.findall(r'Dsl\.fluid\("[^"]+", (\d+)\)', src)}
    texts = ' '.join(t for k, t in lang.items() if k.startswith(P))
    bad = sorted({int(m.group(1).replace(',', '')) for m in re.finditer(r'([\d,]+) mB', texts)
                  if int(m.group(1).replace(',', '')) not in amounts})
    if bad:
        sys.exit('amounts in the texts that no recipe has: %s' % bad)


def main():
    if os.path.exists(OUT) and '--force' not in sys.argv:
        sys.exit('%s exists (it is edited in game): pass --force to overwrite it' % OUT)
    ch = Chapter()
    ch.add('intro', 0, 0, [], 'Naquadah', 'Naquadah from a Nether Star', None,
           ["Naquadah is the pack's gateway metal: trinium, enriched naquadah, naquadria and the 100 nm wafers all start from it. "
            "It no longer comes out of the void miner, and GT's own veins are closed.",
            'The way in is a wither: cut the Nether Star into shards and feed them, with hydrogen, to the Naquadah Extractor.'],
           25, shape='gear', size=2.5, icon='gtceu:naquadah_dust')
    for key, x, y, deps, title, sub, task, texts, xp in Q:
        ch.add(key, x, y, deps, title, sub, task, texts, xp, icon=None if task else 'gtceu:naquadah_dust')
    ch.lang[P + 'chapter.title'] = 'Naquadah'
    ch.lang[P + 'chapter.subtitle'] = 'Nether Star Shards and the Naquadah Extractor'
    check_amounts(ch.lang)
    out = ['{', '\tdefault_hide_dependency_lines: false', '\tdefault_quest_shape: ""', '\tfilename: "naquadah_works"',
           '\tgroup: "%s"' % GROUP, '\ticon: "gtceu:naquadah_dust"', '\tid: "%s"' % hid('chapter', 'naquadah_works'),
           '\torder_index: 25', '\tprogression_mode: "flexible"', '\tquest_links: [ ]', '\tquests: [']
    out.append('\n'.join(ch.quests))
    out += ['\t]', '\tsubtitle: ["{%schapter.subtitle}"]' % P, '\ttitle: "{%schapter.title}"' % P, '}']
    with open(OUT, 'w', newline='\n') as f:
        f.write('\n'.join(out) + '\n')
    text = open(LANG, 'rb').read().decode('utf-8')
    nl = '\r\n' if '\r\n' in text else '\n'
    lines = [l for l in text.split(nl) if '"' + P not in l]
    close = max(i for i, l in enumerate(lines) if l.strip() == '}')
    prev = close - 1
    while not lines[prev].strip():
        prev -= 1
    if not lines[prev].rstrip().endswith(','):
        lines[prev] = lines[prev].rstrip() + ','
    new = ['\t%s: %s,' % (json.dumps(k), json.dumps(v, ensure_ascii=False)) for k, v in ch.lang.items()]
    new[-1] = new[-1].rstrip(',')
    lines[close:close] = new
    data = nl.join(lines)
    json.loads(data)
    with open(LANG, 'wb') as f:
        f.write(data.encode('utf-8'))
    print('%d quests, %d texts' % (len(ch.quests), len(ch.lang)))


if __name__ == '__main__':
    main()
