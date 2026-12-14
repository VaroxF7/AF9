#!/usr/bin/env node
// AF9 lint for the KubeJS scripts: loads kubejs/startup_scripts and kubejs/server_scripts with stubs (nothing of GT or
// Minecraft runs), records what they register and which recipes they make, and checks it.
//
//   node tools/lint/scripts.js [repo root] [--json]
//
// Checks (each finding is one line: LEVEL code message):
//   S1  a script threw while loading (a typo, an undefined name, a stub that is missing: see tools/lint/README.md)
//   S2  a machine or recipe type registered twice (the second one would fail or replace the first)
//   S4  a startup script that registers an item, a block, a fluid, a material, a material icon set or an ore layer:
//       AF9's are registered by AF9 Core (af9-core/src/main/java/com/af9/core/registry), not by KubeJS
//   S5  a startup script that loads a GT block-holder class (Java.loadClass('...GTBlocks'/'...GCYMBlocks')) at its
//       top level: forcing the class init while KubeJS itself is still constructing (before GT's materials exist)
//       NPEs GT's own startup (the game crashes before the machines register). Load it inside the registry
//       callback instead, where the registries are up.
//   R1  duplicate recipe id within a recipe type
//   R2  a recipe over the slots of its machine (items / fluids in and out, the not-consumed ones and circuits count)
//   R3  an item, block or fluid id nobody defines: af9: not in the list of what AF9 Core registers
//       (tools/lint/data/af9-registry.txt), gtceu: neither an AF9 material nor a name in GT's lists (tools/lint/data),
//       or one GT registers only with its high-tier content (gt-dev-only.txt), kubejs: not an item of the base pack
//   R4  a recipe type that is neither AF9's nor GT's
//   R5  an AF9 material, fluid or item a recipe takes that no recipe makes (nor a tag or a loot source)
//   R6  an AF9 material or item registered that no recipe makes or takes (dead content)
//   R13 a furnace recipe (EBF, boule melting, fab calcination / CVD / crystal growth) without blastFurnaceTemp()
//   M1  multiblock pattern: aisles / rows of different size, a pattern character without `where`, a `where` that is
//       never used, no or several controllers, a part with a minimum or an exact count (AF9 rule: maximums only)
//   M2  multiblock: a recipe type that does not exist, a machine without tooltips keys in the lang files
//   L1  a translatable key (tooltips of machines and items) missing from every lang file
//
// Needs Node 18+. GT's names come from tools/lint/data (made from GT's sources, see the README there).
'use strict'
const vm = require('vm'), fs = require('fs'), path = require('path')

const args = process.argv.slice(2)
const root = path.resolve(args.find(a => !a.startsWith('--')) || '.')
const asJson = args.includes('--json')
const dump = args.includes('--dump')   // every recipe as one JSON line (for ad-hoc analysis)
const dumpStartup = args.includes('--dump-startup')   // every machine and recipe type as one JSON line (the port's regression baseline)

const read = f => fs.readFileSync(f, 'utf8')
const lines = f => fs.existsSync(f) ? read(f).split('\n').map(s => s.trim()).filter(Boolean) : []
const DATA = path.join(__dirname, 'data')
const gtMaterials = new Set(lines(path.join(DATA, 'gt-materials.txt')))
const gtNames = new Set(lines(path.join(DATA, 'gt-names.txt')))
// GT names the dev run has and the pack's game has not (the parts and machines of GT's high-tier content, which is off in the
// pack: outside production GT turns it on by itself, so a headless check passes them)
const gtDevOnly = new Set(lines(path.join(DATA, 'gt-dev-only.txt')).filter(l => !l.startsWith('#')))
const gtPatterns = lines(path.join(DATA, 'gt-patterns.txt')).filter(l => !l.startsWith('#')).map(r => new RegExp('^(?:' + r + ')$'))
const gtSlots = new Map(lines(path.join(DATA, 'gt-recipe-slots.txt')).map(l => l.split(' ')).map(([n, ...v]) => [n, v.map(Number)]))
const gtTypes = new Set(lines(path.join(DATA, 'gt-recipe-types.txt')))
// what the base pack (ATM9's kubejs, which this repo is laid over) provides: items, recipe types, GT names that GT's lists lack
const packIds = new Set(lines(path.join(DATA, 'pack.txt')))
// things that need no recipe to make them (Java makes them, worldgen, loot, quests): ids, `*` as a wildcard
const globs = lines(path.join(DATA, 'sources.txt')).map(g => new RegExp('^' + g.replace(/[.+?^${}()|[\]\\]/g, '\\$&').replace(/\*/g, '.*') + '$'))
const isSource = id => globs.some(r => r.test(id))

const VOLT = [8, 32, 128, 512, 2048, 8192, 32768, 131072, 524288, 2097152, 8388608, 33554432, 134217728, 536870912,
    2147483647]
const TIERS = ['ULV', 'LV', 'MV', 'HV', 'EV', 'IV', 'LuV', 'ZPM', 'UV', 'UHV', 'UEV', 'UIV', 'UXV', 'OpV', 'MAX']
const GTValues = { VA: VOLT, VHA: VOLT, V: VOLT, VN: TIERS, VNF: TIERS, VLVH: TIERS, VLVT: TIERS }
TIERS.forEach((t, i) => { GTValues[t] = i })
const TIER_PREFIX = TIERS.map(t => t.toLowerCase())

// what AF9 Core registers (af9:<id>; its materials are GregTech's by id, gtceu:<name>): the list its dev run writes,
// see tools/lint/README.md, "The registry list"
const af9 = { item: new Set(), block: new Set(), fluid: new Set(), material: new Set() }
lines(path.join(DATA, 'af9-registry.txt')).filter(l => !l.startsWith('#')).forEach(l => {
    const [kind, id] = l.split(' ')
    if (!af9[kind] || !id) return
    if (kind === 'material' && id.startsWith('gtceu:')) af9.material.add(id.slice(6))
    else if (id.startsWith('af9:')) af9[kind].add(id.slice(4))
})
const af9Items = af9.item
const walkDir = d => fs.existsSync(d) ? fs.readdirSync(d).flatMap(f => {
    const p = path.join(d, f)
    return fs.statSync(p).isDirectory() ? walkDir(p) : [p]
}) : []

