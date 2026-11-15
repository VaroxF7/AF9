#!/usr/bin/env python3
"""Writes the Etchants and Refrigerants quest chapter: the redstone etchant of the circuit boards and the refrigerants that
charge the Air Conditioning Hatches.

    python3 tools/quests/gen_refrigerants_chapter.py [--force]

Writes config/ftbquests/quests/chapters/etchants_refrigerants.snbt and adds its texts to kubejs/assets/kubejs/lang/en_us.json.
The recipes are recipes/gen/GenCircuitEtching.java, GenRefrigerants.java and GenLithoProcess.java; every mB amount the texts name is checked against them at the end
of the run, so a changed recipe fails the run until its text is rewritten. The chapter is edited in game, so a second run
refuses to overwrite it (--force does).
"""
import hashlib
import json
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../..')
OUT = os.path.join(ROOT, 'config/ftbquests/quests/chapters/etchants_refrigerants.snbt')
LANG = os.path.join(ROOT, 'kubejs/assets/kubejs/lang/en_us.json')
JAVA_DIR = os.path.join(ROOT, 'af9-core/src/main/java/com/af9/core/recipes/gen')
JAVA_FILES = ['GenCircuitEtching.java', 'GenRefrigerants.java', 'GenLithoProcess.java']
GROUP = '1DA67E79B40AB130'
P = 'af9.quest.refr.'


def hid(*parts):
    h = hashlib.md5('|'.join(parts).encode()).hexdigest()[:16].upper()
    return str(int(h[0], 16) & 7) + h[1:]  # first digit 0-7: FTB Quests reads 8-F as a negative long


def fl(name, amount=1000):
    return {'type': 'fluid', 'fluid': 'gtceu:' + name, 'amount': amount, 'icon': 'gtceu:%s_bucket' % name}


def it(name):
    return {'type': 'item', 'item': 'gtceu:' + name, 'icon': 'gtceu:' + name}


