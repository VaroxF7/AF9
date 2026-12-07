use std::{env, fs, path::PathBuf};

// Embeds every docs/*.md of the repo into the binary.
fn main() {
    let manifest = PathBuf::from(env::var("CARGO_MANIFEST_DIR").unwrap());
    let docs = manifest.join("..").join("docs").canonicalize().expect("docs/ folder");
    println!("cargo:rerun-if-changed={}", docs.display());
    let readme = manifest.join("..").join("README.md").canonicalize().expect("README.md");
    println!("cargo:rerun-if-changed={}", readme.display());

    let mut files: Vec<_> = fs::read_dir(&docs)
        .unwrap()
        .filter_map(|e| e.ok())
        .map(|e| e.path())
        .filter(|p| p.extension().is_some_and(|x| x == "md"))
        .collect();
    files.sort();

    let mut out = String::from("pub static DOCS: &[(&str, &str)] = &[\n");
    for f in files {
        let stem = f.file_stem().unwrap().to_string_lossy().to_string();
        let path = f.to_string_lossy().replace('\\', "/");
        out.push_str(&format!("    ({stem:?}, include_str!({path:?})),\n"));
    }
    out.push_str("];\n");
    out.push_str(&format!(
        "pub static README: &str = include_str!({:?});\n",
        readme.to_string_lossy().replace('\\', "/")
    ));
    fs::write(PathBuf::from(env::var("OUT_DIR").unwrap()).join("content_gen.rs"), out).unwrap();
}
