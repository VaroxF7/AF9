#!/usr/bin/env python3
"""Writes the eleven tier path chapters (LV, MV, HV, EV, IV, LuV, ZPM, UV, UHV, XPS, NVM): the order to do AF9's chapters in.

    python3 tools/quests/gen_tier_path_chapters.py [--force]

Each chapter is a short chain of milestones (an item to hold) with the tier's row of the README roadmap, what each step needs
and which detailed chapter teaches it. The first quest of a tier needs the last quest of the tier before. Writes
config/ftbquests/quests/chapters/path_<tier>.snbt and the texts (af9.quest.path.*) to kubejs/assets/kubejs/lang/en_us.json.
The chapters are edited in game, so a second run refuses to overwrite them (--force does).
"""
import hashlib
import json
import os
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../..')
CH_DIR = os.path.join(ROOT, 'config/ftbquests/quests/chapters')
LANG = os.path.join(ROOT, 'kubejs/assets/kubejs/lang/en_us.json')
GROUP = '1DA67E79B40AB130'
P = 'af9.quest.path.'


def hid(*parts):
    h = hashlib.md5('|'.join(parts).encode()).hexdigest()[:16].upper()
    return str(int(h[0], 16) & 7) + h[1:]  # first digit 0-7: FTB Quests reads 8-F as a negative long


def item(i):
    return {'type': 'item', 'item': i}


def fluid(f, a=1000):
    return {'type': 'fluid', 'fluid': f, 'amount': a}


def machine(tier, name):
    return item('gtceu:%s_%s' % (tier, name))


# tier -> (title, icon, intro paragraphs, [quest: key, title, subtitle, task, [paragraphs], deps or None])
T = {}

T['lv'] = ('Path: LV', 'gtceu:lv_machine_hull', [
    'The way up starts with nothing and no steam machines: GT\'s steam age is gone and Create carries it. This chapter is the order to do things in; '
    'the chapters named in each quest teach the detail.',
    'Rows to follow: the Starter Guide book you were given, then glass, coke, steel and bronze in Create, the first circuit, the first machine.'], [
    ('kit', 'The Starter Kit', 'You arrived with more than a stick', item('gtceu:prospector.hv'),
     ['A player who joins for the first time gets, once: an Advanced Prospector (HV, charged), a steel mining hammer (3 x 3), a forgotten hat, the AF9 Starter Guide '
      'and a few strips of dried kelp. The guide covers wood without punching, flint, and the road to the steam age.'], None),
    ('coke', 'Coke', 'Coal, superheated', item('gtceu:coke_gem'),
     ['Create\'s mixer, superheated, turns 2 coal into 2 coke and 1,000 mB creosote. GT\'s coke oven and primitive furnace still work but cost far more: Create is the cheap way, GT the bulk way.'], None),
    ('steel', 'Steel', 'Iron and coke, superheated', item('gtceu:steel_ingot'),
     ['One iron and two coke in the superheated mixer make one steel; with a calcite flux, one iron, one coke and one calcite make two.'], None),
    ('bronze', 'Bronze', 'Copper and tin, three to one', item('gtceu:bronze_ingot'),
     ['Copper and tin dust in a heated mixer make bronze dust in the 3:1 ratio, smelted as usual. The other low-tier alloys are mixed the same way with GT\'s ratios.'], ['kit']),
    ('vacuum_tube', 'The Vacuum Tube', 'Glass, steel and copper', item('gtceu:vacuum_tube'),
     ['Sand is heated to molten glass; the spout fills a glass tube mold (it is never used up); a press makes the glass tube. A glass tube, a steel bolt and a copper wire make the vacuum tube.'], ['steel']),
    ('basic_circuit', 'The Basic Circuit', 'Made on a belt', item('gtceu:basic_electronic_circuit'),
     ['A Create sequenced assembly: a resin board, two resistors, two electron tubes and two red alloy wires, then a press, give two basic electronic circuits. '
      'The electron tube is a vacuum tube and a polished rose quartz.'], ['vacuum_tube']),
    ('hull', 'The Machine Hull', 'Every machine starts as one', item('gtceu:lv_machine_hull'),
     ['The frame of every LV machine. Build one and you can build an assembler.'], ['bronze', 'steel']),
    ('motor', 'The Electric Motor', 'Built from housings, rotors and stators', item('gtceu:lv_electric_motor'),
     ['AF9 builds motors in the assembler from a motor housing, a rotor and a stator; GT\'s own motor recipes are gone up to IV.'], ['hull']),
    ('assembler', 'The Assembler', 'Where the pack is built', item('gtceu:lv_assembler'),
     ['From here on most parts come out of the assembler. The next tier, MV, is circuits on the belt and the first silicon.'], ['motor', 'basic_circuit']),
], 'assembler')

