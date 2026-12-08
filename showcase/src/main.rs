mod content;
mod markdown;

use std::borrow::Cow;

use gpui::{
    App, Application, AssetSource, Bounds, Context, FontStyle, FontWeight, HighlightStyle, Hsla,
    IntoElement, ParentElement, Render, ScrollHandle, SharedString, Styled, StyledText,
    TitlebarOptions, Window, WindowBounds, WindowOptions, div, img, linear_color_stop,
    linear_gradient, point, prelude::*, px, rgb, size,
};
use markdown::{Block, Para};

// ---------------------------------------------------------------- theme
const BG: u32 = 0x0D0F1E;
const PANEL: u32 = 0x151834;
const PANEL_HI: u32 = 0x1E2247;
const TEXT: u32 = 0xE8EAF6;
const MUTED: u32 = 0x9AA0C0;
const VIOLET: u32 = 0xB24BF3;
const CYAN: u32 = 0x2DD4FF;
const AMBER: u32 = 0xF2C94C;
const GREEN: u32 = 0x62D98A;

fn c(v: u32) -> Hsla {
    rgb(v).into()
}

// --------------------------------------------------------------- assets
struct Assets;
impl AssetSource for Assets {
    fn load(&self, path: &str) -> anyhow::Result<Option<Cow<'static, [u8]>>> {
        Ok(match path {
            "hero.png" => Some(Cow::Borrowed(include_bytes!("../assets/hero.png"))),
            _ => None,
        })
    }
    fn list(&self, _path: &str) -> anyhow::Result<Vec<SharedString>> {
        Ok(Vec::new())
    }
}

// ----------------------------------------------------------------- app
#[derive(Clone, Copy, PartialEq)]
enum Page {
    Home,
    Progress,
    Wiki,
    Credits,
}

struct Doc {
    stem: &'static str,
    title: String,
    category: &'static str,
    color: u32,
    md: &'static str,
}

struct Showcase {
    page: Page,
    docs: Vec<Doc>,
    open_doc: Option<(usize, Vec<Block>)>,
    story: Vec<Block>,
    progress: Vec<(String, Vec<Block>)>,
    credits: Vec<(String, Vec<Block>)>,
    scroll: ScrollHandle,
}

impl Showcase {
    fn new() -> Self {
        let docs = content::DOCS
            .iter()
            .map(|(stem, md)| {
                let (category, color) = content::category(stem);
                Doc {
                    stem,
                    title: markdown::title_of(md).unwrap_or_else(|| stem.replace('-', " ")),
                    category,
                    color,
                    md,
                }
            })
            .collect();
        let secs = markdown::sections(content::README);
        let find = |needle: &str| -> Vec<(String, Vec<Block>)> {
            secs.iter()
                .filter(|(h, _)| h.to_lowercase().contains(needle))
                .map(|(h, b)| (h.clone(), markdown::parse(b)))
                .collect()
        };
        let story = find("the story")
            .into_iter()
            .next()
            .map(|(_, b)| b)
            .unwrap_or_default();
        let mut progress = find("done and what");
        progress.extend(find("taste of the content"));
        Self {
            page: Page::Home,
            docs,
            open_doc: None,
            story,
            progress,
            credits: find("credits"),
            scroll: ScrollHandle::new(),
        }
    }

    fn go(&mut self, page: Page, cx: &mut Context<Self>) {
        self.page = page;
        self.open_doc = None;
        self.scroll.set_offset(point(px(0.), px(0.)));
        cx.notify();
    }

    fn open(&mut self, idx: usize, cx: &mut Context<Self>) {
        let blocks = markdown::parse(self.docs[idx].md);
        self.open_doc = Some((idx, blocks));
        self.scroll.set_offset(point(px(0.), px(0.)));
        cx.notify();
    }
}

