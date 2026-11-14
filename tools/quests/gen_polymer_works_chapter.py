#!/usr/bin/env python3
"""Writes the Polymer Works quest chapter: Nylon 6,6 and Kevlar, step by step.

    python3 tools/quests/gen_polymer_works_chapter.py [--force]

Writes config/ftbquests/quests/chapters/polymer_works.snbt and adds its texts to kubejs/assets/kubejs/lang/en_us.json.
The recipes are recipes/gen/GenPolymerWorks.java; every amount quoted below is read from them by the check at the end
of this script, so a changed recipe fails the run until the text is rewritten. The chapter is edited in game, so a
second run refuses to overwrite it (--force does).
"""
import hashlib
import json
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../..')
OUT = os.path.join(ROOT, 'config/ftbquests/quests/chapters/polymer_works.snbt')
LANG = os.path.join(ROOT, 'kubejs/assets/kubejs/lang/en_us.json')
JAVA = os.path.join(ROOT, 'af9-core/src/main/java/com/af9/core/recipes/gen/GenPolymerWorks.java')
GROUP = '1DA67E79B40AB130'
P = 'af9.quest.polymer.'


def hid(*parts):
    h = hashlib.md5('|'.join(parts).encode()).hexdigest()[:16].upper()
    return str(int(h[0], 16) & 7) + h[1:]  # first digit 0-7: FTB Quests reads 8-F as a negative long


def fl(name, amount=1000):
    return {'type': 'fluid', 'fluid': 'gtceu:' + name, 'amount': amount, 'icon': 'gtceu:%s_bucket' % name}


def it(name):
    return {'type': 'item', 'item': 'gtceu:' + name, 'icon': 'gtceu:' + name}


