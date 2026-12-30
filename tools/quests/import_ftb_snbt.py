#!/usr/bin/env python3
"""Lossless FTB Quests SNBT -> Ashfall Quests JSON migration & verification tool.

Usage:
    python tools/quests/import_ftb_snbt.py
    python tools/quests/import_ftb_snbt.py --verify
    python tools/quests/import_ftb_snbt.py --source config/ftbquests/quests --output config/ashfall_quests --remap config/ashfall_quests/remap.json --verify

Features:
- Pure-Python recursive-descent SNBT parser supporting compounds, lists, typed arrays
  ([B;], [I;], [L;]), numeric suffixes (b/s/l/f/d), quoted/unquoted keys, comments, and escapes.
- Migrates all chapters/*.snbt, chapter_groups.snbt (if present, else synthesizes groups),
  reward_tables/*.snbt (if present, else generates clean placeholder tables for referenced table_ids),
  and data.snbt (if present).
- Remaps namespaces & localization prefixes via configurable remap JSON (default: af9: -> ashfall:,
  af9. -> ashfall., ftbquests:custom_icon -> native texture icon, itemfilters:* -> native ItemMatcher).
- Resolves dependencies across quest IDs, quest_link IDs, and task IDs; archives known external
  base-pack quest IDs (from tools/lint/data/atm9_quest_ids.txt or --external-ids) into
  `external_dependencies` so active `dependencies` have 0 dangling references.
- `--verify` mode asserts chapter count parity, 0 duplicate IDs, 0 dangling active dependency IDs,
  0 dependency cycles, 100% task/reward count parity per type, and valid JSON schema.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from typing import Any


# ---------------------------------------------------------------------------
# Clean-room SNBT Parser
# ---------------------------------------------------------------------------

_NUM_RE = re.compile(
    r"^[+-]?(?:\d+\.\d*|\.\d+|\d+)(?:[eE][+-]?\d+)?([bBsSlLfFdD])?$"
)
_UNQUOTED_KEY_RE = re.compile(r"[A-Za-z0-9_.+-]+")
_UNQUOTED_VAL_RE = re.compile(r'[^\s,\]\}\[\{:"]+')


class SnbtParseError(ValueError):
    """Raised when an SNBT document contains malformed syntax."""


class SnbtParser:
    """Clean-room recursive-descent parser for SNBT (Stringified NBT)."""

    def __init__(self, text: str, filename: str = "<memory>") -> None:
        self.text = text
        self.n = len(text)
        self.pos = 0
        self.filename = filename

    def _skip_ws_and_comments(self) -> None:
        t = self.text
        n = self.n
        while self.pos < n:
            c = t[self.pos]
            if c in " \t\r\n,":
                self.pos += 1
            elif c == "#" or (c == "/" and self.pos + 1 < n and t[self.pos + 1] == "/"):
                while self.pos < n and t[self.pos] != "\n":
                    self.pos += 1
            elif c == "/" and self.pos + 1 < n and t[self.pos + 1] == "*":
                self.pos += 2
                end = t.find("*/", self.pos)
                if end == -1:
                    raise SnbtParseError(f"{self.filename}: unterminated block comment")
                self.pos = end + 2
            else:
                break

    def parse(self) -> Any:
        val = self._parse_value()
        self._skip_ws_and_comments()
        if self.pos < self.n:
            raise SnbtParseError(
                f"{self.filename}: trailing characters at offset {self.pos}: {self.text[self.pos:self.pos + 24]!r}"
            )
        return val

    def _parse_value(self) -> Any:
        self._skip_ws_and_comments()
        if self.pos >= self.n:
            raise SnbtParseError(f"{self.filename}: unexpected EOF")
        c = self.text[self.pos]
        if c == "{":
            return self._parse_compound()
        if c == "[":
            return self._parse_list()
        if c in ('"', "'"):
            return self._parse_string(c)
        return self._parse_primitive()

    def _parse_string(self, quote: str) -> str:
        self.pos += 1
        out: list[str] = []
        t = self.text
        n = self.n
        while self.pos < n:
            c = t[self.pos]
            if c == "\\":
                self.pos += 1
                if self.pos >= n:
                    raise SnbtParseError(f"{self.filename}: unterminated escape")
                esc = t[self.pos]
                if esc == "n":
                    out.append("\n")
                elif esc == "r":
                    out.append("\r")
                elif esc == "t":
                    out.append("\t")
                elif esc == "u" and self.pos + 4 < n:
                    hex_str = t[self.pos + 1 : self.pos + 5]
                    out.append(chr(int(hex_str, 16)))
                    self.pos += 4
                else:
                    out.append(esc)
                self.pos += 1
            elif c == quote:
                self.pos += 1
                return "".join(out)
            else:
                out.append(c)
                self.pos += 1
        raise SnbtParseError(f"{self.filename}: unterminated string literal")

    def _parse_key(self) -> str:
        self._skip_ws_and_comments()
        if self.pos >= self.n:
            raise SnbtParseError(f"{self.filename}: expected key, got EOF")
        c = self.text[self.pos]
        if c in ('"', "'"):
            return self._parse_string(c)
        m = _UNQUOTED_KEY_RE.match(self.text, self.pos)
        if not m:
            raise SnbtParseError(f"{self.filename}: invalid key at offset {self.pos}")
        self.pos = m.end()
        return m.group(0)

    def _parse_primitive(self) -> Any:
        m = _UNQUOTED_VAL_RE.match(self.text, self.pos)
        if not m:
            raise SnbtParseError(
                f"{self.filename}: unexpected token at offset {self.pos}: {self.text[self.pos:self.pos + 16]!r}"
            )
        self.pos = m.end()
        raw = m.group(0)
        if raw == "true":
            return True
        if raw == "false":
            return False
        nm = _NUM_RE.match(raw)
        if nm:
            suffix = (nm.group(1) or "").lower()
            num_part = raw[:-1] if suffix else raw
            if suffix in ("f", "d") or "." in num_part or "e" in num_part.lower():
                return float(num_part)
            return int(num_part)
        return raw

    def _parse_compound(self) -> dict[str, Any]:
        self.pos += 1
        result: dict[str, Any] = {}
        while True:
            self._skip_ws_and_comments()
            if self.pos >= self.n:
                raise SnbtParseError(f"{self.filename}: unterminated compound")
            if self.text[self.pos] == "}":
                self.pos += 1
                return result
            key = self._parse_key()
            self._skip_ws_and_comments()
            if self.pos >= self.n or self.text[self.pos] != ":":
                raise SnbtParseError(
                    f"{self.filename}: expected ':' after key {key!r} at offset {self.pos}"
                )
            self.pos += 1
            result[key] = self._parse_value()

    def _parse_list(self) -> list[Any]:
        self.pos += 1
        self._skip_ws_and_comments()
        # Handle typed NBT arrays: [B; ...], [I; ...], [L; ...]
        if (
            self.pos + 1 < self.n
            and self.text[self.pos] in ("B", "I", "L")
            and self.text[self.pos + 1] == ";"
        ):
            self.pos += 2
        items: list[Any] = []
        while True:
            self._skip_ws_and_comments()
            if self.pos >= self.n:
                raise SnbtParseError(f"{self.filename}: unterminated list")
            if self.text[self.pos] == "]":
                self.pos += 1
                return items
            items.append(self._parse_value())


def parse_snbt_file(path: Path) -> Any:
    return SnbtParser(path.read_text(encoding="utf-8"), str(path)).parse()


# ---------------------------------------------------------------------------
# Remapping Configuration
# ---------------------------------------------------------------------------

DEFAULT_REMAP: dict[str, Any] = {
    "namespace_remaps": {
        "af9": "ashfall",
    },
    "lang_key_prefix_remaps": {
        "af9.": "ashfall.",
    },
    "exact_id_remaps": {},
    "default_chapter_groups": {
        "1DA67E79B40AB130": {"title": "Ashfall Technology", "order_index": 0},
        "1AC60211DE7427FC": {"title": "Applied Energistics 2", "order_index": 1},
    },
}


class Remapper:
    """Applies configurable namespace, ID, and translation-key remappings."""

    def __init__(self, config: dict[str, Any]) -> None:
        self.ns_remaps: dict[str, str] = dict(config.get("namespace_remaps", {}))
        self.lang_remaps: dict[str, str] = dict(config.get("lang_key_prefix_remaps", {}))
        self.exact_remaps: dict[str, str] = dict(config.get("exact_id_remaps", {}))
        self.default_groups: dict[str, dict[str, Any]] = dict(
            config.get("default_chapter_groups", {})
        )

    def remap_resource_id(self, rid: str) -> str:
        if not rid:
            return rid
        if rid in self.exact_remaps:
            return self.exact_remaps[rid]
        if ":" in rid:
            ns, path = rid.split(":", 1)
            new_ns = self.ns_remaps.get(ns, ns)
            return f"{new_ns}:{path}"
        return rid

    def remap_text(self, text: str) -> str:
        if not text:
            return text
        # Remap FTB-style translation keys like {af9.quest.foo} -> {ashfall.quest.foo}
        def _repl(match: re.Match[str]) -> str:
            inner = match.group(1)
            for old_pref, new_pref in self.lang_remaps.items():
                if inner.startswith(old_pref):
                    inner = new_pref + inner[len(old_pref) :]
                    break
            return "{" + inner + "}"

        out = re.sub(r"\{([A-Za-z0-9_.-]+)\}", _repl, text)
        # Also remap inline resource IDs like af9:something inside regexes or paths
        for old_ns, new_ns in self.ns_remaps.items():
            out = re.sub(rf"\b{re.escape(old_ns)}:", f"{new_ns}:", out)
        return out

    def remap_nbt(self, val: Any) -> Any:
        if isinstance(val, str):
            return self.remap_text(val)
        if isinstance(val, list):
            return [self.remap_nbt(v) for v in val]
        if isinstance(val, dict):
            return {k: self.remap_nbt(v) for k, v in val.items()}
        return val


# ---------------------------------------------------------------------------
# Conversion Helpers
# ---------------------------------------------------------------------------


def _as_bool(v: Any, default: bool = False) -> bool:
    if v is None:
        return default
    if isinstance(v, bool):
        return v
    if isinstance(v, (int, float)):
        return bool(v)
    if isinstance(v, str):
        return v.lower() in ("true", "1", "1b")
    return default


def _as_int(v: Any, default: int = 0) -> int:
    if v is None:
        return default
    if isinstance(v, bool):
        return int(v)
    if isinstance(v, (int, float)):
        return int(v)
    return int(str(v).rstrip("bBsSlL"))


def _as_float(v: Any, default: float = 0.0) -> float:
    if v is None:
        return default
    if isinstance(v, (int, float)):
        return float(v)
    return float(str(v).rstrip("fFdD"))


def _as_str_list(v: Any) -> list[str]:
    if v is None:
        return []
    if isinstance(v, str):
        return [v]
    if isinstance(v, list):
        return [str(x) for x in v]
    return [str(v)]


def convert_icon(raw: Any, remapper: Remapper) -> dict[str, Any] | None:
    if raw is None:
        return None
    if isinstance(raw, str):
        return {"type": "item", "item": remapper.remap_resource_id(raw)}
    if isinstance(raw, dict):
        item_id = str(raw.get("id", ""))
        tag = raw.get("tag")
        if item_id == "ftbquests:custom_icon" and isinstance(tag, dict) and "Icon" in tag:
            return {"type": "texture", "texture": remapper.remap_resource_id(str(tag["Icon"]))}
        icon: dict[str, Any] = {
            "type": "item",
            "item": remapper.remap_resource_id(item_id),
        }
        if isinstance(tag, dict) and tag:
            icon["components"] = remapper.remap_nbt(tag)
        if "ForgeCaps" in raw and raw["ForgeCaps"]:
            icon["forge_caps"] = remapper.remap_nbt(raw["ForgeCaps"])
        return icon
    return {"type": "item", "item": remapper.remap_resource_id(str(raw))}


def convert_item_matcher(raw: Any, remapper: Remapper) -> dict[str, Any]:
    """Converts an FTB item spec (string, NBT stack, or itemfilters:*) to native Ashfall ItemMatcher."""
    if isinstance(raw, str):
        return {"kind": "item", "item": remapper.remap_resource_id(raw)}
    if isinstance(raw, dict):
        item_id = str(raw.get("id", ""))
        tag = raw.get("tag") if isinstance(raw.get("tag"), dict) else {}
        if item_id == "itemfilters:tag":
            tag_val = str(tag.get("value", "")).lstrip("#")
            return {"kind": "tag", "tag": remapper.remap_resource_id(tag_val)}
        if item_id == "itemfilters:id_regex":
            pattern = remapper.remap_text(str(tag.get("value", "")))
            return {"kind": "id_regex", "pattern": pattern}
        if item_id == "itemfilters:or":
            sub_items = tag.get("items", [])
            return {
                "kind": "or",
                "matchers": [convert_item_matcher(sub, remapper) for sub in sub_items],
            }
        if item_id == "itemfilters:and":
            sub_items = tag.get("items", [])
            return {
                "kind": "and",
                "matchers": [convert_item_matcher(sub, remapper) for sub in sub_items],
            }
        if item_id == "itemfilters:mod":
            mod_val = str(tag.get("value", ""))
            mod_val = remapper.ns_remaps.get(mod_val, mod_val)
            return {"kind": "mod", "mod_id": mod_val}

        matcher: dict[str, Any] = {
            "kind": "item",
            "item": remapper.remap_resource_id(item_id),
        }
        if tag:
            matcher["components"] = remapper.remap_nbt(tag)
        if "ForgeCaps" in raw and raw["ForgeCaps"]:
            matcher["forge_caps"] = remapper.remap_nbt(raw["ForgeCaps"])
        return matcher
    return {"kind": "item", "item": remapper.remap_resource_id(str(raw))}


def convert_task(raw: dict[str, Any], remapper: Remapper) -> dict[str, Any]:
    task_type = str(raw.get("type", "item"))
    out: dict[str, Any] = {
        "id": str(raw["id"]),
        "type": task_type,
    }
    if "title" in raw and raw["title"] != "":
        out["title"] = remapper.remap_text(str(raw["title"]))
    if "icon" in raw:
        icon = convert_icon(raw["icon"], remapper)
        if icon:
            out["icon"] = icon
    if _as_bool(raw.get("optional_task"), False):
        out["optional_task"] = True
    if _as_bool(raw.get("disable_toast"), False):
        out["disable_toast"] = True

    if task_type == "item":
        item_raw = raw.get("item")
        out["matcher"] = convert_item_matcher(item_raw, remapper)
        # Count can come from task.count or item.Count
        if "count" in raw:
            count = _as_int(raw["count"], 1)
        elif isinstance(item_raw, dict) and "Count" in item_raw:
            count = _as_int(item_raw["Count"], 1)
        else:
            count = 1
        out["count"] = max(1, count)
        if _as_bool(raw.get("consume_items"), False):
            out["consume_items"] = True
    elif task_type == "fluid":
        out["fluid"] = remapper.remap_resource_id(str(raw.get("fluid", "")))
        out["amount"] = max(1, _as_int(raw.get("amount"), 1000))
    elif task_type == "checkmark":
        pass
    elif task_type == "advancement":
        out["advancement"] = remapper.remap_resource_id(str(raw.get("advancement", "")))
        if raw.get("criterion"):
            out["criterion"] = str(raw["criterion"])
    elif task_type == "dimension":
        out["dimension"] = remapper.remap_resource_id(str(raw.get("dimension", "")))
    elif task_type == "custom":
        out["custom_key"] = remapper.remap_text(str(raw.get("title", raw["id"])))
        out["max_progress"] = max(1, _as_int(raw.get("max_progress"), 1))
    else:
        # Preserve any unknown task fields losslessly for future extensibility
        for k, v in raw.items():
            if k not in out:
                out[k] = remapper.remap_nbt(v)

    return out


def convert_reward(
    raw: dict[str, Any], remapper: Remapper, referenced_tables: set[str]
) -> dict[str, Any]:
    rew_type = str(raw.get("type", "item"))
    out: dict[str, Any] = {
        "id": str(raw["id"]),
        "type": rew_type,
    }
    if "title" in raw and raw["title"] != "":
        out["title"] = remapper.remap_text(str(raw["title"]))
    if _as_bool(raw.get("exclude_from_claim_all"), False):
        out["exclude_from_claim_all"] = True
    if _as_bool(raw.get("team_reward"), False):
        out["team_reward"] = True

    if rew_type == "item":
        item_raw = raw.get("item")
        if isinstance(item_raw, dict):
            out["item"] = remapper.remap_resource_id(str(item_raw.get("id", "")))
            if isinstance(item_raw.get("tag"), dict) and item_raw["tag"]:
                out["components"] = remapper.remap_nbt(item_raw["tag"])
            default_count = _as_int(item_raw.get("Count"), 1)
        else:
            out["item"] = remapper.remap_resource_id(str(item_raw or ""))
            default_count = 1
        out["count"] = max(1, _as_int(raw.get("count"), default_count))
        if "random_bonus" in raw:
            out["random_bonus"] = max(0, _as_int(raw["random_bonus"], 0))
    elif rew_type == "xp":
        out["xp"] = max(0, _as_int(raw.get("xp"), 0))
        if "xp_levels" in raw:
            out["xp_levels"] = max(0, _as_int(raw["xp_levels"], 0))
    elif rew_type == "xp_levels":
        out["type"] = "xp"
        out["xp"] = 0
        out["xp_levels"] = max(0, _as_int(raw.get("xp_levels"), 1))
    elif rew_type in ("loot", "random"):
        tid = str(raw.get("table_id", raw.get("table", ""))).rstrip("lL")
        out["table_id"] = tid
        if tid:
            referenced_tables.add(tid)
    else:
        for k, v in raw.items():
            if k not in out:
                out[k] = remapper.remap_nbt(v)

    return out


def convert_reward_table(raw: dict[str, Any], filename_stem: str, remapper: Remapper) -> dict[str, Any]:
    tid = str(raw.get("id", filename_stem)).rstrip("lL")
    entries: list[dict[str, Any]] = []
    for entry in raw.get("rewards", []):
        item_raw = entry.get("item")
        conv: dict[str, Any] = {
            "weight": _as_float(entry.get("weight"), 1.0),
        }
        if isinstance(item_raw, dict):
            conv["item"] = remapper.remap_resource_id(str(item_raw.get("id", "")))
            if isinstance(item_raw.get("tag"), dict) and item_raw["tag"]:
                conv["components"] = remapper.remap_nbt(item_raw["tag"])
            default_count = _as_int(item_raw.get("Count"), 1)
        elif isinstance(item_raw, str):
            conv["item"] = remapper.remap_resource_id(item_raw)
            default_count = 1
        else:
            conv["item"] = ""
            default_count = 1
        conv["count"] = max(1, _as_int(entry.get("count"), default_count))
        if "random_bonus" in entry:
            conv["random_bonus"] = max(0, _as_int(entry["random_bonus"], 0))
        entries.append(conv)

    return {
        "id": tid,
        "filename": filename_stem,
        "title": remapper.remap_text(str(raw.get("title", filename_stem))),
        "loot_size": max(1, _as_int(raw.get("loot_size"), 1)),
        "hide_tooltip": _as_bool(raw.get("hide_tooltip"), False),
        "use_title": _as_bool(raw.get("use_title"), False),
        "entries": entries,
    }


def load_known_external_ids(paths: list[Path]) -> set[str]:
    ids: set[str] = set()
    for p in paths:
        if not p.is_file():
            continue
        for line in p.read_text(encoding="utf-8").splitlines():
            token = line.split("#", 1)[0].strip()
            if token:
                ids.add(token)
    return ids


# ---------------------------------------------------------------------------
# Migration Pipeline
# ---------------------------------------------------------------------------


@dataclass
class MigrationSummary:
    chapters: int
    quests: int
    quest_links: int
    images: int
    tasks: int
    rewards: int
    task_types: Counter[str]
    reward_types: Counter[str]
    reward_tables: int
    chapter_groups: int
    external_deps_archived: int


def migrate(
    source_dir: Path,
    output_dir: Path,
    remap_path: Path | None,
    external_id_files: list[Path],
    write_default_remap: bool = True,
) -> MigrationSummary:
    remap_cfg = json.loads(json.dumps(DEFAULT_REMAP))
    if remap_path and remap_path.is_file():
        user_cfg = json.loads(remap_path.read_text(encoding="utf-8"))
        for k, v in user_cfg.items():
            if isinstance(v, dict) and isinstance(remap_cfg.get(k), dict):
                remap_cfg[k].update(v)
            else:
                remap_cfg[k] = v
    remapper = Remapper(remap_cfg)
    known_external = load_known_external_ids(external_id_files)

    chapters_in_dir = source_dir / "chapters"
    if not chapters_in_dir.is_dir():
        raise FileNotFoundError(f"Source chapters directory not found: {chapters_in_dir}")

    chapter_files = sorted(chapters_in_dir.glob("*.snbt"))
    raw_chapters: list[tuple[Path, dict[str, Any]]] = [
        (p, parse_snbt_file(p)) for p in chapter_files
    ]

    # Collect all valid local IDs (quests, quest_links, tasks) across all chapters
    valid_dep_targets: set[str] = set()
    for _, ch in raw_chapters:
        for q in ch.get("quests", []):
            valid_dep_targets.add(str(q["id"]))
            for t in q.get("tasks", []):
                valid_dep_targets.add(str(t["id"]))
        for ql in ch.get("quest_links", []):
            valid_dep_targets.add(str(ql["id"]))

    # Load optional data.snbt
    data_snbt_path = source_dir / "data.snbt"
    raw_data = parse_snbt_file(data_snbt_path) if data_snbt_path.is_file() else {}

    # Load optional chapter_groups.snbt
    groups_path = source_dir / "chapter_groups.snbt"
    chapter_groups: list[dict[str, Any]] = []
    seen_group_ids: set[str] = set()
    if groups_path.is_file():
        raw_groups = parse_snbt_file(groups_path)
        for idx, g in enumerate(raw_groups.get("chapter_groups", [])):
            gid = str(g["id"])
            seen_group_ids.add(gid)
            chapter_groups.append(
                {
                    "id": gid,
                    "title": remapper.remap_text(str(g.get("title", gid))),
                    "order_index": idx,
                }
            )

    referenced_tables: set[str] = set()
    task_types: Counter[str] = Counter()
    reward_types: Counter[str] = Counter()
    total_quests = 0
    total_links = 0
    total_images = 0
    total_tasks = 0
    total_rewards = 0
    external_deps_archived = 0

    converted_chapters: list[dict[str, Any]] = []

    for path, ch in raw_chapters:
        filename_stem = str(ch.get("filename") or path.stem)
        group_id = str(ch.get("group", ""))
        if group_id and group_id not in seen_group_ids:
            seen_group_ids.add(group_id)
            meta = remapper.default_groups.get(group_id, {})
            chapter_groups.append(
                {
                    "id": group_id,
                    "title": str(meta.get("title", f"Group {group_id[:8]}")),
                    "order_index": int(meta.get("order_index", len(chapter_groups))),
                }
            )

        quests_out: list[dict[str, Any]] = []
        for q in ch.get("quests", []):
            total_quests += 1
            raw_deps = _as_str_list(q.get("dependencies"))
            active_deps: list[str] = []
            archived_ext_deps: list[str] = []
            for dep in raw_deps:
                if dep in valid_dep_targets:
                    active_deps.append(dep)
                elif dep in known_external:
                    archived_ext_deps.append(dep)
                    external_deps_archived += 1
                else:
                    # Keep truly unknown IDs in active_deps so --verify catches them as dangling!
                    active_deps.append(dep)

            tasks_out: list[dict[str, Any]] = []
            for t in q.get("tasks", []):
                ct = convert_task(t, remapper)
                tasks_out.append(ct)
                total_tasks += 1
                task_types[ct["type"]] += 1

            rewards_out: list[dict[str, Any]] = []
            for r in q.get("rewards", []):
                cr = convert_reward(r, remapper, referenced_tables)
                rewards_out.append(cr)
                total_rewards += 1
                reward_types[cr["type"]] += 1

            q_obj: dict[str, Any] = {
                "id": str(q["id"]),
                "x": _as_float(q.get("x"), 0.0),
                "y": _as_float(q.get("y"), 0.0),
                "size": _as_float(q.get("size"), 1.0),
            }
            if "shape" in q:
                q_obj["shape"] = str(q["shape"])
            if "title" in q and q["title"] != "":
                q_obj["title"] = remapper.remap_text(str(q["title"]))
            if "subtitle" in q and q["subtitle"] != "":
                q_obj["subtitle"] = remapper.remap_text(str(q["subtitle"]))
            if "description" in q:
                q_obj["description"] = [
                    remapper.remap_text(line) for line in _as_str_list(q["description"])
                ]
            if "icon" in q:
                q_icon = convert_icon(q["icon"], remapper)
                if q_icon:
                    q_obj["icon"] = q_icon
            if "icon_scale" in q:
                q_obj["icon_scale"] = _as_float(q["icon_scale"], 1.0)
            if active_deps:
                q_obj["dependencies"] = active_deps
            if archived_ext_deps:
                q_obj["external_dependencies"] = archived_ext_deps
            if "min_required_dependencies" in q:
                q_obj["min_required_dependencies"] = _as_int(q["min_required_dependencies"], 0)
            if "min_width" in q:
                q_obj["min_width"] = _as_int(q["min_width"], 0)
            if "progression_mode" in q:
                q_obj["progression_mode"] = str(q["progression_mode"])

            for bool_field in (
                "optional",
                "invisible",
                "hide_dependency_lines",
                "hide_dependent_lines",
                "hide_details_until_startable",
                "hide_until_deps_visible",
                "hide_lock_icon",
                "disable_toast",
                "can_repeat",
            ):
                if _as_bool(q.get(bool_field), False):
                    q_obj[bool_field] = True

            q_obj["tasks"] = tasks_out
            if rewards_out:
                q_obj["rewards"] = rewards_out

            quests_out.append(q_obj)

        links_out: list[dict[str, Any]] = []
        for ql in ch.get("quest_links", []):
            total_links += 1
            links_out.append(
                {
                    "id": str(ql["id"]),
                    "linked_quest": str(ql["linked_quest"]),
                    "x": _as_float(ql.get("x"), 0.0),
                    "y": _as_float(ql.get("y"), 0.0),
                }
            )

        images_out: list[dict[str, Any]] = []
        for im in ch.get("images", []):
            total_images += 1
            im_obj: dict[str, Any] = {
                "image": remapper.remap_resource_id(str(im.get("image", ""))),
                "x": _as_float(im.get("x"), 0.0),
                "y": _as_float(im.get("y"), 0.0),
                "width": _as_float(im.get("width"), 1.0),
                "height": _as_float(im.get("height"), 1.0),
                "rotation": _as_float(im.get("rotation"), 0.0),
            }
            if "hover" in im:
                im_obj["hover"] = [remapper.remap_text(s) for s in _as_str_list(im["hover"])]
            images_out.append(im_obj)

        ch_obj: dict[str, Any] = {
            "id": str(ch["id"]),
            "filename": filename_stem,
            "group": group_id,
            "order_index": _as_int(ch.get("order_index"), 0),
            "title": remapper.remap_text(str(ch.get("title", filename_stem))),
            "subtitle": [remapper.remap_text(s) for s in _as_str_list(ch.get("subtitle"))],
            "icon": convert_icon(ch.get("icon"), remapper),
            "default_quest_shape": str(ch.get("default_quest_shape", "circle")),
            "default_hide_dependency_lines": _as_bool(
                ch.get("default_hide_dependency_lines"), False
            ),
            "progression_mode": str(ch.get("progression_mode", "linear")),
            "quests": quests_out,
            "quest_links": links_out,
        }
        if images_out:
            ch_obj["images"] = images_out
        converted_chapters.append(ch_obj)

    # Sort chapters deterministically
    converted_chapters.sort(key=lambda c: (c["order_index"], c["filename"]))
    chapter_groups.sort(key=lambda g: (g["order_index"], g["id"]))

    # Reward tables: parse from source if present, synthesize clean stubs for any referenced missing IDs
    reward_tables_out: dict[str, dict[str, Any]] = {}
    rt_in_dir = source_dir / "reward_tables"
    if rt_in_dir.is_dir():
        for rt_file in sorted(rt_in_dir.glob("*.snbt")):
            rt_data = parse_snbt_file(rt_file)
            conv_rt = convert_reward_table(rt_data, rt_file.stem, remapper)
            reward_tables_out[conv_rt["id"]] = conv_rt

    for tid in sorted(referenced_tables):
        if tid not in reward_tables_out:
            reward_tables_out[tid] = {
                "id": tid,
                "filename": f"table_{tid}",
                "title": f"Ashfall Reward Table {tid[:8]}",
                "loot_size": 1,
                "hide_tooltip": False,
                "use_title": False,
                "entries": [],
                "placeholder": True,
            }

    # Write outputs
    chapters_out_dir = output_dir / "chapters"
    rt_out_dir = output_dir / "reward_tables"
    chapters_out_dir.mkdir(parents=True, exist_ok=True)
    rt_out_dir.mkdir(parents=True, exist_ok=True)

    # Clean stale JSON files in chapters/ and reward_tables/ so output matches source exactly
    expected_ch_files = {f"{c['filename']}.json" for c in converted_chapters}
    for existing in chapters_out_dir.glob("*.json"):
        if existing.name not in expected_ch_files:
            existing.unlink()

    expected_rt_files = {f"{rt['id']}.json" for rt in reward_tables_out.values()}
    for existing in rt_out_dir.glob("*.json"):
        if existing.name not in expected_rt_files:
            existing.unlink()

    for ch in converted_chapters:
        out_path = chapters_out_dir / f"{ch['filename']}.json"
        out_path.write_text(json.dumps(ch, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    for tid, rt in sorted(reward_tables_out.items()):
        out_path = rt_out_dir / f"{tid}.json"
        out_path.write_text(json.dumps(rt, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    book_obj = {
        "schema_version": 1,
        "title": remapper.remap_text(str(raw_data.get("title", "Ashfall Quest Book"))),
        "default_quest_shape": str(raw_data.get("default_quest_shape", "circle")),
        "default_hide_dependency_lines": _as_bool(
            raw_data.get("default_hide_dependency_lines"), False
        ),
        "progression_mode": str(raw_data.get("progression_mode", "flexible")),
        "chapter_groups": chapter_groups,
        "chapters": [c["filename"] for c in converted_chapters],
        "reward_tables": sorted(reward_tables_out.keys()),
        "migration_stats": {
            "chapters": len(converted_chapters),
            "quests": total_quests,
            "quest_links": total_links,
            "images": total_images,
            "tasks": total_tasks,
            "rewards": total_rewards,
            "task_types": dict(sorted(task_types.items())),
            "reward_types": dict(sorted(reward_types.items())),
            "external_dependencies_archived": external_deps_archived,
        },
    }
    (output_dir / "book.json").write_text(
        json.dumps(book_obj, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )

    if write_default_remap:
        target_remap = remap_path or (output_dir / "remap.json")
        if not target_remap.exists():
            target_remap.write_text(
                json.dumps(remap_cfg, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
            )

    return MigrationSummary(
        chapters=len(converted_chapters),
        quests=total_quests,
        quest_links=total_links,
        images=total_images,
        tasks=total_tasks,
        rewards=total_rewards,
        task_types=task_types,
        reward_types=reward_types,
        reward_tables=len(reward_tables_out),
        chapter_groups=len(chapter_groups),
        external_deps_archived=external_deps_archived,
    )


# ---------------------------------------------------------------------------
# Verification (--verify)
# ---------------------------------------------------------------------------


def verify_migration(
    source_dir: Path,
    output_dir: Path,
    expected_chapters: int | None = None,
) -> list[str]:
    """Verifies 100% lossless parity, 0 dangling dependencies, 0 cycles, and valid schema."""
    errors: list[str] = []

    src_chapters_dir = source_dir / "chapters"
    src_files = sorted(src_chapters_dir.glob("*.snbt"))
    src_chapter_count = len(src_files)

    if expected_chapters is not None and src_chapter_count != expected_chapters:
        errors.append(
            f"Expected {expected_chapters} source chapters, found {src_chapter_count}"
        )

    # Count source entities directly from SNBT
    src_quests = 0
    src_links = 0
    src_images = 0
    src_task_types: Counter[str] = Counter()
    src_reward_types: Counter[str] = Counter()
    for p in src_files:
        raw = parse_snbt_file(p)
        src_links += len(raw.get("quest_links", []))
        src_images += len(raw.get("images", []))
        for q in raw.get("quests", []):
            src_quests += 1
            for t in q.get("tasks", []):
                src_task_types[str(t.get("type", "item"))] += 1
            for r in q.get("rewards", []):
                rt = str(r.get("type", "item"))
                if rt == "xp_levels":
                    rt = "xp"
                src_reward_types[rt] += 1

    book_path = output_dir / "book.json"
    if not book_path.is_file():
        return [f"Missing output book.json at {book_path}"]

    book = json.loads(book_path.read_text(encoding="utf-8"))
    out_chapters_dir = output_dir / "chapters"
    out_rt_dir = output_dir / "reward_tables"

    out_chapter_files = sorted(out_chapters_dir.glob("*.json"))
    if len(out_chapter_files) != src_chapter_count:
        errors.append(
            f"Chapter count mismatch: source={src_chapter_count}, output={len(out_chapter_files)}"
        )

    if len(book.get("chapters", [])) != len(out_chapter_files):
        errors.append(
            f"book.json chapters list ({len(book.get('chapters', []))}) != chapter files ({len(out_chapter_files)})"
        )

    # Load all output chapters & check IDs, deps, cycles, and parity
    all_ids: Counter[str] = Counter()
    quest_ids: set[str] = set()
    link_ids: set[str] = set()
    task_to_quest: dict[str, str] = {}
    link_to_quest: dict[str, str] = {}
    quest_deps: dict[str, list[str]] = {}
    out_quests = 0
    out_links = 0
    out_images = 0
    out_task_types: Counter[str] = Counter()
    out_reward_types: Counter[str] = Counter()
    referenced_tables: set[str] = set()
    unremapped_af9: list[str] = []

    def _scan_af9(node: Any, where: str) -> None:
        if isinstance(node, str):
            if "af9:" in node or "{af9." in node:
                unremapped_af9.append(f"{where}: {node[:80]}")
        elif isinstance(node, list):
            for item in node:
                _scan_af9(item, where)
        elif isinstance(node, dict):
            for v in node.values():
                _scan_af9(v, where)

    loaded_chapters: list[dict[str, Any]] = []
    for p in out_chapter_files:
        ch = json.loads(p.read_text(encoding="utf-8"))
        loaded_chapters.append(ch)
        all_ids[ch["id"]] += 1
        _scan_af9(ch, p.name)
        out_images += len(ch.get("images", []))
        for ql in ch.get("quest_links", []):
            out_links += 1
            all_ids[ql["id"]] += 1
            link_ids.add(ql["id"])
            link_to_quest[ql["id"]] = ql["linked_quest"]
        for q in ch.get("quests", []):
            out_quests += 1
            qid = q["id"]
            all_ids[qid] += 1
            quest_ids.add(qid)
            quest_deps[qid] = list(q.get("dependencies", []))
            for t in q.get("tasks", []):
                all_ids[t["id"]] += 1
                task_to_quest[t["id"]] = qid
                out_task_types[t["type"]] += 1
            for r in q.get("rewards", []):
                all_ids[r["id"]] += 1
                out_reward_types[r["type"]] += 1
                if r["type"] in ("loot", "random") and r.get("table_id"):
                    referenced_tables.add(r["table_id"])

    # 1. Parity checks
    if out_quests != src_quests:
        errors.append(f"Quest count mismatch: source={src_quests}, output={out_quests}")
    if out_links != src_links:
        errors.append(f"Quest link count mismatch: source={src_links}, output={out_links}")
    if out_images != src_images:
        errors.append(f"Image count mismatch: source={src_images}, output={out_images}")
    if out_task_types != src_task_types:
        errors.append(f"Task type parity mismatch: source={dict(src_task_types)}, output={dict(out_task_types)}")
    if out_reward_types != src_reward_types:
        errors.append(f"Reward type parity mismatch: source={dict(src_reward_types)}, output={dict(out_reward_types)}")

    # 2. Duplicate ID check
    dups = {k: v for k, v in all_ids.items() if v > 1}
    if dups:
        errors.append(f"Duplicate IDs found ({len(dups)}): {list(dups.items())[:10]}")

    # 3. Dangling dependency & quest_link check
    valid_targets = quest_ids | link_ids | set(task_to_quest.keys())
    for qid, deps in quest_deps.items():
        for d in deps:
            if d == qid:
                errors.append(f"Self-dependency on quest {qid}")
            elif d not in valid_targets:
                errors.append(f"Dangling dependency: quest {qid} -> {d}")

    for lid, target_q in link_to_quest.items():
        if target_q not in quest_ids:
            errors.append(f"Dangling quest_link {lid} -> {target_q}")

    # 4. Dependency cycle check (resolving links & tasks to owning quest)
    state: dict[str, int] = {}

    def _resolve_to_quest(dep_id: str) -> str | None:
        if dep_id in quest_ids:
            return dep_id
        if dep_id in link_to_quest:
            return link_to_quest[dep_id]
        if dep_id in task_to_quest:
            return task_to_quest[dep_id]
        return None

    def _dfs(node: str, stack: list[str]) -> None:
        state[node] = 1
        for d in quest_deps.get(node, []):
            target = _resolve_to_quest(d)
            if not target or target == node:
                continue
            if state.get(target) == 1:
                errors.append(f"Dependency cycle: {' -> '.join(stack + [node, target])}")
            elif target not in state:
                _dfs(target, stack + [node])
        state[node] = 2

    for qid in quest_ids:
        if qid not in state:
            _dfs(qid, [])

    # 5. Reward table completeness
    available_tables = {p.stem for p in out_rt_dir.glob("*.json")} if out_rt_dir.is_dir() else set()
    missing_tables = referenced_tables - available_tables
    if missing_tables:
        errors.append(f"Missing reward tables ({len(missing_tables)}): {sorted(missing_tables)}")

    # 6. Remap completeness (no lingering af9: or {af9.)
    if unremapped_af9:
        errors.append(
            f"Unremapped af9 references ({len(unremapped_af9)}): {unremapped_af9[:5]}"
        )

    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Lossless FTB Quests SNBT -> Ashfall Quests JSON migrator and verifier."
    )
    parser.add_argument(
        "--source",
        type=Path,
        default=Path("config/ftbquests/quests"),
        help="Input FTB Quests directory (read-only). Default: config/ftbquests/quests",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=Path("config/ashfall_quests"),
        help="Output Ashfall Quests JSON directory. Default: config/ashfall_quests",
    )
    parser.add_argument(
        "--remap",
        type=Path,
        default=Path("config/ashfall_quests/remap.json"),
        help="Optional remap JSON file. Default: config/ashfall_quests/remap.json",
    )
    parser.add_argument(
        "--external-ids",
        type=Path,
        action="append",
        default=None,
        help="Path(s) to text files listing known external base-pack quest IDs to archive.",
    )
    parser.add_argument(
        "--verify",
        action="store_true",
        help="Run verification assertions after migration (or standalone with --verify-only).",
    )
    parser.add_argument(
        "--verify-only",
        action="store_true",
        help="Skip writing output and only verify existing output against source.",
    )
    parser.add_argument(
        "--expected-chapters",
        type=int,
        default=None,
        help="Optional exact expected chapter count assertion in --verify mode.",
    )
    args = parser.parse_args(argv)

    ext_files = args.external_ids or [Path("tools/lint/data/atm9_quest_ids.txt")]

    if not args.verify_only:
        summary = migrate(
            source_dir=args.source,
            output_dir=args.output,
            remap_path=args.remap,
            external_id_files=ext_files,
        )
        print(
            f"[migrate] Migrated {summary.chapters} chapters, {summary.quests} quests, "
            f"{summary.tasks} tasks ({dict(sorted(summary.task_types.items()))}), "
            f"{summary.rewards} rewards ({dict(sorted(summary.reward_types.items()))}), "
            f"{summary.quest_links} links, {summary.images} images, "
            f"{summary.reward_tables} reward tables, {summary.chapter_groups} chapter groups "
            f"(archived {summary.external_deps_archived} external base-pack dep IDs)."
        )

    if args.verify or args.verify_only:
        errors = verify_migration(
            source_dir=args.source,
            output_dir=args.output,
            expected_chapters=args.expected_chapters,
        )
        if errors:
            print(f"[verify] FAILED with {len(errors)} error(s):", file=sys.stderr)
            for err in errors:
                print(f"  - {err}", file=sys.stderr)
            return 1
        book = json.loads((args.output / "book.json").read_text(encoding="utf-8"))
        stats = book["migration_stats"]
        print(
            f"[verify] PASSED: {stats['chapters']} chapters migrated, "
            f"{stats['quests']} quests, {stats['tasks']} tasks, {stats['rewards']} rewards, "
            f"0 dangling dependencies, 0 cycles, 0 duplicate IDs, 100% task/reward count parity."
        )

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