// ------------------------------------------------------ markdown render
fn para_text(p: &Para) -> StyledText {
    let hl: Vec<_> = p
        .spans
        .iter()
        .map(|(r, s)| {
            let mut h = HighlightStyle::default();
            if s.bold {
                h.font_weight = Some(FontWeight::BOLD);
                h.color = Some(c(0xFFFFFF));
            }
            if s.italic {
                h.font_style = Some(FontStyle::Italic);
            }
            if s.code {
                h.color = Some(c(CYAN));
                h.background_color = Some(c(0x23274F));
            }
            if s.link {
                h.color = Some(c(VIOLET));
            }
            (r.clone(), h)
        })
        .collect();
    StyledText::new(p.text.clone()).with_highlights(hl)
}

fn render_blocks(blocks: &[Block], accent: u32) -> impl IntoElement {
    let mut col = div().flex().flex_col().gap_3().w_full();
    for b in blocks {
        col = col.child(match b {
            Block::Heading(level, p) => {
                let (sz, top) = match level {
                    1 => (30., 4.),
                    2 => (23., 14.),
                    3 => (18., 8.),
                    _ => (15., 4.),
                };
                let mut d = div()
                    .mt(px(top))
                    .text_size(px(sz))
                    .font_weight(FontWeight::BOLD)
                    .text_color(c(if *level <= 2 { accent } else { TEXT }))
                    .child(para_text(p));
                if *level == 2 {
                    d = d.pb_1().border_b_1().border_color(c(PANEL_HI));
                }
                d.into_any_element()
            }
            Block::Para(p) => div()
                .text_size(px(15.))
                .line_height(px(23.))
                .text_color(c(TEXT))
                .child(para_text(p))
                .into_any_element(),
            Block::Quote(p) => div()
                .pl_3()
                .border_l_2()
                .border_color(c(accent))
                .text_size(px(15.))
                .text_color(c(MUTED))
                .child(para_text(p))
                .into_any_element(),
            Block::Item(depth, label, p) => div()
                .flex()
                .gap_2()
                .pl(px(8. + 20. * *depth as f32))
                .text_size(px(15.))
                .line_height(px(22.))
                .text_color(c(TEXT))
                .child(
                    div()
                        .w(px(18.))
                        .flex_none()
                        .text_color(c(accent))
                        .child(label.clone()),
                )
                .child(div().flex_1().child(para_text(p)))
                .into_any_element(),
            Block::Code(code) => div()
                .w_full()
                .p_3()
                .rounded_lg()
                .bg(c(0x090B18))
                .border_1()
                .border_color(c(PANEL_HI))
                .font_family("Consolas")
                .text_size(px(13.))
                .line_height(px(19.))
                .text_color(c(0xBFE9FF))
                .child(code.clone())
                .into_any_element(),
            Block::Rule => div().h(px(1.)).w_full().bg(c(PANEL_HI)).into_any_element(),
            Block::Table(rows) => {
                let mut t = div()
                    .flex()
                    .flex_col()
                    .w_full()
                    .rounded_lg()
                    .overflow_hidden()
                    .border_1()
                    .border_color(c(PANEL_HI));
                for (i, row) in rows.iter().enumerate() {
                    let mut r = div().flex().w_full().bg(c(if i == 0 {
                        PANEL_HI
                    } else if i % 2 == 0 {
                        0x121530
                    } else {
                        PANEL
                    }));
                    for (j, cell) in row.iter().enumerate() {
                        r = r.child(
                            div()
                                .flex_1()
                                .min_w(px(0.))
                                .px_3()
                                .py_2()
                                .text_size(px(13.5))
                                .line_height(px(20.))
                                .text_color(c(if i == 0 { accent } else { TEXT }))
                                .when(i == 0 || j == 0, |d| d.font_weight(FontWeight::SEMIBOLD))
                                .child(para_text(cell)),
                        );
                    }
                    t = t.child(r);
                }
                t.into_any_element()
            }
        });
    }
    col
}

