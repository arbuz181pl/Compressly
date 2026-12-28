//! Packs the pages from docs/ into the program, and gives it an icon.
use std::{env, fmt::Write, fs, path::Path};

/// Pictures and the clip that only the website shows.
const LEFT_OUT: [&str; 10] =
    ["demo.jpg", "demo.mp4", "card.png", "banner.png", "home.png", "studio.png", "speed.png", "stickers.png", "export.png", "saved.png"];

fn main() {
    let docs = Path::new(&env::var("CARGO_MANIFEST_DIR").unwrap()).join("../docs").canonicalize().unwrap();
    println!("cargo:rerun-if-changed={}", docs.display());
    let mut list = String::from("pub static FILES: &[(&str, &[u8])] = &[\n");
    pack(&docs, "", &mut list);
    list.push_str("];\n");
    fs::write(Path::new(&env::var("OUT_DIR").unwrap()).join("files.rs"), list).unwrap();

    println!("cargo:rerun-if-changed=icon.ico");
    winresource::WindowsResource::new()
        .set_icon("icon.ico")
        .set("ProductName", "Compressly")
        .set("FileDescription", "Compressly")
        .compile()
        .unwrap();
}

fn pack(folder: &Path, inside: &str, list: &mut String) {
    for entry in fs::read_dir(folder).unwrap() {
        let path = entry.unwrap().path();
        let name = path.file_name().unwrap().to_str().unwrap().to_owned();
        if path.is_dir() {
            pack(&path, &format!("{inside}{name}/"), list);
        } else if !LEFT_OUT.contains(&name.as_str()) {
            writeln!(list, "    ({:?}, include_bytes!({:?})),", format!("{inside}{name}"), path.to_str().unwrap()).unwrap();
        }
    }
}
