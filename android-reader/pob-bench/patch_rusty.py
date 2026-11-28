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
s = s.replace("[dependencies]", '[dependencies]\nopenssl = { version = "0.10", features = ["vendored"] }\nzip = { version = "2", default-features = false, features = ["deflate"] }\nandroid_logger = "0.14"\nserde_json = "1"', 1)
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
# Android lifecycle: leaving the app destroys the native window; winit calls resumed() again and rusty built a brand-new
# GraphicsContext (empty texture table) while PoB believed its textures were already uploaded -> panic. Keep the
# device/renderer and only re-attach a new surface to the new window.
gp = os.path.join(d, "src", "gfx.rs")
gt = open(gp, encoding="utf-8").read()
g1 = "pub struct GraphicsContext {\n"
assert g1 in gt, "gfx struct anchor"
gt = gt.replace(g1, g1 + "    instance: wgpu::Instance,\n", 1)
g2 = "        Ok(Self {\n            surface,"
assert g2 in gt, "gfx Ok(Self) anchor"
gt = gt.replace(g2, "        Ok(Self {\n            instance,\n            surface,", 1)
g3 = "    pub fn resize(&mut self, width: u32, height: u32) {"
assert g3 in gt, "gfx resize anchor"
gt = gt.replace(g3, """    #[cfg(target_os = "android")]
    pub fn recreate_surface(&mut self, window: Arc<Window>) -> anyhow::Result<()> {
        self.surface = self.instance.create_surface(Arc::clone(&window))?;
        self.window = window;
        let size = self.window.inner_size();
        self.is_surface_configured = false;
        self.resize(size.width, size.height);
        Ok(())
    }

""" + g3, 1)
open(gp, "w", encoding="utf-8").write(gt)
ap = os.path.join(d, "src", "app.rs")
atx = open(ap, encoding="utf-8").read()
a1 = "        self.gfx_context = Some(pollster::block_on(GraphicsContext::new(window))?);"
assert a1 in atx, "app gfx_context anchor"
atx = atx.replace(a1, """        #[cfg(target_os = "android")]
        if let Some(gfx) = self.gfx_context.as_mut() {
            gfx.recreate_surface(Arc::clone(&window))?;
            self.needs_reconfigure = true;
            gfx.window.request_redraw();
            return Ok(());
        }
""" + a1, 1)
open(ap, "w", encoding="utf-8").write(atx)
# diagnostics for phones whose GPU/driver cannot run PoB's renderer: record WHY graphics init failed and which GPU it was
ap_diag = os.path.join(d, "src", "app.rs")
atd = open(ap_diag, encoding="utf-8").read()
e1 = "        if let Err(err) = self.create_window(event_loop) {\n            log::error!(\"{err}\");\n            event_loop.exit();"
assert e1 in atd, "resumed error anchor"
atd = atd.replace(e1, "        if let Err(err) = self.create_window(event_loop) {\n            log::error!(\"{err}\");\n            #[cfg(target_os = \"android\")]\n            crate::pob_trace(&format!(\"graphics init failed: {err:#}\"));\n            event_loop.exit();", 1)
open(ap_diag, "w", encoding="utf-8").write(atd)
gp_diag = os.path.join(d, "src", "gfx.rs")
gtd = open(gp_diag, encoding="utf-8").read()
g_anchor = "        let required_features = wgpu::Features::TEXTURE_COMPRESSION_BC"
assert g_anchor in gtd, "gfx required_features anchor"
gtd = gtd.replace(g_anchor, """        #[cfg(target_os = "android")]
        {
            let info = adapter.get_info();
            crate::pob_trace(&format!("gpu: {} | backend {:?} | driver {} {}", info.name, info.backend, info.driver, info.driver_info));
            crate::pob_trace(&format!("gpu limits: array layers {} | binding array {} | sampled images/stage {}", adapter.limits().max_texture_array_layers, adapter.limits().max_binding_array_elements_per_shader_stage, adapter.limits().max_sampled_textures_per_shader_stage));
        }
""" + g_anchor, 1)
open(gp_diag, "w", encoding="utf-8").write(gtd)
# GPUs without BC texture compression (Mali etc.): do not require the feature, decode BC textures to RGBA8 on the CPU instead
gp_bc = os.path.join(d, "src", "gfx.rs")
gbt = open(gp_bc, encoding="utf-8").read()
b_anchor = "        let required_limits = wgpu::Limits {"
assert b_anchor in gbt, "gfx required_limits anchor"
gbt = gbt.replace(b_anchor, """        #[cfg(target_os = "android")]
        let required_features = if adapter.features().contains(wgpu::Features::TEXTURE_COMPRESSION_BC) {
            required_features
        } else {
            crate::android_input::BC_SUPPORTED.store(false, std::sync::atomic::Ordering::SeqCst);
            crate::pob_trace("GPU has no BC texture compression: BC textures are decoded to RGBA8 on the CPU");
            required_features - wgpu::Features::TEXTURE_COMPRESSION_BC
        };
""" + b_anchor, 1)
open(gp_bc, "w", encoding="utf-8").write(gbt)
ip_bc = os.path.join(d, "src", "renderer", "image.rs")
ibt = open(ip_bc, encoding="utf-8").read()
i_anchor = "fn load_compressed_dds<P: AsRef<Path>>(path: P) -> anyhow::Result<ImageData> {\n"
assert i_anchor in ibt, "image load_compressed_dds anchor"
ibt = ibt.replace(i_anchor, i_anchor + """    #[cfg(target_os = "android")]
    if !crate::android_input::BC_SUPPORTED.load(std::sync::atomic::Ordering::SeqCst) {
        return load_dds_as_rgba8(path.as_ref());
    }
""", 1)
ibt += """

/// Decodes every surface (all array layers and mip levels, in file order) of a .dds.zst to RGBA8 on the CPU.
#[cfg(target_os = "android")]
fn load_dds_as_rgba8(path: &Path) -> anyhow::Result<ImageData> {
    let file = std::fs::File::open(path)?;
    let file_len = file.metadata().ok().map(|m| m.len());
    let reader = zstd::Decoder::new(file)?;
    let options = dds::header::ParseOptions::new_permissive(file_len);
    let mut decoder = dds::Decoder::new_with_options(reader, &options)?;
    let (width, height, array_layers, mipmap_count) = {
        let h = decoder.header();
        (h.width(), h.height(), h.array_size(), h.mipmap_count())
    };
    let mut bytes = Vec::new();
    while !decoder.is_done() {
        let size = decoder.surface_info().map(|i| i.size()).ok_or_else(|| anyhow::anyhow!("dds: missing surface"))?;
        let mut buf = vec![0u8; size.width as usize * size.height as usize * 4];
        let view = dds::ImageViewMut::new(&mut buf, size, dds::ColorFormat::RGBA_U8)
            .ok_or_else(|| anyhow::anyhow!("dds: bad surface buffer"))?;
        decoder.read_surface(view)?;
        bytes.extend_from_slice(&buf);
    }
    Ok(ImageData {
        format: wgpu::TextureFormat::Rgba8Unorm,
        width,
        height,
        array_layers,
        mipmap_count,
        data_order: DataOrder::LayerMajor,
        bytes,
    })
}
"""
open(ip_bc, "w", encoding="utf-8").write(ibt)
# app.rs: share the window with the paste watcher and feed queued characters into PoB on every redraw
at2 = open(a, encoding="utf-8").read()
w1 = "        self.stage.set_window(Arc::clone(&window));"
assert w1 in at2, "set_window anchor"
at2 = at2.replace(w1, w1 + """
        #[cfg(target_os = "android")]
        {
            *crate::android_input::WINDOW.lock().unwrap_or_else(|e| e.into_inner()) = Some(Arc::clone(&window));
            crate::pob_trace("window created");
        }""", 1)
r1 = '                profiling::scope!("RedrawRequested");'
assert r1 in at2, "RedrawRequested anchor"
at2 = at2.replace(r1, r1 + """
                #[cfg(target_os = "android")]
                {
                    {
                        static FIRST: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(true);
                        if FIRST.swap(false, std::sync::atomic::Ordering::SeqCst) {
                            crate::pob_trace("first redraw");
                        }
                    }
                    for ch in crate::android_input::drain() {
                        self.handle_event(StageEvent::CharacterInput { ch });
                    }
                    use crate::android_input::{COMBOS, HELD};
                    if crate::android_input::LONG_PRESS.swap(false, std::sync::atomic::Ordering::SeqCst) {
                        COMBOS.lock().unwrap_or_else(|e| e.into_inner()).push_back("C:v");
                    }
                    let mode = crate::android_input::take_paste_mode();
                    if mode != 0 {
                        crate::pob_trace(&format!("input command mode {mode}"));
                        let mut q = COMBOS.lock().unwrap_or_else(|e| e.into_inner());
                        match mode {
                            1 => q.push_back("C:v"),
                            2 => {
                                q.push_back("C:a");
                                q.push_back("C:v");
                            }
                            3 => {
                                q.push_back("C:a");
                                q.push_back("K:Backspace");
                            }
                            _ => q.push_back("K:Escape"),
                        }
                    }
                    // PoB queues key events and handles them in the next frame, evaluating IsKeyDown("CTRL") THEN:
                    // so the keys must stay held until that frame has run (they are released right after update below)
                    let mut held = HELD.lock().unwrap_or_else(|e| e.into_inner());
                    if held.is_none() {
                        let next = COMBOS.lock().unwrap_or_else(|e| e.into_inner()).pop_front();
                        if let Some(c) = next {
                            self.android_press(c);
                            *held = Some(c);
                        }
                    }
                }""", 1)