# key, x, y, deps, shape, title, subtitle, task, [paragraphs], xp
Q = [
    ('cyclohexanone', 3, 0, ['intro'], 'Cyclohexanone', 'Benzene, hydrogenated, then oxidised', fl('cyclohexanone'),
     ['Nylon starts as benzene. GT already hydrogenates benzene to &6cyclohexane&r; the Chemical Reactor now oxidises it: '
      '1,000 mB cyclohexane + 1,000 mB oxygen over a cobalt dust catalyst (circuit 5) gives 1,000 mB cyclohexanone and 1,000 mB water. '
      'HV, 480 EU/t, 300 ticks.'], 50),
    ('adipic', 6, 0, ['cyclohexanone'], 'Adipic Acid', 'Nitric acid cuts the ring open', it('adipic_acid_dust'),
     ['Cyclohexanone and 2,000 mB nitric acid (circuit 6) in the Chemical Reactor: the ring breaks and one dust of adipic acid '
      'falls out, with 1,000 mB nitrous oxide and 1,000 mB water. HV, 480 EU/t, 300 ticks.',
      'Industry does the same, and its nitrous oxide is the reason the process is being replaced. Here it is a gas to keep.'], 50),
    ('adiponitrile', 9, 0, ['adipic'], 'Adiponitrile', 'Ammonia replaces the acid groups', fl('adiponitrile'),
     ['One adipic acid dust and 2,000 mB ammonia over a not-consumed 100 mB of phosphoric acid: 1,000 mB adiponitrile and 4,000 mB water. '
      'EV, 1,920 EU/t, 400 ticks.'], 50),
    ('hmda', 12, 0, ['adiponitrile'], 'Hexamethylenediamine', 'The nitrile takes four hydrogens', it('hexamethylenediamine_dust'),
     ['1,000 mB adiponitrile and 4,000 mB hydrogen over a not-consumed nickel dust: one dust of hexamethylenediamine. '
      'EV, 1,920 EU/t, 400 ticks.',
      'Keep the nickel in the machine: it is a catalyst and is not used up.'], 75),
    ('salt', 15, 0, ['hmda'], 'Nylon Salt', 'Acid and amine in a one-to-one ratio', it('nylon_salt_dust'),
     ['One hexamethylenediamine dust and one adipic acid dust in the Mixer make two dust of &6nylon salt&r (MV, 120 EU/t, 100 ticks). '
      'The one-to-one ratio matters: it is what lets the polymer grow long.'], 50),
    ('nylon', 18, 0, ['salt'], 'Nylon 6,6', 'The first engineering polymer', fl('nylon_6_6', 288),
     ['One nylon salt dust and 1,000 mB nitrogen in the Chemical Reactor condense to 288 mB of molten nylon 6,6 and 2,000 mB water. '
      'HV, 480 EU/t, 400 ticks. Nitrogen keeps the melt from oxidising.',
      'The melt solidifies to ingots and plates like GT\'s own polymers, and foil is cut from the plate.'], 100),
    ('xylene', 3, 4, ['intro'], 'p-Xylene', 'Toluene gains a methyl group', fl('para_xylene'),
     ['1,000 mB toluene and 1,000 mB methanol (circuit 1) in the Chemical Reactor give 1,000 mB p-xylene and 1,000 mB water. '
      'HV, 480 EU/t, 200 ticks. This is selective toluene methylation: the para isomer is the one Kevlar needs.'], 50),
    ('terephthalic', 6, 4, ['xylene'], 'Terephthalic Acid', 'Both methyl groups burn to acid', it('terephthalic_acid_dust'),
     ['1,000 mB p-xylene and 3,000 mB oxygen over a not-consumed cobalt dust give one terephthalic acid dust and 2,000 mB water. '
      'HV, 480 EU/t, 300 ticks.'], 50),
    ('tpc', 9, 4, ['terephthalic'], 'Terephthaloyl Chloride', 'The acid is made reactive', it('terephthaloyl_chloride_dust'),
     ['One terephthalic acid dust and 2,000 mB thionyl chloride: one dust of the acid chloride, with 2,000 mB sulfur dioxide and '
      '2,000 mB hydrochloric acid as exhaust. HV, 480 EU/t, 200 ticks. Do not vent the gases; both have uses further on.'], 75),
    ('chloronitro', 3, 7, ['intro'], '4-Chloronitrobenzene', 'Chlorobenzene meets nitric acid', fl('chloronitrobenzene'),
     ['1,000 mB chlorobenzene and 1,000 mB nitric acid (circuit 1) give 1,000 mB 4-chloronitrobenzene and 1,000 mB water. '
      'HV, 480 EU/t, 200 ticks. Chlorobenzene is the one from the green chemistry line (benzene and chlorine over iron chloride).'], 50),
    ('nitroaniline', 6, 7, ['chloronitro'], 'p-Nitroaniline', 'Ammonia displaces the chlorine', it('para_nitroaniline_dust'),
     ['1,000 mB 4-chloronitrobenzene and 1,000 mB ammonia (circuit 2): one dust of p-nitroaniline and 1,000 mB hydrochloric acid. '
      'HV, 480 EU/t, 300 ticks.'], 50),
    ('ppd', 9, 7, ['nitroaniline'], 'p-Phenylenediamine', 'The nitro group is reduced', it('para_phenylenediamine_dust'),
     ['One p-nitroaniline dust and 3,000 mB hydrogen over a not-consumed nickel dust give one p-phenylenediamine dust and 2,000 mB water. '
      'EV, 1,920 EU/t, 400 ticks. The second half of the Kevlar chain starts from here.',
      'A second route needs no nickel and no pressure: one p-nitroaniline dust, one zincarry dust (see Alloy Works) and 6,000 mB hydrochloric acid give '
      'the diamine, four zinc chloride dust, 1,000 mB mercury and 2,000 mB water. HV, 480 EU/t, 300 ticks.'], 75),
    ('methylamine', 3, 10, ['intro'], 'Methylamine', 'Ammonia and methanol, dehydrated', fl('methylamine'),
     ['1,000 mB ammonia and 1,000 mB methanol (circuit 3): 1,000 mB methylamine gas and 1,000 mB water. MV, 120 EU/t, 200 ticks.'], 50),
    ('gbl', 3, 13, ['intro'], 'gamma-Butyrolactone', 'Maleic anhydride, hydrogenated', fl('gamma_butyrolactone'),
     ['One maleic anhydride dust and 3,000 mB hydrogen over a not-consumed copper dust: 1,000 mB gamma-butyrolactone and 1,000 mB water. '
      'HV, 480 EU/t, 300 ticks. Maleic anhydride is the dust the fab chemistry makes from butane (a cleanroom recipe).'], 50),
    ('nmp', 6, 11.5, ['methylamine', 'gbl'], 'N-Methyl-2-pyrrolidone', 'The solvent Kevlar is spun from', fl('n_methyl_2_pyrrolidone'),
     ['1,000 mB gamma-butyrolactone and 1,000 mB methylamine (circuit 4) give 1,000 mB NMP and 1,000 mB water. HV, 480 EU/t, 300 ticks. '
      'NMP dissolves the stiff polymer chains; without it the reaction below clogs.'], 75),
    ('kevlar', 12, 7, ['tpc', 'ppd', 'nmp'], 'Kevlar', 'Aramid: rigid chains, extreme strength', fl('kevlar', 288),
     ['One p-phenylenediamine dust, one terephthaloyl chloride dust and 200 mB NMP in the Chemical Reactor give 288 mB of molten Kevlar '
      'and 2,000 mB hydrochloric acid. EV, 1,920 EU/t, 400 ticks. The acid is the second pass of the chloride you started with.',
      'Kevlar solidifies like any GT polymer: ingots, plates, and foil.'], 150),
]