T['mv'] = ('Path: MV', 'gtceu:mv_machine_hull', [
    'MV is two things: the good electronic circuit, made on the belt, and the first silicon. The roadmap row: quartz to MG-Si to polysilicon to a boule, '
    'the 350 nm Photolithography Line (V1), a CWU Server, the Coater Track. It unlocks GT\'s LV to MV chips on silicon and computation for research.'], [
    ('good_circuit', 'Circuits on the Belt', 'The good electronic circuit', item('gtceu:good_electronic_circuit'),
     ['A phenolic board, two basic circuits, two electron tubes and two copper wires through deployers, then a laser cut (Create: Vintage Improvements, 2,000 FE) '
      'make one good electronic circuit. The Medium Voltage and Circuits chapters have the step list.'], None),
    ('hull', 'The MV Hull', 'The next frame', item('gtceu:mv_machine_hull'),
     ['The frame of the MV machines.'], None),
    ('orb', 'The Energizing Orb Mk2', 'A screen on Powah\'s orb', item('af9:energizing_orb_mk2'),
     ['Powah\'s orb with a screen and six slots, which shapes GT parts: rods, bolts, screws, gears and rotors of any material. Craft: Powah\'s orb in the middle, '
      'two MV motors, two good electronic circuits and four steel plates.'], ['good_circuit']),
    ('reactor', 'The Chemical Reactor', 'The machine of this pack', item('gtceu:mv_chemical_reactor'),
     ['Most chains of AF9 run in the Chemical Reactor: the fab chemistry is a set of modes of it. Read the Chemical Lines chapter next.'], ['hull']),
    ('wafer', 'The First Wafer', 'Silicon, 350 nm', item('gtceu:silicon_wafer'),
     ['Quartz to MG-Si (Arc Furnace), chlorosilanes by distillation, polysilicon, then a Czochralski boule in the EBF Boule Melting and the cutter. '
      'The Photolithography chapter walks the whole chain.'], ['reactor']),
    ('coater', 'The Wafer Coater', 'Prime, coat, bake', item('gtceu:wafer_coater'),
     ['The Coater Track primes, coats and bakes a wafer before it is printed.'], ['wafer']),
    ('line', 'The Photolithography Line', '350 nm, line V1', item('gtceu:photolithography_line'),
     ['An MV line prints GT\'s LV to MV chips on silicon at 480 EU/t on 4 amps. Prints only start once the chamber is vacuum clean; the machine waits by itself.'], ['coater']),
    ('cwu', 'Computation', 'A CWU Server', item('gtceu:lv_cwu_server'),
     ['CWU Servers (LV to IV) and GT\'s HPCA supply computation, which the research stations and the faster lithography modes use.'], ['orb']),
], 'line')