at2 += """
#[cfg(target_os = "android")]
impl App {
    fn android_keys(c: &str) -> (bool, winit::keyboard::Key) {
        use winit::keyboard::{Key, NamedKey, SmolStr};
        if let Some(ch) = c.strip_prefix("C:") {
            (true, Key::Character(SmolStr::new(ch)))
        } else {
            match c {
                "K:Backspace" => (false, Key::Named(NamedKey::Backspace)),
                _ => (false, Key::Named(NamedKey::Escape)),
            }
        }
    }

    /// Presses Ctrl+<key> / <key> and leaves it held (see the comment where this is called).
    fn android_press(&mut self, c: &str) {
        let (ctrl, key) = Self::android_keys(c);
        if ctrl {
            // PoB's IsKeyDown("CTRL") looks at the pressed-key set (Named::Control), not at the modifier state
            self.handle_event(StageEvent::ModifiersChanged { state: winit::keyboard::ModifiersState::CONTROL });
            self.handle_event(StageEvent::KeyDown { key: winit::keyboard::Key::Named(winit::keyboard::NamedKey::Control) });
        }
        self.handle_event(StageEvent::KeyDown { key });
    }

    fn android_release(&mut self, c: &str) {
        let (ctrl, key) = Self::android_keys(c);
        self.handle_event(StageEvent::KeyUp { key });
        if ctrl {
            self.handle_event(StageEvent::KeyUp { key: winit::keyboard::Key::Named(winit::keyboard::NamedKey::Control) });
            self.handle_event(StageEvent::ModifiersChanged { state: winit::keyboard::ModifiersState::empty() });
        }
    }
}
"""
open(a, "w", encoding="utf-8").write(at2)
# measure every Lua frame: a long paste/parse shows up in the diagnostics trace as "slow frame"
at3 = open(a, encoding="utf-8").read()
u1 = """                let FrameOutput {
                    render_job,
                    request_redraw,
                } = match self.frame(inhibit_elision) {"""
assert u1 in at3, "frame anchor"
at3 = at3.replace(u1, """                #[cfg(target_os = "android")]
                crate::android_input::busy_begin("frame (Lua OnFrame)");
                #[cfg(target_os = "android")]
                crate::android_input::frame_tick();
                let frame_result = self.frame(inhibit_elision);
                #[cfg(target_os = "android")]
                {
                    crate::android_input::busy_end();
                    // PoB has now processed the queued key events (IsKeyDown(CTRL) was true during the frame): release the keys
                    let c = crate::android_input::HELD.lock().unwrap_or_else(|e| e.into_inner()).take();
                    if let Some(c) = c {
                        self.android_release(c);
                        if !crate::android_input::COMBOS.lock().unwrap_or_else(|e| e.into_inner()).is_empty() {
                            self.request_redraw();
                        }
                    }
                }
                let FrameOutput {
                    render_job,
                    request_redraw,
                } = match frame_result {""", 1)
# also time each event handed to PoB (Ctrl+V, clicks...)
he = "        if let Err(err) = self.stage.handle_event(event) {"
assert he in at3, "handle_event anchor"
at3 = at3.replace(he, """        #[cfg(target_os = "android")]
        crate::android_input::busy_begin("input event");
        let ev_result = self.stage.handle_event(event);
        #[cfg(target_os = "android")]
        crate::android_input::busy_end();
        if let Err(err) = ev_result {""", 1)
