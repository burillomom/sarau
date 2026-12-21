use std::cell::RefCell;
use std::rc::Rc;
use std::time::Duration;

use gdk::prelude::DisplayExtManual;
use glib::object::ObjectExt;
use glib::translate::ToGlibPtr;
use gtk::prelude::{GtkWindowExt, WidgetExt};
use tauri::WebviewWindow;
use wayland_client::backend::{Backend, ObjectId};
use wayland_client::protocol::wl_display::WlDisplay;
use wayland_client::protocol::wl_registry::{self, WlRegistry};
use wayland_client::protocol::wl_surface::WlSurface;
use wayland_client::{Connection, Dispatch, EventQueue, Proxy, QueueHandle};
use wayland_protocols_wlr::layer_shell::v1::client::zwlr_layer_shell_v1::{
    Layer, ZwlrLayerShellV1,
};
use wayland_protocols_wlr::layer_shell::v1::client::zwlr_layer_surface_v1::{
    self, Anchor, KeyboardInteractivity, ZwlrLayerSurfaceV1,
};
use wayland_sys::client::wl_display;

const TOP_MARGIN: i32 = 8;
const SIDE_MARGIN: i32 = 16;

struct RegistryState {
    layer_shell: Option<ZwlrLayerShellV1>,
}

impl Dispatch<WlRegistry, ()> for RegistryState {
    fn event(
        state: &mut Self,
        registry: &WlRegistry,
        event: wl_registry::Event,
        _: &(),
        _: &Connection,
        qh: &QueueHandle<Self>,
    ) {
        if let wl_registry::Event::Global {
            name,
            interface,
            version,
        } = event
        {
            if interface == ZwlrLayerShellV1::interface().name && state.layer_shell.is_none() {
                let bind_ver = version.min(4).max(1);
                let shell: ZwlrLayerShellV1 = registry.bind(name, bind_ver, qh, ());
                state.layer_shell = Some(shell);
            }
        }
    }
}

impl Dispatch<ZwlrLayerShellV1, ()> for RegistryState {
    fn event(
        _: &mut Self,
        _: &ZwlrLayerShellV1,
        _: <ZwlrLayerShellV1 as Proxy>::Event,
        _: &(),
        _: &Connection,
        _: &QueueHandle<Self>,
    ) {
    }
}

struct SurfaceEventState {
    configured_once: bool,
    closed: bool,
}

impl Dispatch<ZwlrLayerSurfaceV1, ()> for SurfaceEventState {
    fn event(
        state: &mut Self,
        proxy: &ZwlrLayerSurfaceV1,
        event: zwlr_layer_surface_v1::Event,
        _: &(),
        _: &Connection,
        _: &QueueHandle<Self>,
    ) {
        match event {
            zwlr_layer_surface_v1::Event::Configure { serial, .. } => {
                proxy.ack_configure(serial);
                state.configured_once = true;
            }
            zwlr_layer_surface_v1::Event::Closed => {
                state.closed = true;
                eprintln!(
                    "[sarau] wayland_layer: layer surface closed by compositor; will rebind when output returns"
                );
            }
            _ => {}
        }
    }
}

struct LayerWindowState {
    position: String,
    width: u32,
    height: u32,
    conn: Connection,
    layer_shell: ZwlrLayerShellV1,
    event_queue: EventQueue<SurfaceEventState>,
    event_state: SurfaceEventState,
    layer_surface: Option<ZwlrLayerSurfaceV1>,
    wl_surface: Option<WlSurface>,
}

impl LayerWindowState {
    fn apply_layout(&self, ls: &ZwlrLayerSurfaceV1) {
        let (anchor, left_margin, right_margin) = match self.position.as_str() {
            "top-left" => (Anchor::Top | Anchor::Left, SIDE_MARGIN, 0),
            "top-right" => (Anchor::Top | Anchor::Right, 0, SIDE_MARGIN),
            _ => (Anchor::Top, 0, 0),
        };
        ls.set_anchor(anchor);
        ls.set_margin(TOP_MARGIN, right_margin, 0, left_margin);
        ls.set_exclusive_zone(0);
        ls.set_keyboard_interactivity(KeyboardInteractivity::None);
        ls.set_size(self.width.max(1), self.height.max(1));
    }

    fn ensure_custom_surface(gtk_win: &gtk::ApplicationWindow) {
        if let Some(gdk_win) = gtk_win.window() {
            let gdk_win_ptr: *mut gdk::ffi::GdkWindow = gdk_win.to_glib_none().0;
            unsafe {
                gdk_wayland_sys::gdk_wayland_window_set_use_custom_surface(gdk_win_ptr as *mut _);
            }
        }
    }

