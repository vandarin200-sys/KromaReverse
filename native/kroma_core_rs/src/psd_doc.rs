//! Lossless PSD/PSB container model: parse every section, keep unknown data, write it back.
//!
//! Payloads borrow from the input (`Cow`), so parsing does not copy pixel data. All reads are
//! bounds-checked; malformed input yields an error, never a panic or an unbounded allocation.

use std::borrow::Cow;

use crate::psd_bin::{decode_packbits, encode_packbits};

pub type Bytes<'a> = Cow<'a, [u8]>;
pub type Result<T> = std::result::Result<T, &'static str>;

const MAX_LAYERS: usize = 8_000;
const MAX_CHANNELS: usize = 64;
const MAX_BLOCKS: usize = 4_096;
/// Upper bound for a single decoded channel plane (16k x 16k).
const MAX_PLANE_BYTES: usize = 1 << 28;
/// Global/layer block keys whose length field is 8 bytes in PSB.
const PSB_LONG_KEYS: [&[u8; 4]; 13] = [
    b"LMsk", b"Lr16", b"Lr32", b"Layr", b"Mt16", b"Mt32", b"Mtrn", b"Alph", b"FMsk", b"lnk2",
    b"FEid", b"FXid", b"PxSD",
];

struct Reader<'a> {
    src: &'a [u8],
    pos: usize,
}

impl<'a> Reader<'a> {
    fn new(src: &'a [u8]) -> Self {
        Self { src, pos: 0 }
    }

    fn left(&self) -> usize {
        self.src.len() - self.pos
    }

    fn take(&mut self, n: usize) -> Result<&'a [u8]> {
        if n > self.left() {
            return Err("unexpected end of file");
        }
        let out = &self.src[self.pos..self.pos + n];
        self.pos += n;
        Ok(out)
    }

    fn array<const N: usize>(&mut self) -> Result<[u8; N]> {
        let mut out = [0u8; N];
        out.copy_from_slice(self.take(N)?);
        Ok(out)
    }

    fn u16(&mut self) -> Result<u16> {
        Ok(u16::from_be_bytes(self.array()?))
    }

    fn i32(&mut self) -> Result<i32> {
        Ok(i32::from_be_bytes(self.array()?))
    }

    fn u32(&mut self) -> Result<u32> {
        Ok(u32::from_be_bytes(self.array()?))
    }

    /// Section length: 4 bytes, or 8 when `long`.
    fn len(&mut self, long: bool) -> Result<usize> {
        let value = if long {
            u64::from_be_bytes(self.array()?)
        } else {
            u64::from(self.u32()?)
        };
        usize::try_from(value).map_err(|_| "section too large")
    }

    fn sized(&mut self, long: bool) -> Result<&'a [u8]> {
        let n = self.len(long)?;
        self.take(n)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Header {
    pub psb: bool,
    pub channels: u16,
    pub height: u32,
    pub width: u32,
    pub depth: u16,
    pub color_mode: u16,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Block<'a> {
    pub signature: [u8; 4],
    pub key: [u8; 4],
    pub data: Bytes<'a>,
    /// Padding bytes that followed the data in the source.
    pub padding: usize,
}

