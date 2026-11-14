#!/usr/bin/env python3
"""Writes the Alloy Works quest chapter: every AF9 alloy and superalloy, what it is made of and where it is used.

    python3 tools/quests/gen_alloy_works_chapter.py [--force]

Writes config/ftbquests/quests/chapters/alloy_works.snbt and adds its texts to kubejs/assets/kubejs/lang/en_us.json.
The chapter is edited in game, so a second run refuses to overwrite it (--force does). The "Used in" lines name recipes
of recipes/gen/*.java; the check at the end of the run fails when one of those item ids is gone from the Java.
"""
import hashlib
import json
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../..')
OUT = os.path.join(ROOT, 'config/ftbquests/quests/chapters/alloy_works.snbt')
LANG = os.path.join(ROOT, 'kubejs/assets/kubejs/lang/en_us.json')
JAVA = os.path.join(ROOT, 'af9-core/src/main/java/com/af9/core')
GROUP = '1DA67E79B40AB130'
P = 'af9.quest.alloys.'


def hid(*parts):
    h = hashlib.md5('|'.join(parts).encode()).hexdigest()[:16].upper()
    return str(int(h[0], 16) & 7) + h[1:]  # first digit 0-7: FTB Quests reads 8-F as a negative long


# key, row, column, material id (task: its ingot, or the dust), title, subtitle, [paragraphs], proof ids that must stay in the Java
A = [
    ('duralumin', 0, 'duralumin', 'Duralumin', 'Aluminium, copper, magnesium: the aircraft metal',
     ['Nine aluminium, one copper and one magnesium dust in the Mixer, melted in the EBF (1,200 K, HV, low-grade gas).',
      '&6Used in:&r the rods of the Rocket Fins (assembler, with four stainless steel plates): the first rocket flies on aircraft alloy.'],
     ['gtceu:duralumin_rod']),
    ('monel', 0, 'monel', 'Monel', 'Nickel and copper, at home in brine and acid',
     ['Two nickel and one copper dust, EBF 1,750 K, HV. It shrugs off seawater and fluorides.',
      '&6Used in:&r the plates of the Water Filter Casing, the walls of the skimmer basin that handles brine.'],
     ['gtceu:monel_plate']),
    ('albeme', 0, 'albeme', 'Albeme', 'Aluminium and beryllium: light and very stiff',
     ['Three aluminium and two beryllium dust, EBF 1,800 K, EV, medium-grade gas.',
      '&6Used in:&r the frame of the Planetary Satellite Casing: a satellite pays for every kilogram of structure.'],
     ['gtceu:albeme_frame']),
    ('wolfram_invar', 0, 'wolfram_invar', 'Wolfram Invar', 'Invar stiffened with tungsten: it hardly grows when it warms',
     ['Six invar and one tungsten dust, EBF 2,300 K, EV. A lens stage that grows by a hair prints the wrong chip.',
      '&6Used in:&r eight plates in the Photolithography Scanner, the stage the wafer rides on.'],
     ['gtceu:wolfram_invar_plate']),
    ('cobalt_molybdenum_supersteel', 0, 'cobalt_molybdenum_supersteel', 'Cobalt-Molybdenum Supersteel', 'Steel that keeps its edge under load',
     ['Eight steel, two cobalt and one molybdenum dust, EBF 2,600 K, EV. Plates, rods, gears and screws.',
      '&6Used in:&r eight plates in the Space Elevator Base Casing (with naquadah alloy), and in the optical quantum gravitational field generator.'],
     ['gtceu:cobalt_molybdenum_supersteel_plate']),
    ('vanadium_spring_steel', 1, 'vanadium_spring_steel', 'Vanadium Spring Steel', 'Takes a load a million times and springs back',
     ['Eight steel, one vanadium and one chromium dust, EBF 1,900 K, HV. It is also the pack\'s spring: crafted from the rod.',
      '&6Used in:&r the two rods of every staged HV electric piston, the part that has to flex.'],
     ['gtceu:vanadium_spring_steel_rod']),
    ('cupro_beryllium', 1, 'cupro_beryllium', 'Cupro-Beryllium', 'A copper that behaves like a spring',
     ['Twenty-four copper and one beryllium dust, EBF 1,500 K, HV, medium-grade gas. Conducts almost like copper, never sparks, springs back.',
      '&6Used in:&r two fine wires in every wireless energy and computation transmitter and receiver, LuV to UHV: the contacts of the antenna.'],
     ['gtceu:fine_cupro_beryllium_wire']),
    ('hafnitinol', 1, 'hafnitinol', 'Hafnitinol', 'Nickel, titanium, hafnium: a metal that remembers its shape',
     ['Four nickel, four titanium and one hafnium dust, EBF 3,500 K, IV, high-grade gas. The hafnium comes from the zircon line.',
      '&6Used in:&r four fine wires in every Space Mining Drone, Mk-I to Mk-IV: the actuators that fold the drone for launch.'],
     ['gtceu:fine_hafnitinol_wire']),
    ('zincarry', 1, 'zincarry', 'Zincarry', 'Zinc amalgam with silver: a reducing paste',
     ['Four zinc, one silver dust and 1,000 mB mercury in the Mixer make a grey paste (no ingot). Handle with care.',
      '&6Used in:&r the second route to p-phenylenediamine (Polymer Works): one p-nitroaniline, one zincarry and 6,000 mB hydrochloric acid give '
      'the amine, four zinc chloride dust, 1,000 mB mercury and 2,000 mB water. HV, 480 EU/t. The zinc chloride is electrolysed back to zinc.'],
     ['gtceu:zincarry_dust']),
    ('havar', 2, 'havar', 'Havar', 'Cobalt, chromium, nickel, tungsten: the beam window',
     ['Eight cobalt, four chromium, three nickel, three iron and two tungsten dust, EBF 2,900 K, HV, medium-grade gas. Strong, non-magnetic, '
      'and it keeps its strength as thin foil.',
      '&6Used in:&r two foils in each Collision Containment and Collision Shield Casing of the Particle Accelerator: the windows the beam passes.'],
     ['gtceu:havar_foil']),
    ('stellite_1', 2, 'stellite_1', 'Stellite 1', 'Cobalt-chromium-tungsten carbide: nothing wears it',
     ['Ten cobalt, six chromium, three tungsten and one carbon dust, EBF 3,100 K, HV. Rotor: power 160, efficiency 120, 3,200 durability.',
      '&6Used in:&r the plates of the Cutter Casing of the Industrial Cutting Machine, where the blades run.'],
     ['gtceu:stellite_1_plate']),
    ('stellite_12', 2, 'stellite_12', 'Stellite 12', 'Stellite with less tungsten: tougher',
     ['Eleven cobalt, six chromium, two tungsten and one carbon dust, EBF 3,400 K, EV. Rotor: power 175, efficiency 140, 4,200 durability.',
      '&6Used in:&r two plates in each of the Mining Black Plutonium and Mining Neutronium Casings of the Void Miner, the metal at the drill.'],
     ['gtceu:stellite_12_plate']),
    ('inconel_625', 2, 'inconel_625', 'Inconel 625', 'The nickel superalloy for acid and heat',
     ['Twelve nickel, four chromium, two molybdenum, one iron and one niobium dust, EBF 3,300 K, HV. Rotor: power 170, efficiency 150, 2,400 durability.',
      '&6Used in:&r the Inconel 625 Casing, the end plate of the Large Chemical Reactor.'],
     ['af9:inconel_625_casing']),
    ('inconel_718', 2, 'inconel_718', 'Inconel 718', 'Nickel, chromium, iron, niobium: strong at 700 degrees',
     ['Ten nickel, four chromium, four iron, one niobium and one molybdenum dust, EBF 3,600 K, EV, high-grade gas. Rotor: power 200, efficiency 165, 3,600 durability.',
      '&6Used in:&r the Inconel 718 Casing and its slopes, the barrel of the Large Chemical Reactor.'],
     ['af9:inconel_718_casing']),
    ('inconel_738', 2, 'inconel_738', 'Inconel 738', 'The turbine blade alloy',
     ['Fifteen nichrome, two cobalt, one tungsten, one titanium and one aluminium dust, EBF 4,200 K, IV, high-grade gas. Rotor: power 260, efficiency 190, 5,600 durability.',
      '&6Used in:&r the plates of the Plasma Forge (DTPF) Module Casing.'],
     ['gtceu:inconel_738_plate']),
    ('hastelloy_c_276', 2, 'hastelloy_c_276', 'Hastelloy C-276', 'GT\'s own nickel-molybdenum alloy, with parts and a rotor',
     ['It keeps GT\'s recipes and blast property (3,800 K, EV, high-grade gas) and gains dense plate, fine wire, screw and a rotor: '
      'power 190, efficiency 175, 5,000 durability, the longest-lived of the nickel alloys.'],
     []),
    ('kovar', 2, 'kovar', 'Kovar', 'Iron, nickel, cobalt: it expands like glass',
     ['Six iron, three nickel and two cobalt dust, EBF 1,720 K, MV, nitrogen. Rotor: power 110, efficiency 120, 600 durability.',
      '&6Used in:&r the four kovar bolts (the pins) of the Good Integrated Circuit: glass seals to it without cracking.'],
     ['gtceu:kovar_bolt']),
    ('titanium_aluminide', 3, 'titanium_aluminide', 'Titanium Aluminide', 'Light and hot-strong: a fast, short-lived rotor',
     ['One titanium and one aluminium dust, EBF 3,200 K, IV, high-grade gas. Turbine rotor: power 225, efficiency 185, damage 5.5, 3,000 durability.',
      'It spins nearly as well as Inconel 738 and weighs half; it just wears faster. Use it where you can swap rotors often.'],
     []),
    ('rheniloy', 3, 'rheniloy', 'Rheniloy', 'Rhenium single-crystal blades',
     ['Eight Ni3Re master alloy, one tantalum and one tungsten dust, EBF 3,000 K, EV. Turbine rotor: power 280, efficiency 200, damage 7.0, 7,200 durability: the best rotor in the pack.',
      '&6Used in:&r four plates in the Hearth Pipe Casing of the Sanguinite Hearth, the metal that sits in the 6,000 K flame.'],
     ['gtceu:rheniloy_plate']),
    ('chronium_alloy', 4, 'chronium_alloy', 'Chronium Alloy', 'Ceranium and chronium, hearth-melted',
     ['Three ceranium and one chronium dust in the Sanguinite Hearth, 6,000 K, with xenon coolant.',
      '&6Used in:&r the optical quantum gravitational field generator.'],
     []),
    ('triniar', 4, 'triniar', 'Triniar', 'Trinium, stellarite and naquadria',
     ['Five trinium, two stellarite and one naquadria dust in the Sanguinite Hearth, 6,000 K, with xenon coolant.',
      '&6Used in:&r four plates in the Space Elevator Motor Mk-IV.'],
     ['gtceu:triniar_plate']),
    ('stellarium', 4, 'stellarium', 'Stellarium', 'Iron plasma, stellarite and quantanium, forged',
     ['Five iron plasma, two stellarite and one quantanium in the Plasma Forge (UHV).',
      '&6Used in:&r four stellarium make pulsium.'],
     []),
    ('pulsium', 4, 'pulsium', 'Pulsium', 'A neutron star in an ingot',
     ['Four stellarium, two neutronite shard, strange matter and chromodynium plasma in the Plasma Forge (UHV).',
      '&6Used in:&r four plates in the Space Elevator Motor Mk-V, the top of the elevator.'],
     ['gtceu:pulsium_plate']),
]
ROWS = [
    (1, 'Structure and Machines', 'Light, stiff and stable metals for rockets, optics and machine casings'),
    (2, 'Springs, Contacts and Actuators', 'Metals that bend, conduct or remember'),
    (3, 'Wear and Heat', 'Cobalt and nickel superalloys'),
    (4, 'Turbine Rotors', 'Rotor alloys with stats of their own'),
    (5, 'Space Alloys', 'Hearth and forge alloys of the endgame'),
]


