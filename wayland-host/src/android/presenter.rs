//! Where a window's frames go: the launcher's view (a TextureView's Surface the compositor posts
//! into) or the window's own layer (`OwnLayer`) once the launcher has promoted it.
//!
//! The launcher moves a window between them: it hands over the layer's parent with `setLayer`,
//! takes frames back to the view with `useView` while the window moves (the layer keeps showing
//! its last frame until the view has drawn), and lets the layer go with `setLayer(null)`.

use crate::geometry::Rect;

use super::own_layer::{LayerError, OwnLayer};
use super::window::{NativeWindow, PostTiming};

/// What became of a frame.
pub enum Posted {
    Shown(PostTiming),
    /// The window has no view nor layer to show it.
    Nowhere,
    /// Every layer buffer was busy: the frame runs again on the next tick.
    Busy,
}

/// Why a frame failed; the target that failed is let go.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Failed {
    /// The view's Surface (the platform's code): it waits for a new one.
    View(i32),
    /// The layer: the window goes back to its view and the launcher hears it.
    Layer(LayerError),
}

#[derive(Default)]
pub struct Presenter {
    view: Option<NativeWindow>,
    layer: Option<OwnLayer>,
    on_layer: bool,
}

impl Presenter {
    /// Whether a frame has anywhere to go.
    pub fn has_target(&self) -> bool {
        if self.on_layer {
            self.layer.is_some()
        } else {
            self.view.is_some()
        }
    }

    pub fn on_layer(&self) -> bool {
        self.on_layer && self.layer.is_some()
    }

    /// The view's Surface, replaced or taken away. True when frames go there now (it needs the
    /// held frame posted again).
    pub fn set_view(&mut self, view: Option<NativeWindow>) -> bool {
        self.view = view;
        !self.on_layer() && self.view.is_some()
    }

    /// A layer to present on from now on, or none (back to the view).
    pub fn set_layer(&mut self, layer: Option<OwnLayer>) {
        self.on_layer = layer.is_some();
        self.layer = layer;
    }

    /// Frames go to the view again; the layer stays as it is until `set_layer(None)`.
    pub fn use_view(&mut self) {
        self.on_layer = false;
    }

    /// The bytes the layer's buffers hold.
    pub fn layer_bytes(&self) -> u64 {
        self.layer.as_ref().map_or(0, |l| l.bytes())
    }

    /// Presents a `size` frame: `fill` gets the whole locked RGBA buffer, its stride in bytes,
    /// the size it may draw and the rectangle it must draw at least. `damage` is what changed since
    /// the last frame (None: all of it). A failed target is let go.
    pub fn present(
        &mut self,
        size: (i32, i32),
        opaque: bool,
        damage: Option<Rect>,
        fill: impl FnOnce(&mut [u8], usize, (usize, usize), Rect),
    ) -> Result<Posted, Failed> {
        if self.on_layer {
            if let Some(layer) = self.layer.as_mut() {
                let whole = (size.0.max(0) as usize, size.1.max(0) as usize);
                return match layer.present(size, opaque, damage, |dst, stride, copy| fill(dst, stride, whole, copy)) {
                    Ok(t) => Ok(Posted::Shown(t)),
                    Err(LayerError::Busy) => Ok(Posted::Busy),
                    Err(e) => {
                        self.set_layer(None);
                        Err(Failed::Layer(e))
                    }
                };
            }
        }
        let Some(view) = self.view.as_mut() else { return Ok(Posted::Nowhere) };
        match view.post_with(size.0, size.1, damage, fill) {
            Ok(t) => Ok(Posted::Shown(t)),
            Err(rc) => {
                self.view = None;
                Err(Failed::View(rc))
            }
        }
    }
}