impl<'a> Block<'a> {
    pub fn new(key: &[u8; 4], data: Vec<u8>) -> Self {
        let padding = data.len() % 2;
        Self {
            signature: *b"8BIM",
            key: *key,
            data: Cow::Owned(data),
            padding,
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct Channel<'a> {
    pub id: i16,
    /// Compression code followed by the payload.
    pub data: Bytes<'a>,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Layer<'a> {
    /// top, left, bottom, right
    pub rect: [i32; 4],
    pub channels: Vec<Channel<'a>>,
    pub blend_signature: [u8; 4],
    pub blend_key: [u8; 4],
    pub opacity: u8,
    pub clipping: u8,
    pub flags: u8,
    pub filler: u8,
    pub mask: Bytes<'a>,
    pub blending_ranges: Bytes<'a>,
    /// Pascal name including its padding to 4 bytes.
    pub name: Bytes<'a>,
    pub blocks: Vec<Block<'a>>,
    pub extra_tail: Bytes<'a>,
}

impl Layer<'_> {
    pub fn block(&self, key: &[u8; 4]) -> Option<&[u8]> {
        self.blocks
            .iter()
            .find(|b| &b.key == key)
            .map(|b| b.data.as_ref())
    }

    /// Photoshop's persistent layer id (`lyid`).
    pub fn id(&self) -> Option<u32> {
        let data = self.block(b"lyid")?.get(..4)?;
        Some(u32::from_be_bytes([data[0], data[1], data[2], data[3]]))
    }

    /// (width, height) of the pixels stored in channel `id`.
    pub fn channel_size(&self, id: i16) -> (usize, usize) {
        let rect_size = |r: [i32; 4]| {
            let span = |a: i32, b: i32| (i64::from(b) - i64::from(a)).clamp(0, 300_000) as usize;
            (span(r[1], r[3]), span(r[0], r[2]))
        };
        let mask_rect = |at: usize| {
            let mut r = Reader::new(self.mask.get(at..).unwrap_or(&[]));
            let mut rect = [0i32; 4];
            for v in &mut rect {
                *v = r.i32().unwrap_or(0);
            }
            rect
        };
        match id {
            -2 => rect_size(mask_rect(0)),
            // The "real" user mask rectangle closes the mask record.
            -3 if self.mask.len() >= 36 => rect_size(mask_rect(self.mask.len() - 16)),
            _ => rect_size(self.rect),
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct Document<'a> {
    pub header: Header,
    pub color_data: Bytes<'a>,
    pub resources: Bytes<'a>,
    pub layers: Vec<Layer<'a>>,
    /// The first alpha channel of the composite holds transparency (negative layer count).
    pub merged_alpha: bool,
    pub global_mask: Bytes<'a>,
    pub global_blocks: Vec<Block<'a>>,
    /// Composite image: compression code followed by the payload.
    pub image_data: Bytes<'a>,
}

fn parse_block<'a>(r: &mut Reader<'a>, psb: bool) -> Result<Block<'a>> {
    let signature = r.array::<4>()?;
    let key = r.array::<4>()?;
    let long = psb && PSB_LONG_KEYS.iter().any(|k| **k == key);
    let data = r.sized(long)?;
    // Writers disagree on padding (none, to 2, to 4): skip zeros up to the next signature.
    let rest = &r.src[r.pos..];
    let zeros = rest.iter().take(4).take_while(|b| **b == 0).count();
    let next_is_block = |n: usize| {
        rest.len() == n || rest[n..].starts_with(b"8BIM") || rest[n..].starts_with(b"8B64")
    };
    let padding = (0..=zeros.min(3)).find(|n| next_is_block(*n)).unwrap_or(0);
    r.take(padding)?;
    Ok(Block {
        signature,
        key,
        data: Cow::Borrowed(data),
        padding,
    })
}

fn parse_blocks<'a>(r: &mut Reader<'a>, psb: bool) -> Result<Vec<Block<'a>>> {
    let mut blocks = Vec::new();
    while r.left() >= 12 && matches!(&r.src[r.pos..r.pos + 4], b"8BIM" | b"8B64") {
        if blocks.len() >= MAX_BLOCKS {
            return Err("too many tagged blocks");
        }
        blocks.push(parse_block(r, psb)?);
    }
    Ok(blocks)
}

