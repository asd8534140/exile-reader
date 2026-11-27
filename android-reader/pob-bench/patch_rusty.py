#!/usr/bin/env python3
"""Benchmark-only patch for a CHECKED-OUT copy of meehl/rusty-path-of-building (MIT): makes it build as an Android NativeActivity
library (winit android-native-activity, android_main entry, PoB Lua tree unpacked from our bundled pob.zip, logcat logging).
Nothing here touches the app or the upstream repo. Usage: patch_rusty.py <rusty-dir>"""
import re, sys, os
d = sys.argv[1]
p = os.path.join(d, "Cargo.toml")
s = open(p, encoding="utf-8").read()
s = s.replace('winit = "0.30"', 'winit = { version = "0.30", features = ["android-native-activity"] }')
s = s.replace('arboard = { version = "3.6.1", default-features = false }', '')
s += '\n[target.\'cfg(not(target_os = "android"))\'.dependencies]\narboard = { version = "3.6.1", default-features = false }\n'
s = s.replace("[dependencies]", '[dependencies]\nopenssl = { version = "0.10", features = ["vendored"] }\nzip = { version = "2", default-features = false, features = ["deflate"] }\nandroid_logger = "0.14"', 1)
s += '''
[lib]
name = "rusty_pob"
path = "src/main.rs"
crate-type = ["cdylib"]

[package.metadata.android]
package = "tw.poepocket.pobbench"
assets = "assets-bench"
build_targets = ["aarch64-linux-android"]

[package.metadata.android.sdk]
min_sdk_version = 28
target_sdk_version = 34

[package.metadata.android.application]
label = "PoB Bench"

[package.metadata.android.application.activity]
orientation = "landscape"
config_changes = "orientation|keyboardHidden|screenSize|screenLayout|smallestScreenSize|uiMode"
'''
open(p, "w", encoding="utf-8").write(s)
# app.rs: winit's KeyEventExtModifierSupplement does not exist on Android -> use KeyEvent.text there
a = os.path.join(d, "src", "app.rs")
at = open(a, encoding="utf-8").read()
at = re.sub(r"^\s*platform::modifier_supplement::KeyEventExtModifierSupplement,\s*\n", "", at, count=1, flags=re.M)
at = at.replace("if let Some(text) = event.text_with_all_modifiers()", 'if let Some(text) = key_text(&event)', 1)
at += """
#[cfg(not(target_os = "android"))]
fn key_text(event: &winit::event::KeyEvent) -> Option<winit::keyboard::SmolStr> {
    use winit::platform::modifier_supplement::KeyEventExtModifierSupplement;
    event.text_with_all_modifiers().map(|t| t.into())
}
#[cfg(target_os = "android")]
fn key_text(event: &winit::event::KeyEvent) -> Option<winit::keyboard::SmolStr> {
    event.text.clone()
}
"""
open(a, "w", encoding="utf-8").write(at)
# touch -> mouse (single finger): without this the Android build receives no input at all
at = open(a, encoding="utf-8").read()
anchor = "            WindowEvent::CursorEntered { .. } => {"
assert anchor in at, "CursorEntered anchor not found"
touch = """            #[cfg(target_os = "android")]
            WindowEvent::Touch(touch) => {
                use winit::event::{MouseButton, TouchPhase};
                let pos = PhysicalPoint::new(touch.location.x as f32, touch.location.y as f32);
                self.handle_event(StageEvent::MouseMoved { pos });
                match touch.phase {
                    TouchPhase::Started => self.handle_event(StageEvent::MouseDown { button: MouseButton::Left }),
                    TouchPhase::Ended | TouchPhase::Cancelled => self.handle_event(StageEvent::MouseUp { button: MouseButton::Left }),
                    TouchPhase::Moved => {}
                }
                self.request_redraw();
            }
"""
at = at.replace(anchor, touch + anchor, 1)
open(a, "w", encoding="utf-8").write(at)
# pob.rs: Args::parse() exits the process (prints Usage) because Android has no argv -> no import URL there
pb = os.path.join(d, "src", "pob.rs")
pt = open(pb, encoding="utf-8").read()
old = """        let args = Args::parse();
        let args_table = lua.create_sequence_from(std::iter::once(args.import_url))?;"""
new = """        let import_url: Option<String> = if cfg!(target_os = "android") { None } else { Args::parse().import_url };
        let args_table = lua.create_sequence_from(std::iter::once(import_url))?;"""