T['hv'] = ('Path: HV', 'gtceu:hv_machine_hull', [
    'HV opens the 200 nm node (KrF), the fission fuel chain, oil from Oil Regolith and the platinum-group matte. It unlocks the ASIC, MCU and APU chips, '
    'first fission power, benzene and propene.'], [
    ('hull', 'The HV Hull', 'Stainless steel', item('gtceu:hv_machine_hull'),
     ['From HV on a component is a pile of parts: a motor is nine items. They are built in the assembler at GT\'s own cost.'], None),
    ('arm', 'The Robot Arm', 'Parts, not a recipe', item('gtceu:hv_robot_arm'),
     ['The High Voltage chapter has the components branch: motor, piston, pump, conveyor, robot arm, emitter, sensor, field generator.'], ['hull']),
    ('wafer', '200 nm', 'KrF on phosphorus', item('gtceu:phosphorus_wafer'),
     ['A phosphorus substrate prints at 200 nm with KrF light, krf photoresist and a 1,920 EU/t line. A better substrate prints its own chips and every lower one\'s.'], None),
    ('asic', 'The ASIC', 'Application-specific IC', item('af9:asic_chip'),
     ['AF9\'s own chips are printed like GT\'s; the ASIC is on the 200 nm phosphorus substrate, 8 dies a wafer.'], ['wafer']),
    ('ac', 'Air Conditioning', 'Cooling for the line', item('gtceu:hv_air_conditioning_hatch'),
     ['A hatch carries cooling units away from a print (MV 1, HV 2, EV 4, IV 8). Its tank is filled from a fluid input hatch switched to Auxiliary (screwdriver) and the refrigerant is used up while it cools: ammonia at MV, isobutane at HV and better ones above. See Etchants and Refrigerants.'], ['hull']),
    ('board', 'The Plastic Circuit Board', 'Lapis and annealed bronze', item('gtceu:plastic_printed_circuit_board'),
     ['GT\'s iron(III) chloride route of the plastic circuit board is replaced: the pack\'s counterpart of that etchant is Lapis Butene-II-Sulfonate (leach lapis, burn the sulfide, sulfonate butene: the Oil and Content chapters), and the foil is annealed bronze (bronze and nitrogen in the EBF) instead of copper. The redstone etchant route with copper foil stays: see Etchants and Refrigerants.'], ['hull']),
    ('regolith', 'Oil Regolith', 'Sand soaked in oil', item('af9:oil_regolith'),
     ['Overworld oil is gone. Oil Regolith, a falling sand-like rock in asteroid pockets, is centrifuged, treated with sulfuric acid and distilled. The Oil chapter has the whole chain.'], None),
    ('fuel_rod', 'Fission Fuel', 'The first rod', item('af9:fx_fuel_rod'),
     ['Uranium comes only from space: brannerite in the Asteroid Field. The Asteroid Fission chapter takes you from rockets to reactor.'], ['arm']),
    ('pgm', 'Platinum', 'The matte route', item('gtceu:platinum_ingot'),
     ['The Platinum Group chapter: matte, leach, chlorides, then Pt, Pd, Au, and Ru, Os, Ir, Rh at the end.'], ['hull']),
], 'wafer')

T['ev'] = ('Path: EV', 'gtceu:ev_machine_hull', [
    'EV: the 100 nm node (ArF dry), rockets of tier 2 to Ceres and the Asteroid Field, the Supercooling Cryostat. It unlocks naquadah circuits, brannerite and cold coolants.'], [
    ('hull', 'The EV Hull', 'Titanium', item('gtceu:ev_machine_hull'), ['The frame of the EV machines.'], None),
    ('wafer', '100 nm', 'ArF dry on naquadah', item('gtceu:naquadah_wafer'),
     ['A naquadah substrate, ArF light (193 nm, NA 0.75), arf photoresist, a 7,680 EU/t line (V3).'], None),
    ('naquadah', 'Naquadah', 'No longer in the rock', item('gtceu:naquadah_dust'),
     ['GT\'s veins are closed and the void miner gives none. Nether Star Shards and hydrogen in the Naquadah Extractor, the Space Elevator and the Asteroid Field dike remain. See the Naquadah chapter.'], ['hull']),
    ('cryostat', 'The Supercooling Cryostat', 'Cold coolants', item('gtceu:supercooling_cryostat'),
     ['Gas, then dense gas, then supercooled gas: hydrogen, argon, xenon and endion feed the Coolant Hatches that later lithography needs.'], ['hull']),
    ('rocket', 'Rocket Tier 2', 'To Ceres', item('af9:rocket_cone_tier_2'),
     ['A GT rocket, built in machines: the tier 2 parts (titanium, ASIC) reach Ceres. The propellant is Aluminised Hydrolox: 3,000 mB is one launch.'], ['wafer']),
    ('implosion', 'The Electric Implosion Compressor', 'Without explosives', item('gtceu:large_electric_implosion_compressor'),
     ['Current and Lunar Acid Vapor in place of dynamite. It is also one of the ways to naquadah: four uranium-235 dust and the vapor give one dust.'], ['naquadah']),
    ('polymers', 'Polymers', 'Nylon 6,6 and Kevlar', item('gtceu:nylon_6_6_bucket'),
     ['Real chemistry from benzene and xylene: see Polymer Works. Reactor work from HV to EV.'], ['hull']),
], 'rocket')