open(a, "w", encoding="utf-8").write(at3)
# touch -> mouse: one finger = left button / drag, two fingers = pinch zoom (mouse wheel notches at the pinch centre)
at = open(a, encoding="utf-8").read()
anchor = "            WindowEvent::CursorEntered { .. } => {"
assert anchor in at, "CursorEntered anchor not found"
touch_arm = """            #[cfg(target_os = "android")]
            WindowEvent::Touch(touch) => {
                for e in touch_input::handle(&touch) {
                    self.handle_event(e);
                }
                if crate::android_input::TAP_END.swap(false, std::sync::atomic::Ordering::SeqCst) {
                    crate::android_input::flush_pending();
                }
                self.request_redraw();
            }
"""
at = at.replace(anchor, touch_arm + anchor, 1)
at += r"""
#[cfg(target_os = "android")]
mod touch_input {
    use super::*;
    use std::sync::Mutex;
    use winit::event::{MouseButton, TouchPhase};

    struct State {
        fingers: Vec<(u64, f64, f64)>,
        pinching: bool,
        last_dist: f64,
        accum: f64,
        in_tree: bool,
        scale0: f32,
        dist0: f64,
        last_cy: f64,
        scroll_accum: f64,
        scale_changed: bool,
        pan_ok: bool,
        panning: bool,
        deferred_down: bool,
        start: (f64, f64),
        pan_accum: f64,
        last_py: f64,
        down_at: Option<std::time::Instant>,
        rc: bool,
        rc_id: u64,
    }
    static STATE: Mutex<State> = Mutex::new(State {
        fingers: Vec::new(),
        pinching: false,
        last_dist: 0.0,
        accum: 0.0,
        in_tree: false,
        scale0: 1.4,
        dist0: 1.0,
        last_cy: 0.0,
        scroll_accum: 0.0,
        scale_changed: false,
        pan_ok: false,
        panning: false,
        deferred_down: false,
        start: (0.0, 0.0),
        pan_accum: 0.0,
        last_py: 0.0,
        down_at: None,
        rc: false,
        rc_id: 0,
    });
    const PAN_STEP: f64 = 30.0; // one mouse-wheel notch per this many pixels of one-finger drag
    const STEP_PX: f64 = 45.0; // one mouse-wheel notch per this many pixels of pinch

    fn mv(x: f64, y: f64) -> StageEvent {
        StageEvent::MouseMoved { pos: PhysicalPoint::new(x as f32, y as f32) }
    }

    pub fn handle(t: &winit::event::Touch) -> Vec<StageEvent> {
        crate::android_input::note_touch();
        let mut st = STATE.lock().unwrap_or_else(|e| e.into_inner());
        let (x, y) = (t.location.x, t.location.y);
        crate::android_input::note_touch_xy(x as f32, y as f32);
        let mut out = Vec::new();
        match t.phase {
            TouchPhase::Started => {
                st.fingers.retain(|f| f.0 != t.id);
                st.fingers.push((t.id, x, y));
                if st.rc {
                    return out; // a third finger during a right click: ignore
                }
                if st.fingers.len() == 1 {
                    st.pinching = false;
                    st.rc = false;
                    st.down_at = Some(std::time::Instant::now());
                    st.pan_ok = !crate::android_input::point_in_tree(x as f32, y as f32);
                    st.panning = false;
                    st.start = (x, y);
                    st.pan_accum = 0.0;
                    st.last_py = y;
                    crate::android_input::press_begin(x, y);
                    out.push(mv(x, y));
                    // preview mode: a touch on the passive tree only hovers (tooltip); the click is sent only if the finger starts dragging (pan)
                    st.deferred_down = !st.pan_ok && crate::android_input::tree_preview();
                    if !st.deferred_down {
                        out.push(StageEvent::MouseDown { button: MouseButton::Left });
                    }
                } else if st.fingers.len() == 2
                    && !st.pinching
                    && !st.panning
                    && st.down_at.map(|d| d.elapsed().as_millis() >= 300).unwrap_or(false)
                    && (st.fingers[0].1 - st.start.0).hypot(st.fingers[0].2 - st.start.1) < 14.0
                {
                    // first finger held still, second finger taps = right click at the first finger's position
                    let (px, py) = (st.fingers[0].1, st.fingers[0].2);
                    crate::android_input::press_cancel();
                    if !st.deferred_down {
                        out.push(mv(-100.0, -100.0)); // release off-target so the held left press does not click
                        out.push(StageEvent::MouseUp { button: MouseButton::Left });
                    }
                    st.deferred_down = false;
                    out.push(mv(px, py));
                    out.push(StageEvent::MouseDown { button: MouseButton::Right });
                    st.rc = true;
                    st.rc_id = t.id;
                    crate::pob_trace("two-finger right click");
                } else if st.fingers.len() == 2 {
                    crate::android_input::press_cancel();
                    if !st.pinching && !st.deferred_down {
                        out.push(StageEvent::MouseUp { button: MouseButton::Left }); // cancel the one-finger press
                    }
                    st.deferred_down = false;
                    st.pinching = true;
                    let (a, b) = (st.fingers[0], st.fingers[1]);
                    st.last_dist = ((a.1 - b.1).powi(2) + (a.2 - b.2).powi(2)).sqrt();
                    st.accum = 0.0;
                    let (cx, cy) = ((a.1 + b.1) / 2.0, (a.2 + b.2) / 2.0);
                    st.in_tree = crate::android_input::point_in_tree(cx as f32, cy as f32);
                    st.scale0 = crate::android_input::ui_scale();
                    st.dist0 = st.last_dist.max(1.0);
                    st.last_cy = cy;
                    st.scroll_accum = 0.0;
                    st.scale_changed = false;
                }
            }
            TouchPhase::Moved => {
                if let Some(f) = st.fingers.iter_mut().find(|f| f.0 == t.id) {
                    f.1 = x;
                    f.2 = y;
                }
                if st.rc {
                    return out;
                }
                if st.pinching && st.fingers.len() >= 2 && st.in_tree {
                    // passive tree: pinch = mouse-wheel zoom around the pinch centre
                    let (a, b) = (st.fingers[0], st.fingers[1]);
                    let d = ((a.1 - b.1).powi(2) + (a.2 - b.2).powi(2)).sqrt();
                    st.accum += d - st.last_dist;
                    st.last_dist = d;
                    out.push(mv((a.1 + b.1) / 2.0, (a.2 + b.2) / 2.0));
                    while st.accum >= STEP_PX {
                        out.push(StageEvent::MouseWheel { delta: 1.0 });
                        st.accum -= STEP_PX;
                    }
                    while st.accum <= -STEP_PX {
                        out.push(StageEvent::MouseWheel { delta: -1.0 });
                        st.accum += STEP_PX;
                    }
                } else if st.pinching && st.fingers.len() >= 2 {
                    // everywhere else: pinch = zoom the whole UI, two-finger drag = scroll (mouse wheel over the pinch centre)
                    let (a, b) = (st.fingers[0], st.fingers[1]);
                    let d = ((a.1 - b.1).powi(2) + (a.2 - b.2).powi(2)).sqrt();
                    let (cx, cy) = ((a.1 + b.1) / 2.0, (a.2 + b.2) / 2.0);
                    let new_scale = (st.scale0 * (d / st.dist0) as f32).clamp(0.7, 3.5);
                    if (new_scale - crate::android_input::ui_scale()).abs() > 0.01 {
                        crate::android_input::set_ui_scale(new_scale);
                        st.scale_changed = true;
                    }
                    out.push(mv(cx, cy));
                    st.scroll_accum += cy - st.last_cy;
                    st.last_cy = cy;
                    while st.scroll_accum >= STEP_PX {
                        out.push(StageEvent::MouseWheel { delta: 1.0 });
                        st.scroll_accum -= STEP_PX;
                    }
                    while st.scroll_accum <= -STEP_PX {
                        out.push(StageEvent::MouseWheel { delta: -1.0 });
                        st.scroll_accum += STEP_PX;
                    }
                } else if !st.pinching && st.fingers.len() == 1 {
                    // one-finger drag outside the tree = scroll the page under the finger (mouse wheel), unless the touch started on a scroll bar knob / slider
                    if st.pan_ok
                        && !st.panning
                        && !crate::android_input::NO_PAN.load(std::sync::atomic::Ordering::SeqCst)
                        && (x - st.start.0).hypot(y - st.start.1) > 24.0
                    {
                        st.panning = true;
                        st.last_py = y;
                        st.pan_accum = 0.0;
                        crate::android_input::press_cancel();
                        out.push(mv(x, y));
                        out.push(StageEvent::MouseUp { button: MouseButton::Left }); // end the press without a click
                    }
                    if st.deferred_down {
                        if (x - st.start.0).hypot(y - st.start.1) > 14.0 {
                            // it is a drag: now press the button at the start point so PoB pans the tree
                            st.deferred_down = false;
                            out.push(mv(st.start.0, st.start.1));
                            out.push(StageEvent::MouseDown { button: MouseButton::Left });
                            crate::android_input::press_move(x, y);
                            out.push(mv(x, y));
                        } else {
                            out.push(mv(x, y)); // keep the hover (tooltip) under the finger
                        }
                    } else if st.panning {
                        out.push(mv(x, y));
                        st.pan_accum += y - st.last_py;
                        st.last_py = y;
                        while st.pan_accum >= PAN_STEP {
                            out.push(StageEvent::MouseWheel { delta: 1.0 });
                            st.pan_accum -= PAN_STEP;
                        }
                        while st.pan_accum <= -PAN_STEP {
                            out.push(StageEvent::MouseWheel { delta: -1.0 });
                            st.pan_accum += PAN_STEP;
                        }
                    } else {
                        crate::android_input::press_move(x, y);
                        out.push(mv(x, y));
                    }
                }
            }
            TouchPhase::Ended | TouchPhase::Cancelled => {
                st.fingers.retain(|f| f.0 != t.id);
                if st.rc {
                    if t.id == st.rc_id {
                        st.rc_id = u64::MAX;
                        out.push(StageEvent::MouseUp { button: MouseButton::Right });
                    }
                    if st.fingers.is_empty() {
                        st.rc = false;
                        st.pinching = false;
                        st.panning = false;
                        crate::android_input::press_cancel();
                    }
                    return out;
                }
                if st.fingers.is_empty() {
                    if st.panning {
                        st.panning = false; // the press was already released when panning began
                        crate::android_input::press_cancel();
                    } else if st.deferred_down {
                        // preview tap on the tree: leave the cursor on the node so its tooltip stays; no click
                        st.deferred_down = false;
                        crate::android_input::press_cancel();
                        out.push(mv(x, y));
                    } else if !st.pinching {
                        let tap = crate::android_input::press_end();
                        crate::android_input::TAP_END.store(tap, std::sync::atomic::Ordering::SeqCst);
                        out.push(mv(x, y));
                        out.push(StageEvent::MouseUp { button: MouseButton::Left });
                    } else {
                        crate::android_input::press_cancel();
                        if st.scale_changed {
                            crate::android_input::save_ui_scale();
                            st.scale_changed = false;
                        }
                    }
                    st.pinching = false;
                }
            }
        }
        out
    }
}
"""
open(a, "w", encoding="utf-8").write(at)
# ---- display-layer translation (English -> zh-Hant-TW): hook the three text APIs, CJK fallback font, font loading
fp = os.path.join(d, "src", "fonts.rs")
ft = open(fp, encoding="utf-8").read()
f1 = "impl FontData {\n"
assert f1 in ft, "FontData impl anchor"
ft = ft.replace(f1, f1 + "    pub fn from_owned(font_data: Vec<u8>) -> Self {\n        Self { data: std::borrow::Cow::Owned(font_data) }\n    }\n\n", 1)
open(fp, "w", encoding="utf-8").write(ft)

ap2 = os.path.join(d, "src", "app.rs")
a2 = open(ap2, encoding="utf-8").read()
g1 = "    definitions.generic_families.insert(\n        parley::GenericFamily::Monospace,"
assert g1 in a2, "font definitions anchor"
a2 = a2.replace(g1, """    #[cfg(target_os = "android")]
    if let Ok(bytes) = std::fs::read("/data/data/tw.poepocket.pobbench/files/lang/zh-font.otf") {
        definitions.font_data.insert("noto-sans-tc".to_owned(), Arc::new(FontData::from_owned(bytes)));
    }

""" + g1, 1)
open(ap2, "w", encoding="utf-8").write(a2)