// -------------------------------------------------------------- pieces
fn card(title: &str, body: &str, color: u32) -> impl IntoElement {
    div()
        .flex_1()
        .min_w(px(260.))
        .p_5()
        .gap_2()
        .flex()
        .flex_col()
        .rounded_xl()
        .bg(c(PANEL))
        .border_1()
        .border_color(c(PANEL_HI))
        .child(div().h(px(4.)).w(px(44.)).rounded_full().bg(c(color)))
        .child(
            div()
                .text_size(px(18.))
                .font_weight(FontWeight::BOLD)
                .text_color(c(color))
                .child(title.to_string()),
        )
        .child(
            div()
                .text_size(px(14.))
                .line_height(px(21.))
                .text_color(c(MUTED))
                .child(body.to_string()),
        )
}

const FEATURES: &[(&str, &str, u32)] = &[
    ("Realistic lithography", "Quartz to polysilicon to boules to wafers, printed at nine real process nodes from 350 nm down to 1 nm. Higher tiers print in orbit.", CYAN),
    ("Chemical lines", "Real chains instead of A + B = C: distillation, solvent extraction, polymer works, rare-earth cascades, a Chemical Plant built from real GT pipes.", GREEN),
    ("Processing lines", "Ore, matte, leach, liquor, metal. By-products loop back instead of piling up in a chest.", AMBER),
    ("Interplanetary automation", "Rockets to the Moon, Ceres and a hand-made Asteroid Field. A Space Elevator, mining drones and a Planetary Satellite.", VIOLET),
    ("LV to NVM progression", "A rebuilt tier ladder up to the XPS and NVM circuit generations, with eleven quest chapters to guide the order.", 0xFF6B6B),
    ("Reworked AE2", "Processors are fab work. Storage scales with GregTech circuits. Networks run on Compute Units inside server racks.", 0xFF8FD1),
];

fn stat(value: String, label: &str, color: u32) -> impl IntoElement {
    div()
        .flex()
        .flex_col()
        .items_center()
        .px_6()
        .py_3()
        .rounded_xl()
        .bg(c(PANEL))
        .border_1()
        .border_color(c(PANEL_HI))
        .child(
            div()
                .text_size(px(28.))
                .font_weight(FontWeight::BOLD)
                .text_color(c(color))
                .child(value),
        )
        .child(
            div()
                .text_size(px(12.))
                .text_color(c(MUTED))
                .child(label.to_string()),
        )
}

fn section_title(t: &str, color: u32) -> impl IntoElement {
    div()
        .flex()
        .items_center()
        .gap_3()
        .child(div().w(px(5.)).h(px(26.)).rounded_full().bg(c(color)))
        .child(
            div()
                .text_size(px(24.))
                .font_weight(FontWeight::BOLD)
                .text_color(c(TEXT))
                .child(t.to_string()),
        )
}

impl Showcase {
    fn nav_item(
        &self,
        label: &'static str,
        page: Page,
        color: u32,
        cx: &mut Context<Self>,
    ) -> impl IntoElement {
        let active = self.page == page;
        div()
            .id(label)
            .flex()
            .items_center()
            .gap_3()
            .px_3()
            .py_2()
            .rounded_lg()
            .cursor_pointer()
            .bg(c(if active { PANEL_HI } else { PANEL }))
            .hover(|s| s.bg(c(PANEL_HI)))
            .on_click(cx.listener(move |this, _, _, cx| this.go(page, cx)))
            .child(
                div()
                    .w(px(6.))
                    .h(px(22.))
                    .rounded_full()
                    .bg(c(if active { color } else { PANEL })),
            )
            .child(
                div()
                    .text_size(px(15.))
                    .font_weight(FontWeight::SEMIBOLD)
                    .text_color(c(if active { TEXT } else { MUTED }))
                    .child(label),
            )
    }