fn parse_layer_record<'a>(r: &mut Reader<'a>, psb: bool) -> Result<(Layer<'a>, Vec<usize>)> {
    let rect = [r.i32()?, r.i32()?, r.i32()?, r.i32()?];
    let count = usize::from(r.u16()?);
    if count > MAX_CHANNELS {
        return Err("too many channels in layer");
    }
    let mut channels = Vec::with_capacity(count);
    let mut lengths = Vec::with_capacity(count);
    for _ in 0..count {
        channels.push(Channel {
            id: i16::from_be_bytes(r.array()?),
            data: Cow::Borrowed(&[][..]),
        });
        lengths.push(r.len(psb)?);
    }
    let blend_signature = r.array()?;
    if &blend_signature != b"8BIM" {
        return Err("bad blend mode signature");
    }
    let blend_key = r.array()?;
    let [opacity, clipping, flags, filler] = r.array()?;
    let mut extra = Reader::new(r.sized(false)?);
    let mask = extra.sized(false)?;
    let blending_ranges = extra.sized(false)?;
    let name_len = usize::from(*extra.src.get(extra.pos).ok_or("missing layer name")?);
    let name = extra.take((name_len + 4) & !3)?;
    let blocks = parse_blocks(&mut extra, psb)?;
    let extra_tail = extra.take(extra.left())?;
    let layer = Layer {
        rect,
        channels,
        blend_signature,
        blend_key,
        opacity,
        clipping,
        flags,
        filler,
        mask: Cow::Borrowed(mask),
        blending_ranges: Cow::Borrowed(blending_ranges),
        name: Cow::Borrowed(name),
        blocks,
        extra_tail: Cow::Borrowed(extra_tail),
    };
    Ok((layer, lengths))
}

pub fn parse(src: &[u8]) -> Result<Document<'_>> {
    let mut r = Reader::new(src);
    if &r.array::<4>()? != b"8BPS" {
        return Err("not a PSD/PSB file");
    }
    let psb = match r.u16()? {
        1 => false,
        2 => true,
        _ => return Err("unsupported PSD version"),
    };
    r.take(6)?;
    let header = Header {
        psb,
        channels: r.u16()?,
        height: r.u32()?,
        width: r.u32()?,
        depth: r.u16()?,
        color_mode: r.u16()?,
    };
    let max_side = if psb { 300_000 } else { 30_000 };
    if !(1..=56).contains(&header.channels)
        || !(1..=max_side).contains(&header.width)
        || !(1..=max_side).contains(&header.height)
        || !matches!(header.depth, 1 | 8 | 16 | 32)
    {
        return Err("invalid PSD header");
    }
    let color_data = r.sized(false)?;
    let resources = r.sized(false)?;

    let mut section = Reader::new(r.sized(psb)?);
    let mut layers = Vec::new();
    let mut merged_alpha = false;
    let mut global_mask: &[u8] = &[];
    let mut global_blocks = Vec::new();
    if section.left() > 0 {
        let mut info = Reader::new(section.sized(psb)?);
        if info.left() >= 2 {
            let count = i16::from_be_bytes(info.array()?);
            merged_alpha = count < 0;
            let count = usize::from(count.unsigned_abs());
            if count > MAX_LAYERS {
                return Err("too many layers");
            }
            let mut lengths = Vec::new();
            for _ in 0..count {
                let (layer, sizes) = parse_layer_record(&mut info, psb)?;
                layers.push(layer);
                lengths.push(sizes);
            }
            for (layer, sizes) in layers.iter_mut().zip(lengths) {
                for (channel, size) in layer.channels.iter_mut().zip(sizes) {
                    channel.data = Cow::Borrowed(info.take(size)?);
                }
            }
        }
        if section.left() >= 4 {
            global_mask = section.sized(false)?;
            global_blocks = parse_blocks(&mut section, psb)?;
        }
    }
    let image_data = r.take(r.left())?;
    Ok(Document {
        header,
        color_data: Cow::Borrowed(color_data),
        resources: Cow::Borrowed(resources),
        layers,
        merged_alpha,
        global_mask: Cow::Borrowed(global_mask),
        global_blocks,
        image_data: Cow::Borrowed(image_data),
    })
}