tp = os.path.join(d, "src", "pob", "api", "text.rs")
tt = open(tp, encoding="utf-8").read()
t1 = "    let text = str_from_stack!(state, 6);\n"
assert t1 in tt, "draw_string text anchor"
tt = tt.replace(t1, t1 + "    let text_tr = crate::i18n::tr(text);\n    let text: &str = &text_tr;\n", 1)
t2 = "    let text = str_from_stack!(state, 3);\n"
assert t2 in tt, "get_string_width text anchor"
tt = tt.replace(t2, t2 + "    let text_tr = crate::i18n::tr_measure(text);\n    let text: &str = &text_tr;\n", 1)
t3 = "    let font_type = font_type.parse::<PoBFontType>()?;\n\n    let (job, offset_map) ="
assert t3 in tt, "cursor index anchor"
tt = tt.replace(t3, "    let font_type = font_type.parse::<PoBFontType>()?;\n    let text = crate::i18n::tr_measure(&text).into_owned();\n\n    let (job, offset_map) =", 1)
t4 = "    };\n\n    // NOTE: This is just an approximation and was chosen based on how it looks."
assert t4 in tt, "font family anchor"
tt = tt.replace(t4, """    };
    // CJK glyphs are not in the PoB fonts: fall back to the bundled Noto Sans TC subset
    let font_family = match (font_family, crate::i18n::FAMILY.get()) {
        (FontFamily::Single(name), Some(zh)) => FontFamily::List(Cow::Owned(vec![
            name,
            FontFamilyName::Named(Cow::Owned(zh.clone())),
        ])),
        (other, _) => other,
    };

    // NOTE: This is just an approximation and was chosen based on how it looks.""", 1)
open(tp, "w", encoding="utf-8").write(tt)
# TLS: libcurl on the phone has no CA bundle (SSL error 60 "unable to get local issuer certificate") -> point every easy handle at a bundled Mozilla CA file
ep = os.path.join(d, "src", "pob", "modules", "luacurl", "easy.rs")
et = open(ep, encoding="utf-8").read()
assert et.count("Easy::new()") == 2, "expected two Easy::new() calls in luacurl/easy.rs"
et = et.replace("Easy::new()", "make_easy()")
et = et.replace("/// Helper for constructing a `mlua::Error::BadArgument`", """/// New curl handle; on Android it uses the CA bundle shipped in the APK (assets/lang/cacert.pem -> <files>/lang/cacert.pem).
fn make_easy() -> Easy {
    let mut e = Easy::new();
    #[cfg(target_os = "android")]
    {
        // CA bundle is compiled into the binary (no dependence on a file path); fall back to the unpacked file
        static CA: &[u8] = include_bytes!(concat!(env!("CARGO_MANIFEST_DIR"), "/assets-bench/lang/cacert.pem"));
        static ONCE: std::sync::Once = std::sync::Once::new();
        let r = e.ssl_cainfo_blob(CA);
        ONCE.call_once(|| crate::pob_trace(&format!("curl CA blob {} bytes: {:?}", CA.len(), r.as_ref().err().map(|x| x.to_string()))));
        if r.is_err() {
            let _ = e.cainfo("/data/data/tw.poepocket.pobbench/files/lang/cacert.pem");
        }
    }
    e
}

/// Helper for constructing a `mlua::Error::BadArgument`""", 1)
open(ep, "w", encoding="utf-8").write(et)
# renderer: textures that failed to load must not panic the whole app (fall back to the dummy texture)
rp = os.path.join(d, "src", "renderer.rs")
rt = open(rp, encoding="utf-8").read()
o1 = ".map(|id| &self.textures[id].view)"
assert o1 in rt, "renderer view anchor"
rt = rt.replace(o1, ".map(|id| &self.textures.get(id).unwrap_or(&self.textures[&DUMMY_TEXTURE_ID]).view)", 1)
o2 = ".get(&self.textures[id].options)"
assert o2 in rt, "renderer sampler anchor"
rt = rt.replace(o2, ".get(&self.textures.get(id).unwrap_or(&self.textures[&DUMMY_TEXTURE_ID]).options)", 1)
open(rp, "w", encoding="utf-8").write(rt)
# UI scale: default 1.4 (system scale ~2.6 makes PoB's dense UI far too big on a phone); Diag page writes ui-scale.txt
wp = os.path.join(d, "src", "window.rs")
wt = open(wp, encoding="utf-8").read()
o3 = "        self.scale_factor_override.unwrap_or(self.scale_factor)"
assert o3 in wt, "window scale anchor"
wt = wt.replace(o3, """        #[cfg(target_os = "android")]
        if let Some(s) = crate::android_ui_scale() {
            return ScaleFactor::new(s);
        }
""" + o3, 1)
open(wp, "w", encoding="utf-8").write(wt)
# pob.rs: Args::parse() exits the process (prints Usage) because Android has no argv -> no import URL there
pb = os.path.join(d, "src", "pob.rs")
pt = open(pb, encoding="utf-8").read()
old = """        let args = Args::parse();
        let args_table = lua.create_sequence_from(std::iter::once(args.import_url))?;"""
new = """        let import_url: Option<String> = if cfg!(target_os = "android") { None } else { Args::parse().import_url };
        let args_table = lua.create_sequence_from(std::iter::once(import_url))?;"""
assert old in pt, "pob.rs Args::parse block not found"
pt = pt.replace(old, new, 1)
# Lua global AndroidTextInput(text, multiline): PoB's (patched) EditControl:OnFocusGained calls it so Java can open a text dialog
reg = "        api::register_globals(&lua)?;"
assert reg in pt, "register_globals anchor"
pt = pt.replace(reg, reg + """
        #[cfg(target_os = "android")]
        {
            let f = lua.create_function(
                |_, (text, multiline, x, y, w, h): (Option<String>, Option<bool>, Option<f32>, Option<f32>, Option<f32>, Option<f32>)| {
                    let rect = match (x, y, w, h) {
                        (Some(x), Some(y), Some(w), Some(h)) => Some((x, y, w, h)),
                        _ => None,
                    };
                    crate::android_input::request_text_input(text.unwrap_or_default(), multiline.unwrap_or(false), rect);
                    Ok(())
                },
            )?;
            let tree = lua.create_function(|_, (x, y, w, h): (f32, f32, f32, f32)| {
                crate::android_input::set_tree_rect(x, y, w, h);
                Ok(())
            })?;
            lua.globals().set("AndroidTreeRect", tree)?;
            let np = lua.create_function(|_, ()| {
                crate::android_input::NO_PAN.store(true, std::sync::atomic::Ordering::SeqCst);
                Ok(())
            })?;
            lua.globals().set("AndroidNoPan", np)?;
            let es = lua.create_function(|_, (x, y, w, h): (f32, f32, f32, f32)| {
                crate::android_input::set_edit_rect(x, y, w, h);
                Ok(())
            })?;
            lua.globals().set("AndroidEditSeen", es)?;
            lua.globals().set("AndroidTextInput", f)?;
            let tr = lua.create_function(|_, msg: String| {
                crate::pob_trace(&format!("lua: {msg}"));
                Ok(())
            })?;
            lua.globals().set("AndroidTrace", tr)?;
        }""", 1)