    fn home(&self) -> gpui::AnyElement {
        let mut cards = div().flex().gap_4().flex_wrap();
        for (t, b, col) in FEATURES {
            cards = cards.child(card(t, b, *col));
        }
        div()
            .flex()
            .flex_col()
            .gap_8()
            .child(
                div()
                    .rounded_2xl()
                    .overflow_hidden()
                    .relative()
                    .child(
                        img("hero.png")
                            .w_full()
                            .h(px(340.))
                            .object_fit(gpui::ObjectFit::Cover),
                    )
                    .child(
                        div()
                            .absolute()
                            .size_full()
                            .bg(linear_gradient(
                                180.,
                                linear_color_stop(c(BG).opacity(0.05), 0.),
                                linear_color_stop(c(BG).opacity(0.92), 1.),
                            ))
                            .flex()
                            .flex_col()
                            .justify_end()
                            .p_8()
                            .gap_2()
                            .child(
                                div()
                                    .text_size(px(64.))
                                    .font_weight(FontWeight::BLACK)
                                    .text_color(c(0xFFFFFF))
                                    .child("AF9"),
                            )
                            .child(
                                div().text_size(px(22.)).text_color(c(CYAN)).child(
                                    "Stranded in a broken galaxy. Build the rocket. Go home to 516B.",
                                ),
                            )
                            .child(div().text_size(px(14.)).text_color(c(MUTED)).child(
                                "A GregTech modpack for Minecraft 1.20.1 about rebuilding a lost civilisation, then outgrowing it.",
                            )),
                    ),
            )
            .child(
                div()
                    .flex()
                    .gap_4()
                    .flex_wrap()
                    .child(stat("1.20.1".into(), "Minecraft", GREEN))
                    .child(stat("LV to NVM".into(), "progression", VIOLET))
                    .child(stat("9".into(), "lithography nodes", CYAN))
                    .child(stat(self.docs.len().to_string(), "wiki pages", AMBER)),
            )
            .child(section_title("The story", VIOLET))
            .child(render_blocks(&self.story, VIOLET))
            .child(section_title("What makes AF9 different", CYAN))
            .child(cards)
            .into_any_element()
    }

    fn wiki(&self, cx: &mut Context<Self>) -> gpui::AnyElement {
        if let Some((idx, blocks)) = &self.open_doc {
            let d = &self.docs[*idx];
            return div()
                .flex()
                .flex_col()
                .gap_4()
                .child(
                    div()
                        .id("back")
                        .flex_none()
                        .px_3()
                        .py_1()
                        .rounded_lg()
                        .cursor_pointer()
                        .bg(c(PANEL_HI))
                        .text_color(c(TEXT))
                        .text_size(px(14.))
                        .on_click(cx.listener(|this, _, _, cx| {
                            this.open_doc = None;
                            cx.notify();
                        }))
                        .child("< Back to wiki"),
                )
                .child(
                    div()
                        .text_size(px(12.))
                        .text_color(c(d.color))
                        .child(d.category.to_uppercase()),
                )
                .child(render_blocks(blocks, d.color))
                .into_any_element();
        }
        let mut out = div().flex().flex_col().gap_6().child(
            div()
                .child(
                    div()
                        .text_size(px(34.))
                        .font_weight(FontWeight::BOLD)
                        .text_color(c(TEXT))
                        .child("Wiki"),
                )
                .child(div().text_size(px(14.)).text_color(c(MUTED)).child(format!(
                    "{} design notes and guides, straight from the repository.",
                    self.docs.len()
                ))),
        );
        for cat in content::CATEGORY_ORDER {
            let items: Vec<usize> = (0..self.docs.len())
                .filter(|i| self.docs[*i].category == *cat)
                .collect();
            if items.is_empty() {
                continue;
            }
            let color = self.docs[items[0]].color;
            let mut grid = div().flex().flex_wrap().gap_3();
            for i in items {
                let d = &self.docs[i];
                grid = grid.child(
                    div()
                        .id(SharedString::from(d.stem))
                        .w(px(250.))
                        .px_4()
                        .py_3()
                        .rounded_lg()
                        .cursor_pointer()
                        .bg(c(PANEL))
                        .border_1()
                        .border_color(c(PANEL_HI))
                        .hover(move |s| s.bg(c(PANEL_HI)).border_color(c(color)))
                        .on_click(cx.listener(move |this, _, _, cx| this.open(i, cx)))
                        .text_size(px(14.))
                        .font_weight(FontWeight::SEMIBOLD)
                        .text_color(c(TEXT))
                        .child(d.title.clone()),
                );
            }
            out = out.child(section_title(cat, color)).child(grid);
        }
        out.into_any_element()
    }