def task(mat):
    if mat == 'zincarry':
        return {'type': 'item', 'item': 'gtceu:zincarry_dust'}
    return {'type': 'item', 'item': 'gtceu:%s_ingot' % mat}


class Chapter:
    def __init__(self):
        self.quests = []
        self.lang = {}

    def add(self, key, x, y, deps, title, sub, tsk, texts, xp, shape='square', size=1.5, icon=None):
        qid = hid('quest', 'alloys', key)
        lines = ['\t\t{', '\t\t\tdescription: [']
        for i, t in enumerate(texts):
            k = '%s%s.%d' % (P, key, i + 1)
            self.lang[k] = t
            lines.append('\t\t\t\t"{%s}"' % k)
            if i < len(texts) - 1:
                lines.append('\t\t\t\t""')
        lines.append('\t\t\t]')
        if deps:
            lines.append('\t\t\tdependencies: [%s]' % ' '.join('"%s"' % hid('quest', 'alloys', d) for d in deps))
        lines.append('\t\t\ticon: "%s"' % (icon or tsk['item']))
        lines.append('\t\t\tid: "%s"' % qid)
        lines += ['\t\t\trewards: [{', '\t\t\t\tid: "%s"' % hid('reward', 'alloys', key), '\t\t\t\ttype: "xp"', '\t\t\t\txp: %d' % xp, '\t\t\t}]']
        lines.append('\t\t\tshape: "%s"' % shape)
        lines.append('\t\t\tsize: %sd' % size)
        self.lang[P + key + '.subtitle'] = sub
        lines.append('\t\t\tsubtitle: "{%s%s.subtitle}"' % (P, key))
        lines.append('\t\t\ttasks: [')
        lines.append('\t\t\t\t{')
        if tsk is None:
            lines += ['\t\t\t\t\tid: "%s"' % hid('task', 'alloys', key), '\t\t\t\t\ttype: "checkmark"']
        else:
            lines += ['\t\t\t\t\tid: "%s"' % hid('task', 'alloys', key), '\t\t\t\t\titem: "%s"' % tsk['item'], '\t\t\t\t\ttype: "item"']
        lines += ['\t\t\t\t}', '\t\t\t]']
        self.lang[P + key + '.title'] = title
        lines.append('\t\t\ttitle: "{%s%s.title}"' % (P, key))
        lines.append('\t\t\tx: %sd' % float(x))
        lines.append('\t\t\ty: %sd' % float(y))
        lines.append('\t\t}')
        self.quests.append('\n'.join(lines))