    fn bind_surface(&mut self, gtk_win: &gtk::ApplicationWindow) {
        self.destroy_layer_surface();
        Self::ensure_custom_surface(gtk_win);
        let Some(gdk_win) = gtk_win.window() else {
            return;
        };
        let gdk_ptr: *mut gdk::ffi::GdkWindow = gdk_win.to_glib_none().0;
        let wl_surface_ptr =
            unsafe { gdk_wayland_sys::gdk_wayland_window_get_wl_surface(gdk_ptr as *mut _) };
        if wl_surface_ptr.is_null() {
            eprintln!("[sarau] wayland_layer: gdk_wayland_window_get_wl_surface returned null");
            return;
        }
        let Ok(obj_id) = (unsafe {
            ObjectId::from_ptr(WlSurface::interface(), wl_surface_ptr as *mut _)
        }) else {
            eprintln!("[sarau] wayland_layer: failed to wrap wl_surface ObjectId");
            return;
        };
        let Ok(wl_surface) = WlSurface::from_id(&self.conn, obj_id) else {
            eprintln!("[sarau] wayland_layer: failed to construct WlSurface from id");
            return;
        };

        let qh = self.event_queue.handle();
        let ls = self.layer_shell.get_layer_surface(
            &wl_surface,
            None,
            Layer::Overlay,
            "sarau-island".into(),
            &qh,
            (),
        );
        self.apply_layout(&ls);
        self.event_state.configured_once = false;
        self.event_state.closed = false;
        wl_surface.commit();
        if let Err(err) = self.event_queue.roundtrip(&mut self.event_state) {
            eprintln!("[sarau] wayland_layer: initial roundtrip error: {err:?}");
        }
        let _ = self.conn.flush();
        self.layer_surface = Some(ls);
        self.wl_surface = Some(wl_surface);
        eprintln!(
            "[sarau] wayland_layer: bound Overlay surface ({}x{} @ {})",
            self.width, self.height, self.position
        );
    }

    fn destroy_layer_surface(&mut self) {
        if let Some(ls) = self.layer_surface.take() {
            ls.destroy();
            let _ = self.conn.flush();
        }
        // IMPORTANT: never destroy GTK's owned wl_surface — just drop our handle.
        if let Some(surf) = self.wl_surface.take() {
            std::mem::forget(surf);
        }
    }

    /// Updates layer-shell geometry BEFORE resizing GTK so KWin ACKs the Configure
    /// before GTK submits the resized buffer. Returns `true` if the compositor
    /// previously closed the surface and a hide+show rebind is needed.
    fn update_geometry(
        &mut self,
        gtk_win: &gtk::ApplicationWindow,
        position: &str,
        width: u32,
        height: u32,
    ) -> bool {
        self.position = position.to_owned();
        self.width = width.max(1);
        self.height = height.max(1);

        if self.event_state.closed {
            self.destroy_layer_surface();
            if gtk_win.display().n_monitors() > 0 && gtk_win.is_visible() {
                self.event_state.closed = false;
                return true;
            }
            return false;
        }

        if let (Some(ls), Some(surf)) = (&self.layer_surface, &self.wl_surface) {
            self.apply_layout(ls);
            surf.commit();
            let _ = self.event_queue.roundtrip(&mut self.event_state);
            let _ = self.conn.flush();
            if self.event_state.closed {
                self.destroy_layer_surface();
                if gtk_win.display().n_monitors() > 0 && gtk_win.is_visible() {
                    self.event_state.closed = false;
                    return true;
                }
                return false;
            }
        }

        gtk_win.set_size_request(self.width as i32, self.height as i32);
        gtk_win.resize(self.width as i32, self.height as i32);
        false
    }
}

impl Drop for LayerWindowState {
    fn drop(&mut self) {
        self.destroy_layer_surface();
    }
}

thread_local! {
    static ISLAND_LAYER: RefCell<Option<Rc<RefCell<LayerWindowState>>>> = const { RefCell::new(None) };
}

fn try_rebind_if_closed(state: &Rc<RefCell<LayerWindowState>>, gtk_win: &gtk::ApplicationWindow) {
    let should_rebind = {
        let Ok(mut st_guard) = state.try_borrow_mut() else {
            return;
        };
        let st = &mut *st_guard;
        let _ = st.event_queue.dispatch_pending(&mut st.event_state);
        let _ = st.conn.flush();
        if st.event_state.closed {
            st.destroy_layer_surface();
            if gtk_win.display().n_monitors() > 0 && gtk_win.is_visible() {
                st.event_state.closed = false;
                true
            } else {
                false
            }
        } else {
            false
        }
    };

    if should_rebind {
        eprintln!("[sarau] wayland_layer: output returned; rebinding Overlay surface");
        LayerWindowState::ensure_custom_surface(gtk_win);
        gtk_win.hide();
        gtk_win.show();
    }
}