    fn sections_page(
        &self,
        title: &str,
        color: u32,
        secs: &[(String, Vec<Block>)],
    ) -> gpui::AnyElement {
        let mut col = div().flex().flex_col().gap_5().child(
            div()
                .text_size(px(34.))
                .font_weight(FontWeight::BOLD)
                .text_color(c(TEXT))
                .child(title.to_string()),
        );
        for (h, blocks) in secs {
            col = col
                .child(section_title(h, color))
                .child(render_blocks(blocks, color));
        }
        col.into_any_element()
    }
}

impl Render for Showcase {
    fn render(&mut self, _w: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let body = match self.page {
            Page::Home => self.home(),
            Page::Wiki => self.wiki(cx),
            Page::Progress => self.sections_page("Progress", GREEN, &self.progress),
            Page::Credits => self.sections_page("Credits and licences", AMBER, &self.credits),
        };
        div()
            .size_full()
            .flex()
            .bg(c(BG))
            .text_color(c(TEXT))
            .font_family("Segoe UI")
            .child(
                div()
                    .w(px(230.))
                    .h_full()
                    .flex_none()
                    .flex()
                    .flex_col()
                    .gap_1()
                    .p_4()
                    .bg(c(PANEL))
                    .border_r_1()
                    .border_color(c(PANEL_HI))
                    .child(
                        div()
                            .mb_4()
                            .px_3()
                            .py_3()
                            .rounded_xl()
                            .bg(linear_gradient(
                                135.,
                                linear_color_stop(c(VIOLET), 0.),
                                linear_color_stop(c(CYAN), 1.),
                            ))
                            .child(
                                div()
                                    .text_size(px(26.))
                                    .font_weight(FontWeight::BLACK)
                                    .text_color(c(0xFFFFFF))
                                    .child("AF9"),
                            )
                            .child(
                                div()
                                    .text_size(px(12.))
                                    .text_color(c(0xFFFFFF))
                                    .child("Showcase and wiki"),
                            ),
                    )
                    .child(self.nav_item("Home", Page::Home, VIOLET, cx))
                    .child(self.nav_item("Wiki", Page::Wiki, CYAN, cx))
                    .child(self.nav_item("Progress", Page::Progress, GREEN, cx))
                    .child(self.nav_item("Credits", Page::Credits, AMBER, cx)),
            )
            .child(
                div()
                    .id("content")
                    .flex_1()
                    .h_full()
                    .overflow_y_scroll()
                    .track_scroll(&self.scroll)
                    .child(
                        div()
                            .max_w(px(980.))
                            .mx_auto()
                            .p_8()
                            .pb(px(80.))
                            .child(body),
                    ),
            )
    }
}

fn main() {
    Application::new().with_assets(Assets).run(|cx: &mut App| {
        let bounds = Bounds::centered(None, size(px(1320.), px(860.)), cx);
        cx.open_window(
            WindowOptions {
                window_bounds: Some(WindowBounds::Windowed(bounds)),
                titlebar: Some(TitlebarOptions {
                    title: Some("AF9 Showcase".into()),
                    ..Default::default()
                }),
                ..Default::default()
            },
            |_, cx| cx.new(|_| Showcase::new()),
        )
        .expect("open window");
        cx.activate(true);
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn readme_sections_and_docs_parse() {
        let secs = markdown::sections(content::README);
        for needle in ["the story", "done and what", "credits"] {
            assert!(secs.iter().any(|(h, _)| h.to_lowercase().contains(needle)), "{needle}");
        }
        assert!(content::DOCS.len() > 30);
        for (stem, md) in content::DOCS {
            let blocks = markdown::parse(md);
            assert!(!blocks.is_empty(), "{stem} parsed empty");
            for b in &blocks {
                if let Block::Para(p) | Block::Heading(_, p) = b {
                    for (r, _) in &p.spans {
                        assert!(p.text.is_char_boundary(r.start) && p.text.is_char_boundary(r.end));
                    }
                }
            }
        }
    }
}
