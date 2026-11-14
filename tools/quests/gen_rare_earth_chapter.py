#!/usr/bin/env python3
"""Writes the Rare Earth Works quest chapter: D2EHPA, opening monazite and bastnasite, solvent extraction, oxalates,
cascades and the ten metals.

    python3 tools/quests/gen_rare_earth_chapter.py [--force]

Writes config/ftbquests/quests/chapters/rare_earth_works.snbt and adds its texts to kubejs/assets/kubejs/lang/en_us.json.
The recipes are recipes/gen/GenRareEarthWorks.java; every mB amount the texts name is checked against them at the end
of the run, so a changed recipe fails the run until its text is rewritten. The chapter is edited in game, so a second run
refuses to overwrite it (--force does).
"""
import hashlib
import json
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../..')
OUT = os.path.join(ROOT, 'config/ftbquests/quests/chapters/rare_earth_works.snbt')
LANG = os.path.join(ROOT, 'kubejs/assets/kubejs/lang/en_us.json')
JAVA = os.path.join(ROOT, 'af9-core/src/main/java/com/af9/core/recipes/gen/GenRareEarthWorks.java')
GROUP = '1DA67E79B40AB130'
P = 'af9.quest.rare.'


def hid(*parts):
    h = hashlib.md5('|'.join(parts).encode()).hexdigest()[:16].upper()
    return str(int(h[0], 16) & 7) + h[1:]  # first digit 0-7: FTB Quests reads 8-F as a negative long


def fl(name, amount=1000):
    return {'type': 'fluid', 'fluid': 'gtceu:' + name, 'amount': amount, 'icon': 'gtceu:%s_bucket' % name}


def it(name):
    return {'type': 'item', 'item': 'gtceu:' + name, 'icon': 'gtceu:' + name}