def check_java():
    src = ''
    for dp, _, fs in os.walk(JAVA):
        for f in fs:
            if f.endswith('.java'):
                src += open(os.path.join(dp, f), encoding='utf-8').read()
    missing = [p for a in A for p in a[6] if p not in src and not p.startswith('af9:')]
    missing += [p for a in A for p in a[6] if p.startswith('af9:') and p.split(':')[1] not in src]
    if missing:
        sys.exit('a text names an item that no Java recipe uses any more: %s' % sorted(set(missing)))


def main():
    if os.path.exists(OUT) and '--force' not in sys.argv:
        sys.exit('%s exists (it is edited in game): pass --force to overwrite it' % OUT)
    check_java()
    ch = Chapter()
    ch.add('intro', 0, 0, [], 'Alloy Works', 'Every alloy of the pack, and what it is for', None,
           ['AF9 adds 15 alloys and 8 superalloys, and every one has a job: a recipe that takes it, a rotor that spins on it, or a melt that makes the next alloy.',
            'The rows are grouped by what the metal is good at. A quest is done when you hold the ingot (zincarry is a paste: its dust).',
            'Each text gives the mix (in the Mixer: dust of the parts), the furnace it melts in, and the machine part that needs it.'],
           25, shape='gear', size=2.5, icon='gtceu:inconel_718_ingot')
    prev_in_row = {}
    for key, row, mat, title, sub, texts, _proof in A:
        col = sum(1 for a in A if a[1] == row and A.index(a) < A.index((key, row, mat, title, sub, texts, _proof)))
        deps = [prev_in_row[row]] if row in prev_in_row else ['intro']
        prev_in_row[row] = key
        ch.add(key, 3 + 3 * col, 3 * (row + 1), deps, title, sub, task(mat), texts, 50)
    ch.lang[P + 'chapter.title'] = 'Alloy Works'
    ch.lang[P + 'chapter.subtitle'] = 'Every alloy and superalloy, and where it is used'
    out = ['{', '\tdefault_hide_dependency_lines: false', '\tdefault_quest_shape: ""', '\tfilename: "alloy_works"',
           '\tgroup: "%s"' % GROUP, '\ticon: "gtceu:inconel_718_ingot"', '\tid: "%s"' % hid('chapter', 'alloy_works'),
           '\torder_index: 23', '\tprogression_mode: "flexible"', '\tquest_links: [ ]', '\tquests: [']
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