fn push_len(out: &mut Vec<u8>, n: usize, long: bool) -> Result<()> {
    if long {
        out.extend_from_slice(&(n as u64).to_be_bytes());
    } else {
        let n = u32::try_from(n).map_err(|_| "section exceeds PSD 4 GiB limit; use PSB")?;
        out.extend_from_slice(&n.to_be_bytes());
    }
    Ok(())
}

fn push_sized(out: &mut Vec<u8>, data: &[u8], long: bool) -> Result<()> {
    push_len(out, data.len(), long)?;
    out.extend_from_slice(data);
    Ok(())
}

fn write_block(out: &mut Vec<u8>, block: &Block<'_>, psb: bool) -> Result<()> {
    out.extend_from_slice(&block.signature);
    out.extend_from_slice(&block.key);
    let long = psb && PSB_LONG_KEYS.iter().any(|k| **k == block.key);
    push_sized(out, &block.data, long)?;
    out.resize(out.len() + block.padding, 0);
    Ok(())
}

impl Document<'_> {
    pub fn write(&self) -> Result<Vec<u8>> {
        let h = self.header;
        let mut out = Vec::new();
        out.extend_from_slice(b"8BPS");
        out.extend_from_slice(&(if h.psb { 2u16 } else { 1 }).to_be_bytes());
        out.extend_from_slice(&[0; 6]);
        out.extend_from_slice(&h.channels.to_be_bytes());
        out.extend_from_slice(&h.height.to_be_bytes());
        out.extend_from_slice(&h.width.to_be_bytes());
        out.extend_from_slice(&h.depth.to_be_bytes());
        out.extend_from_slice(&h.color_mode.to_be_bytes());
        push_sized(&mut out, &self.color_data, false)?;
        push_sized(&mut out, &self.resources, false)?;

        let mut info = Vec::new();
        if !self.layers.is_empty() {
            let count = self.layers.len() as i16;
            let count = if self.merged_alpha { -count } else { count };
            info.extend_from_slice(&count.to_be_bytes());
            for layer in &self.layers {
                for v in layer.rect {
                    info.extend_from_slice(&v.to_be_bytes());
                }
                info.extend_from_slice(&(layer.channels.len() as u16).to_be_bytes());
                for channel in &layer.channels {
                    info.extend_from_slice(&channel.id.to_be_bytes());
                    push_len(&mut info, channel.data.len(), h.psb)?;
                }
                info.extend_from_slice(&layer.blend_signature);
                info.extend_from_slice(&layer.blend_key);
                info.extend_from_slice(&[
                    layer.opacity,
                    layer.clipping,
                    layer.flags,
                    layer.filler,
                ]);
                let mut extra = Vec::new();
                push_sized(&mut extra, &layer.mask, false)?;
                push_sized(&mut extra, &layer.blending_ranges, false)?;
                extra.extend_from_slice(&layer.name);
                for block in &layer.blocks {
                    write_block(&mut extra, block, h.psb)?;
                }
                extra.extend_from_slice(&layer.extra_tail);
                push_sized(&mut info, &extra, false)?;
            }
            for channel in self.layers.iter().flat_map(|l| &l.channels) {
                info.extend_from_slice(&channel.data);
            }
            info.resize(info.len().next_multiple_of(4), 0);
        }
        let mut section = Vec::new();
        if !info.is_empty() || !self.global_blocks.is_empty() || !self.global_mask.is_empty() {
            push_sized(&mut section, &info, h.psb)?;
            push_sized(&mut section, &self.global_mask, false)?;
            for block in &self.global_blocks {
                write_block(&mut section, block, h.psb)?;
            }
        }
        push_sized(&mut out, &section, h.psb)?;
        out.extend_from_slice(&self.image_data);
        Ok(out)
    }

    /// Converts between PSD and PSB, re-encoding the RLE row tables (2 vs 4 bytes per row).
    pub fn set_psb(&mut self, psb: bool) -> Result<()> {
        if self.header.psb == psb {
            return Ok(());
        }
        if self.header.depth > 8 {
            return Err("PSD/PSB conversion supports up to 8 bits per channel");
        }
        if !psb && (self.header.width > 30_000 || self.header.height > 30_000) {
            return Err("image too large for PSD");
        }
        let from = self.header.psb;
        for layer in &mut self.layers {
            for i in 0..layer.channels.len() {
                let (_, rows) = layer.channel_size(layer.channels[i].id);
                if let Some(data) = convert_rows(&layer.channels[i].data, rows, from, psb)? {
                    layer.channels[i].data = Cow::Owned(data);
                }
            }
        }
        let rows = self.header.height as usize * usize::from(self.header.channels);
        if let Some(data) = convert_rows(&self.image_data, rows, from, psb)? {
            self.image_data = Cow::Owned(data);
        }
        self.header.psb = psb;
        Ok(())
    }
}