# key, x, y, deps, title, subtitle, task, [paragraphs], xp
Q = [
    # ---- the extractant
    ('butyraldehyde', 3, 0, ['intro'], 'Butyraldehyde', 'Propene gains a carbonyl', fl('butyraldehyde'),
     ['Hydroformylation: 1,000 mB propene, 1,000 mB carbon monoxide and 1,000 mB hydrogen over a not-consumed cobalt dust (circuit 1) '
      'give 1,000 mB butyraldehyde. HV, 480 EU/t, 300 ticks.'], 50),
    ('ethylhexenal', 6, 0, ['butyraldehyde'], '2-Ethylhexenal', 'Two aldehydes join', fl('ethylhexenal'),
     ['Aldol condensation: 2,000 mB butyraldehyde over a not-consumed sodium hydroxide dust (circuit 2) give 1,000 mB 2-ethylhexenal and 1,000 mB water. '
      'HV, 480 EU/t, 300 ticks.'], 50),
    ('ethylhexanol', 9, 0, ['ethylhexenal'], '2-Ethylhexanol', 'The double bond is saturated', fl('two_ethylhexanol'),
     ['1,000 mB 2-ethylhexenal and 2,000 mB hydrogen over a not-consumed nickel dust (circuit 3): 1,000 mB 2-ethylhexanol. HV, 480 EU/t, 300 ticks.'], 50),
    ('d2ehpa', 12, 0, ['ethylhexanol'], 'D2EHPA', 'The extractant that tells rare earths apart', fl('d2ehpa'),
     ['One phosphorus pentoxide dust and 4,000 mB 2-ethylhexanol give 2,000 mB D2EHPA (di-2-ethylhexyl phosphoric acid) and 1,000 mB water. HV, 480 EU/t, 400 ticks.',
      'D2EHPA binds heavier rare earths harder than light ones, which is what every separation below rests on. It is never used up: keep a little in each machine.'], 100),
    # ---- opening the ores
    ('bastnasite', 3, 4, ['intro'], 'Roasting Bastnasite', 'Fluorocarbonate to oxides', it('mixed_rare_earth_oxides_dust'),
     ['Four crushed purified bastnasite and 1,000 mB oxygen in the Electric Blast Furnace (1,800 K, 480 EU/t, 400 ticks) give three mixed rare earth oxides '
      'and 1,000 mB hydrofluoric acid. The carbon leaves as carbon dioxide; the fluorine is kept as acid.'], 50),
    ('monazite', 3, 7, ['intro'], 'Cracking Monazite', 'Hot caustic soda frees the rare earths from phosphate', it('rare_earth_hydroxide_cake_dust'),
     ['Two crushed purified monazite, three sodium hydroxide dust and 1,000 mB water in the Large Chemical Reactor (1,920 EU/t, 300 ticks) '
      'give two rare earth hydroxide cake, one sodium phosphate and, one run in four, a thorium dust.',
      'Monazite carries thorium. The hydroxides dissolve in acid, the thorium stays behind as the by-product.'], 75),
    ('liquor', 6, 5.5, ['bastnasite', 'monazite'], 'Rare Earth Chlorides', 'One liquor from either ore', fl('mixed_re_chloride_liquor', 4000),
     ['Four mixed rare earth oxides, or four hydroxide cake, with 6,000 mB hydrochloric acid give 4,000 mB mixed rare earth chloride liquor '
      '(and 3,000 or 6,000 mB water). HV, 480 EU/t, 300 ticks.'], 75),
    ('split', 9, 5.5, ['liquor', 'd2ehpa'], 'Solvent Extraction', 'Light fraction and heavy fraction', fl('light_re_chloride', 2500),
     ['The Large Chemical Reactor mixes 4,000 mB liquor and 1,000 mB hydrochloric acid with a not-consumed 100 mB D2EHPA and settles it into '
      '2,500 mB light rare earth chloride (La, Ce, Pr, Nd, Sm) and 1,500 mB heavy rare earth chloride (Eu, Gd, Tb, Y, Lu). 1,920 EU/t, 400 ticks.'], 100),
    # ---- oxalates
    ('formate', 12, 4, ['intro'], 'Sodium Formate', 'Carbon monoxide meets lye', it('sodium_formate_dust'),
     ['One sodium hydroxide dust and 1,000 mB carbon monoxide make one sodium formate. MV, 120 EU/t, 200 ticks.'], 50),
    ('oxalate', 15, 4, ['formate'], 'Sodium Oxalate', 'Two formates lose their hydrogen', it('sodium_oxalate_dust'),
     ['Two sodium formate in the Electric Blast Furnace (1,800 K, 480 EU/t, 200 ticks) give one sodium oxalate and 1,000 mB hydrogen.'], 50),
    ('light_oxalate', 12, 7, ['split', 'oxalate'], 'Light Rare Earth Oxalate', 'The light fraction drops out of solution', it('light_re_oxalate_dust'),
     ['Three sodium oxalate and 2,500 mB light rare earth chloride give two light rare earth oxalate and six salt. HV, 480 EU/t, 200 ticks.'], 75),
    ('heavy_oxalate', 12, 9, ['split', 'oxalate'], 'Heavy Rare Earth Oxalate', 'So does the heavy fraction', it('heavy_re_oxalate_dust'),
     ['Two sodium oxalate and 1,500 mB heavy rare earth chloride give two heavy rare earth oxalate and four salt. HV, 480 EU/t, 200 ticks.'], 75),
    ('light_mix', 15, 7, ['light_oxalate'], 'Light Oxide Mix', 'Calcined to oxides', it('light_re_oxide_mix_dust'),
     ['Two light oxalate in the Electric Blast Furnace (1,800 K, 480 EU/t, 300 ticks) give two light rare earth oxide mix and 3,000 mB carbon dioxide.'], 50),
    ('heavy_mix', 15, 9, ['heavy_oxalate'], 'Heavy Oxide Mix', 'Calcined to oxides', it('heavy_re_oxide_mix_dust'),
     ['Two heavy oxalate in the Electric Blast Furnace (1,800 K, 480 EU/t, 300 ticks) give two heavy rare earth oxide mix and 3,000 mB carbon dioxide.'], 50),
    # ---- cascades
    ('casc_l1', 18, 6.5, ['light_mix'], 'Light Cascade I', 'Lanthanum, cerium, praseodymium', it('lanthanum_oxide_dust'),
     ['Four light oxide mix, 2,000 mB hydrochloric acid and a not-consumed 100 mB D2EHPA (circuit 1) give one lanthanum oxide, two cerium oxide and one praseodymium oxide, '
      'and return 1,000 mB acid and 1,000 mB water. Large Chemical Reactor, 1,920 EU/t, 400 ticks.'], 75),
    ('casc_l2', 18, 8, ['light_mix'], 'Light Cascade II', 'Neodymium and samarium', it('neodymium_oxide_dust'),
     ['The same feed with circuit 2: two neodymium oxide and one samarium oxide. The neodymium is the one that magnets are made of.'], 75),
    ('casc_h1', 18, 9.5, ['heavy_mix'], 'Heavy Cascade I', 'Europium, gadolinium, terbium', it('europium_oxide_dust'),
     ['Four heavy oxide mix, 2,000 mB hydrochloric acid and D2EHPA (circuit 1): one europium oxide, one gadolinium oxide and one terbium oxide.'], 75),
    ('casc_h2', 18, 11, ['heavy_mix'], 'Heavy Cascade II', 'Yttrium and lutetium', it('yttrium_oxide_dust'),
     ['The same feed with circuit 2: two yttrium oxide and one lutetium oxide.'], 75),
]
# the ten metals: element, which cascade feeds it, coil, tier text, cooler
METALS = [
    ('lanthanum', 'casc_l1', '1,800 K (cupronickel)', 'HV, 480 EU/t'), ('cerium', 'casc_l1', '1,800 K (cupronickel)', 'HV, 480 EU/t'),
    ('praseodymium', 'casc_l1', '1,800 K (cupronickel)', 'HV, 480 EU/t'), ('neodymium', 'casc_l2', '1,800 K (cupronickel)', 'HV, 480 EU/t'),
    ('samarium', 'casc_l2', '2,700 K (kanthal)', 'EV, 1,920 EU/t'), ('europium', 'casc_h1', '2,700 K (kanthal)', 'EV, 1,920 EU/t'),
    ('gadolinium', 'casc_h1', '3,600 K (nichrome)', 'IV, 7,680 EU/t'), ('terbium', 'casc_h1', '3,600 K (nichrome)', 'IV, 7,680 EU/t'),
    ('yttrium', 'casc_h2', '3,600 K (nichrome)', 'IV, 7,680 EU/t'), ('lutetium', 'casc_h2', '4,500 K (RTM alloy)', 'LuV, 30,720 EU/t'),
]