T['iv'] = ('Path: IV', 'gtceu:iv_machine_hull', [
    'IV to LuV: the Scanner prints 80 nm and 65 nm (ArF, then immersion), the rockets of tiers 3 and 4, the Particle Accelerator. It unlocks trinium and naquadria chips, e-, m- and FE-RAM, the VPU and intridium doped neutronium.'], [
    ('hull', 'The IV Hull', 'Tungsten steel', item('gtceu:iv_machine_hull'), ['The frame of the IV machines.'], None),
    ('scanner', 'The Photolithography Scanner', 'A stage that does not grow', item('gtceu:photolithography_scanner'),
     ['Its stage is wolfram invar: the alloy hardly expands when it warms, which a lens stage needs. See Alloy Works.'], ['hull']),
    ('wafer', '80 nm', 'ArF dry on trinium', item('af9:trinium_wafer'),
     ['The first Scanner node: a trinium substrate, 30,720 EU/t, 7% base break chance.'], ['scanner']),
    ('edram', 'eDRAM', 'Embedded RAM', item('af9:edram_chip'),
     ['eDRAM, MRAM and FeRAM are printed on trinium, 16 dies a wafer.'], ['wafer']),
    ('accelerator', 'The Particle Accelerator', 'A 47 x 47 storage ring', item('gtceu:particle_accelerator'),
     ['Ion collisions make rhenium-127, intridium and the quark matters. Its collision casings are windowed in Havar foil.'], ['hull']),
    ('rocket3', 'Rockets of Tier 3 and 4', 'An Assembly Line with scanned research', item('af9:alumina_silicate_rocket_insulation'),
     ['The tier 3 and 4 rockets are Assembly Line crafts with scanner research. Insulation is alumina silicate.'], ['hull']),
    ('hafnium', 'Alloys for the Heat', 'Hastelloy, inconel and stellite', item('gtceu:inconel_718_ingot'),
     ['The superalloys have rotors and casings of their own, and each has a job: see Alloy Works.'], ['accelerator']),
], 'wafer')

T['luv'] = ('Path: LuV', 'gtceu:luv_machine_hull', [
    'LuV prints 65 nm (ArF immersion) on naquadria and brings the VPU and wireless energy.'], [
    ('hull', 'The LuV Hull', 'HSS-S', item('gtceu:luv_machine_hull'), ['The frame of the LuV machines.'], None),
    ('wafer', '65 nm', 'Immersion on naquadria', item('af9:naquadria_wafer'),
     ['A Scanner node (V2): ArF immersion, 193 nm at NA 1.20, 122,880 EU/t'], ['hull']),
    ('vpu', 'The VPU', 'Video processing unit', item('af9:vpu_chip'),
     ['Printed on the naquadria substrate, 6 dies a wafer.'], ['wafer']),
    ('wireless', 'Wireless Energy', 'Transmitter and receiver', item('gtceu:luv_wireless_energy_receiver'),
     ['A substation transmitter feeds any multiblock receiver; data-stick channels choose who is paired. Cupro-beryllium wires are its contacts.'], ['vpu']),
    ('neutronium_sat', 'Neutronium', 'Only from the satellite', item('gtceu:planetary_satellite'),
     ['Every fusion recipe for neutronium is gone. The Planetary Satellite collects it with reflectors of iridium, osmiridium, tritanium, ceranium or neutronium.'], ['hull']),
], 'wireless')