assert old in pt, "pob.rs Args::parse block not found"
open(pb, "w", encoding="utf-8").write(pt.replace(old, new, 1))
# clipboard: arboard has no Android backend -> a stub with the same surface (clipboard falls back to the in-app buffer)
c = os.path.join(d, "src", "clipboard.rs")
ct = open(c, encoding="utf-8").read()
ct = """#[cfg(target_os = "android")]
mod arboard {
    pub struct Clipboard;
    impl Clipboard {
        pub fn new() -> Result<Self, String> { Err("no system clipboard on android (benchmark)".into()) }
        pub fn set_text(&mut self, _t: String) -> Result<(), ()> { Ok(()) }
        pub fn get_text(&mut self) -> Result<String, ()> { Err(()) }
    }
}
""" + ct
open(c, "w", encoding="utf-8").write(ct)
m = os.path.join(d, "src", "main.rs")
t = open(m, encoding="utf-8").read()
t += r'''

#[cfg(target_os = "android")]
fn extract_zip(zp: &Path, dir: &Path) -> anyhow::Result<()> {
    let mut zip = zip::ZipArchive::new(std::io::BufReader::new(std::fs::File::open(zp)?))?;
    for i in 0..zip.len() {
        let mut f = zip.by_index(i)?;
        let Some(rel) = f.enclosed_name() else { continue };
        let out = dir.join(rel);
        if f.is_dir() {
            std::fs::create_dir_all(&out)?;
        } else {
            if let Some(parent) = out.parent() {
                std::fs::create_dir_all(parent)?;
            }
            let mut o = std::fs::File::create(&out)?;
            std::io::copy(&mut f, &mut o)?;
        }
    }
    Ok(())
}

#[cfg(target_os = "android")]
fn unpack_pob(dir: &Path, app: &winit::platform::android::activity::AndroidApp) -> anyhow::Result<()> {
    // PoB data is NOT inside the APK: the diagnostics page downloads pob-core.zip (small) and optionally
    // pob-images.zip (large) into <files>. Each zip is unpacked here once and then deleted.
    let core = dir.join("pob-core.zip");
    let marker = dir.join("core-v3.done");
    let ready = marker.exists();
    if !ready {
        if !core.exists() {
            // the core zip (~19 MB) ships inside the APK (assets/pob-core.zip)
            let name = std::ffi::CString::new("pob-core.zip")?;
            let mut asset = app.asset_manager().open(&name).ok_or_else(|| anyhow::anyhow!("asset pob-core.zip missing"))?;
            let mut o = std::fs::File::create(&core)?;
            std::io::copy(&mut asset, &mut o)?;
        }
        let _ = std::fs::remove_dir_all(dir.join("src"));
        extract_zip(&core, dir)?;
        anyhow::ensure!(dir.join("src").join("lua").join("xml.lua").exists(), "core zip is missing src/lua/xml.lua");
        let _ = std::fs::remove_file(&core);
        std::fs::write(&marker, b"ok")?;
    }
    let img = dir.join("pob-images.zip");
    if img.exists() {
        extract_zip(&img, dir)?;
        let _ = std::fs::remove_file(&img);
    }
    Ok(())
}

#[cfg(target_os = "android")]
#[unsafe(no_mangle)]
fn android_main(android_app: winit::platform::android::activity::AndroidApp) {
    use winit::platform::android::EventLoopBuilderExtAndroid;
    android_logger::init_once(
        android_logger::Config::default().with_max_level(log::LevelFilter::Info).with_tag("PobBench"),
    );
    let t0 = std::time::Instant::now();
    pob_trace("android_main entered");
    std::panic::set_hook(Box::new(|info| {
        pob_trace(&format!("PANIC: {info}"));
        log::error!("PANIC: {info}");
    }));
    let dir = android_app.internal_data_path().expect("internal data path");
    pob_trace(&format!("data dir {dir:?}"));
    if let Err(e) = unpack_pob(&dir, &android_app) {
        log::error!("unpack failed: {e:?}");
        pob_trace(&format!("unpack failed: {e:?}"));
        return;
    }
    log::info!("PobBench unpack {} ms", t0.elapsed().as_millis());
    pob_trace(&format!("unpacked {} ms", t0.elapsed().as_millis()));
    let _ = std::env::set_current_dir(&dir);
    let script_dir = find_nearby_launch_script();
    log::info!("PobBench script_dir={script_dir:?}");
    let mut app = match App::new(crate::args::Game::Poe1, script_dir) {
        Ok(a) => a,
        Err(e) => {
            log::error!("App::new failed: {e:?}");
            pob_trace(&format!("App::new failed: {e:?}"));
            return;
        }
    };
    log::info!("PobBench App::new {} ms", t0.elapsed().as_millis());
    pob_trace(&format!("App::new ok {} ms", t0.elapsed().as_millis()));
    pob_trace("building event loop");
    let event_loop = EventLoop::with_user_event().with_android_app(android_app).build().unwrap();
    pob_trace("running event loop");
    if let Err(e) = event_loop.run_app(&mut app) {
        log::error!("event loop ended: {e:?}");
        pob_trace(&format!("event loop ended: {e:?}"));
    }
    pob_trace("event loop returned");
}

#[cfg(all(target_os = "android", target_arch = "aarch64"))]
#[unsafe(no_mangle)]
pub unsafe extern "C" fn __clear_cache(start: *mut u8, end: *mut u8) {
    // LuaJIT's JIT calls __clear_cache (compiler-rt/libgcc). The NDK link did not provide it -> dlopen failed on the phone.
    use core::arch::asm;
    let ctr: u64;
    unsafe { asm!("mrs {}, ctr_el0", out(reg) ctr) };
    let dline = 4usize << ((ctr >> 16) & 0xf);
    let iline = 4usize << (ctr & 0xf);
    let end = end as usize;
    let mut a = (start as usize) & !(dline - 1);
    while a < end {
        unsafe { asm!("dc cvau, {}", in(reg) a) };
        a += dline;
    }
    unsafe { asm!("dsb ish") };
    let mut a = (start as usize) & !(iline - 1);
    while a < end {
        unsafe { asm!("ic ivau, {}", in(reg) a) };
        a += iline;
    }
    unsafe { asm!("dsb ish", "isb") };
}

#[cfg(target_os = "android")]
fn pob_trace(msg: &str) {
    use std::io::Write;
    let secs = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
    if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open("/data/data/tw.poepocket.pobbench/files/pob-trace.txt") {
        let _ = writeln!(f, "[{secs}] {msg}");
    }
}
'''
open(m, "w", encoding="utf-8").write(t)
print("patched", d)