class Chapter:
    def __init__(self):
        self.quests = []
        self.lang = {}

    def add(self, key, x, y, deps, title, sub, tsk, texts, xp, shape='square', size=1.5, icon=None):
        qid = hid('quest', 'rare', key)
        lines = ['\t\t{', '\t\t\tdescription: [']
        for i, t in enumerate(texts):
            k = '%s%s.%d' % (P, key, i + 1)
            self.lang[k] = t
            lines.append('\t\t\t\t"{%s}"' % k)
            if i < len(texts) - 1:
                lines.append('\t\t\t\t""')
        lines.append('\t\t\t]')
        if deps:
            lines.append('\t\t\tdependencies: [%s]' % ' '.join('"%s"' % hid('quest', 'rare', d) for d in deps))
        lines.append('\t\t\ticon: "%s"' % (icon or tsk['icon']))
        lines.append('\t\t\tid: "%s"' % qid)
        lines += ['\t\t\trewards: [{', '\t\t\t\tid: "%s"' % hid('reward', 'rare', key), '\t\t\t\ttype: "xp"', '\t\t\t\txp: %d' % xp, '\t\t\t}]']
        lines.append('\t\t\tshape: "%s"' % shape)
        lines.append('\t\t\tsize: %sd' % size)
        self.lang[P + key + '.subtitle'] = sub
        lines.append('\t\t\tsubtitle: "{%s%s.subtitle}"' % (P, key))
        lines += ['\t\t\ttasks: [', '\t\t\t\t{']
        tid = hid('task', 'rare', key)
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
    ch.add('intro', 0, 0, [], 'Rare Earth Works', 'Monazite and bastnasite to ten metals', None,
           ['The rare earths are chemically almost twins, which is why they are hard to separate and why magnets, phosphors and lasers depend on them. '
            'This chapter does what industry does: open the ore, dissolve it, separate light from heavy with an organic extractant, precipitate, calcine, '
            'pull the elements apart and reduce them with calcium.',
            '&6Row one&r builds the extractant D2EHPA from propene. &6Rows two to four&r open the two ores and split the liquor. '
            '&6The right side&r makes sodium oxalate and turns each fraction into oxides. The last rows split the oxides and make the metals.',
            'Ores: bastnasite and monazite, crushed and purified as usual. GT\'s own monazite and bastnasite recipes are untouched.'],
           25, shape='gear', size=2.5, icon='gtceu:monazite_gem')
    cascade_y = {}
    for key, x, y, deps, title, sub, task, texts, xp in Q:
        ch.add(key, x, y, deps, title, sub, task, texts, xp)
        cascade_y[key] = y
    for n, (el, casc, coil, tier) in enumerate(METALS):
        ch.add('m_' + el, 21 + 3 * (n // 5), 3 + 3 * (n % 5) + 1.5 * (n // 5), [casc], el.title(), 'Calcium reduction of the oxide', it(el + '_dust'),
               ['Five %s oxide, three calcium dust and 1,000 mB argon in the Electric Blast Furnace give two %s dust and three quicklime. '
                '%s, %s, 400 ticks.' % (el, el, coil, tier)], 50)
    ch.lang[P + 'chapter.title'] = 'Rare Earth Works'
    ch.lang[P + 'chapter.subtitle'] = 'From monazite and bastnasite to ten rare earth metals'
    check_amounts(ch.lang)
    out = ['{', '\tdefault_hide_dependency_lines: false', '\tdefault_quest_shape: ""', '\tfilename: "rare_earth_works"',
           '\tgroup: "%s"' % GROUP, '\ticon: "gtceu:neodymium_dust"', '\tid: "%s"' % hid('chapter', 'rare_earth_works'),
           '\torder_index: 24', '\tprogression_mode: "flexible"', '\tquest_links: [ ]', '\tquests: [']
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