T['zpm'] = ('Path: ZPM', 'gtceu:zpm_machine_hull', [
    'ZPM: the Orbital Station prints 50 nm, the Fusion Reactor Mk1 runs on plutonium-241. It unlocks renewable ore, the neutronium HASoC and the TPU path.'], [
    ('hull', 'The ZPM Hull', 'Osmiridium', item('gtceu:zpm_machine_hull'), ['The frame of the ZPM machines.'], None),
    ('pu241', 'Plutonium-241', 'From spent fuel', item('gtceu:plutonium_241_dust'),
     ['Plutonium comes from the Extreme Reactors reactor\'s spent rods, reprocessed. The old uranium and plutonium veins are closed. See Asteroid Fission.'], None),
    ('fusion', 'Fusion Reactor Mk1', 'Helium, then more', item('gtceu:luv_fusion_reactor'),
     ['The Mk1 needs plutonium-241 and AF9 chips. The Fusion Power chapter takes it from Mk1 to the Mega Fusion Reactor.'], ['pu241']),
    ('orbital', 'The Orbital Lithography Station', '50 nm in orbit', item('gtceu:orbital_lithography_station'),
     ['It only prints in an orbit dimension, starts in 10 s instead of pumping, and its light ring burns what it touches.'], ['hull']),
    ('wafer', '50 nm', 'Neutronium', item('gtceu:neutronium_wafer'),
     ['A neutronium substrate, ArF immersion at NA 1.35, 491,520 EU/t.'], ['orbital']),
    ('tpu', 'The TPU', 'Tensor unit', item('af9:tpu_chip'),
     ['Printed on intridium doped neutronium (20 nm), 4 dies a wafer.'], ['wafer']),
], 'wafer')

T['uv'] = ('Path: UV', 'gtceu:uv_machine_hull', [
    'UV: EUV at 20 nm and the Space Elevator, renewable ore from orbit.'], [
    ('hull', 'The UV Hull', 'Tritanium', item('gtceu:uv_machine_hull'), ['The frame of the UV machines.'], None),
    ('elevator', 'The Space Elevator', 'GTNH\'s tower', item('gtceu:space_elevator'),
     ['A 35 x 35 x 43 tower of 2,711 blocks; motors Mk-I to Mk-V power more modules. The Space Elevator chapter builds it.'], ['hull']),
    ('drone', 'A Mining Drone', 'Not consumed', item('af9:space_mining_drone_mk1'),
     ['A drone, hydrogen and supercooled coolant fly an expedition for minutes and bring 8 to 16 stacks of raw ore. Hafnitinol fine wires go into every drone.'], ['elevator']),
    ('pumping', 'Space Pumping', 'Liquids from planets', item('gtceu:space_pumping_module'),
     ['A pumping module sets one recipe a fluid, by the drone that reaches the planet and the circuit.'], ['elevator']),
    ('wafer', '20 nm', 'EUV on transmuted neutronium', item('af9:transmuted_neutronium_wafer'),
     ['An EUV light source (tin plasma, 13.5 nm), euv photoresist, 1,966,080 EU/t.'], ['hull']),
    ('extractor', 'The Naquadah Extractor', 'Shards and hydrogen', item('gtceu:naquadah_extractor'),
     ['Two Nether Star Shards and 4,000 mB hydrogen give two naquadah dust, a small amount on purpose.'], ['hull']),
], 'elevator')

T['uhv'] = ('Path: UHV', 'gtceu:uhv_machine_hull', [
    'UHV: 7 nm high-NA EUV and the 1 nm X-ray node in orbit, the Plasma Forge, the Sanguinite superconductor. It unlocks the strange matter and chromodynium wafers and endgame computation.'], [
    ('wafer7', '7 nm', 'High-NA EUV on strange matter', item('af9:strange_matter_wafer'),
     ['EUV 13.5 nm at NA 0.55, 7,864,320 EU/t, 25% base break chance.'], None),
    ('wafer1', '1 nm', 'X-ray in orbit', item('af9:chromodynium_wafer'),
     ['An X-ray free-electron laser, only in orbit, 2,097,152 EU/t for 500 s, 35% base break chance, a dry resist cartridge.'], ['wafer7']),
    ('dtpf', 'The Plasma Forge', 'DTPF', item('gtceu:dtpf'),
     ['A 43 x 13 x 11 forge hall that forges strange matter and chromodynium plasma back into matter. It runs only while its magnetic field is held.'], None),
    ('hearth', 'The Sanguinite Hearth', '6,000 K', item('gtceu:sanguinite_hearth_furnace'),
     ['Melts the UHV superconductor and the hearth alloys. The pipe casing is rheniloy.'], None),
    ('smps', 'Star Matter Plasma Steel', 'A steel only the forge makes', item('gtceu:star_matter_plasma_steel_plate'),
     ['The Plasma Forge makes star matter plasma steel plasma, the plasma transformer turns it into plates. It is the structural metal of the XPS and NVM end of the ladder: it has no recipe that takes it yet, the XPS and NVM chapters will.'], ['dtpf']),
    ('triniar', 'The Space Alloys', 'Triniar and pulsium', item('gtceu:pulsium_ingot'),
     ['Triniar is hearth-melted, pulsium is forged in the Plasma Forge from stellarium. They go into the top elevator motors.'], ['dtpf']),
], 'wafer1')