/// Rewrites the row table of an RLE stream; `None` when the stream is not RLE.
fn convert_rows(data: &[u8], rows: usize, from: bool, to: bool) -> Result<Option<Vec<u8>>> {
    if data.get(..2) != Some(&[0, 1]) {
        return Ok(None);
    }
    let width = if from { 4 } else { 2 };
    let table_len = rows.checked_mul(width).ok_or("row table overflow")?;
    let table = data.get(2..2 + table_len).ok_or("truncated RLE row table")?;
    let mut out = vec![0, 1];
    for entry in table.chunks_exact(width) {
        let n = entry.iter().fold(0u32, |a, b| (a << 8) | u32::from(*b));
        if to {
            out.extend_from_slice(&n.to_be_bytes());
        } else {
            let n = u16::try_from(n).map_err(|_| "row too long for PSD")?;
            out.extend_from_slice(&n.to_be_bytes());
        }
    }
    out.extend_from_slice(&data[2 + table_len..]);
    Ok(Some(out))
}

/// Decodes an 8-bit channel stream (raw or RLE). `None` for ZIP or malformed data.
pub fn decode_plane(data: &[u8], width: usize, height: usize, psb: bool) -> Option<Vec<u8>> {
    let size = width.checked_mul(height).filter(|n| *n <= MAX_PLANE_BYTES)?;
    if size == 0 {
        return Some(Vec::new());
    }
    let body = data.get(2..)?;
    match u16::from_be_bytes([*data.first()?, *data.get(1)?]) {
        0 => body.get(..size).map(<[u8]>::to_vec),
        1 => {
            let entry = if psb { 4 } else { 2 };
            let table = body.get(..height.checked_mul(entry)?)?;
            let mut cursor = table.len();
            // PackBits expands at most 64x, so reject tables that cannot fill the plane.
            if body.len().saturating_mul(64) < size {
                return None;
            }
            let mut out = Vec::with_capacity(size);
            for row in table.chunks_exact(entry) {
                let n = row.iter().fold(0usize, |a, b| (a << 8) | usize::from(*b));
                let packed = body.get(cursor..cursor.checked_add(n)?)?;
                out.extend_from_slice(&decode_packbits(packed, width));
                cursor += n;
            }
            Some(out)
        }
        _ => None,
    }
}

