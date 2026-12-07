# AF9 Showcase

Native desktop showcase and wiki for the AF9 modpack, written in Rust with [GPUI](https://www.gpui.rs) (the UI framework of the Zed editor).

- Home: story, headline stats, feature cards, hero art.
- Wiki: every `docs/*.md` of this repo, grouped by topic and rendered in-app.
- Progress and Credits: rendered live from the repo `README.md`.

All content is embedded at build time (`build.rs`), so rebuilding picks up doc changes and the app is one file.

## Run

```
cd showcase
cargo run --release
```

Needs a recent stable Rust. Windows needs the MSVC build tools; Linux needs the usual GPUI deps (Vulkan, xcb/wayland, fontconfig).

GPUI has no official web target, so this is a desktop app, not a website.

`vendor/xattr` is a one-line patch (ENOATTR -> ENODATA) so gpui's dependency tree builds on Linux with current libc.