T['xps'] = ('Path: XPS', 'af9:xps_processor', [
    'XPS circuits are built in a Lunar atmosphere: the Atmospheric Simulation Room holds one in any dimension.'], [
    ('room', 'The Atmospheric Simulation Room', 'A 31 x 6 x 31 pressure room', item('gtceu:atmospheric_simulation_room'),
     ['A player without a full Ad Astra space suit takes oxygen damage inside. Lunar air comes from Moon drilling or elevator liquid missions.'], None),
    ('photonic', 'Photonic ICs', 'Light on a chip', item('af9:photonic_ic_wafer'),
     ['Photonic and spin-logic dies gate the XPS end of the ladder.'], None),
    ('spin', 'Spin Logic', 'Electron spin', item('af9:spin_logic_wafer'), ['The second die of the XPS processor.'], ['photonic']),
    ('xps', 'The XPS Processor', 'UHV wetware mainframe plus dies', item('af9:xps_processor'),
     ['A UHV wetware mainframe, two photonic and two spin-logic dies, a wetware board, sanguinite wire, plasma solder and 1,000 mB lunar air.'], ['room', 'spin']),
    ('xps_mf', 'The XPS Mainframe', 'Two processors', item('af9:xps_processor_mainframe'),
     ['Two XPS processors, a photonic package, spin dies, wire, solder and 2,000 mB lunar air.'], ['xps']),
], 'xps_mf')

T['nvm'] = ('Path: NVM', 'af9:nvm_processor', [
    'The top of the ladder: non-volatile memory, memristors and quantum dots.'], [
    ('memristor', 'Memristors', 'Memory with a history', item('af9:memristor_wafer'),
     ['The memristor dies gate the NVM end of the ladder.'], None),
    ('qdot', 'Quantum Dots', 'Dots on a chip', item('af9:quantum_dot_ic_wafer'), ['The second die of the NVM processor.'], ['memristor']),
    ('nvm', 'The NVM Processor', 'XPS mainframe plus memristor and quantum-dot dies', item('af9:nvm_processor'),
     ['An XPS mainframe, two memristor and two quantum-dot dies, wire, solder and 1,000 mB lunar air.'], ['qdot']),
    ('nvm_mf', 'The NVM Mainframe', 'The end', item('af9:nvm_processor_mainframe'),
     ['Two NVM processors, four memristor and four quantum-dot dies, wire, solder and 2,000 mB lunar air.'], ['nvm']),
], 'nvm_mf')

ORDER = ['lv', 'mv', 'hv', 'ev', 'iv', 'luv', 'zpm', 'uv', 'uhv', 'xps', 'nvm']


class Chapter:
    def __init__(self):
        self.quests = []
        self.lang = {}

    def add(self, tier, key, x, y, deps, title, sub, tsk, texts, xp, shape='square', size=1.5, icon=None):
        qid = hid('quest', 'path', tier, key)
        k0 = '%s%s.%s.' % (P, tier, key)
        lines = ['\t\t{', '\t\t\tdescription: [']
        for i, t in enumerate(texts):
            self.lang['%s%d' % (k0, i + 1)] = t
            lines.append('\t\t\t\t"{%s%d}"' % (k0, i + 1))
            if i < len(texts) - 1:
                lines.append('\t\t\t\t""')
        lines.append('\t\t\t]')
        if deps:
            lines.append('\t\t\tdependencies: [%s]' % ' '.join('"%s"' % d for d in deps))
        lines.append('\t\t\ticon: "%s"' % (icon or tsk['item']))
        lines.append('\t\t\tid: "%s"' % qid)
        lines += ['\t\t\trewards: [{', '\t\t\t\tid: "%s"' % hid('reward', 'path', tier, key), '\t\t\t\ttype: "xp"', '\t\t\t\txp: %d' % xp, '\t\t\t}]']
        lines.append('\t\t\tshape: "%s"' % shape)
        lines.append('\t\t\tsize: %sd' % size)
        self.lang[k0 + 'subtitle'] = sub
        lines.append('\t\t\tsubtitle: "{%ssubtitle}"' % k0)
        lines += ['\t\t\ttasks: [', '\t\t\t\t{', '\t\t\t\t\tid: "%s"' % hid('task', 'path', tier, key)]
        if tsk is None:
            lines.append('\t\t\t\t\ttype: "checkmark"')
        elif tsk['type'] == 'item':
            lines += ['\t\t\t\t\titem: "%s"' % tsk['item'], '\t\t\t\t\ttype: "item"']
        else:
            lines += ['\t\t\t\t\tamount: %dL' % tsk['amount'], '\t\t\t\t\tfluid: "%s"' % tsk['fluid'], '\t\t\t\t\ttype: "fluid"']
        lines += ['\t\t\t\t}', '\t\t\t]']
        self.lang[k0 + 'title'] = title
        lines.append('\t\t\ttitle: "{%stitle}"' % k0)
        lines.append('\t\t\tx: %sd' % float(x))
        lines.append('\t\t\ty: %sd' % float(y))
        lines.append('\t\t}')
        self.quests.append('\n'.join(lines))


