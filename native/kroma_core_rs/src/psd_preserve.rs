//! Carries data the app does not model from the imported document into an exported one.
//!
//! Layers are matched by Photoshop layer id. Data that describes a layer's pixels (smart object
//! placement, vector mask) is only restored when those pixels are unchanged.

use std::borrow::Cow;

use crate::psd_adjust;
use crate::psd_doc::{decode_plane, Block, Document, Layer};

const METADATA_KEYS: [&[u8; 4]; 13] = [
    b"lclr", b"shmd", b"fxrp", b"lnsr", b"clbl", b"infx", b"knko", b"tsly", b"cust", b"artb",
    b"artd", b"lyvr", b"brst",
];
const PIXEL_BOUND_KEYS: [&[u8; 4]; 8] = [
    b"SoLd", b"SoLE", b"PlLd", b"vmsk", b"vsms", b"vstk", b"vogk", b"vscg",
];
const GLOBAL_KEYS: [&[u8; 4]; 9] = [
    b"lnk2", b"lnkD", b"lnkE", b"lnk3", b"Patt", b"Pat2", b"Pat3", b"cinf", b"Anno",
];
/// Thumbnails and layer selection/group state describe the old layer list.
const STALE_RESOURCES: [u16; 6] = [1024, 1026, 1033, 1036, 1069, 1072];
/// Guides and slices are in document pixels.
const SIZE_BOUND_RESOURCES: [u16; 2] = [1032, 1050];

/// Splits an image resource section into (id, whole padded block).
fn resources(data: &[u8]) -> Vec<(u16, &[u8])> {
    let mut out = Vec::new();
    let mut at = 0usize;
    while let Some(head) = data.get(at..at + 7) {
        if &head[..4] != b"8BIM" {
            break;
        }
        let id = u16::from_be_bytes([head[4], head[5]]);
        let name = (usize::from(head[6]) + 2) & !1;
        let size_at = at + 6 + name;
        let Some(size) = data.get(size_at..size_at + 4) else {
            break;
        };
        let size = u32::from_be_bytes([size[0], size[1], size[2], size[3]]) as usize;
        let Some(end) = size
            .checked_add(size % 2)
            .and_then(|s| s.checked_add(size_at + 4))
        else {
            break;
        };
        let Some(block) = data.get(at..end) else {
            break;
        };
        out.push((id, block));
        at = end;
    }
    out
}

fn merge_resources(original: &[u8], exported: &[u8], same_size: bool) -> Vec<u8> {
    let kept: Vec<_> = resources(original)
        .into_iter()
        .filter(|(id, _)| {
            !STALE_RESOURCES.contains(id) && (same_size || !SIZE_BOUND_RESOURCES.contains(id))
        })
        .collect();
    let mut out = Vec::new();
    for (id, block) in resources(exported) {
        if !kept.iter().any(|(k, _)| *k == id) {
            out.extend_from_slice(block);
        }
    }
    for (_, block) in kept {
        out.extend_from_slice(block);
    }
    out
}

struct Pixels {
    rect: [i64; 4],
    planes: [Option<Vec<u8>>; 4],
}

impl Pixels {
    fn read(layer: &Layer<'_>, psb: bool) -> Option<Self> {
        let mut planes: [Option<Vec<u8>>; 4] = Default::default();
        for channel in &layer.channels {
            if let Ok(slot @ 0..=3) = usize::try_from(channel.id + 1) {
                let (w, h) = layer.channel_size(channel.id);
                planes[slot] = Some(decode_plane(&channel.data, w, h, psb)?);
            }
        }
        Some(Self {
            rect: layer.rect.map(i64::from),
            planes,
        })
    }

    /// Alpha and premultiplied R, G, B at a document position.
    fn at(&self, x: i64, y: i64) -> [u8; 4] {
        let [top, left, bottom, right] = self.rect;
        if x < left || x >= right || y < top || y >= bottom {
            return [0; 4];
        }
        let index = ((y - top) * (right - left) + (x - left)) as usize;
        let get = |p: usize, default: u8| {
            self.planes[p]
                .as_ref()
                .and_then(|v| v.get(index).copied())
                .unwrap_or(default)
        };
        let a = get(0, 255);
        let premultiply = |v: u8| ((u16::from(v) * u16::from(a) + 127) / 255) as u8;
        [
            a,
            premultiply(get(1, 0)),
            premultiply(get(2, 0)),
            premultiply(get(3, 0)),
        ]
    }
}

fn same_pixels(a: &Layer<'_>, a_psb: bool, b: &Layer<'_>, b_psb: bool) -> bool {
    let (Some(a), Some(b)) = (Pixels::read(a, a_psb), Pixels::read(b, b_psb)) else {
        return false;
    };
    let top = a.rect[0].min(b.rect[0]);
    let left = a.rect[1].min(b.rect[1]);
    let bottom = a.rect[2].max(b.rect[2]);
    let right = a.rect[3].max(b.rect[3]);
    // Bounded: decode_plane already limited both planes.
    if (bottom - top).saturating_mul(right - left) > 1 << 29 {
        return false;
    }
    // Android bitmaps are premultiplied, so a round trip may move a colour by a step or two.
    let close = |p: [u8; 4], q: [u8; 4]| p[0] == q[0] && (1..4).all(|i| p[i].abs_diff(q[i]) <= 2);
    (top..bottom).all(|y| (left..right).all(|x| close(a.at(x, y), b.at(x, y))))
}