open(pb, "w", encoding="utf-8").write(pt)
# clipboard: arboard has no Android backend -> a stub with the same surface (clipboard falls back to the in-app buffer)
c = os.path.join(d, "src", "clipboard.rs")
ct = open(c, encoding="utf-8").read()
ct = """#[cfg(target_os = "android")]
mod arboard {
    // Android clipboard bridge through two small files that PobActivity (Java) syncs with the system clipboard:
    //   clip-out.txt  PoB -> system (Java copies it into the Android clipboard)
    //   clip-in.txt   system -> PoB (Java refreshes it whenever the window gains focus or the paste button is pressed)
    const DIR: &str = "/data/data/tw.poepocket.pobbench/files/";
    pub struct Clipboard;
    impl Clipboard {
        pub fn new() -> Result<Self, String> { Ok(Self) }
        pub fn set_text(&mut self, t: String) -> Result<(), ()> {
            let _ = std::fs::write(format!("{DIR}clip-in.txt"), &t);
            let tmp = format!("{DIR}clip-out.tmp");
            if std::fs::write(&tmp, &t).is_ok() {
                let _ = std::fs::rename(&tmp, format!("{DIR}clip-out.txt"));
            }
            Ok(())
        }
        pub fn get_text(&mut self) -> Result<String, ()> {
            std::fs::read_to_string(format!("{DIR}clip-in.txt")).map_err(|_| ())
        }
    }
}
""" + ct
open(c, "w", encoding="utf-8").write(ct)
m = os.path.join(d, "src", "main.rs")
t = open(m, encoding="utf-8").read()
t += r'''

pub mod i18n {
    //! Display-layer translation: PoB keeps working with English strings; only what is DRAWN/measured is replaced.
    //! Strings that start with \u{1} (set by the patched EditControl for user-typed text) are never translated.
    use std::borrow::Cow;
    use std::collections::{HashMap, HashSet};
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::sync::{Mutex, OnceLock};

    pub static ENABLED: AtomicBool = AtomicBool::new(false);
    pub static FAMILY: OnceLock<String> = OnceLock::new();
    static DICT: OnceLock<HashMap<String, String>> = OnceLock::new();
    /// "patterns" entries keyed by the English template with every number replaced by '#': "+# to Strength" -> "+# 力量"
    static PATTERNS: OnceLock<HashMap<String, String>> = OnceLock::new();
    /// true when some pattern keeps a literal number next to a '#', so partial-literal keys must be tried
    static MIXED: AtomicBool = AtomicBool::new(false);
    static MISSING: Mutex<Option<HashSet<String>>> = Mutex::new(None);
    static MISSING_DIRTY: AtomicBool = AtomicBool::new(false);

    pub fn init(files: &std::path::Path) {
        let lang = files.join("lang");
        let mut map = HashMap::new();
        let mut pats: HashMap<String, String> = HashMap::new();
        // built-in pack first, then the user's private pack (<files>/lang-user, imported from a ZIP) overrides it
        for dir in [lang.clone(), files.join("lang-user")] {
            let Ok(rd) = std::fs::read_dir(&dir) else { continue };
            let mut paths: Vec<_> = rd.flatten().map(|e| e.path()).collect();
            paths.sort();
            for path in paths {
                if path.extension().and_then(|x| x.to_str()) != Some("json") || path.file_name().and_then(|x| x.to_str()) == Some("MANIFEST.json") {
                    continue;
                }
                let Ok(text) = std::fs::read_to_string(&path) else { continue };
                let Ok(v) = serde_json::from_str::<serde_json::Value>(&text) else { continue };
                if let Some(obj) = v.get("exact").and_then(|x| x.as_object()) {
                    for (k, val) in obj {
                        if let Some(zh) = val.as_str() {
                            map.insert(k.clone(), zh.to_string());
                        }
                    }
                }
                if let Some(arr) = v.get("patterns").and_then(|x| x.as_array()) {
                    for e in arr {
                        if let (Some(en), Some(zh)) = (e.get("en").and_then(|x| x.as_str()), e.get("zh").and_then(|x| x.as_str())) {
                            if en.contains('#') {
                                if en.bytes().any(|c| c.is_ascii_digit()) {
                                    MIXED.store(true, Ordering::Relaxed);
                                }
                                pats.insert(en.to_string(), zh.to_string());
                            } else {
                                // no placeholder: a plain exact line with fixed numbers
                                map.entry(en.to_string()).or_insert_with(|| zh.to_string());
                            }
                        }
                    }
                }
            }
        }
        crate::pob_trace(&format!("language pack: {} entries", map.len()));
        crate::pob_trace(&format!("language patterns: {} entries", pats.len()));
        let _ = DICT.set(map);
        let _ = PATTERNS.set(pats);
        if let Ok(name) = std::fs::read_to_string(lang.join("zh-font.name")) {
            let name = name.trim().to_string();
            if !name.is_empty() {
                let _ = FAMILY.set(name);
            }
        }
        let on = std::fs::read_to_string(files.join("lang.txt")).map(|t| t.trim() != "en").unwrap_or(true);
        ENABLED.store(on, Ordering::SeqCst);
    }

    fn split_color_prefix(s: &str) -> usize {
        let b = s.as_bytes();
        let mut i = 0;
        loop {
            if i + 1 < b.len() && b[i] == b'^' {
                if b[i + 1].is_ascii_digit() {
                    i += 2;
                    continue;
                }
                if (b[i + 1] == b'x' || b[i + 1] == b'X') && i + 8 <= b.len() && b[i + 2..i + 8].iter().all(|c| c.is_ascii_hexdigit()) {
                    i += 8;
                    continue;
                }
            }
            break;
        }
        i
    }

    pub fn tr(s: &str) -> Cow<'_, str> {
        if let Some(rest) = s.strip_prefix('\u{1}') {
            return Cow::Borrowed(rest);
        }
        if !ENABLED.load(Ordering::Relaxed) {
            return Cow::Borrowed(s);
        }
        let Some(dict) = DICT.get() else { return Cow::Borrowed(s) };
        let split = split_color_prefix(s);
        let (prefix, rest) = s.split_at(split);
        if rest.is_empty() {
            return Cow::Borrowed(s);
        }
        if let Some(zh) = dict.get(rest) {
            return Cow::Owned(format!("{prefix}{zh}"));
        }
        if let Some(z) = label_tr(dict, rest) {
            return Cow::Owned(format!("{prefix}{z}"));
        }
        if let Some(pats) = PATTERNS.get() {
            if !pats.is_empty() {
                if let Some(z) = pattern_tr(pats, rest, MIXED.load(Ordering::Relaxed)) {
                    return Cow::Owned(format!("{prefix}{z}"));
                }
            }
        }
        // item lines are drawn as "<name>, <base type>" (e.g. "The Covenant, Spidersilk Robe"): translate both halves
        if let Some(z) = compose(dict, rest) {
            return Cow::Owned(format!("{prefix}{z}"));
        }
        note_missing(rest);
        Cow::Borrowed(s)
    }

    /// "Current build:  Imported build" / "Body Armour:" : the label up to the first ':' has an entry (with or without the colon), the rest is dynamic text kept as is.
    fn label_tr(dict: &HashMap<String, String>, rest: &str) -> Option<String> {
        if rest.len() > 160 || rest.contains("://") {
            return None;
        }
        let c = rest.find(':')?;
        if c == 0 || c > 48 {
            return None;
        }
        let mut label = &rest[..c];
        let tail = &rest[c + 1..];
        // a colour escape may sit between the label and the colon ("Socket Group^7:")
        let cl = color_len_before(label, label.len());
        let esc = &label[label.len() - cl..];
        if cl > 0 {
            label = &label[..label.len() - cl];
        }
        let colon_key = format!("{label}{esc}:");
        let zh = if let Some(z) = dict.get(&colon_key).or_else(|| dict.get(&format!("{label}:"))) {
            z.clone()
        } else if let Some(z) = dict.get(label) {
            if z.ends_with('：') || z.ends_with(':') { z.clone() } else { format!("{z}：") }
        } else {
            return None;
        };
        if tail.is_empty() && !dict.contains_key(&colon_key) && esc.is_empty() {
            // plain "Label:" with only the bare label known
            return Some(zh);
        }
        Some(format!("{zh}{tail}"))
    }

    /// Splits text into literal pieces and number pieces (12, 1,364.9, 12.5, (10-20)); colour escapes (^7, ^xRRGGBB) are literals, never numbers.
    fn tokenize(s: &str) -> Vec<(bool, String)> {
        let b = s.as_bytes();
        let mut out: Vec<(bool, String)> = Vec::new();
        let mut lit = String::new();
        let mut i = 0;
        while i < b.len() {
            let cl = color_len_at(s, i);
            if cl > 0 {
                lit.push_str(&s[i..i + cl]);
                i += cl;
                continue;
            }
            let c = b[i];
            if c.is_ascii_digit() || (c == b'(' && i + 1 < b.len() && b[i + 1].is_ascii_digit()) {
                let start = i;
                let paren = c == b'(';
                let num = |mut k: usize| -> usize {
                    while k < b.len() && b[k].is_ascii_digit() {
                        k += 1;
                    }
                    // thousands separators: 1,364.9
                    while k + 3 < b.len() && b[k] == b',' && b[k + 1..k + 4].iter().all(|d| d.is_ascii_digit()) && (k + 4 >= b.len() || !b[k + 4].is_ascii_digit()) {
                        k += 4;
                    }
                    if k + 1 < b.len() && b[k] == b'.' && b[k + 1].is_ascii_digit() {
                        k += 1;
                        while k < b.len() && b[k].is_ascii_digit() {
                            k += 1;
                        }
                    }
                    k
                };
                let mut j = if paren { i + 1 } else { i };
                j = num(j);
                if paren {
                    if j < b.len() && b[j] == b'-' && j + 1 < b.len() && b[j + 1].is_ascii_digit() {
                        j = num(j + 1);
                    }
                    if j < b.len() && b[j] == b')' {
                        j += 1;
                    } else {
                        lit.push('(');
                        i += 1;
                        continue;
                    }
                }
                // a number glued to letters ("3rd", "x2y") is part of a word, not a value
                let before_alpha = start > 0 && b[start - 1].is_ascii_alphabetic();
                let after_alpha = j < b.len() && b[j].is_ascii_alphabetic();
                if before_alpha || after_alpha {
                    lit.push_str(&s[start..j]);
                } else {
                    if !lit.is_empty() {
                        out.push((false, std::mem::take(&mut lit)));
                    }
                    out.push((true, s[start..j].to_string()));
                }
                i = j;
            } else {
                let ch = s[i..].chars().next().unwrap();
                lit.push(ch);
                i += ch.len_utf8();
            }
        }
        if !lit.is_empty() {
            out.push((false, lit));
        }
        out
    }

    /// Builds the lookup key: numbers whose mask bit is set become '#', the others stay literal (fixed values such as "for 2 seconds").
    fn key_for(toks: &[(bool, String)], mask: u32) -> (String, Vec<String>) {
        let mut key = String::new();
        let mut nums = Vec::new();
        let mut n = 0;
        for (is_num, t) in toks {
            if *is_num {
                if mask & (1 << n) != 0 {
                    key.push('#');
                    nums.push(t.clone());
                } else {
                    key.push_str(t);
                }
                n += 1;
            } else {
                key.push_str(t);
            }
        }
        (key, nums)
    }

    fn fill(zh: &str, nums: &[String]) -> String {
        let mut out = String::with_capacity(zh.len() + 8);
        let mut seq = 0usize;
        let cs: Vec<char> = zh.chars().collect();
        let mut i = 0;
        while i < cs.len() {
            if cs[i] == '#' {
                out.push_str(nums.get(seq).map(|x| x.as_str()).unwrap_or("#"));
                seq += 1;
            } else if cs[i] == '{' {
                let mut j = i + 1;
                let mut n = String::new();
                while j < cs.len() && cs[j].is_ascii_digit() {
                    n.push(cs[j]);
                    j += 1;
                }
                if j < cs.len() && cs[j] == '}' && !n.is_empty() {
                    out.push_str(n.parse::<usize>().ok().and_then(|k| nums.get(k)).map(|x| x.as_str()).unwrap_or("#"));
                    i = j;
                } else {
                    out.push('{');
                }
            } else {
                out.push(cs[i]);
            }
            i += 1;
        }
        out
    }

    /// "+25 to Strength" -> "+25 力量" using a pattern ("+# to Strength" -> "+# 力量"); '{n}' in the translation picks the n-th number.
    /// Patterns may also keep some numbers literal ("for 2 seconds"): those are tried first (most specific) when the pack has any.
    fn pattern_tr(pats: &HashMap<String, String>, s: &str, mixed: bool) -> Option<String> {
        if s.len() > 200 || !s.bytes().any(|c| c.is_ascii_digit()) {
            return None;
        }
        let toks = tokenize(s);
        let n = toks.iter().filter(|t| t.0).count();
        if n == 0 || n > 6 {
            return None;
        }
        let all = (1u32 << n) - 1;
        if mixed && n > 1 {
            // most literals first (fewest '#'), never the all-'#' mask here
            let mut masks: Vec<u32> = (1..all).collect();
            masks.sort_by_key(|m| m.count_ones());
            for m in masks {
                let (k, nums) = key_for(&toks, m);
                if let Some(zh) = pats.get(&k) {
                    return Some(fill(zh, &nums));
                }
            }
        }
        let (k, nums) = key_for(&toks, all);
        pats.get(&k).map(|zh| fill(zh, &nums))
    }

    thread_local! {
        static QUIET: std::cell::Cell<bool> = std::cell::Cell::new(false);
    }

    /// Same as `tr`, but for measuring/cursor APIs: the text is not recorded in the "missing translations" list (fragments measured while wrapping are not real lines).
    pub fn tr_measure(s: &str) -> Cow<'_, str> {
        QUIET.with(|q| q.set(true));
        let r = tr(s);
        QUIET.with(|q| q.set(false));
        r
    }

    fn note_missing(rest: &str) {
        if QUIET.with(|q| q.get()) {
            return;
        }
        if rest.len() < 200 && rest.bytes().filter(|c| c.is_ascii_alphabetic()).count() >= 3 {
            let mut g = MISSING.lock().unwrap_or_else(|e| e.into_inner());
            let set = g.get_or_insert_with(HashSet::new);
            if set.len() < 4000 && set.insert(rest.to_string()) {
                MISSING_DIRTY.store(true, Ordering::Relaxed);
            }
        }
    }

    fn name_zh(dict: &HashMap<String, String>, n: &str) -> Option<String> {
        if let Some(z) = dict.get(n) {
            return Some(z.clone());
        }
        // league-modifier prefix has no entry yet: keep it in English and translate the item name after it
        n.strip_prefix("Foulborn ").and_then(|r| dict.get(r)).map(|z| format!("Foulborn {z}"))
    }

    /// Length of a PoB colour escape (^7 or ^xRRGGBB) starting at byte i, 0 if none.
    fn color_len_at(s: &str, i: usize) -> usize {
        let b = s.as_bytes();
        if i + 1 < b.len() && b[i] == b'^' {
            if b[i + 1].is_ascii_digit() {
                return 2;
            }
            if b[i + 1] == b'x' && i + 8 <= b.len() && b[i + 2..i + 8].iter().all(|c| c.is_ascii_hexdigit()) {
                return 8;
            }
        }
        0
    }

    /// Length of a colour escape that ends exactly at byte end, 0 if none.
    fn color_len_before(s: &str, end: usize) -> usize {
        if end >= 2 && color_len_at(s, end - 2) == 2 {
            return 2;
        }
        if end >= 8 && color_len_at(s, end - 8) == 8 {
            return 8;
        }
        0
    }

    fn strip_colors(t: &str) -> String {
        let mut out = String::new();
        let mut i = 0;
        while i < t.len() {
            let n = color_len_at(t, i);
            if n > 0 {
                i += n;
            } else {
                let ch = t[i..].chars().next().unwrap();
                out.push(ch);
                i += ch.len_utf8();
            }
        }
        out
    }

    /// Splits "<head><name><tail>": head = colour escapes / "(replacing "; tail = colour escapes, closing ")", " (Disabled)" style groups, socket colours " R-G-B".
    fn peel(seg: &str, close_paren: bool) -> (usize, usize) {
        let mut i = 0;
        loop {
            let n = color_len_at(seg, i);
            if n > 0 {
                i += n;
            } else if seg[i..].starts_with("(replacing ") {
                i += "(replacing ".len();
            } else {
                break;
            }
        }
        let mut j = seg.len();
        let mut close = close_paren;
        for _ in 0..8 {
            if j <= i {
                break;
            }
            let n = color_len_before(seg, j);
            if n > 0 && j - n >= i {
                j -= n;
                continue;
            }
            let cur = &seg[i..j];
            if cur.ends_with(')') {
                if close {
                    close = false;
                    j -= 1;
                    continue;
                }
                match cur.rfind(" (") {
                    Some(p) if p > 0 => {
                        j = i + p;
                        continue;
                    }
                    _ => break,
                }
            }
            match cur.rfind(' ') {
                Some(k) => {
                    let tok = strip_colors(&cur[k + 1..]);
                    if !tok.is_empty() && tok.chars().all(|c| "RGBWA-".contains(c)) {
                        j = i + k;
                        continue;
                    }
                    break;
                }
                None => break,
            }
        }
        (i, j)
    }

    /// "<name>, <name>, <name> R-B (Disabled)" style lines (item lists, socket groups, build summaries, "(replacing …)"): translate every segment on its own.
    fn compose(dict: &HashMap<String, String>, rest: &str) -> Option<String> {
        if rest.len() > 240 {
            return None;
        }
        let wrapped = rest.starts_with("(replacing ");
        let segs: Vec<&str> = rest.split(", ").collect();
        let last = segs.len() - 1;
        let mut any = false;
        let mut out: Vec<String> = Vec::new();
        for (n, seg) in segs.iter().enumerate() {
            let (i, j) = peel(seg, wrapped && n == last);
            let (head, name, tail) = (&seg[..i], &seg[i..j], &seg[j..]);
            let tail = tail.replace(" (Disabled)", "（停用）").replace(" (Active)", "（主要）");
            let head = head.replace("(replacing ", "(取代 ");
            if let Some(z) = name_zh(dict, name) {
                any = true;
                out.push(format!("{head}{z}{tail}"));
            } else if let Some(z) = name_zh(dict, seg) {
                any = true;
                out.push(z);
            } else {
                note_missing(name);
                out.push(seg.to_string());
            }
        }
        if any { Some(out.join("，")) } else { None }
    }

    /// Writes the strings that were drawn in English but have no translation (for the language-pack authors).
    pub fn flush_missing(files: &std::path::Path) {
        if !MISSING_DIRTY.swap(false, Ordering::Relaxed) {
            return;
        }
        let g = MISSING.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(set) = g.as_ref() {
            let mut v: Vec<&String> = set.iter().collect();
            v.sort();
            let text = v.iter().map(|s| s.replace('\n', "\\n")).collect::<Vec<_>>().join("\n");
            let _ = std::fs::write(files.join("untranslated.txt"), text);
        }
    }
}

#[cfg(target_os = "android")]
fn unpack_lang(dir: &Path, app: &winit::platform::android::activity::AndroidApp) {
    // small language assets (pack JSON, subset CJK font) are copied into <files>/lang on every start
    let _ = std::fs::create_dir_all(dir.join("lang"));
    for name in ["ui.json", "calculations.json", "zh-font.otf", "zh-font.name", "cacert.pem"] {
        let Ok(cname) = std::ffi::CString::new(format!("lang/{name}")) else { continue };
        if let Some(mut a) = app.asset_manager().open(&cname) {
            if let Ok(mut o) = std::fs::File::create(dir.join("lang").join(name)) {
                let _ = std::io::copy(&mut a, &mut o);
            }
        }
    }
}

#[cfg(target_os = "android")]
pub mod android_input {
    //! Text typed/pasted through PobActivity's overlay (and the soft keyboard) reaches PoB as character events.
    use std::collections::VecDeque;
    use std::sync::{Arc, Mutex};
    pub static QUEUE: Mutex<VecDeque<char>> = Mutex::new(VecDeque::new());
    pub static WINDOW: Mutex<Option<Arc<winit::window::Window>>> = Mutex::new(None);

    use std::sync::atomic::{AtomicU8, Ordering};
    /// 0 none, 1 = Ctrl+V, 2 = Ctrl+A then Ctrl+V (replace all), 3 = Ctrl+A then Backspace (clear)
    pub static PASTE_MODE: AtomicU8 = AtomicU8::new(0);
    pub fn take_paste_mode() -> u8 {
        PASTE_MODE.swap(0, Ordering::SeqCst)
    }

    /// Called by PoB's EditControl (patched OnFocusGained) so the Java side can open a text dialog.
    static T0: std::sync::OnceLock<std::time::Instant> = std::sync::OnceLock::new();
    static LAST_TOUCH_MS: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    fn now_ms() -> u64 {
        T0.get_or_init(std::time::Instant::now).elapsed().as_millis() as u64 + 10_000
    }
    /// Called on every touch so the text dialog opens only when the user tapped an edit box (not when PoB focuses one by itself).
    pub fn note_touch() {
        LAST_TOUCH_MS.store(now_ms(), Ordering::SeqCst);
    }

    /// A text-dialog request waits here until the finger is lifted: a quick tap opens the dialog, a long press pastes instead.
    static PENDING_INPUT: Mutex<Option<(String, bool)>> = Mutex::new(None);

    // ---- UI scale (live, changed by pinch outside the passive tree) and touch / tree geometry
    static UI_SCALE_BITS: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
    pub fn ui_scale() -> f32 {
        let b = UI_SCALE_BITS.load(Ordering::Relaxed);
        if b != 0 {
            return f32::from_bits(b);
        }
        let v = std::fs::read_to_string("/data/data/tw.poepocket.pobbench/files/ui-scale.txt")
            .ok()
            .and_then(|t| t.trim().parse::<f32>().ok())
            .unwrap_or(1.4)
            .clamp(0.7, 3.5);
        UI_SCALE_BITS.store(v.to_bits(), Ordering::Relaxed);
        v
    }
    pub fn set_ui_scale(v: f32) {
        UI_SCALE_BITS.store(v.clamp(0.7, 3.5).to_bits(), Ordering::Relaxed);
    }
    pub fn save_ui_scale() {
        let _ = std::fs::write("/data/data/tw.poepocket.pobbench/files/ui-scale.txt", format!("{:.2}", ui_scale()));
    }

    static LAST_TOUCH_XY: Mutex<(f32, f32)> = Mutex::new((0.0, 0.0));
    pub fn note_touch_xy(x: f32, y: f32) {
        *LAST_TOUCH_XY.lock().unwrap_or_else(|e| e.into_inner()) = (x, y);
    }
    static FRAME_NO: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    pub fn frame_tick() {
        FRAME_NO.fetch_add(1, Ordering::Relaxed);
    }
    static TREE_RECT: Mutex<Option<(f32, f32, f32, f32, u64)>> = Mutex::new(None);
    pub fn set_tree_rect(x: f32, y: f32, w: f32, h: f32) {
        *TREE_RECT.lock().unwrap_or_else(|e| e.into_inner()) = Some((x, y, w, h, FRAME_NO.load(Ordering::Relaxed)));
    }
    /// Is the (physical-pixel) point inside the passive tree viewport that was drawn in the current / previous frame?
    pub fn point_in_tree(px: f32, py: f32) -> bool {
        let s = ui_scale();
        let g = TREE_RECT.lock().unwrap_or_else(|e| e.into_inner());
        match *g {
            Some((x, y, w, h, f)) if f + 1 >= FRAME_NO.load(Ordering::Relaxed) => {
                let (lx, ly) = (px / s, py / s);
                lx >= x && lx <= x + w && ly >= y && ly <= y + h
            }
            _ => false,
        }
    }

    static EDIT_RECTS: Mutex<Vec<(f32, f32, f32, f32, u64)>> = Mutex::new(Vec::new());
    /// Every visible edit box reports its rectangle each frame (Lua EditControl:Draw).
    pub fn set_edit_rect(x: f32, y: f32, w: f32, h: f32) {
        let f = FRAME_NO.load(Ordering::Relaxed);
        let mut g = EDIT_RECTS.lock().unwrap_or_else(|e| e.into_inner());
        g.retain(|r| r.4 + 1 >= f);
        if g.len() < 200 {
            g.push((x, y, w, h, f));
        }
    }
    /// Is the (physical-pixel) point on an edit box that was drawn in the current / previous frame?
    pub fn point_in_edit(px: f32, py: f32) -> bool {
        let s = ui_scale();
        let (lx, ly) = (px / s, py / s);
        let f = FRAME_NO.load(Ordering::Relaxed);
        let g = EDIT_RECTS.lock().unwrap_or_else(|e| e.into_inner());
        g.iter().any(|&(x, y, w, h, fr)| fr + 1 >= f && lx >= x - 4.0 && lx <= x + w + 4.0 && ly >= y - 4.0 && ly <= y + h + 4.0)
    }

    pub fn request_text_input(text: String, multiline: bool, rect: Option<(f32, f32, f32, f32)>) {
        let age = now_ms().saturating_sub(LAST_TOUCH_MS.load(Ordering::SeqCst));
        if age > 900 {
            crate::pob_trace(&format!("edit focus ignored (no recent touch, {age} ms)"));
            return;
        }
        // the finger must actually be on the edit box (PoB also focuses boxes by itself, e.g. after tapping a dropdown)
        if let Some((x, y, w, h)) = rect {
            let (tx, ty) = *LAST_TOUCH_XY.lock().unwrap_or_else(|e| e.into_inner());
            let s = ui_scale();
            let (lx, ly) = (tx / s, ty / s);
            let pad = 6.0;
            if lx < x - pad || lx > x + w + pad || ly < y - pad || ly > y + h + pad {
                crate::pob_trace("edit focus ignored (touch is not on the edit box)");
                return;
            }
        }
        *PENDING_INPUT.lock().unwrap_or_else(|e| e.into_inner()) = Some((text, multiline));
    }

    /// Called after a short tap has been delivered to PoB: opens the Java dialog if an edit box asked for one.
    pub fn flush_pending() {
        let p = PENDING_INPUT.lock().unwrap_or_else(|e| e.into_inner()).take();
        if let Some((text, multiline)) = p {
            crate::pob_trace(&format!("text dialog requested ({} chars)", text.len()));
            let tmp = "/data/data/tw.poepocket.pobbench/files/input-req.tmp";
            if std::fs::write(tmp, format!("{}\n{}", if multiline { 1 } else { 0 }, text)).is_ok() {
                let _ = std::fs::rename(tmp, "/data/data/tw.poepocket.pobbench/files/input-req.txt");
            }
        }
    }

    // ---- long press = paste (Ctrl+V); detected by the watcher thread because a held finger produces no events
    struct Press {
        start: std::time::Instant,
        x: f64,
        y: f64,
        fired: bool,
    }
    static PRESS: Mutex<Option<Press>> = Mutex::new(None);
    pub static LONG_PRESS: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
    pub static TAP_END: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
    const LONG_MS: u128 = 450;

    /// Passive tree touch mode (file written by the overlay button): "alloc" = a tap clicks (allocates) the node, anything else = preview only (hover tooltip, no click)
    pub fn tree_preview() -> bool {
        std::fs::read_to_string("/data/data/tw.poepocket.pobbench/files/tree-mode.txt").map(|t| t.trim() != "alloc").unwrap_or(true)
    }

    /// false when the GPU has no BC (DXT/BPTC) texture compression (most Mali / PowerVR / Apple-class mobile GPUs): textures are then decoded on the CPU
    pub static BC_SUPPORTED: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(true);

    /// set by Lua when the touch landed on a control that needs a real drag (scroll bar knob, slider): then one-finger pan-scroll is off
    pub static NO_PAN: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

    pub fn press_begin(x: f64, y: f64) {
        NO_PAN.store(false, std::sync::atomic::Ordering::SeqCst);
        *PRESS.lock().unwrap_or_else(|e| e.into_inner()) = Some(Press { start: std::time::Instant::now(), x, y, fired: false });
    }
    pub fn press_move(x: f64, y: f64) {
        let mut g = PRESS.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(p) = g.as_mut() {
            if (p.x - x).hypot(p.y - y) > 14.0 {
                *g = None; // moved: it is a drag, not a long press
            }
        }
    }
    pub fn press_cancel() {
        *PRESS.lock().unwrap_or_else(|e| e.into_inner()) = None;
    }
    /// Finger lifted. Returns true when it was a short tap (no long press fired).
    pub fn press_end() -> bool {
        let p = PRESS.lock().unwrap_or_else(|e| e.into_inner()).take();
        match p {
            Some(p) => !p.fired && p.start.elapsed().as_millis() < LONG_MS + 50,
            None => false,
        }
    }
    fn check_long_press() -> bool {
        let mut g = PRESS.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(p) = g.as_mut() {
            if !p.fired && p.start.elapsed().as_millis() >= LONG_MS {
                p.fired = true;
                return true;
            }
        }
        false
    }

    // ---- busy tracking: how long PoB's Lua spends inside one event / one frame, and a live "STALLED" trace while it is stuck
    static BUSY_SINCE: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    static BUSY_LABEL: Mutex<&'static str> = Mutex::new("");
    static LAST_STALL_MS: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    static SLOW_COUNT: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
    pub fn busy_begin(label: &'static str) {
        *BUSY_LABEL.lock().unwrap_or_else(|e| e.into_inner()) = label;
        BUSY_SINCE.store(now_ms(), Ordering::SeqCst);
    }
    pub fn busy_end() {
        let since = BUSY_SINCE.swap(0, Ordering::SeqCst);
        if since != 0 {
            let ms = now_ms().saturating_sub(since);
            if ms >= 300 && SLOW_COUNT.fetch_add(1, Ordering::SeqCst) < 60 {
                let label = *BUSY_LABEL.lock().unwrap_or_else(|e| e.into_inner());
                crate::pob_trace(&format!("slow {label}: {ms} ms"));
            }
        }
    }
    fn check_stall() {
        let since = BUSY_SINCE.load(Ordering::SeqCst);
        if since == 0 {
            return;
        }
        let now = now_ms();
        let age = now.saturating_sub(since);
        if age >= 2000 && now.saturating_sub(LAST_STALL_MS.load(Ordering::SeqCst)) >= 2000 {
            LAST_STALL_MS.store(now, Ordering::SeqCst);
            let label = *BUSY_LABEL.lock().unwrap_or_else(|e| e.into_inner());
            crate::pob_trace(&format!("STALLED: PoB is still inside '{label}' after {age} ms"));
        }
    }

    /// Key combinations waiting to be pressed ("C:v" = Ctrl+V, "K:Backspace", "K:Escape") and the one currently held down.
    pub static COMBOS: Mutex<VecDeque<&'static str>> = Mutex::new(VecDeque::new());
    pub static HELD: Mutex<Option<&'static str>> = Mutex::new(None);

    pub fn drain() -> Vec<char> {
        let mut q = QUEUE.lock().unwrap_or_else(|e| e.into_inner());
        q.drain(..).collect()
    }

    /// Polls the small command files written by PobActivity and turns them into PoB input.
    pub fn start_watcher(dir: std::path::PathBuf) {
        std::thread::spawn(move || {
            let path = dir.join("paste-in.txt");
            let cmd = dir.join("paste-cmd.txt");
            let set = dir.join("input-set.txt");
            let mut tick: u64 = 0;
            loop {
                std::thread::sleep(std::time::Duration::from_millis(80));
                check_stall();
                tick += 1;
                if tick % 60 == 0 {
                    crate::i18n::flush_missing(&dir);
                }
                if let Ok(l) = std::fs::read_to_string(dir.join("lang-set.txt")) {
                    let _ = std::fs::remove_file(dir.join("lang-set.txt"));
                    let on = l.trim() != "en";
                    crate::i18n::ENABLED.store(on, Ordering::SeqCst);
                    crate::pob_trace(&format!("language switched: {}", if on { "zh-Hant-TW" } else { "English" }));
                    if let Some(w) = WINDOW.lock().unwrap_or_else(|e| e.into_inner()).as_ref() {
                        w.request_redraw();
                    }
                }
                let mut mode = 0u8;
                if check_long_press() {
                    PENDING_INPUT.lock().unwrap_or_else(|e| e.into_inner()).take();
                    let (tx, ty) = *LAST_TOUCH_XY.lock().unwrap_or_else(|e| e.into_inner());
                    // Ctrl+V outside an edit box makes PoB parse the clipboard as an item (very slow for a build code -> ANR), so only paste on an edit box
                    if point_in_edit(tx, ty) {
                        LONG_PRESS.store(true, Ordering::SeqCst);
                        crate::pob_trace("long press -> paste");
                        if let Some(w) = WINDOW.lock().unwrap_or_else(|e| e.into_inner()).as_ref() {
                            w.request_redraw();
                        }
                    } else {
                        crate::pob_trace("long press ignored (not on an edit box)");
                    }
                }
                if cmd.exists() {
                    let _ = std::fs::remove_file(&cmd);
                    mode = 1;
                }
                if dir.join("key-cmd.txt").exists() {
                    let _ = std::fs::remove_file(dir.join("key-cmd.txt"));
                    mode = 4;
                }
                if set.exists() {
                    let _ = std::fs::remove_file(&set);
                    let empty = std::fs::read_to_string(dir.join("clip-in.txt")).map(|t| t.is_empty()).unwrap_or(true);
                    mode = if empty { 3 } else { 2 };
                }
                if mode != 0 {
                    PASTE_MODE.store(mode, Ordering::SeqCst);
                    if let Some(w) = WINDOW.lock().unwrap_or_else(|e| e.into_inner()).as_ref() {
                        w.request_redraw();
                    }
                }
                if let Ok(text) = std::fs::read_to_string(&path) {
                    let _ = std::fs::remove_file(&path);
                    {
                        let mut q = QUEUE.lock().unwrap_or_else(|e| e.into_inner());
                        for ch in text.chars() {
                            q.push_back(ch);
                        }
                    }
                    if let Some(w) = WINDOW.lock().unwrap_or_else(|e| e.into_inner()).as_ref() {
                        w.request_redraw();
                    }
                }
            }
        });
    }
}

#[cfg(target_os = "android")]
pub fn android_ui_scale() -> Option<f32> {
    Some(android_input::ui_scale())
}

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
    // assets/pob-core.id = hash of the bundled core zip; when it differs from what was unpacked, unpack again (over the old files)
    let core_id = {
        use std::io::Read;
        let mut id = String::new();
        if let Ok(name) = std::ffi::CString::new("pob-core.id") {
            if let Some(mut a) = app.asset_manager().open(&name) {
                let _ = a.read_to_string(&mut id);
            }
        }
        id.trim().to_string()
    };
    let marker = dir.join("core.id");
    let ready = !core_id.is_empty() && std::fs::read_to_string(&marker).map(|t| t.trim() == core_id).unwrap_or(false);
    if !ready {
        if !core.exists() {
            // the core zip (~19 MB) ships inside the APK (assets/pob-core.zip)
            let name = std::ffi::CString::new("pob-core.zip")?;
            let mut asset = app.asset_manager().open(&name).ok_or_else(|| anyhow::anyhow!("asset pob-core.zip missing"))?;
            let mut o = std::fs::File::create(&core)?;
            std::io::copy(&mut asset, &mut o)?;
        }
        extract_zip(&core, dir)?;
        anyhow::ensure!(dir.join("src").join("lua").join("xml.lua").exists(), "core zip is missing src/lua/xml.lua");
        let _ = std::fs::remove_file(&core);
        std::fs::write(&marker, core_id.as_bytes())?;
    }
    // the minimal image set (UI + newest passive tree) ships inside the APK as assets/pob-images-min.zip
    let img_marker = dir.join("images-v1.done");
    let img = dir.join("pob-images.zip");
    if !img_marker.exists() && !img.exists() {
        if let Ok(name) = std::ffi::CString::new("pob-images-min.zip") {
            if let Some(mut asset) = app.asset_manager().open(&name) {
                let mut o = std::fs::File::create(&img)?;
                std::io::copy(&mut asset, &mut o)?;
            }
        }
    }
    if img.exists() {
        extract_zip(&img, dir)?;
        let _ = std::fs::remove_file(&img);
        std::fs::write(&img_marker, b"ok")?;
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
        std::process::exit(101);
    }));
    let dir = android_app.internal_data_path().expect("internal data path");
    pob_trace(&format!("data dir {dir:?}"));
    android_input::start_watcher(dir.to_path_buf());
    unpack_lang(&dir, &android_app);
    i18n::init(&dir);
    pob_trace(&format!("language: {}", if i18n::ENABLED.load(std::sync::atomic::Ordering::SeqCst) { "zh-Hant-TW" } else { "English" }));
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