def qid(tier, key):
    return hid('quest', 'path', tier, key)


def main():
    force = '--force' in sys.argv
    lang = {}
    for n, tier in enumerate(ORDER):
        title, icon, intro, quests, final = T[tier]
        out = os.path.join(CH_DIR, 'path_%s.snbt' % tier)
        if os.path.exists(out) and not force:
            sys.exit('%s exists (it is edited in game): pass --force to overwrite it' % out)
        ch = Chapter()
        prev_final = [qid(ORDER[n - 1], T[ORDER[n - 1]][4])] if n else []
        ch.add(tier, 'intro', 0, 0, prev_final, title, 'The order to do things in', None, intro, 25, shape='gear', size=2.5, icon=icon)
        for i, (key, qt, sub, task, texts, deps) in enumerate(quests):
            x = 3 + 3 * (i % 6)
            y = 3 * (i // 6) + (0 if i < 6 else 0)
            d = [qid(tier, 'intro')] if deps is None else [qid(tier, k) for k in deps]
            ch.add(tier, key, x, y, d, qt, sub, task, texts, 50)
        ch.lang['%s%s.chapter.title' % (P, tier)] = title
        ch.lang['%s%s.chapter.subtitle' % (P, tier)] = 'The way through %s' % title.split(': ')[1]
        lines = ['{', '\tdefault_hide_dependency_lines: false', '\tdefault_quest_shape: ""', '\tfilename: "path_%s"' % tier,
                 '\tgroup: "%s"' % GROUP, '\ticon: "%s"' % icon, '\tid: "%s"' % hid('chapter', 'path', tier),
                 '\torder_index: %d' % (40 + n), '\tprogression_mode: "flexible"', '\tquest_links: [ ]', '\tquests: [']
        lines.append('\n'.join(ch.quests))
        lines += ['\t]', '\tsubtitle: ["{%s%s.chapter.subtitle}"]' % (P, tier), '\ttitle: "{%s%s.chapter.title}"' % (P, tier), '}']
        with open(out, 'w', newline='\n') as f:
            f.write('\n'.join(lines) + '\n')
        lang.update(ch.lang)
    text = open(LANG, 'rb').read().decode('utf-8')
    nl = '\r\n' if '\r\n' in text else '\n'
    lines = [l for l in text.split(nl) if '"' + P not in l]
    close = max(i for i, l in enumerate(lines) if l.strip() == '}')
    prev = close - 1
    while not lines[prev].strip():
        prev -= 1
    if not lines[prev].rstrip().endswith(','):
        lines[prev] = lines[prev].rstrip() + ','
    new = ['\t%s: %s,' % (json.dumps(k), json.dumps(v, ensure_ascii=False)) for k, v in lang.items()]
    new[-1] = new[-1].rstrip(',')
    lines[close:close] = new
    data = nl.join(lines)
    json.loads(data)
    with open(LANG, 'wb') as f:
        f.write(data.encode('utf-8'))
    print('%d chapters, %d texts' % (len(ORDER), len(lang)))


if __name__ == '__main__':
    main()