fn put<'a>(layer: &mut Layer<'a>, block: &Block<'a>) {
    match layer.blocks.iter_mut().find(|b| b.key == block.key) {
        Some(slot) => *slot = block.clone(),
        None => layer.blocks.push(block.clone()),
    }
}

/// Returns true when pixel-bound data had to be dropped.
fn merge_layer<'a>(old: &Layer<'a>, old_psb: bool, new: &mut Layer<'a>, new_psb: bool) -> bool {
    for block in &old.blocks {
        if METADATA_KEYS.contains(&&block.key) {
            put(new, block);
        }
    }
    let exported_adjustment = new
        .blocks
        .iter()
        .find(|b| psd_adjust::KEYS.contains(&&b.key))
        .map(|b| (b.key, psd_adjust::decode(&b.key, &b.data)));
    if let Some(block) = old.blocks.iter().find(|b| psd_adjust::KEYS.contains(&&b.key)) {
        // Modern brightness/contrast keeps its real values in `CgEd`, which the app cannot edit.
        let modern = old.blocks.iter().find(|b| &b.key == b"CgEd");
        let original = match modern {
            Some(_) => None,
            None => psd_adjust::decode(&block.key, &block.data),
        };
        let restore = match &exported_adjustment {
            Some((key, value)) => *key == block.key && original.is_some() && *value == original,
            // Unsupported by the app, so the user could not have changed it.
            None => original.is_none(),
        };
        if restore {
            put(new, block);
            if let Some(extra) = modern {
                put(new, extra);
            }
        }
    }
    let bound: Vec<_> = old
        .blocks
        .iter()
        .filter(|b| PIXEL_BOUND_KEYS.contains(&&b.key))
        .collect();
    if bound.is_empty() {
        return false;
    }
    if !same_pixels(old, old_psb, new, new_psb) {
        return true;
    }
    for block in bound {
        put(new, block);
    }
    false
}

/// Merges `original` into `exported`. Returns the number of layers that lost pixel-bound data.
pub fn preserve<'a>(original: &Document<'a>, exported: &mut Document<'a>) -> usize {
    let (old, new) = (original.header, exported.header);
    if old.color_mode != new.color_mode || old.depth != new.depth {
        return 0;
    }
    let same_size = (old.width, old.height) == (new.width, new.height);
    exported.resources = Cow::Owned(merge_resources(
        &original.resources,
        &exported.resources,
        same_size,
    ));
    for block in &original.global_blocks {
        if GLOBAL_KEYS.contains(&&block.key)
            && !exported.global_blocks.iter().any(|b| b.key == block.key)
        {
            exported.global_blocks.push(block.clone());
        }
    }
    if !same_size {
        return 0;
    }
    let mut used = vec![false; original.layers.len()];
    let mut dropped = 0;
    for layer in &mut exported.layers {
        let Some(id) = layer.id() else { continue };
        let found = original
            .layers
            .iter()
            .enumerate()
            .find(|(i, l)| !used[*i] && l.id() == Some(id));
        if let Some((i, source)) = found {
            used[i] = true;
            dropped += usize::from(merge_layer(source, old.psb, layer, new.psb));
        }
    }
    dropped
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::psd_doc::tests::{document, layer};
    use crate::psd_doc::{parse, Block};

    fn original() -> Document<'static> {
        let mut doc = document(vec![layer(3, [0, 0, 2, 2], 10, false)]);
        doc.layers[0].blocks.push(Block::new(b"SoLd", vec![1; 8]));
        doc.layers[0].blocks.push(Block::new(b"lclr", vec![2; 8]));
        doc.layers[0].blocks.push(Block::new(b"levl", vec![4; 8]));
        let mut icc = b"8BIM\x04\x0f\0\0\0\0\0\x02AB".to_vec();
        icc.extend_from_slice(b"8BIM\x04\x0c\0\0\0\0\0\x02CD");
        doc.resources = Cow::Owned(icc);
        doc
    }

    #[test]
    fn unchanged_layer_gets_everything_back() {
        let old = original();
        let mut new = document(vec![layer(3, [0, 0, 2, 2], 10, false)]);
        new.global_blocks.clear();
        assert_eq!(preserve(&old, &mut new), 0);
        for key in [b"SoLd", b"lclr", b"levl"] {
            assert_eq!(new.layers[0].block(key), old.layers[0].block(key));
        }
        assert_eq!(new.global_blocks, old.global_blocks);
        // ICC profile kept, stale thumbnail (1036) dropped.
        assert_eq!(resources(&new.resources).len(), 1);
        assert_eq!(resources(&new.resources)[0].0, 1039);
        assert!(parse(&new.write().unwrap()).is_ok());
    }

    #[test]
    fn edited_pixels_drop_smart_object_but_keep_metadata() {
        let old = original();
        let mut new = document(vec![layer(3, [0, 0, 2, 2], 99, false)]);
        assert_eq!(preserve(&old, &mut new), 1);
        assert_eq!(new.layers[0].block(b"SoLd"), None);
        assert!(new.layers[0].block(b"lclr").is_some());
    }

    #[test]
    fn other_layer_ids_are_left_alone() {
        let mut new = document(vec![layer(4, [0, 0, 2, 2], 10, false)]);
        preserve(&original(), &mut new);
        assert_eq!(new.layers[0].blocks.len(), 1);
    }
}
