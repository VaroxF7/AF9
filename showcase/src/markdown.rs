//! Small Markdown -> block model, rendered later by the UI.
use pulldown_cmark::{Event, HeadingLevel, Options, Parser, Tag, TagEnd};
use std::ops::Range;

#[derive(Clone, Copy, PartialEq, Eq, Default)]
pub struct Style {
    pub bold: bool,
    pub italic: bool,
    pub code: bool,
    pub link: bool,
}

#[derive(Clone, Default)]
pub struct Para {
    pub text: String,
    pub spans: Vec<(Range<usize>, Style)>,
}

impl Para {
    fn push(&mut self, s: &str, style: Style) {
        let s = strip_emoji(s);
        if s.is_empty() {
            return;
        }
        let start = self.text.len();
        self.text.push_str(&s);
        if style != Style::default() {
            self.spans.push((start..self.text.len(), style));
        }
    }
    pub fn is_empty(&self) -> bool {
        self.text.trim().is_empty()
    }
}

pub enum Block {
    Heading(u8, Para),
    Para(Para),
    /// depth, bullet label, content
    Item(usize, String, Para),
    Code(String),
    Table(Vec<Vec<Para>>),
    Quote(Para),
    Rule,
}

/// Removes emoji and pictographs: the UI font may not draw them.
pub fn strip_emoji(s: &str) -> String {
    s.chars()
        .filter(|c| {
            let u = *c as u32;
            !((0x1F000..=0x1FAFF).contains(&u)
                || (0x2600..=0x27BF).contains(&u)
                || (0x2B00..=0x2BFF).contains(&u)
                || u == 0xFE0F
                || u == 0x200D)
        })
        .collect()
}

pub fn parse(md: &str) -> Vec<Block> {
    let mut blocks = Vec::new();
    let mut cur = Para::default();
    let mut style = Style::default();
    let mut heading: Option<u8> = None;
    let mut in_quote = false;
    let mut in_code: Option<String> = None;
    // list stack: Some(next number) for ordered lists
    let mut lists: Vec<Option<u64>> = Vec::new();
    let mut item_label: Option<String> = None;
    let mut table: Option<Vec<Vec<Para>>> = None;
    let mut row: Vec<Para> = Vec::new();
    let mut in_cell = false;

    let flush_item = |cur: &mut Para, label: &mut Option<String>, lists: &Vec<Option<u64>>, blocks: &mut Vec<Block>| {
        if let Some(l) = label.take() {
            if !cur.is_empty() {
                blocks.push(Block::Item(lists.len().saturating_sub(1), l, std::mem::take(cur)));
            } else {
                *cur = Para::default();
            }
        }
    };

    for ev in Parser::new_ext(md, Options::ENABLE_TABLES | Options::ENABLE_STRIKETHROUGH) {
        match ev {
            Event::Start(Tag::Heading { level, .. }) => {
                heading = Some(match level {
                    HeadingLevel::H1 => 1,
                    HeadingLevel::H2 => 2,
                    HeadingLevel::H3 => 3,
                    _ => 4,
                });
            }
            Event::End(TagEnd::Heading(_)) => {
                if let Some(h) = heading.take() {
                    blocks.push(Block::Heading(h, std::mem::take(&mut cur)));
                }
            }
            Event::Start(Tag::Paragraph) => {}
            Event::End(TagEnd::Paragraph) => {
                if item_label.is_none() && !in_cell && !cur.is_empty() {
                    let p = std::mem::take(&mut cur);
                    blocks.push(if in_quote { Block::Quote(p) } else { Block::Para(p) });
                }
                cur = if item_label.is_some() || in_cell { cur } else { Para::default() };
            }
            Event::Start(Tag::BlockQuote(_)) => in_quote = true,
            Event::End(TagEnd::BlockQuote(_)) => in_quote = false,
            Event::Start(Tag::List(start)) => {
                flush_item(&mut cur, &mut item_label, &lists, &mut blocks);
                lists.push(start);
            }
            Event::End(TagEnd::List(_)) => {
                flush_item(&mut cur, &mut item_label, &lists, &mut blocks);
                lists.pop();
            }
            Event::Start(Tag::Item) => {
                let label = match lists.last_mut() {
                    Some(Some(n)) => {
                        let l = format!("{n}.");
                        *n += 1;
                        l
                    }
                    _ => "\u{2022}".to_string(),
                };
                item_label = Some(label);
                cur = Para::default();
            }
            Event::End(TagEnd::Item) => flush_item(&mut cur, &mut item_label, &lists, &mut blocks),
            Event::Start(Tag::CodeBlock(_)) => in_code = Some(String::new()),
            Event::End(TagEnd::CodeBlock) => {
                if let Some(c) = in_code.take() {
                    blocks.push(Block::Code(c.trim_end().to_string()));
                }
            }
            Event::Start(Tag::Table(_)) => table = Some(Vec::new()),
            Event::End(TagEnd::Table) => {
                if let Some(t) = table.take() {
                    blocks.push(Block::Table(t));
                }
            }
            Event::Start(Tag::TableHead) | Event::Start(Tag::TableRow) => row.clear(),
            Event::End(TagEnd::TableHead) | Event::End(TagEnd::TableRow) => {
                if let Some(t) = table.as_mut() {
                    t.push(std::mem::take(&mut row));
                }
            }
            Event::Start(Tag::TableCell) => {
                in_cell = true;
                cur = Para::default();
            }
            Event::End(TagEnd::TableCell) => {
                in_cell = false;
                row.push(std::mem::take(&mut cur));
            }
            Event::Start(Tag::Strong) => style.bold = true,
            Event::End(TagEnd::Strong) => style.bold = false,
            Event::Start(Tag::Emphasis) => style.italic = true,
            Event::End(TagEnd::Emphasis) => style.italic = false,
            Event::Start(Tag::Link { .. }) => style.link = true,
            Event::End(TagEnd::Link) => style.link = false,
            Event::Text(t) => {
                if let Some(c) = in_code.as_mut() {
                    c.push_str(&t);
                } else {
                    cur.push(&t, style);
                }
            }
            Event::Code(t) => cur.push(&t, Style { code: true, ..style }),
            Event::SoftBreak => cur.push(" ", style),
            Event::HardBreak => cur.push(" ", style),
            Event::Rule => blocks.push(Block::Rule),
            _ => {}
        }
    }
    blocks
}

/// Title of a doc: its first `# ` heading.
pub fn title_of(md: &str) -> Option<String> {
    md.lines()
        .find_map(|l| l.strip_prefix("# "))
        .map(|t| strip_emoji(t).trim().to_string())
}

/// Splits Markdown on `## ` headings: (heading, body).
pub fn sections(md: &str) -> Vec<(String, String)> {
    let mut out: Vec<(String, String)> = Vec::new();
    let mut in_code = false;
    for line in md.lines() {
        if line.trim_start().starts_with("```") {
            in_code = !in_code;
        }
        if !in_code {
            if let Some(h) = line.strip_prefix("## ") {
                out.push((strip_emoji(h).trim().to_string(), String::new()));
                continue;
            }
        }
        if let Some((_, body)) = out.last_mut() {
            body.push_str(line);
            body.push('\n');
        }
    }
    out
}