// ---- stubs ---------------------------------------------------------------------------------------------------------
const permissive = () => new Proxy(function () {}, {
    get: (_, k) => k === Symbol.toPrimitive ? () => 'x' : k === 'then' ? undefined : permissive(),
    apply: () => permissive(), construct: () => permissive()
})
// a stand-in that knows its name: PartAbility.IMPORT_ITEMS and $Class.CONSTANT stay distinguishable (String() gives the path)
const named = n => new Proxy(function () {}, {
    get: (_, k) => k === Symbol.toPrimitive ? () => n : k === 'then' ? undefined : k === 'toString' ? () => n : named(`${n}.${String(k)}`),
    apply: () => named(`${n}()`), construct: () => named(`new ${n}`)
})
const flat = a => a.flatMap(x => Array.isArray(x) ? flat(x) : [x])
const parseId = s => {
    if (typeof s !== 'string') return null
    const m = s.match(/^(?:\d+x\s+)?(#?[a-z0-9_.-]+:[a-z0-9_/.-]+)/)
    return m ? m[1] : null
}

const state = {
    recipes: [], items: new Map(), materials: new Map(), recipeTypes: new Map(), machines: [], errors: [],
    startup: [], handlers: [], translatables: new Set(), currentFile: '', startupTop: true, topLoads: []
}
const findings = []
const foreign = new Set()   // files of the base pack (they carry AllTheMods' licence header): not AF9's, checked only for the record
const report = (level, code, msg, where) => {
    if (where && code !== 'F1' && [...foreign].some(f => where.startsWith(f)) && level !== 'INFO') { level = 'INFO'; msg = `(AllTheMods file) ${msg}` }
    findings.push({ level, code, msg, where })
}

// a chainable recorder: every call returns itself, `record` sees (name, args)
const recorder = record => {
    const p = new Proxy({}, {
        get(_, name) {
            if (name === 'then' || name === Symbol.toPrimitive) return undefined
            return (...a) => { record(String(name), a); return p }
        }
    })
    return p
}

function recipeBuilder(type, id) {
    const rec = { type, id, file: state.currentFile, itemIn: [], itemOut: [], fluidIn: [], fluidOut: [], circuits: 0,
        notConsumed: 0, calls: {}, fluidAmounts: [], chances: [], itemQty: new Map() }
    state.recipes.push(rec)
    const ids = x => typeof x === 'string' ? parseId(x) : x && x.fluid ? x.fluid : null
    const amount = x => { if (x && x.fluid) rec.fluidAmounts.push([x.fluid, x.amount]) }
    // how many of an item a recipe takes ('4x ns:id'; 1 otherwise): for the conflict check R7
    const qty = x => {
        const id = ids(x)
        if (!id) return
        const m = typeof x === 'string' ? x.match(/^(\d+)x\s/) : null
        rec.itemQty.set(id, (rec.itemQty.get(id) || 0) + (m ? Number(m[1]) : 1))
    }
    return recorder((name, a) => {
        const items = flat(a)
        rec.calls[name] = a
        if (/Fluids?$/.test(name) || name === 'chancedFluidOutput') items.forEach(amount)
        if (name === 'chancedOutput' || name === 'chancedFluidOutput') rec.chances.push(a[1])
        if (name === 'chancedOutput') (rec.chanceItems || (rec.chanceItems = [])).push(ids(a[0]))
        switch (name) {
            case 'itemInputs': items.forEach(i => { rec.itemIn.push(ids(i)); qty(i) }); break
            case 'notConsumable': items.forEach(i => { rec.itemIn.push(ids(i)); rec.notConsumed++; qty(i) }); break
            case 'circuit': rec.itemIn.push('circuit:' + a[0]); rec.circuits++; rec.itemQty.set('circuit:' + a[0], 1); break
            case 'itemOutputs': items.forEach(i => rec.itemOut.push(ids(i))); break
            case 'itemOutputsRanged': rec.itemOut.push(ids(a[0])); break
            case 'chancedOutput': rec.itemOut.push(ids(a[0])); break
            case 'inputFluids': items.forEach(i => rec.fluidIn.push(ids(i))); break
            case 'notConsumableFluid': items.forEach(i => { rec.fluidIn.push(ids(i)); rec.notConsumed++ }); break
            case 'outputFluids': items.forEach(i => rec.fluidOut.push(ids(i))); break
            case 'chancedFluidOutput': rec.fluidOut.push(ids(a[0])); break
            default: break
        }
    })
}

// crafting-table recipes: recorded as recipes of their own type (no slot rules), so what they make and take counts as used
let craftingCount = 0
function crafting(type, out, ins) {
    const ingredient = x => typeof x === 'string' ? parseId(x) : x && typeof x === 'object' ? (x.item || (x.tag ? '#' + x.tag : null)) : null
    const rec = { type, id: `auto#${++craftingCount}`, file: state.currentFile, itemIn: flat([ins]).map(ingredient).filter(Boolean),
        itemOut: [parseId(typeof out === 'string' ? out : out && out.item)].filter(Boolean), fluidIn: [], fluidOut: [], circuits: 0, notConsumed: 0,
        calls: {}, fluidAmounts: [], chances: [], itemQty: new Map() }
    state.recipes.push(rec)
    return { id(i) { rec.id = String(i); return this } }
}

const gtceu = new Proxy({}, { get: (_, type) => id => recipeBuilder(String(type), id) })
// plain-JSON recipes (Create, Powah): only the Energizing Orb's are read, and only when they make an AF9
// item (create_steam_age.js says why the rest stay invisible). A Powah entry is {item|tag, count?} and the
// result {item, count?}; counts default to 1. GT-thing outputs stay untracked, as before.
const customRecipe = json => {
    const rec = { type: '', id: '', file: state.currentFile, itemIn: [], itemOut: [], fluidIn: [],
        fluidOut: [], circuits: 0, notConsumed: 0, calls: {}, fluidAmounts: [], chances: [], itemQty: new Map() }
    if (json && json.type === 'powah:energizing' && Array.isArray(json.ingredients) && json.result &&
        typeof json.result.item === 'string' && json.result.item.startsWith('af9:')) {
        rec.type = 'powah:energizing'
        state.recipes.push(rec)
        json.ingredients.forEach(ing => {
            const id = ing && (ing.item || (ing.tag ? '#' + ing.tag : null))
            if (!id) return
            rec.itemIn.push(id)
            const n = ing.count > 1 ? ing.count : 1
            rec.itemQty.set(id, (rec.itemQty.get(id) || 0) + n)
            if (ing.nc) rec.notConsumed++
        })
        rec.itemOut.push(json.result.item)
        const n = json.result.count > 1 ? json.result.count : 1
        rec.itemQty.set(json.result.item, (rec.itemQty.get(json.result.item) || 0) + n)
    }
    return recorder((name, a) => { if (name === 'id' && a[0] !== undefined) rec.id = String(a[0]) })
}
const event = {
    recipes: { gtceu, minecraft: new Proxy({}, { get: () => () => recorder(() => {}) }) },
    shaped: (out, pattern, keys) => crafting('crafting_shaped', out, Object.values(keys || {})),
    shapeless: (out, ins) => crafting('crafting_shapeless', out, ins), smelting: () => recorder(() => {}),
    remove() {}, replaceInput() {}, replaceOutput() {}, forEachRecipe() {}, countRecipes: () => 0, custom: customRecipe,
    add() {}, get: () => ({ add() {} })
}

// predicates and the pattern builder: record what a pattern asks for
function mkPred(kind, arg) {
    const t = { kind, arg, ors: [], max: null, min: null, exact: null, __af9pred: true }
    const proxy = new Proxy(t, {
        get(o, k) {
            if (k in o) return o[k]
            if (k === 'or') return other => { o.ors.push(other); return proxy }
            if (k === 'setMaxGlobalLimited' || k === 'setMaxLayerLimited') return n => { o.max = n; return proxy }
            if (k === 'setMinGlobalLimited' || k === 'setMinLayerLimited') return n => { o.min = n; return proxy }
            if (k === 'setExactLimit') return n => { o.exact = n; return proxy }
            return () => proxy
        }
    })
    return proxy
}
const PredicatesBase = {
    blocks: (...a) => mkPred('blocks', flat(a).map(String).join(',')),
    abilities: a => mkPred('ability', String(a)),
    // GT's own helpers, kept as plain predicates
    controller: p => mkPred('controller', p),
    air: () => mkPred('air', ''), any: () => mkPred('any', ''), machines: (...a) => mkPred('machines', a.join(',')),
    autoAbilities: (...a) => mkPred('auto', a.join(',')), frames: () => mkPred('frames', ''), fluids: () => mkPred('fluids', ''),
    heatingCoils: () => mkPred('coils', ''), states: () => mkPred('states', ''), custom: () => mkPred('custom', '')
}
// GT's Java overloads are called by name with the signature ('autoAbilities(boolean,boolean)'): drop the signature
const Predicates = new Proxy(PredicatesBase, { get: (t, k) => t[String(k).split('(')[0]] || (() => mkPred('other', String(k))) })
function FactoryBlockPatternStart() {
    const pat = { aisles: [], where: {}, repeat: [] }
    const b = {
        aisle: (...rows) => { pat.aisles.push(rows.flat()); pat.repeat.push(null); return b },
        setRepeatable: (...n) => { pat.repeat[pat.repeat.length - 1] = n; return b },
        where: (ch, p) => { pat.where[ch] = p; return b },
        build: () => pat
    }
    pat.opaque = false
    b.opaque = () => { pat.opaque = true; return b }
    return b
}
const FactoryBlockPattern = { start: () => FactoryBlockPatternStart() }

const ctx = {
    // --json feeds quests.py through stdout: script log lines would corrupt that JSON, so scripts get a silent
    // console in that mode (their output is informational only; findings travel through `report`, not console)
    console: asJson ? new Proxy({}, { get: () => () => {} }) : console, GTValues, Predicates, FactoryBlockPattern, GTCEu: { id: x => 'gtceu:' + x, MOD_ID: 'gtceu' },
    Fluid: { of: (fluid, amount) => ({ fluid, amount }) }, Item: { of: s => ({ item: s, isEmpty: () => false }), exists: () => true, getBlock: () => ({}) },
    Block: { getBlock: () => ({}) }, CleanroomType: { CLEANROOM: 'cleanroom', STERILE_CLEANROOM: 'sterile' },
    Ingredient: { of: s => s }, Platform: { isLoaded: () => true },
    Component: { translatable: (k, ...a) => { state.translatables.add(k); return { key: k } }, literal: k => k },
    Java: { loadClass: n => {
        const cls = String(n)
        if (state.startupTop && state.currentFile.replace(/\\/g, '/').startsWith('kubejs/startup_scripts/')) {
            state.topLoads.push({ file: state.currentFile, cls })
        }
        return named(cls.split('.').pop())
    } },
    JsonIO: { read: () => ({}) },
    GuiTextures: permissive(), FillDirection: permissive(), RotationState: permissive(),
    GTRecipeModifiers: permissive(), GTMaterialIconSet: permissive(), GTMaterialIconType: permissive(), ItemGenerationCondition: permissive(),
    GTMaterialFlags: permissive(),
    PropertyKey: permissive(), GTSoundEntries: permissive(), GTCEuServerEvents: permissive(),
    PartAbility: named('PartAbility'), GTBlocks: permissive(), GTMachines: permissive(), GTRecipeCategories: permissive(),
    GCYMBlocks: permissive(), RecipeCapability: permissive(), GTResearchManager: permissive(),
    ChanceLogic: permissive(), GTMaterials: permissive(), GTRecipeTypes: { get: x => x, DUMMY_RECIPES: 'dummy_recipes' },
    GTMaterialRegistry: permissive(), Utils: { newList: () => [], newMap: () => ({}) }, global: {},
    ServerEvents: {
        recipes: fn => state.handlers.push([state.currentFile, fn]), tags() {}, highPriorityData() {},
        lowPriorityData() {}, loaded() {}
    },
    ForgeEvents: permissive(), NetworkEvents: permissive(), LevelEvents: permissive(), PlayerEvents: permissive(),
    BlockEvents: permissive(), ItemEvents: permissive(), EntityEvents: permissive(), ClientEvents: permissive(),
    FTBQuestsEvents: permissive(), JEIEvents: permissive(), RecipeViewerEvents: permissive()
}
const startup = kind => (type, fn) => {
    if (typeof type === 'function') { fn = type; type = kind === 'startup' ? 'unknown' : 'gtceu:unknown' }
    state.startup.push([kind, type, fn, state.currentFile])
}
ctx.StartupEvents = { registry: startup('startup'), modifyCreativeTab() {}, postInit() {}, init() {} }
ctx.GTCEuStartupEvents = { registry: startup('gtceu'), materialModification() {}, craftingComponents() {},
    modifyMaterial() {}, postMaterialRegistry() {} }
const vmctx = vm.createContext(ctx)

// S3: KubeJS runs the scripts on Rhino, which keeps a `const` declared in a loop's body at the value of the first pass
// (Node, which runs them here, gives every pass its own), so the script would work in this linter and fail in the game.
// Returns the lines of such declarations: a `const` inside the braces of a for / while loop, not inside a function
// that starts in the loop (a callback has its own scope each call).
function loopConsts(source) {
    const lines = []
    const blocks = []           // 'loop', 'function' or 'block' for every open brace
    let pendingLoop = -1        // paren depth at which a loop's header closes, -1 none
    let parens = 0, line = 1, i = 0
    let next = 'block'          // what the next `{` opens
    const skipTo = (end, escapes) => {
        i++
        while (i < source.length && !source.startsWith(end, i)) {
            if (source[i] === '\n') line++
            if (escapes && source[i] === '\\') i++
            i++
        }
        i += end.length
    }
    while (i < source.length) {
        const c = source[i]
        if (c === '\n') { line++; i++; continue }
        if (source.startsWith('//', i)) { while (i < source.length && source[i] !== '\n') i++; continue }
        if (source.startsWith('/*', i)) { i++; skipTo('*/', false); continue }
        if (c === '\'' || c === '"' || c === '`') { skipTo(c, true); continue }
        if (/[A-Za-z_$]/.test(c)) {
            let j = i
            while (j < source.length && /[\w$]/.test(source[j])) j++
            const word = source.slice(i, j)
            if (word === 'for' || word === 'while') pendingLoop = parens
            else if (word === 'function') next = 'function'
            else if (word === 'const') {
                const fn = blocks.lastIndexOf('function'), loop = blocks.lastIndexOf('loop')
                if (loop > fn) lines.push(line)
            } else if (next === 'loop') next = 'block'      // a loop with a single statement: no body of braces
            i = j
            continue
        }
        if (c === '(') parens++
        else if (c === ')') {
            parens--
            if (pendingLoop === parens) { pendingLoop = -1; next = 'loop' }
        } else if (source.startsWith('=>', i)) { next = 'function'; i += 2; continue } else if (c === '{') {
            blocks.push(next)
            next = 'block'
        } else if (c === '}') blocks.pop()
        else if (!/\s/.test(c) && next !== 'function') next = 'block'     // a loop with a single statement, an expression
        i++
    }
    return lines
}

// S6, S7: what Node (this linter) runs and Rhino does not. S6: spread / rest syntax (`f(...list)`), which Rhino does not
// parse, so the whole script fails to load; S7: `Array.from({ length: n })`, which Rhino fills with n holes that forEach
// and map skip, so the loop body never runs. Returns [line, code, message] for each, comments and strings left out.
function rhinoTraps(source) {
    let code = '', i = 0
    const skip = (end, escapes) => {    // a comment or a string: its text does not count, its line breaks do
        const start = i
        i++
        while (i < source.length && !source.startsWith(end, i)) {
            if (escapes && source[i] === '\\') i++
            i++
        }
        i = Math.min(source.length, i + end.length)
        code += source.slice(start, i).replace(/[^\n]/g, ' ')
    }
    while (i < source.length) {
        const c = source[i]
        if (source.startsWith('//', i)) skip('\n', false)
        else if (source.startsWith('/*', i)) skip('*/', false)
        else if (c === '\'' || c === '"' || c === '`') skip(c, true)
        else { code += c; i++ }
    }
    const found = []
    code.split('\n').forEach((text, n) => {
        if (text.includes('...')) {
            found.push([n + 1, 'S6', 'spread / rest syntax (...): Rhino does not parse it, the script does not load'])
        }
        if (/Array\.from\(\s*\{\s*length\b/.test(text)) {
            found.push([n + 1, 'S7', 'Array.from({ length: n }): Rhino leaves n holes, forEach and map skip them'])
        }
    })
    return found
}

function run(file) {
    state.currentFile = path.relative(root, file)
    if (/authored by AllTheMods/.test(read(file).slice(0, 400))) {
        foreign.add(state.currentFile)
        report('WARN', 'F1', 'a file of the base pack (AllTheMods header, All Rights Reserved) is in this repository', state.currentFile)
    }
    for (const line of loopConsts(read(file))) {
        report('ERROR', 'S3', `line ${line}: a const declared in a loop's body (Rhino keeps it at its first pass's value)`, state.currentFile)
    }
    for (const [line, code, message] of rhinoTraps(read(file))) {
        report('ERROR', code, `line ${line}: ${message}`, state.currentFile)
    }
    try {
        vm.runInContext(read(file), vmctx, { filename: state.currentFile })
    } catch (e) {
        report('ERROR', 'S1', `${e.message.split('\n')[0]}`, state.currentFile)
    }
}

// ---- load ----------------------------------------------------------------------------------------------------------
const scriptsOf = dir => walkDir(path.join(root, 'kubejs', dir)).filter(f => f.endsWith('.js')).sort()
scriptsOf('startup_scripts').forEach(run)
state.startupTop = false

// S5: a startup script must not load GT's block-holder classes at its top level (see the header). In a registry
// callback they are safe: the registries are up by then.
for (const { file, cls } of state.topLoads) {
    if (/^com\.gregtechceu\.gtceu\.common\.data\.(GTBlocks|GCYMBlocks)$/.test(cls)) {
        report('ERROR', 'S5', `top-level Java.loadClass('${cls}'): forcing this class init while KubeJS is still constructing NPEs GT's startup (the game crashes); load it inside the registry callback instead`, file)
    }
}

// run the registry handlers, recording what they create
// S4: what AF9 Core registers now, and where (once a file and kind; in a file of the base pack it is a note: its own
// content stays where it is)
const MOVED = {
    item: 'registry/AF9Items', block: 'registry/AF9Blocks', fluid: 'registry/AF9Blocks',
    'gtceu:material': 'registry/AF9Materials', 'gtceu:material_icon_set': 'registry/AF9Materials',
    'gtceu:world_gen_layer': 'space/AF9Space'
}
const moved = new Set()
const creator = (kind, type, file) => ({
    create: (id, form) => {
        const info = { id, form: form || null, file, flags: [], forms: new Set(), tiers: null, types: null, pattern: null,
            tooltips: [], io: null }
        if (MOVED[type] && !moved.has(`${file}|${type}`)) {
            moved.add(`${file}|${type}`)
            report('ERROR', 'S4', `a startup script registers a ${type.replace('gtceu:', '').replace(/_/g, ' ')} (${id} ...): AF9's are registered by AF9 Core (${MOVED[type]})`, file)
        }
        if (kind === 'startup') {
            const t = type
            if (t === 'item' || t === 'block' || t === 'fluid') {
                info.kind = t; info.textures = []
                state.items.set(id, info)
            }
        } else if (type === 'gtceu:material') {
            state.materials.set(id, info)
        } else if (type === 'gtceu:recipe_type') {
            if (state.recipeTypes.has(id)) report('ERROR', 'S2', `recipe type ${id} is registered twice (also in ${state.recipeTypes.get(id).file})`, file)
            state.recipeTypes.set(id, info)
        } else if (type === 'gtceu:machine') {
            if (state.machines.some(m => m.id === id)) report('ERROR', 'S2', `machine ${id} is registered twice`, file)
            state.machines.push(info)
        }
        const p = new Proxy({}, {
            get(_, name) {
                if (name === 'then' || name === Symbol.toPrimitive) return undefined
                if (name === 'tooltips') {
                    return (...list) => { info.tooltips.push(...flat(list).map(c => c && c.key).filter(Boolean)); return p }
                }
                if (typeof name === 'string' && name.startsWith('tooltips(')) {
                    return list => { info.tooltips.push(...flat([list]).map(c => c && c.key).filter(Boolean)); return p }
                }
                return (...a) => {
                    const n = String(name)
                    if (['liquid', 'gas', 'dust', 'ingot', 'fluid', 'plasma', 'gem'].includes(n)) info.forms.add(n)
                    if (n === 'setMaxIOSize') info.io = a
                    if (n === 'tiers') info.tiers = a
                    if (n === 'recipeTypes' || n === 'recipeType') info.types = flat(a)
                    if (n === 'pattern') info.pattern = a[0]
                    if (n === 'flags') info.flags.push(...a.map(String))
                    if (n === 'displayName' && kind === 'startup') info.displayName = a[0]
                    if (n === 'langValue') info.langValue = a[0]
                    if (n === 'definition' && typeof a[0] === 'function') {
                        // the builder of a tiered machine: run it once for its first tier to see what it names and tags
                        try { a[0](info.tiers ? Number(info.tiers[0]) : 0, p) } catch (e) {
                            report('WARN', 'S1', `definition of ${id}: ${String(e.message).split('\n')[0]}`, file)
                        }
                    }
                    if (n === 'texture' || n === 'textureAll' || n === 'textureSide' || n === 'model') {
                        a.filter(x => typeof x === 'string' && /^[a-z0-9_.]+:[a-z0-9_/.]+$/.test(x)).forEach(x => (info.textures || (info.textures = [])).push(x))
                    }
                    if (n === 'tooltip') info.tooltips.push(a[0])
                    return p
                }
            }
        })
        return p
    }
})
state.startup.forEach(([kind, type, fn, file]) => {
    try { fn(creator(kind, type, file)) } catch (e) { report('ERROR', 'S1', `${type}: ${e.message.split('\n')[0]}`, file) }
})

// ---- recipe types and machines written in Java --------------------------------------------------------------------------
// The startup scripts moved to af9-core (com.af9.core.startup): AF9RecipeTypes lists the recipe types one call each
// (`multi("id", items in, items out, fluids in, fluids out, ...)`), and the machine classes in startup/machines register
// through AF9Machines.multiblock / AF9Machines.tiered. The machine calls are written in the subset of Java that is also
// JavaScript once `->` is `=>` and `X::new` is dropped, so they run here against the same stubs the scripts used.
function javaStartup() {
    const dir = path.join(root, 'af9-core/src/main/java/com/af9/core/startup')
    const typesFile = path.join(dir, 'AF9RecipeTypes.java')
    if (fs.existsSync(typesFile)) {
        state.currentFile = path.relative(root, typesFile).replace(/\\/g, '/')
        const text = read(typesFile)
        const re = /^\s*(multi|fab|litho|type)\(\s*"([^"]+)"\s*,/gm
        let m
        while ((m = re.exec(text))) {
            const kind = m[1], id = m[2]
            let depth = 1, i = re.lastIndex
            for (; i < text.length && depth > 0; i++) { if (text[i] === '(') depth++; else if (text[i] === ')') depth-- }
            const rest = text.slice(re.lastIndex, i - 1).split(/,(?![^(]*\))/).map(x => x.trim())
            let io
            if (kind === 'litho') io = [Number(rest[0]), 2, Number(rest[1]), 0]
            else if (kind === 'type') io = rest.slice(2, 6).map(Number)
            else io = rest.slice(0, 4).map(Number)
            if (!io || io.length !== 4 || io.some(Number.isNaN)) { report('ERROR', 'S1', `recipe type ${id}: cannot read its slot counts`, state.currentFile); continue }
            if (state.recipeTypes.has(id)) report('ERROR', 'S2', `recipe type ${id} is registered twice (also in ${state.recipeTypes.get(id).file})`, state.currentFile)
            state.recipeTypes.set(id, { id, file: state.currentFile, io, flags: [], forms: new Set() })
        }
    }
    const machDir = path.join(dir, 'machines')
    if (!fs.existsSync(machDir)) return
    const javaToJs = text => text
        .replace(/\b[A-Za-z_]\w*::new\b/g, 'null')
        .replace(/\(\s*([\w\s,]*?)\s*\)\s*->/g, '($1) =>')
        .replace(/\b(\w+)\s*->/g, '$1 =>')
        .replace(/new\s+int\s*\[\s*\]\s*\{([^}]*)\}/g, '[$1]')
        .replace(/new\s+String\s*\[\s*\]\s*\{([^}]*)\}/g, '[$1]')
        .replace(/\bString\.valueOf\(/g, 'String(')
        .replace(/\(\s*(?:String|int|long|float|double)\s*\)\s*(?=[\w("-])/g, '')
        .replace(/\b(\d+)L\b/g, '$1')
        .replace(/\b(\d+(?:\.\d+)?)[fF]\b/g, '$1')
    const builtin = new Set(['String', 'Number', 'Math', 'Array', 'Object', 'JSON', 'Boolean', 'undefined', 'NaN', 'Infinity', 'Symbol', 'parseInt', 'parseFloat'])
    for (const f of walkDir(machDir).filter(f => f.endsWith('.java')).sort()) {
        const src = read(f)
        const file = path.relative(root, f).replace(/\\/g, '/')
        state.currentFile = file
        const head = /AF9Machines\.(multiblock|tiered)\(/g
        let m
        // private static helpers whose body is one `return expr;` (a pattern, a predicate chain): defined for the scripts' scope
        const helpers = {}
        const hre = /(?:private |public )?static\s+[\w<>\[\],.? ]+?\s+(\w+)\(([^)]*)\)\s*\{/g
        let hm
        while ((hm = hre.exec(src))) {
            let d = 1, k = hre.lastIndex, inS = false
            for (; k < src.length && d > 0; k++) {
                const c = src[k]
                if (inS) { if (c === '\\') k++; else if (c === '"') inS = false } else if (c === '"') inS = true
                else if (c === '{') d++; else if (c === '}') d--
            }
            const body = src.slice(hre.lastIndex, k - 1).trim()
            // a body that is valid JavaScript once Java's `->` and casts are converted (var locals, calls, one return)
            const params = hm[2].split(',').map(x => x.trim().split(/\s+/).pop()).filter(Boolean)
            const jsBody = javaToJs(body)
            try { new Function(...params, jsBody) } catch (e) { continue }
            helpers[hm[1]] = { params, body: jsBody }
        }
        // file-level `static final T[][] NAME = { ... };` data (read as JS arrays) and `static final int/String NAME = x;`
        const consts = {}
        const cre = /static final [\w\[\]<>]+\s+(\w+)\s*=\s*(?:new\s+[\w\[\]]+\s*)?(\{|[^;{]+;)/g
        let cm
        while ((cm = cre.exec(src))) {
            let text
            if (cm[2] === '{') {
                let d = 1, k = cre.lastIndex
                for (; k < src.length && d > 0; k++) { if (src[k] === '{') d++; else if (src[k] === '}') d-- }
                text = '[' + src.slice(cre.lastIndex, k - 1).replace(/\{/g, '[').replace(/\}/g, ']') + ']'
                cre.lastIndex = k
            } else text = cm[2].replace(/;$/, '')
            try { consts[cm[1]] = new Function('GTValues', 'return ' + javaToJs(text).replace(/\(\s*(?:String|int)\s*\)\s*/g, ''))(GTValues) } catch (e) { /* not plain data */ }
        }
        while ((m = head.exec(src))) {
            let depth = 1, i = head.lastIndex, inStr = false, inChar = false
            for (; i < src.length && depth > 0; i++) {
                const ch = src[i]
                if (inStr) { if (ch === '\\') i++; else if (ch === '"') inStr = false; continue }
                if (inChar) { if (ch === '\\') i++; else if (ch === "'") inChar = false; continue }
                if (src.startsWith('//', i)) { while (i < src.length && src[i] !== '\n') i++; continue }
                if (src.startsWith('/*', i)) { i = src.indexOf('*/', i) + 1; continue }
                if (ch === '"') inStr = true
                else if (ch === "'") inChar = true
                else if (ch === '(') depth++
                else if (ch === ')') depth--
            }
            const argText = javaToJs(src.slice(head.lastIndex, i - 1))
            const kind = m[1]
            // a call inside a helper that several machines share: `// lint-loop: kind=a|b|c; name=A|B|C` in the comment before
            // the helper makes the linter read the call once for each value (variables of that name)
            const loopMatch = src.slice(Math.max(0, m.index - 900), m.index).match(/lint-loop:\s*([^\n]*)(?![\s\S]*lint-loop:)/)
            const loops = []
            if (loopMatch) {
                const vars = loopMatch[1].split(';').map(x => x.trim()).filter(Boolean).map(x => { const [k, v] = x.split('='); return [k.trim(), v.split('|').map(y => y.trim())] })
                const n = Math.max(...vars.map(([, v]) => v.length))
                for (let k = 0; k < n; k++) loops.push(Object.fromEntries(vars.map(([name, v]) => [name, v[k]])))
            } else loops.push({})
            head.lastIndex = i
            const make = (id, form) => creator('gtceu', 'gtceu:machine', file).create(id, form)
            for (const loopVars of loops) {
            const extra = {
                ...consts,
                ...Object.fromEntries(Object.entries(helpers).map(([name, h]) => [name, (...args) => { const sc = new Proxy({ ...Object.fromEntries(h.params.map((p, i) => [p, args[i]])) }, { has: (t, key) => typeof key === 'string' && (key in t || key in extra || !(key in ctx) && !builtin.has(key)), get: (t, key) => key === Symbol.unscopables ? undefined : (key in t ? t[key] : key in extra ? extra[key] : key in ctx ? ctx[key] : named(String(key))) }); ctx.__hscope = sc; return vm.runInContext('(function () { with (__hscope) { ' + h.body + ' } })()', vmctx) }])),
                ...loopVars,
                AF9Machines: {
                    type: x => x, blocks: (...ids) => Predicates.blocks(...ids), block: id => id, blockSupplier: id => () => id,
                    lines: (key, n) => Array.from({ length: n }, (_, k) => ctx.Component.translatable(`${key}${k}`)), rl: x => x,
                    aisles: (pattern, shape) => { if (!Array.isArray(shape)) return pattern.opaque(); shape.forEach(a => { pattern = pattern.aisle(...a) }); return pattern },
                    mirroredAisles: (pattern, a, b, c, d) => { a.forEach((_, r) => { pattern = pattern.aisle(a[r], b[r], c[r], d[r], c[r], b[r], a[r]) }); return pattern },
                    linesWith: (key, n, arg) => Array.from({ length: n }, (_, k) => ctx.Component.translatable(`${key}${k}`, `${arg}`))
                },
                Component: ctx.Component, GTRecipeTypes: ctx.GTRecipeTypes, Predicates, FactoryBlockPattern, GTValues,
                __multiblock: (id, ctor, cfg) => { const p = make(id, 'multiblock'); cfg(p); return p },
                __tiered: (id, tiers, ...rest) => { const def = rest[rest.length - 1], ctor = rest[rest.length - 2]; const p = make(id, 'custom'); p.tiers(...tiers); p.machine(ctor); p.definition(def); return p }
            }
            const scope = new Proxy(extra, {
                has: (t, k) => typeof k === 'string' && (k in t || (!(k in ctx) && !builtin.has(k))),
                get: (t, k) => k === Symbol.unscopables ? undefined : (k in t ? t[k] : (k in ctx ? ctx[k] : named(String(k))))
            })
            ctx.__scope = scope
            try {
                vm.runInContext(`(function () { with (__scope) { return __${kind}(${argText}) } })()`, vmctx, { filename: file })
            } catch (e) {
                report('ERROR', 'S1', `machine call near offset ${m.index}: ${String(e.message).split('\n')[0]}`, file)
            }
            }
        }
    }
}
javaStartup()

scriptsOf('server_scripts').forEach(run)
state.handlers.forEach(([file, fn], i) => {
    state.currentFile = file
    try { fn(event) } catch (e) { report('ERROR', 'S1', `recipe handler: ${e.message.split('\n')[0]}`, file) }
})

// ---- recipes written in Java ------------------------------------------------------------------------------------------
// The scripts' recipes moved to af9-core (recipes/Dsl: `Dsl.gt(out, "type", "id").itemInputs(...)...save();`): the same
// recorder reads them from the Java source, so every recipe rule below still applies to them. Nothing of Java runs.
function javaRecipes() {
    const dir = path.join(root, 'af9-core/src/main/java/com/af9/core/recipes')
    const files = walkDir(dir).filter(f => f.endsWith('.java') && !f.endsWith('Dsl.java') && !f.endsWith('GenAll.java'))
    const head = /Dsl\.gt\(\s*out\s*,\s*"([^"]+)"\s*,\s*"([^"]+)"\s*\)/g
    for (const f of files) {
        const src = read(f)
        state.currentFile = path.relative(root, f).replace(/\\/g, '/')
        let m
        while ((m = head.exec(src))) {
            const end = src.indexOf('.save();', head.lastIndex)
            if (end < 0) { report('ERROR', 'S1', `Dsl recipe ${m[2]} has no save()`, state.currentFile); continue }
            const chain = src.slice(head.lastIndex, end)
            const rb = recipeBuilder(m[1], m[2].replace(/^af9:/, 'af9:'))
            const rec = state.recipes[state.recipes.length - 1]
            const call = /\.(\w+)\(/g
            let c
            while ((c = call.exec(chain))) {
                let depth = 1, i = call.lastIndex, inStr = false
                for (; i < chain.length && depth > 0; i++) {
                    const ch = chain[i]
                    if (inStr) { if (ch === '\\') i++; else if (ch === '"') inStr = false; continue }
                    if (ch === '"') inStr = true
                    else if (ch === '(') depth++
                    else if (ch === ')') depth--
                }
                const argText = chain.slice(call.lastIndex, i - 1)
                call.lastIndex = i
                let args
                const cellFluids = []
                try {
                    args = new Function('Dsl', 'scope', `with (scope) { return [${argText.replace(/(\d)L\b/g, '$1')}] }`)({ fluid: (fluid, amount) => ({ fluid, amount }), fluidTag: (tag, amount) => ({ fluid: '#' + tag, amount }), cell: f => { cellFluids.push(f); return 'gtceu:universal_fluid_cell' } }, new Proxy({}, { has: (t, k) => k !== 'Dsl' && typeof k === 'string', get: (t, k) => String(k) }))
                } catch (e) { report('ERROR', 'S1', `Dsl recipe ${m[2]}: cannot read ${c[1]}(${argText})`, state.currentFile); continue }
                const name = c[1] === 'oxygenated' ? 'addCondition' : c[1]
                if (name === 'addCondition') args = [{ oxygenated: args }]
                // a cell an output holds (Dsl.cell("gtceu:rhenium_127")) carries that fluid: R10 counts it as made
                if (name === 'itemOutputs' && cellFluids.length) (rec.cellOut || (rec.cellOut = [])).push(...cellFluids.map(f => parseId(String(f))).filter(Boolean))
                try { rb[name](...args) } catch (e) { report('ERROR', 'S1', `Dsl recipe ${m[2]}: ${e.message}`, state.currentFile) }
            }
            head.lastIndex = end
        }
    }
}
// JSON recipes (crafting table, smelting, other mods): Dsl.json(out, "id", "<json>")
function javaJsonRecipes() {
    const dir = path.join(root, 'af9-core/src/main/java/com/af9/core/recipes')
    for (const f of walkDir(dir).filter(f => f.endsWith('.java') && !f.endsWith('Dsl.java'))) {
        const src = read(f)
        state.currentFile = path.relative(root, f).replace(/\\/g, '/')
        const re = /Dsl\.json\(\s*out\s*,\s*"([^"]+)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)/g
        let m
        while ((m = re.exec(src))) {
            let json
            try { json = JSON.parse(JSON.parse('"' + m[2] + '"')) } catch (e) { report('ERROR', 'S1', `Dsl.json ${m[1]}: bad JSON`, state.currentFile); continue }
            const ingr = x => x && (x.item || (x.tag ? '#' + x.tag : null))
            if (json.type === 'minecraft:crafting_shaped') crafting('crafting_shaped', json.result.item, Object.values(json.key).map(ingr)).id(m[1])
            else if (json.type === 'minecraft:crafting_shapeless') crafting('crafting_shapeless', json.result.item, json.ingredients.map(ingr)).id(m[1])
            else customRecipe(json).id(m[1])
        }
    }
}
javaJsonRecipes()
javaRecipes()

// ---- what exists ---------------------------------------------------------------------------------------------------
const baseOf = id => {
    // strip tier and shape words from a gtceu id to find its material
    let n = id
    for (const t of TIER_PREFIX) if (n.startsWith(t + '_')) { n = n.slice(t.length + 1); break }
    return n
}
const SHAPES = ['dust', 'small_dust', 'tiny_dust', 'ingot', 'hot_ingot', 'plate', 'rod', 'long_rod', 'foil', 'gear',
    'small_gear', 'nugget', 'block', 'bolt', 'screw', 'ring', 'frame', 'gem', 'lens', 'rotor', 'spring', 'wire',
    'single_wire', 'double_wire', 'quadruple_wire', 'octal_wire', 'hex_wire', 'single_cable', 'double_cable', 'quadruple_cable', 'octal_cable', 'hex_cable', 'crushed', 'pure_dust', 'impure_dust',
    'crushed_purified', 'crushed_centrifuged', 'raw', 'dense_plate', 'round', 'buzz_saw_blade', 'turbine_blade',
    'drill_head', 'bucket', 'wire_spool']
function materialOfItem(name) {
    // <mat>_<shape>, <prefix>_<mat>_<shape>, small_/tiny_ prefixes, fine_<mat>_wire
    let n = name
    for (const p of ['small_', 'tiny_', 'fine_', 'long_', 'dense_', 'ultradense_', 'double_', 'hot_', 'raw_',
        'crushed_', 'purified_', 'impure_', 'pure_',
        'refined_', 'flawed_', 'flawless_', 'exquisite_', 'chipped_']) {
        if (n.startsWith(p)) { n = n.slice(p.length); break }
    }
    for (const s of [...SHAPES].sort((a, b) => b.length - a.length)) if (n.endsWith('_' + s)) return n.slice(0, -s.length - 1)
    return n
}
const MATERIALS_FILE = 'af9-core/src/main/java/com/af9/core/registry/AF9Materials.java'
af9.material.forEach(id => { if (!state.materials.has(id)) state.materials.set(id, { id, file: MATERIALS_FILE }) })
const af9Materials = new Set(state.materials.keys())
// the materials AF9 Core gives a plasma (`.plasma()` in AF9Materials): their fluid is <material>_plasma
const af9Plasma = new Set()
try {
    fs.readFileSync(MATERIALS_FILE, 'utf8').split('add(material("').slice(1).forEach(chunk => {
        const id = chunk.slice(0, chunk.indexOf('"'))
        const body = chunk.split(/\n\s*add\(/)[0]
        if (body.includes('.plasma(')) af9Plasma.add(id)
    })
    // and the elements of GT it gives one (`fusionPlasmas()`: GTMaterials.Sulfur, GTMaterials.Plutonium241 ...)
    const fusion = fs.readFileSync(MATERIALS_FILE, 'utf8').split('private static void fusionPlasmas()')[1]
    if (fusion) {
        const names = fusion.split('\n    }')[0].match(/GTMaterials\.(\w+)/g) || []
        names.forEach(n => af9Plasma.add(n.slice('GTMaterials.'.length).replace(/([a-z])(\d)/g, '$1_$2')
            .replace(/([a-z\d])([A-Z])/g, '$1_$2').toLowerCase()))
    }
} catch (e) { /* no sources: nothing known */ }
// the eight elements GT itself gives a plasma (GTMaterials: helium ... americium)
;['helium', 'nitrogen', 'oxygen', 'argon', 'iron', 'tin', 'nickel', 'americium'].forEach(e => af9Plasma.add(e))
function gtceuKnown(id) {
    const name = id.replace(/^gtceu:/, '')
    if (gtNames.has(name) || gtNames.has(baseOf(name)) || gtPatterns.some(r => r.test(name)) || packIds.has(name) || packIds.has(baseOf(name))) return true
    if (gtMaterials.has(name) || af9Materials.has(name)) return true
    const plasma = name.match(/^(\w+)_plasma$/)
    if (plasma && af9Plasma.has(plasma[1])) return true
    const mat = materialOfItem(name)
    if (gtMaterials.has(mat) || af9Materials.has(mat) || gtMaterials.has(baseOf(mat)) || af9Materials.has(baseOf(mat))) return true
    // machines AF9 registers (tiered: <tier>_<id>)
    for (const m of state.machines) {
        if (m.id === name || m.id === baseOf(name)) return true
    }
    return false
}
const kubejsItem = p => state.items.has(p)

// ---- R1 duplicates, R2 slots, R4 types ----------------------------------------------------------------------------
const seen = new Map()
state.recipes.forEach(r => {
    const k = `${r.type}/${r.id}`
    if (seen.has(k)) report('ERROR', 'R1', `duplicate recipe id ${k} (also in ${seen.get(k)})`, r.file)
    else seen.set(k, r.file)
})
const slots = {
    fab_synthesis: [3, 2, 4, 3], fab_blending: [3, 2, 4, 3], fab_wet_processing: [3, 2, 4, 3],
    fab_distillation: [1, 1, 2, 6], fab_cryogenic_rectification: [1, 1, 2, 6], fab_fractionation: [2, 1, 3, 2],
    fab_purification: [2, 1, 3, 2], fab_electrolysis: [2, 2, 3, 4], fab_electrofluorination: [2, 2, 3, 4],
    fab_calcination: [3, 2, 2, 2], fab_cvd: [3, 2, 2, 2], fab_crystal_growth: [3, 2, 2, 2],
    circuit_assembler: [6, 1, 1, 0], cutter: [1, 2, 1, 0], laser_engraver: [2, 1, 0, 0], macerator: [1, 4, 0, 0]
}
gtSlots.forEach((v, id) => { slots[id] = v })   // GT's own types: the recipes AF9 adds to them have to fit too
state.recipeTypes.forEach((info, id) => { if (info.io) slots[id] = info.io.map(Number) })
state.recipes.forEach(r => {
    const s = slots[r.type]
    if (!s) return
    if (r.itemIn.length > s[0] || r.itemOut.length > s[1] || r.fluidIn.length > s[2] || r.fluidOut.length > s[3]) {
        report('ERROR', 'R2', `${r.type} ${r.id}: items ${r.itemIn.length}/${s[0]} -> ${r.itemOut.length}/${s[1]}, ` +
            `fluids ${r.fluidIn.length}/${s[2]} -> ${r.fluidOut.length}/${s[3]}`, r.file)
    }
})
const af9Types = new Set(state.recipeTypes.keys())
const missingTypes = new Set()
state.recipes.forEach(r => {
    if (!r.type.startsWith('crafting_') && !af9Types.has(r.type) && !gtTypes.has(r.type) && !packIds.has(r.type) && !missingTypes.has(r.type)) {
        missingTypes.add(r.type)
        report('WARN', 'R4', `recipe type ${r.type} is neither AF9's nor in GT's list (${r.id})`, r.file)
    }
})

// ---- R8 numbers of a recipe -----------------------------------------------------------------------------------------------
//   R8  a GT recipe without .duration() or .EUt() (it would run for free or for the default 100 ticks), a duration or EUt that is
//       not a positive integer, an EUt above MAX, an amount of a fluid that is not a positive integer, a chance outside 1..10000,
//       a circuit outside 0..32, an item count of 0
const num = a => a && a.length ? Number(a[0]) : NaN
state.recipes.forEach(r => {
    // numbers are a GT/AF9 thing: plain-JSON recipes of other mods' types (the orb's) carry energy, not duration/EUt
    if (r.type.startsWith('crafting_') || (!af9Types.has(r.type) && !gtTypes.has(r.type))) return
    const where = `${r.file}: ${r.type}/${r.id}`
    const noEU = r.calls.EUt === undefined && r.calls.CWUt === undefined && r.calls.inputEU === undefined && r.calls.duration !== undefined
    if (r.calls.duration === undefined) report('WARN', 'R8', `has no duration()`, where)
    else {
        const d = num(r.calls.duration)
        if (!Number.isInteger(d) || d < 1) report('ERROR', 'R8', `duration ${d} is not a positive integer`, where)
    }
    if (r.calls.EUt !== undefined) {
        const e = num(r.calls.EUt)
        if (!Number.isFinite(e) || e === 0 || Math.abs(e) > 2147483647) report('ERROR', 'R8', `EUt ${e} is zero, not a number or above the maximum`, where)
        else if (!Number.isInteger(e)) report('ERROR', 'R8', `EUt ${e} is not an integer`, where)
    } else if (r.calls.CWUt === undefined && r.calls.duration !== undefined && !/^(dummy|research|scanner)/.test(r.type)) {
        report('WARN', 'R8', 'has no EUt() (the recipe is free to run)', where)
    }
    r.fluidAmounts.forEach(([f, a]) => {
        if (typeof a !== 'number' || !Number.isInteger(a) || a < 1) report('ERROR', 'R8', `fluid ${f}: the amount ${a} is not a positive integer`, where)
    })
    r.chances.forEach(c => {
        if (typeof c !== 'number' || !Number.isInteger(c) || c < 1 || c > 10000) report('ERROR', 'R8', `a chance of ${c} (1..10000 is 0.01 % .. 100 %)`, where)
    })
    if (r.calls.circuit) { const c = num(r.calls.circuit); if (!Number.isInteger(c) || c < 0 || c > 32) report('ERROR', 'R8', `circuit ${c} is outside 0..32`, where) }
    const all = [].concat(r.itemOut, r.itemIn)
})
state.recipes.forEach(r => {
    // an item count of 0 or less in a string ('0x ns:id')
    ;[...r.itemIn, ...r.itemOut].forEach(i => { if (typeof i === 'string' && /^0x\s/.test(i)) report('ERROR', 'R8', `item count 0 in ${i}`, `${r.file}: ${r.type}/${r.id}`) })
})

// ---- R9 AF9's fab rules --------------------------------------------------------------------------------------------------------
//   R9  a recipe of a fab_* type at HV or above (EUt >= 512) that has neither a cleanroom() condition nor a blastFurnaceTemp()
//       (the thermal modes): the cleanroom is what keeps the wafer from contaminating, thermal modes run in a furnace
state.recipes.forEach(r => {
    if (!/^fab_/.test(r.type)) return
    const e = num(r.calls.EUt)
    if (e >= 512 && r.calls.cleanroom === undefined && r.calls.blastFurnaceTemp === undefined && r.calls.addCondition === undefined) {
        report('WARN', 'R9', `${r.type}/${r.id}: EUt ${e} (HV or above) with neither cleanroom() nor blastFurnaceTemp()`, r.file)
    }
})

// ---- R13 thermal recipes -----------------------------------------------------------------------------------------------------
//   R13 a recipe of a furnace type (electric_blast_furnace, boule_melting, fab_calcination, fab_cvd, fab_crystal_growth) without
//       blastFurnaceTemp(): GT's furnace conditions and AF9's thermal fab modes need the temperature
const THERMAL = new Set(['electric_blast_furnace', 'boule_melting', 'fab_calcination', 'fab_cvd', 'fab_crystal_growth'])
state.recipes.forEach(r => {
    if (THERMAL.has(r.type) && r.calls.blastFurnaceTemp === undefined) {
        report('ERROR', 'R13', `${r.type}/${r.id} has no blastFurnaceTemp()`, r.file)
    }
})

// ---- R7 recipe conflicts: within a recipe type, a recipe of AF9 whose inputs are all among another's (circuits count) ----
// GT picks the first recipe the machine's contents satisfy; if A's inputs are a subset of B's, a machine holding B's
// inputs can run A instead (when B holds at least as much of every input of A).
// AF9's own types, and in any GT type the recipes AF9 adds (`af9:` ids) among themselves: two reticles written with the same blank and
// lens would be one such conflict
const fabLike = id => id.startsWith('fab_') || id.startsWith('lithography_') || af9Types.has(id)
const byType = new Map()
state.recipes.forEach(r => {
    if (r.type.startsWith('crafting_')) return
    if (fabLike(r.type) || String(r.id).startsWith('af9:')) {
        if (!byType.has(r.type)) byType.set(r.type, [])
        byType.get(r.type).push(r)
    }
})
byType.forEach((list, type) => {
    const sets = list.map(r => new Set(r.itemIn.concat(r.fluidIn).filter(Boolean)))
    // amounts per input: items from the recipe's quantities, fluids from its amounts (the larger one when a fluid repeats)
    const qtys = list.map(r => {
        const m = new Map(r.itemQty)
        r.fluidAmounts.forEach(([f, a]) => m.set(f, Math.max(m.get(f) || 0, Number(a) || 0)))
        return m
    })
    for (let i = 0; i < list.length; i++) {
        if (sets[i].size === 0) continue
        for (let j = 0; j < list.length; j++) {
            if (i === j || sets[i].size > sets[j].size) continue
            let subset = true
            // all of A's inputs are B's, and B holds at least as much of each: a machine loaded for B can run A
            for (const x of sets[i]) {
                if (!sets[j].has(x) || (qtys[j].get(x) || 1) < (qtys[i].get(x) || 1)) { subset = false; break }
            }
            if (!subset) continue
            // equal sets are reported once
            if (sets[i].size === sets[j].size && i > j) continue
            report('WARN', 'R7', `${type}: ${list[i].id} takes only inputs that ${list[j].id} also has${sets[i].size === sets[j].size ? ' (the same inputs)' : ''}: a machine holding both runs either`, list[i].file)
        }
    }
})

// ---- R3 unknown ids, R5 no producer ------------------------------------------------------------------------------
const checkId = (id, where, role) => {
    if (!id || id.startsWith('circuit:') || id.startsWith('#') || id.startsWith('minecraft:')) return
    const [ns, name] = id.split(':')
    if (packIds.has(id)) return
    if (ns === 'kubejs') { if (!kubejsItem(name)) report('ERROR', 'R3', `${role} ${id} is not registered (AF9's own items are af9:)`, where) }
    else if (ns === 'af9') {
        const kind = role.startsWith('fluid') ? 'fluid' : 'item'
        if (!af9[kind].has(name)) report('ERROR', 'R3', `${role} ${id}: AF9 Core registers no such ${kind} (tools/lint/data/af9-registry.txt)`, where)
    }
    else if (ns === 'gtceu') {
        if (gtDevOnly.has(name)) report('ERROR', 'R3', `${role} ${id}: the pack's game has no such item (GT registers it only with its high-tier content, which is off; tools/lint/data/gt-dev-only.txt)`, where)
        else if (!gtceuKnown(id)) report('WARN', 'R3', `${role} ${id}: not an AF9 material nor a name in GT's lists`, where)
    }
}
const reported = new Set()
state.recipes.forEach(r => {
    const tag = (id, role) => { const k = `${role}|${id}|${r.id}`; if (!reported.has(k)) { reported.add(k); checkId(id, `${r.file}: ${r.type}/${r.id}`, role) } }
    r.itemIn.forEach(i => tag(i, 'input')); r.fluidIn.forEach(i => tag(i, 'fluid input'))
    r.itemOut.forEach(i => tag(i, 'output')); r.fluidOut.forEach(i => tag(i, 'fluid output'))
})
const produced = new Set(), consumed = new Set()
const matOfId = id => {
    const name = id.split(':')[1]
    return af9Materials.has(name) ? name : af9Materials.has(materialOfItem(name)) ? materialOfItem(name) : null
}
state.recipes.forEach(r => {
    r.itemOut.concat(r.fluidOut).forEach(i => { if (i) { produced.add(i); const m = matOfId(i); if (m) produced.add('mat:' + m) } })
    r.itemIn.concat(r.fluidIn).forEach(i => { if (i) { consumed.add(i); const m = matOfId(i); if (m) consumed.add('mat:' + m) } })
})
// creative / loot / worldgen sources of AF9 things are declared here, one place: ids that need no recipe to make them
const noRecipeNeeded = { has: id => isSource(id) }
state.recipes.forEach(r => {
    r.itemIn.concat(r.fluidIn).forEach(i => {
        if (!i || i.startsWith('#') || i.startsWith('circuit:')) return
        const [ns, name] = i.split(':')
        if (noRecipeNeeded.has(i)) return
        const mat = matOfId(i)
        const mine = (ns === 'af9' && af9Items.has(name)) || mat
        if (mine && !produced.has(i) && !(mat && produced.has('mat:' + mat))) {
            const k = `R5|${i}`
            if (!reported.has(k)) { reported.add(k); report('WARN', 'R5', `${i} is taken by ${r.type}/${r.id} but no recipe makes it (a source? add it to tools/lint/data/sources.txt)`, r.file) }
        }
    })
})
// R6: AF9 content nobody makes or uses
af9Items.forEach(id => {
    const i = `af9:${id}`
    if (!produced.has(i) && !consumed.has(i) && !noRecipeNeeded.has(i)) report('INFO', 'R6', `${i} is registered but no recipe makes or takes it`, 'af9-core')
})
state.materials.forEach((info, id) => {
    if (!produced.has('mat:' + id) && !consumed.has('mat:' + id) && !noRecipeNeeded.has(`gtceu:${id}`)) {
        report('INFO', 'R6', `material ${id} is registered but no recipe makes or takes it`, info.file)
    }
})

// ---- R10 reachability: can every AF9 item and material be made from what the pack gives? -------------------------------------
//   R10 an AF9 item or material that a recipe makes only from ingredients that themselves cannot be made (a cycle, a missing step).
//       Anything that is not AF9's (GT, other mods, tags) counts as available.
{
    const node = id => {
        if (!id || id.startsWith('#') || id.startsWith('circuit:')) return null
        const m = matOfId(id)
        if (m) return 'mat:' + m
        const [ns, name] = id.split(':')
        return ns === 'af9' && af9Items.has(name) ? id : null
    }
    const nodes = new Set()
    const outs = r => [...r.itemOut, ...r.fluidOut, ...(r.cellOut || [])]
    state.recipes.forEach(r => [...r.itemIn, ...r.fluidIn, ...outs(r)].forEach(i => { const n = node(i); if (n) nodes.add(n) }))
    const have = new Set([...nodes].filter(n => noRecipeNeeded.has(n.startsWith('mat:') ? `gtceu:${n.slice(4)}` : n)))
    // any item of a source pattern counts (contaminated_*), and a material that a source covers by one of its forms
    nodes.forEach(n => { if (!n.startsWith('mat:') && isSource(n)) have.add(n) })
    // a material one of whose forms (zircon_dust) is a source (an ore, loot) is made by the world
    state.recipes.forEach(r => [...r.itemIn, ...r.fluidIn, ...r.itemOut, ...r.fluidOut].forEach(i => {
        if (i && isSource(i)) { const n = node(i); if (n) have.add(n) }
    }))
    let grew = true
    while (grew) {
        grew = false
        state.recipes.forEach(r => {
            const need = [...r.itemIn, ...r.fluidIn].map(node).filter(Boolean)
            if (!need.every(n => have.has(n))) return
            outs(r).map(node).filter(Boolean).forEach(n => { if (!have.has(n)) { have.add(n); grew = true } })
        })
    }
    nodes.forEach(n => {
        if (have.has(n)) return
        // find a recipe that makes it, for the message
        const mk = state.recipes.find(r => outs(r).map(node).includes(n))
        const where = mk ? `${mk.file}: ${mk.type}/${mk.id}` : ''
        const missing = mk ? [...mk.itemIn, ...mk.fluidIn].map(node).filter(x => x && !have.has(x)) : []
        report('ERROR', 'R10', `${n} can never be made${mk ? ` (${mk.type}/${mk.id} needs ${[...new Set(missing)].join(', ')}, which cannot be made either)` : ' (no recipe makes it)'}`, where)
    })
}

// ---- M1 / M2 multiblocks ------------------------------------------------------------------------------------------
const isPred = p => p && typeof p === 'object' && p.__af9pred === true
const allPreds = p => isPred(p) ? [p].concat(p.ors.flatMap(allPreds)) : []
state.machines.forEach(m => {
    const where = `${m.file}: machine ${m.id}`
    if (m.types) m.types.forEach(t => {
        if (typeof t === 'string' && !af9Types.has(t) && !gtTypes.has(t) && !packIds.has(t) && t !== 'dummy_recipes') {
            report('ERROR', 'M2', `multiblock ${m.id}: recipe type ${t} does not exist`, where)
        }
    })
    if (!m.pattern) return
    let pat
    try { pat = m.pattern({ get: () => 'CONTROLLER', getRecipeTypes: () => [] }) } catch (e) { report('ERROR', 'M1', `${m.id}: the pattern function threw: ${e.message.split('\n')[0]}`, where); return }
    if (!pat || !pat.aisles) { report('ERROR', 'M1', `${m.id}: the pattern has no aisles`, where); return }
    // sizes (a pattern whose aisles a Java layout class generates is opaque here: its layout is checked when ported)
    if (!pat.opaque) {
    const rowCount = new Set(pat.aisles.map(a => a.length))
    if (rowCount.size > 1) report('ERROR', 'M1', `${m.id}: aisles of different height ${[...rowCount].join('/')}`, where)
    const widths = new Set(pat.aisles.flatMap(a => a.map(r => r.length)))
    if (widths.size > 1) report('ERROR', 'M1', `${m.id}: rows of different width ${[...widths].join('/')}`, where)
    // characters
    const used = new Set(pat.aisles.flatMap(a => a.flatMap(r => [...r])))
    used.delete(' ')
    used.forEach(ch => { if (!(ch in pat.where)) report('ERROR', 'M1', `${m.id}: character '${ch}' is used but has no where()`, where) })
    Object.keys(pat.where).forEach(ch => { if (ch !== ' ' && !used.has(ch)) report('WARN', 'M1', `${m.id}: where('${ch}') is never used`, where) })
    }
    // controller
    const ctrlChars = Object.keys(pat.where).filter(ch => isPred(pat.where[ch]) && pat.where[ch].kind === 'controller')
    if (ctrlChars.length !== 1) report('ERROR', 'M1', `${m.id}: ${ctrlChars.length} controller characters (needs exactly one)`, where)
    else {
        let count = pat.opaque ? 1 : 0
        if (!pat.opaque) pat.aisles.forEach((a, i) => a.forEach(r => { for (const ch of r) if (ch === ctrlChars[0]) count += pat.repeat[i] ? 2 : 1 }))
        if (count !== 1) report('ERROR', 'M1', `${m.id}: the controller '${ctrlChars[0]}' appears ${count} times`, where)
    }
    // limits: maximums only (the Void Miner MK1 keeps ATM9's own structure rules: auto abilities, exactly one maintenance hatch)
    if (m.id !== 'void_miner') Object.entries(pat.where).forEach(([ch, p]) => allPreds(p).forEach(q => {
        if (q.min != null) report('ERROR', 'M1', `${m.id}: '${ch}' has a minimum (${q.kind} ${q.arg}); AF9 parts have maximums only`, where)
        if (q.exact != null) report('ERROR', 'M1', `${m.id}: '${ch}' has an exact count (${q.kind} ${q.arg}); AF9 parts have maximums only`, where)
        if (q.kind === 'auto') report('ERROR', 'M1', `${m.id}: '${ch}' uses autoAbilities (it forces energy and maintenance hatches)`, where)
    }))
    // a part with several maximums that count the same hatch twice is a GT trap: flag two limited ability predicates on one char
    Object.entries(pat.where).forEach(([ch, p]) => {
        const limited = allPreds(p).filter(q => q.kind === 'ability' && q.max != null).map(q => q.arg)
        const dup = limited.filter((a, i) => limited.indexOf(a) !== i)
        if (dup.length) report('ERROR', 'M1', `${m.id}: '${ch}' limits the same ability twice (${dup.join(', ')})`, where)
    })
})

// ---- M3 blocks of a pattern, M4 recipe types nobody runs, R11 fluid hatches against recipes ---------------------------------------
//   M3  a `Predicates.blocks('ns:id')` of a pattern that names a block nobody defines (the structure could never form)
//   M4  an AF9 recipe type that no machine runs (its recipes can never run)
//   R11 a recipe with more different fluid inputs / outputs than the machine has hatches for (at most, counting one tank a hatch)
const blockKnown = id => {
    const [ns, name] = id.split(':')
    if (!name || id.startsWith('#') || packIds.has(id)) return true
    if (ns === 'kubejs') return kubejsItem(name)
    if (ns === 'af9') return af9.block.has(name)
    if (ns === 'gtceu') return gtceuKnown(id)
    return true
}
const machineTypes = new Set()
state.machines.forEach(m => (m.types || []).forEach(t => machineTypes.add(String(t))))
// tiered single-block machines run their recipe type through `recipeType(s)` of the builder; GT's recipe types are run by GT's machines
const javaSource = walkDir(path.join(root, 'af9-core/src/main/java')).filter(f => f.endsWith('.java')).map(read).join('\n')
state.recipeTypes.forEach((info, id) => {
    if (machineTypes.has(id) || foreign.has(info.file)) return
    // AF9 Core can attach a type to a GT machine in Java (BouleMelting: the EBF's second mode)
    if (javaSource.includes(`"${id}"`)) report('INFO', 'M4', `recipe type ${id} is run by a machine AF9 Core sets up in Java`, info.file)
    else report('ERROR', 'M4', `recipe type ${id} is run by no machine`, info.file)
})
// the fluid hatches a multiblock's pattern takes: [in, out]
const fluidHatches = m => {
    let pat
    try { pat = m.pattern({ get: () => 'CONTROLLER', getRecipeTypes: () => [] }) } catch (e) { return [0, 0] }
    if (!pat || !pat.where) return [0, 0]
    let fluidIn = 0, fluidOut = 0
    Object.entries(pat.where).forEach(([ch, p]) => allPreds(p).forEach(q => {
        if (q.kind === 'ability') {
            const max = q.max == null ? Infinity : q.max
            if (/(IMPORT_FLUIDS|COOLANT_INPUT)$/.test(q.arg)) fluidIn += max
            if (/EXPORT_FLUIDS$/.test(q.arg)) fluidOut += max
            if (/PrecisionPortPartMachine\.INPUT$/.test(q.arg)) fluidIn += 9 * max
        }
    }))
    return [fluidIn, fluidOut]
}
// a module runs on the hatches of the machine it stands in (its own pattern has none of them): the Distillation Tower Modules
// take the Distillation Facility's
const HATCH_HOST = { distillation_module: 'distillation_facility' }
// machines whose few output hatches are meant to be multi-tank hatches (the Distillation Facility takes 3 outputs in all, so a
// recipe with more fluids needs a Quadruple / Nonuple Output Hatch: a tank each): the fluid outputs count 9 tanks a hatch
const MULTI_TANK_OUT = new Set(['distillation_facility', 'distillation_module'])
state.machines.forEach(m => {
    if (!m.pattern) return
    let pat
    try { pat = m.pattern({ get: () => 'CONTROLLER', getRecipeTypes: () => [] }) } catch (e) { return }
    if (!pat || !pat.where) return
    const where = `${m.file}: machine ${m.id}`
    let fluidIn = 0, fluidOut = 0
    const host = HATCH_HOST[m.id] && state.machines.find(h => h.id === HATCH_HOST[m.id])
    if (host && host.pattern) [fluidIn, fluidOut] = fluidHatches(host)
    Object.entries(pat.where).forEach(([ch, p]) => allPreds(p).forEach(q => {
        if (q.kind === 'blocks') String(q.arg).split(',').filter(Boolean).forEach(id => {
            if (!blockKnown(id)) report('ERROR', 'M3', `${m.id}: '${ch}' names the block ${id}, which nobody defines`, where)
        })
        if (q.kind === 'ability') {
            const max = q.max == null ? Infinity : q.max
            if (/(IMPORT_FLUIDS|COOLANT_INPUT)$/.test(q.arg)) fluidIn += max   // AF9's coolant hatches are fluid inputs too
            if (/EXPORT_FLUIDS$/.test(q.arg)) fluidOut += max
            if (/PrecisionPortPartMachine\.INPUT$/.test(q.arg)) fluidIn += 9 * max   // AF9's Precision Fabricator Input Port: 9 tanks
        }
    }))
    if (MULTI_TANK_OUT.has(m.id)) fluidOut *= 9
    ;(m.types || []).forEach(t => {
        state.recipes.filter(r => r.type === String(t)).forEach(r => {
            const di = new Set(r.fluidIn.filter(Boolean)).size, dout = new Set(r.fluidOut.filter(Boolean)).size
            if (di > fluidIn) report('ERROR', 'R11', `${r.type}/${r.id}: ${di} fluid inputs, but ${m.id} takes at most ${fluidIn} fluid input hatches`, r.file)
            if (dout > fluidOut) report('ERROR', 'R11', `${r.type}/${r.id}: ${dout} fluid outputs, but ${m.id} takes at most ${fluidOut} fluid output hatches`, r.file)
        })
    })
})

// ---- R12 power: a recipe that no machine of its type has the voltage for ------------------------------------------------------
//   R12 an AF9 recipe whose EUt is above the highest tier of the single-block machines that run its type, when no multiblock runs it
//       (multiblocks take any energy hatch)
{
    const byType = new Map()
    state.machines.forEach(m => (m.types || []).forEach(t => {
        const e = byType.get(String(t)) || { multi: 0, tmax: -1 }
        if (m.pattern) e.multi++
        else if (m.tiers) e.tmax = Math.max(e.tmax, ...m.tiers.map(Number).filter(Number.isFinite))
        byType.set(String(t), e)
    }))
    state.recipes.forEach(r => {
        const e = byType.get(r.type)
        if (!e || e.multi > 0 || e.tmax < 0 || !af9Types.has(r.type)) return
        const eu = num(r.calls.EUt)
        if (Number.isFinite(eu) && eu > VOLT[e.tmax]) {
            report('ERROR', 'R12', `${r.type}/${r.id}: EUt ${eu} is above ${TIERS[e.tmax]} (${VOLT[e.tmax]}), the highest single-block machine of the type, and no multiblock runs it`, r.file)
        }
    })
}

// ---- L1 lang keys of tooltips -------------------------------------------------------------------------------------
const langKeys = new Set()
// (paths with forward slashes, so the filters hold on Windows too)
const langFiles = walkDir(root).filter(f => {
    const p = f.replace(/\\/g, '/')
    return /\/lang\/en_us\.json$/.test(p) && !p.includes('/node_modules/') && !p.includes('/build/')
})
langFiles.forEach(f => { try { Object.keys(JSON.parse(read(f))).forEach(k => langKeys.add(k)) } catch (e) { report('ERROR', 'L1', `${path.relative(root, f)} is not valid JSON: ${e.message}`, f) } })
// GT's own keys (gtceu.*, block.gtceu.*) are in GT's jar: with a checkout of GT's source (GT_SRC=dir or --gt dir) they are checked too
const gtSrc = process.env.GT_SRC || (args.includes('--gt') ? args[args.indexOf('--gt') + 1] : null)
const gtLangFile = gtSrc && path.join(gtSrc, 'src/generated/resources/assets/gtceu/lang/en_us.json')
const gtLang = gtLangFile && fs.existsSync(gtLangFile) ? new Set(Object.keys(JSON.parse(read(gtLangFile)))) : null
state.translatables.forEach(k => {
    if (langKeys.has(k) || (gtLang && gtLang.has(k))) return
    if (!gtLang && /^(gtceu|block\.gtceu|item\.gtceu)\./.test(k)) {
        report('INFO', 'L1', `translatable key ${k} is GT's? (set GT_SRC to a GT checkout to check it)`, 'scripts')
    } else report('ERROR', 'L1', `translatable key ${k} is in no en_us.json`, 'scripts')
})
state.machines.forEach(m => {
    // the name of a machine: block.gtceu.<id> (tiered machines: <tier>_<id>) comes from langValue in the script itself
})

// ---- the startup dump: machines and recipe types as data (diff it before and after a change) ---------------------------------------
if (dumpStartup) {
    const predText = p => isPred(p) ? { kind: p.kind, arg: isPred(p.arg) ? predText(p.arg) : p.arg, max: p.max, min: p.min, exact: p.exact, ors: p.ors.map(predText) } : String(p)
    state.recipeTypes.forEach((t, id) => console.log(JSON.stringify({ recipeType: id, io: t.io ? t.io.map(Number) : null })))
    state.machines.forEach(m => {
        let pat = null
        if (m.pattern) {
            try {
                const r = m.pattern({ get: () => 'CONTROLLER', getRecipeTypes: () => [] })
                pat = { aisles: r.aisles, repeat: r.repeat, where: Object.fromEntries(Object.entries(r.where).sort((a, b) => a[0] < b[0] ? -1 : 1).map(([k, v]) => [k, predText(v)])) }
            } catch (e) { pat = { error: e.message }; if (process.env.DUMP_DEBUG) console.error(m.id, e.stack.split('\n').slice(0, 4).join(' / ')) }
        }
        console.log(JSON.stringify({ machine: m.id, tiers: m.tiers ? m.tiers.map(String) : null, types: m.types ? m.types.map(String) : null,
            tooltips: m.tooltips.map(String), langValue: m.langValue ? String(m.langValue) : null, pattern: pat }))
    })
    process.exitCode = 0
    findings.length = 0
}

// ---- output --------------------------------------------------------------------------------------------------------
if (dump) {
    state.recipes.forEach(r => console.log(JSON.stringify({ type: r.type, id: r.id, file: r.file, itemIn: r.itemIn, itemOut: r.itemOut,
        fluidIn: r.fluidIn, fluidOut: r.fluidOut, EUt: r.calls.EUt || null, duration: r.calls.duration || null,
        fluidAmounts: r.fluidAmounts, chances: r.chances, chanceItems: r.chanceItems || [], calls: Object.keys(r.calls) })))
    process.exitCode = 0
    findings.length = 0   // nothing more to print
}
const order = { ERROR: 0, WARN: 1, INFO: 2 }
findings.sort((a, b) => order[a.level] - order[b.level] || a.code.localeCompare(b.code))
if (dump || dumpStartup) {
    // printed above
} else if (asJson) {
    const registry = {
        items: [...state.items].map(([id, i]) => ({ id, kind: i.kind, file: i.file, textures: i.textures || [], displayName: i.displayName ? String(i.displayName) : null })),
        materials: [...state.materials].map(([id, m]) => ({ id, file: m.file })),
        machines: state.machines.map(m => ({ id: m.id, tiers: m.tiers ? m.tiers.map(String) : null, file: m.file, tooltips: m.tooltips,
            langValue: m.langValue ? String(m.langValue) : null })),
        recipeTypes: [...state.recipeTypes].map(([id, t]) => ({ id, file: t.file, langValue: t.langValue ? String(t.langValue) : null }))
    }
    console.log(JSON.stringify({ registry, stats: { recipes: state.recipes.length, items: af9Items.size, materials: state.materials.size,
        machines: state.machines.length }, findings }, null, 1))
} else {
    console.log(`scripts: ${state.recipes.length} recipes, ${af9Items.size} AF9 items, ${state.materials.size} materials, ` +
        `${state.machines.length} machines`)
    const count = l => findings.filter(f => f.level === l).length
    console.log(`${count('ERROR')} errors, ${count('WARN')} warnings, ${count('INFO')} notes`)
    findings.forEach(f => console.log(`${f.level.padEnd(5)} ${f.code} ${f.msg}${f.where ? `  [${f.where}]` : ''}`))
}
// no process.exit: it would cut off a large JSON output on a pipe (64 KB)
process.exitCode = findings.some(f => f.level === 'ERROR') ? 1 : 0