/// Must be called from the main thread BEFORE the window is shown/mapped.
/// Returns `true` if `zwlr_layer_shell_v1` overlay mode was attached.
pub fn attach_island_layer(win: &WebviewWindow, position: &str, width: u32, height: u32) -> bool {
    let Ok(gtk_win) = win.gtk_window() else {
        return false;
    };
    let display = gtk_win.display();
    if !display.backend().is_wayland() {
        return false;
    }

    let gdk_display_ptr: *mut gdk::ffi::GdkDisplay = display.to_glib_none().0;
    let wl_display_ptr =
        unsafe { gdk_wayland_sys::gdk_wayland_display_get_wl_display(gdk_display_ptr as *mut _) };
    if wl_display_ptr.is_null() {
        return false;
    }

    let backend = unsafe { Backend::from_foreign_display(wl_display_ptr as *mut wl_display) };
    let conn = Connection::from_backend(backend);

    let mut reg_queue: EventQueue<RegistryState> = conn.new_event_queue();
    let reg_qh = reg_queue.handle();
    let wl_display: WlDisplay = conn.display();
    let _registry = wl_display.get_registry(&reg_qh, ());
    let mut reg_state = RegistryState { layer_shell: None };
    if reg_queue.roundtrip(&mut reg_state).is_err() {
        eprintln!("[sarau] wayland_layer: registry roundtrip failed");
        return false;
    }
    let Some(layer_shell) = reg_state.layer_shell else {
        eprintln!("[sarau] wayland_layer: compositor does not advertise zwlr_layer_shell_v1");
        return false;
    };

    gtk_win.set_decorated(false);
    gtk_win.set_accept_focus(false);
    gtk_win.set_skip_taskbar_hint(true);
    gtk_win.set_skip_pager_hint(true);
    gtk_win.set_resizable(false);
    gtk_win.set_size_request(width as i32, height as i32);
    gtk_win.resize(width as i32, height as i32);

    gtk_win.realize();
    if gtk_win.window().is_none() {
        return false;
    }
    LayerWindowState::ensure_custom_surface(&gtk_win);

    let event_queue: EventQueue<SurfaceEventState> = conn.new_event_queue();
    let state = Rc::new(RefCell::new(LayerWindowState {
        position: position.to_owned(),
        width,
        height,
        conn,
        layer_shell,
        event_queue,
        event_state: SurfaceEventState {
            configured_once: false,
            closed: false,
        },
        layer_surface: None,
        wl_surface: None,
    }));

    let state_for_map = Rc::clone(&state);
    gtk_win.connect_map(move |w| {
        state_for_map.borrow_mut().bind_surface(w);
    });

    let state_for_unmap = Rc::clone(&state);
    gtk_win.connect_unmap(move |_| {
        state_for_unmap.borrow_mut().destroy_layer_surface();
    });

    let screen = display.default_screen();
    let state_for_mon = Rc::clone(&state);
    let win_weak_mon = gtk_win.downgrade();
    let mon_handler_id = screen.connect_monitors_changed(move |_| {
        if let Some(w) = win_weak_mon.upgrade() {
            try_rebind_if_closed(&state_for_mon, &w);
        }
    });

    let state_for_destroy = Rc::clone(&state);
    let screen_for_destroy = screen.clone();
    let mon_handler_cell = Rc::new(RefCell::new(Some(mon_handler_id)));
    let mon_handler_for_destroy = Rc::clone(&mon_handler_cell);
    gtk_win.connect_destroy(move |_| {
        if let Some(hid) = mon_handler_for_destroy.borrow_mut().take() {
            screen_for_destroy.disconnect(hid);
        }
        state_for_destroy.borrow_mut().destroy_layer_surface();
        ISLAND_LAYER.with(|cell| {
            *cell.borrow_mut() = None;
        });
    });

    // Periodic non-blocking dispatch keeps configure events ACKed and recovers from DPMS/sleep.
    let state_for_pump = Rc::clone(&state);
    let win_weak_pump = gtk_win.downgrade();
    glib::timeout_add_local(Duration::from_millis(40), move || {
        let alive = ISLAND_LAYER.with(|cell| cell.borrow().is_some());
        if !alive {
            return glib::ControlFlow::Break;
        }
        let Some(w) = win_weak_pump.upgrade() else {
            return glib::ControlFlow::Break;
        };
        try_rebind_if_closed(&state_for_pump, &w);
        glib::ControlFlow::Continue
    });

    ISLAND_LAYER.with(|cell| {
        *cell.borrow_mut() = Some(state);
    });
    eprintln!("[sarau] wayland_layer: attached zwlr_layer_shell_v1 Overlay surface");
    true
}

/// Must be called from the main thread.
pub fn update_island_layer(win: &WebviewWindow, position: &str, width: u32, height: u32) -> bool {
    let Ok(gtk_win) = win.gtk_window() else {
        return false;
    };
    let result = ISLAND_LAYER.with(|cell| {
        let borrow = cell.borrow();
        if let Some(rc) = borrow.as_ref() {
            let needs_rebind = rc
                .borrow_mut()
                .update_geometry(&gtk_win, position, width, height);
            Some(needs_rebind)
        } else {
            None
        }
    });
    match result {
        Some(needs_rebind) => {
            if needs_rebind {
                eprintln!("[sarau] wayland_layer: rebinding closed Overlay surface on geometry update");
                LayerWindowState::ensure_custom_surface(&gtk_win);
                gtk_win.hide();
                gtk_win.show();
            }
            true
        }
        None => false,
    }
}