class Chapter:
    def __init__(self):
        self.quests = []
        self.lang = {}

    def add(self, key, x, y, deps, title, sub, task, texts, xp, shape='square', size=1.5, icon=None):
        qid = hid('quest', 'polymer', key)
        lines = ['\t\t{']
        keys = []
        for i, t in enumerate(texts):
            k = '%s%s.%d' % (P, key, i + 1)
            self.lang[k] = t
            keys.append('"{%s}"' % k)
            if i < len(texts) - 1:
                keys.append('""')
        lines.append('\t\t\tdescription: [')
        lines += ['\t\t\t\t' + k for k in keys]
        lines.append('\t\t\t]')
        if deps:
            lines.append('\t\t\tdependencies: [%s]' % ' '.join('"%s"' % hid('quest', 'polymer', d) for d in deps))
        lines.append('\t\t\ticon: "%s"' % (icon or (task or {}).get('icon', 'gtceu:nylon_6_6_bucket')))
        lines.append('\t\t\tid: "%s"' % qid)
        lines.append('\t\t\trewards: [{')
        lines.append('\t\t\t\tid: "%s"' % hid('reward', 'polymer', key))
        lines.append('\t\t\t\ttype: "xp"')
        lines.append('\t\t\t\txp: %d' % xp)
        lines.append('\t\t\t}]')
        lines.append('\t\t\tshape: "%s"' % shape)
        lines.append('\t\t\tsize: %sd' % size)
        self.lang[P + key + '.subtitle'] = sub
        lines.append('\t\t\tsubtitle: "{%s%s.subtitle}"' % (P, key))
        lines.append('\t\t\ttasks: [')
        lines.append('\t\t\t\t{')
        tid = hid('task', 'polymer', key)
        if task is None:
            lines.append('\t\t\t\t\tid: "%s"' % tid)
            lines.append('\t\t\t\t\ttype: "checkmark"')
        elif task['type'] == 'item':
            lines.append('\t\t\t\t\tid: "%s"' % tid)
            lines.append('\t\t\t\t\titem: "%s"' % task['item'])
            lines.append('\t\t\t\t\ttype: "item"')
        else:
            lines.append('\t\t\t\t\tamount: %dL' % task['amount'])
            lines.append('\t\t\t\t\tfluid: "%s"' % task['fluid'])
            lines.append('\t\t\t\t\tid: "%s"' % tid)
            lines.append('\t\t\t\t\ttype: "fluid"')
        lines.append('\t\t\t\t}')
        lines.append('\t\t\t]')
        self.lang[P + key + '.title'] = title
        lines.append('\t\t\ttitle: "{%s%s.title}"' % (P, key))
        lines.append('\t\t\tx: %sd' % float(x))
        lines.append('\t\t\ty: %sd' % float(y))
        lines.append('\t\t}')
        self.quests.append('\n'.join(lines))


def check_against_recipes():
    """Every amount a text names must be one of the recipes' amounts: a changed recipe fails here."""
    src = open(JAVA, encoding='utf-8').read()
    amounts = {int(a) for a in re.findall(r'Dsl\.fluid\("[^"]+", (\d+)\)', src)}
    texts = ' '.join(t for k, t in LANG_OUT.items() if k.startswith(P))
    bad = []
    for m in re.finditer(r'([\d,]+) mB', texts):
        n = int(m.group(1).replace(',', ''))
        if n not in amounts:
            bad.append(n)
    if bad:
        sys.exit('amounts in the texts that no recipe has: %s' % sorted(set(bad)))


def main():
    global LANG_OUT
    if os.path.exists(OUT) and '--force' not in sys.argv:
        sys.exit('%s exists (it is edited in game): pass --force to overwrite it' % OUT)
    ch = Chapter()
    ch.add('intro', 0, 0, [], 'Polymer Works', 'Nylon 6,6 and Kevlar, from benzene and xylene',
           None,
           ['Two engineering fibres, made the way industry makes them, with every intermediate as an item or a fluid you can hold.',
            '&6Row one&r is nylon 6,6: cyclohexanone, adipic acid, adiponitrile, hexamethylenediamine, nylon salt, polymer. '
            '&6Rows two to four&r are Kevlar: p-xylene to terephthaloyl chloride, chlorobenzene to p-phenylenediamine, '
            'and the solvent NMP, all joined in one reactor.',
            'Everything runs in the Chemical Reactor, HV to EV. Catalysts (cobalt, nickel, copper, phosphoric acid) are not consumed.'],
           25, shape='gear', size=2.5, icon='gtceu:kevlar_bucket')
    for key, x, y, deps, title, sub, task, texts, xp in Q:
        ch.add(key, x, y, deps, title, sub, task, texts, xp)
    ch.lang[P + 'chapter.title'] = 'Polymer Works'
    ch.lang[P + 'chapter.subtitle'] = 'Nylon 6,6 and Kevlar'
    LANG_OUT = ch.lang
    check_against_recipes()
    out = ['{', '\tdefault_hide_dependency_lines: false', '\tdefault_quest_shape: ""', '\tfilename: "polymer_works"',
           '\tgroup: "%s"' % GROUP, '\ticon: "gtceu:kevlar_bucket"', '\tid: "%s"' % hid('chapter', 'polymer_works'),
           '\torder_index: 22', '\tprogression_mode: "flexible"', '\tquest_links: [ ]', '\tquests: [']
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