/// RLE-encodes a plane, including the compression code and row table.
pub fn encode_plane(plane: &[u8], width: usize, psb: bool) -> Vec<u8> {
    if width == 0 || plane.is_empty() {
        return vec![0, 0];
    }
    let rows: Vec<Vec<u8>> = plane.chunks(width).map(encode_packbits).collect();
    let mut out = vec![0, 1];
    for row in &rows {
        if psb {
            out.extend_from_slice(&(row.len() as u32).to_be_bytes());
        } else {
            out.extend_from_slice(&(row.len() as u16).to_be_bytes());
        }
    }
    out.extend(rows.concat());
    out
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;

    pub(crate) fn layer(id: u32, rect: [i32; 4], value: u8, psb: bool) -> Layer<'static> {
        let w = (rect[3] - rect[1]) as usize;
        let h = (rect[2] - rect[0]) as usize;
        let channels = [-1i16, 0, 1, 2]
            .iter()
            .map(|&cid| Channel {
                id: cid,
                data: Cow::Owned(encode_plane(
                    &vec![if cid < 0 { 255 } else { value }; w * h],
                    w,
                    psb,
                )),
            })
            .collect();
        Layer {
            rect,
            channels,
            blend_signature: *b"8BIM",
            blend_key: *b"norm",
            opacity: 255,
            clipping: 0,
            flags: 8,
            filler: 0,
            mask: Cow::Borrowed(&[]),
            blending_ranges: Cow::Borrowed(&[]),
            name: Cow::Borrowed(b"\x01a\0\0"),
            blocks: vec![Block::new(b"lyid", id.to_be_bytes().to_vec())],
            extra_tail: Cow::Borrowed(&[]),
        }
    }

    pub(crate) fn document(layers: Vec<Layer<'static>>) -> Document<'static> {
        Document {
            header: Header {
                psb: false,
                channels: 4,
                height: 4,
                width: 4,
                depth: 8,
                color_mode: 3,
            },
            color_data: Cow::Borrowed(&[]),
            resources: Cow::Borrowed(&[]),
            layers,
            merged_alpha: true,
            global_mask: Cow::Borrowed(&[]),
            global_blocks: vec![Block::new(b"lnk2", vec![1, 2, 3])],
            image_data: Cow::Owned({
                // One row table for all channels.
                let mut data = vec![0, 1];
                let row = encode_packbits(&[9; 4]);
                for _ in 0..16 {
                    data.extend_from_slice(&(row.len() as u16).to_be_bytes());
                }
                data.extend(row.repeat(16));
                data
            }),
        }
    }

    #[test]
    fn write_parse_write_is_byte_identical() {
        let mut doc = document(vec![layer(7, [0, 0, 2, 3], 50, false)]);
        doc.layers[0]
            .blocks
            .push(Block::new(b"zzZZ", vec![5, 6, 7]));
        let bytes = doc.write().unwrap();
        let parsed = parse(&bytes).unwrap();
        assert_eq!(parsed.layers[0].id(), Some(7));
        assert_eq!(parsed.layers[0].block(b"zzZZ"), Some(&[5u8, 6, 7][..]));
        assert_eq!(parsed.global_blocks[0].data.as_ref(), [1, 2, 3]);
        assert_eq!(parsed.write().unwrap(), bytes);
    }

    #[test]
    fn psb_conversion_keeps_pixels_and_reverses() {
        let bytes = document(vec![layer(1, [0, 0, 4, 4], 80, false)])
            .write()
            .unwrap();
        let mut doc = parse(&bytes).unwrap();
        doc.set_psb(true).unwrap();
        let psb = doc.write().unwrap();
        let mut back = parse(&psb).unwrap();
        assert!(back.header.psb);
        let channel = &back.layers[0].channels[1];
        assert_eq!(
            decode_plane(&channel.data, 4, 4, true).unwrap(),
            vec![80; 16]
        );
        back.set_psb(false).unwrap();
        assert_eq!(back.write().unwrap(), bytes);
    }

    #[test]
    fn truncated_and_hostile_input_is_rejected_without_panic() {
        let bytes = document(vec![layer(1, [0, 0, 2, 2], 1, false)])
            .write()
            .unwrap();
        for end in 0..bytes.len() {
            let _ = parse(&bytes[..end]);
        }
        for i in 0..bytes.len() {
            let mut mutated = bytes.clone();
            mutated[i] ^= 0xFF;
            if let Ok(mut doc) = parse(&mutated) {
                let _ = doc.set_psb(!doc.header.psb);
            }
        }
        assert!(parse(b"8BPS").is_err());
        assert!(decode_plane(&[0, 1, 0, 0], 1 << 20, 1 << 20, false).is_none());
    }
}