# key, x, y, deps, title, subtitle, task, [paragraphs], xp
Q = [
    # ---- the etchant
    ('nitrate', 3, 0, ['intro'], 'Redstone Nitrate', 'Redstone dissolved in nitric acid', it('redstone_nitrate_dust'),
     ["Ten redstone and 3,000 mB nitric acid in the Chemical Bath give ten redstone nitrate and 3,000 mB hydrogen. HV, 512 EU/t, 100 ticks."], 50),
    ('chloride', 6, 0, ['nitrate'], 'Redstone Chloride', 'Salt swaps the anion', fl('redstone_chloride'),
     ["Ten redstone nitrate and six salt in the Chemical Reactor give 1,000 mB redstone chloride and fifteen sodium nitrate. HV, 512 EU/t, 100 ticks."], 50),
    ('nitric', 6, 3, ['chloride'], 'Nitric Acid, Recovered', 'The sodium nitrate goes back to acid', fl('nitric_acid'),
     ["Five sodium nitrate and 1,000 mB hydrochloric acid give 1,000 mB nitric acid and two salt (HV, 512 EU/t, 30 ticks). "
      "The nitrate you made in the last step pays for the acid of the first: the loop only loses what the boards take."], 50),
    ('ptsa', 9, 0, ['intro'], 'p-Toluenesulfonic Acid', 'Toluene, thionyl chloride and sulfuric acid', fl('p_toluenesulfonic_acid'),
     ["In the Large Chemical Reactor: 1,000 mB toluene, 1,000 mB thionyl chloride and 1,000 mB sulfuric acid give 1,000 mB p-toluenesulfonic acid, "
      "1,000 mB sulfur dioxide and 2,000 mB hydrochloric acid. 128 EU/t, 100 ticks."], 50),
    ('etchant', 12, 0, ['chloride', 'ptsa'], 'Redstone Etching Fluid', 'The etchant that replaces sodium persulfate', fl('redstone_tri_p_toluenesulfonate'),
     ["1,000 mB redstone chloride and 3,000 mB p-toluenesulfonic acid give 1,000 mB redstone tri-p-toluenesulfonate and 3,000 mB chlorine. HV, 512 EU/t, 100 ticks.",
      "It is the pack's take on TerraFirmaGreg's redstone etchant: the fluid that eats the copper off a board."], 100),
    ('boards', 15, 0, ['etchant'], 'Etched Boards', 'Five board tiers use it', it('plastic_printed_circuit_board'),
     ["Plastic, advanced, extreme, elite and wetware circuit boards are etched in this fluid, not in sodium persulfate: the persulfate recipes are gone, "
      "the boards' amounts are GT's own."], 75),
    # ---- the refrigerants
    ('sbcl5', 3, 7, ['intro'], 'Antimony Pentachloride', 'The catalyst that fluorinates chloroform', fl('antimony_pentachloride', 2000),
     ["Two antimony dust and 5,000 mB chlorine (circuit 1) give 2,000 mB antimony pentachloride. HV, 480 EU/t, 200 ticks. It is a catalyst: "
      "100 mB sits in the next reactor and is not used up."], 50),
    ('r22', 6, 7, ['sbcl5'], 'Chlorodifluoromethane (R-22)', 'Chloroform swaps two chlorines for fluorine', fl('chlorodifluoromethane'),
     ["1,000 mB chloroform and 2,000 mB hydrofluoric acid with the catalyst give 1,000 mB R-22 and 2,000 mB hydrochloric acid. EV, 1,920 EU/t, 300 ticks. "
      "It charges the EV Air Conditioning Hatch."], 75),
    ('tetrachloroethane', 3, 10, ['intro'], 'Tetrachloroethane', 'Dichloroethane, chlorinated', fl('tetrachloroethane'),
     ["1,000 mB dichloroethane and 2,000 mB chlorine (circuit 2) give 1,000 mB 1,1,2,2-tetrachloroethane and 2,000 mB hydrochloric acid. EV, 1,920 EU/t, 300 ticks."], 50),
    ('tce', 6, 10, ['tetrachloroethane'], 'Trichloroethylene', 'One hydrogen chloride leaves', fl('trichloroethylene'),
     ["1,000 mB tetrachloroethane (circuit 3) give 1,000 mB trichloroethylene and 1,000 mB hydrochloric acid. EV, 1,920 EU/t, 300 ticks."], 50),
    ('hcfc133a', 9, 10, ['tce'], 'HCFC-133a', 'Three fluorines go in', fl('chlorotrifluoroethane'),
     ["1,000 mB trichloroethylene and 3,000 mB hydrofluoric acid over a not-consumed chromium dust give 1,000 mB chlorotrifluoroethane and 2,000 mB hydrochloric acid. "
      "IV, 7,680 EU/t, 400 ticks."], 75),
    ('r134a', 12, 10, ['hcfc133a'], 'Tetrafluoroethane (R-134a)', 'The last chlorine is replaced', fl('tetrafluoroethane'),
     ["1,000 mB chlorotrifluoroethane and 1,000 mB hydrofluoric acid over chromium give 1,000 mB R-134a and 1,000 mB hydrochloric acid. IV, 7,680 EU/t, 400 ticks. "
      "It charges the IV Air Conditioning Hatch."], 100),
    # ---- the hatches
    ('hatch_mv', 3, 13, ['intro'], 'MV Air Conditioning Hatch', 'A refrigerant tank in the wall', it('mv_air_conditioning_hatch'),
     ["Two recipes: 144 mB soldering alloy (200 ticks), or the faster one with 1,000 mB ammonia (100 ticks).",
      "In the machine the hatch is a refrigerant tank that nothing fills directly. Put a fluid input hatch into the machine, switch it to Auxiliary with a screwdriver and feed that hatch the refrigerant by pipe or bucket: "
      "the machine tops the hatches up from it. While a print is cooled a hatch uses up two millibuckets per cooling unit and second, "
      "and an empty hatch cools nothing. If it runs dry mid-print the cooling has lapsed and the print breaks twice as often. Ammonia gives the tier's own units: one at MV."], 50),
    ('hatch_hv', 6, 13, ['hatch_mv'], 'HV Air Conditioning Hatch', 'Isobutane cools a quarter better', it('hv_air_conditioning_hatch'),
     ["Faster recipe: 1,000 mB isobutane, from the oil chain's alkylation cut. As a refrigerant it is worth 1.25 times the units: an HV hatch gives three instead of two."], 50),
    ('hatch_ev', 9, 13, ['hatch_hv', 'r22'], 'EV Air Conditioning Hatch', 'R-22 cools half again', it('ev_air_conditioning_hatch'),
     ["Faster recipe: 1,000 mB chlorodifluoromethane. R-22 is worth 1.5 times the units: an EV hatch gives six instead of four."], 75),
    ('hatch_iv', 12, 13, ['hatch_ev', 'r134a'], 'IV Air Conditioning Hatch', 'R-134a doubles it', it('iv_air_conditioning_hatch'),
     ["Faster recipe: 1,000 mB tetrafluoroethane. R-134a is worth twice the units: an IV hatch gives sixteen instead of eight, exactly what a 65 nm print needs from one hatch. "
      "It also costs twice the refrigerant per second."], 100),
]


class Chapter:
    def __init__(self):
        self.quests = []
        self.lang = {}

    def add(self, key, x, y, deps, title, sub, tsk, texts, xp, shape='square', size=1.5, icon=None):
        qid = hid('quest', 'refr', key)
        lines = ['\t\t{', '\t\t\tdescription: [']
        for i, t in enumerate(texts):
            k = '%s%s.%d' % (P, key, i + 1)
            self.lang[k] = t
            lines.append('\t\t\t\t"{%s}"' % k)
            if i < len(texts) - 1:
                lines.append('\t\t\t\t""')
        lines.append('\t\t\t]')
        if deps:
            lines.append('\t\t\tdependencies: [%s]' % ' '.join('"%s"' % hid('quest', 'refr', d) for d in deps))
        lines.append('\t\t\ticon: "%s"' % (icon or tsk['icon']))
        lines.append('\t\t\tid: "%s"' % qid)
        lines += ['\t\t\trewards: [{', '\t\t\t\tid: "%s"' % hid('reward', 'refr', key), '\t\t\t\ttype: "xp"', '\t\t\t\txp: %d' % xp, '\t\t\t}]']
        lines.append('\t\t\tshape: "%s"' % shape)
        lines.append('\t\t\tsize: %sd' % size)
        self.lang[P + key + '.subtitle'] = sub
        lines.append('\t\t\tsubtitle: "{%s%s.subtitle}"' % (P, key))
        lines += ['\t\t\ttasks: [', '\t\t\t\t{']
        tid = hid('task', 'refr', key)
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
    src = ''
    for f in JAVA_FILES:
        src += open(os.path.join(JAVA_DIR, f), encoding='utf-8').read()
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
    ch.add('intro', 0, 0, [], 'Etchants and Refrigerants', 'What eats the copper, and what carries the heat', None,
           ["Two chemistries from TerraFirmaGreg. &6The top row&r is the etchant every circuit board is cut in: redstone nitrate, redstone chloride, "
            "p-toluenesulfonic acid and the fluid they make together. &6The lower rows&r are the refrigerants: R-22 and R-134a, "
            "made from chloroform and dichloroethane, which charge the Air Conditioning Hatches of the photolithography line.",
            "Everything runs in the Chemical Reactor (the etchant in the Large one), HV to IV."],
           25, shape='gear', size=2.5, icon='gtceu:redstone_tri_p_toluenesulfonate_bucket')
    for key, x, y, deps, title, sub, task, texts, xp in Q:
        ch.add(key, x, y, deps, title, sub, task, texts, xp)
    ch.lang[P + 'chapter.title'] = 'Etchants and Refrigerants'
    ch.lang[P + 'chapter.subtitle'] = 'Redstone etchant, R-22 and R-134a'
    check_amounts(ch.lang)
    out = ['{', '\tdefault_hide_dependency_lines: false', '\tdefault_quest_shape: ""', '\tfilename: "etchants_refrigerants"',
           '\tgroup: "%s"' % GROUP, '\ticon: "gtceu:redstone_tri_p_toluenesulfonate_bucket"', '\tid: "%s"' % hid('chapter', 'etchants_refrigerants'),
           '\torder_index: 26', '\tprogression_mode: "flexible"', '\tquest_links: [ ]', '\tquests: [']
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
