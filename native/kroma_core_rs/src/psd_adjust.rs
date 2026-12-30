//! Photoshop adjustment layer blocks that map exactly onto the app's adjustment parameters.
//! Anything that cannot be represented returns `None` so the original block is kept instead.

pub const KEYS: [&[u8; 4]; 15] = [
    b"curv", b"expA", b"nvrt", b"brit", b"hue2", b"levl", b"blwh", b"blnc", b"mixr", b"selc",
    b"thrs", b"post", b"phfl", b"grdm", b"hue ",
];

#[derive(Debug, Clone, Default, PartialEq)]
pub struct Adjustment {
    pub exposure: f32,
    /// -1..1
    pub contrast: f32,
    /// -1..1
    pub saturation: f32,
    pub invert: bool,
    /// Composite, red, green, blue as (input, output) in 0..=255. Empty means identity.
    pub curves: [Vec<(u8, u8)>; 4],
}

fn i16_at(data: &[u8], at: usize) -> Option<i16> {
    Some(i16::from_be_bytes([*data.get(at)?, *data.get(at + 1)?]))
}

fn f32_at(data: &[u8], at: usize) -> Option<f32> {
    let bytes = data.get(at..at + 4)?;
    let value = f32::from_be_bytes([bytes[0], bytes[1], bytes[2], bytes[3]]);
    value.is_finite().then_some(value)
}

fn decode_curves(data: &[u8]) -> Option<[Vec<(u8, u8)>; 4]> {
    // is_map, version, channel bitmap
    if *data.first()? != 0 || i16_at(data, 1)? != 1 {
        return None;
    }
    let mask = u32::from_be_bytes([*data.get(3)?, *data.get(4)?, *data.get(5)?, *data.get(6)?]);
    if mask > 0xF {
        return None;
    }
    let mut curves: [Vec<(u8, u8)>; 4] = Default::default();
    let mut at = 7;
    for (channel, curve) in curves.iter_mut().enumerate() {
        if mask & (1 << channel) == 0 {
            continue;
        }
        let count = usize::try_from(i16_at(data, at)?).ok().filter(|n| (2..=19).contains(n))?;
        at += 2;
        for _ in 0..count {
            let output = u8::try_from(i16_at(data, at)?).ok()?;
            let input = u8::try_from(i16_at(data, at + 2)?).ok()?;
            curve.push((input, output));
            at += 4;
        }
    }
    Some(curves)
}

pub fn decode(key: &[u8], data: &[u8]) -> Option<Adjustment> {
    let mut out = Adjustment::default();
    match key {
        b"nvrt" => out.invert = true,
        b"expA" => {
            // version, exposure, offset, gamma
            if f32_at(data, 6)? != 0.0 || f32_at(data, 10)? != 1.0 {
                return None;
            }
            out.exposure = f32_at(data, 2)?;
        }
        b"brit" => {
            // Legacy brightness/contrast; brightness has no equivalent in the app.
            if i16_at(data, 0)? != 0 {
                return None;
            }
            out.contrast = f32::from(i16_at(data, 2)?.clamp(-100, 100)) / 100.0;
        }
        b"hue2" => {
            let colorize = *data.get(2)? != 0;
            let (hue, saturation, lightness) =
                (i16_at(data, 10)?, i16_at(data, 12)?, i16_at(data, 14)?);
            // Six colour ranges of 4 boundaries followed by 3 adjustments.
            let ranged = (0..6).any(|r| (0..3).any(|v| i16_at(data, 16 + r * 14 + 8 + v * 2) != Some(0)));
            if colorize || hue != 0 || lightness != 0 || ranged {
                return None;
            }
            out.saturation = f32::from(saturation.clamp(-100, 100)) / 100.0;
        }
        b"curv" => out.curves = decode_curves(data)?,
        _ => return None,
    }
    Some(out)
}

/// Encodes the single parameter carried by `key`. A layer holds one adjustment in Photoshop.
pub fn encode(key: &[u8], value: &Adjustment) -> Option<Vec<u8>> {
    let mut out = Vec::new();
    let mut push = |v: i16| out.extend_from_slice(&v.to_be_bytes());
    let percent = |v: f32| (v.clamp(-1.0, 1.0) * 100.0).round() as i16;
    match key {
        b"nvrt" => {
            if !value.invert {
                return None;
            }
        }
        b"expA" => {
            push(1);
            for v in [value.exposure, 0.0, 1.0] {
                out.extend_from_slice(&v.to_be_bytes());
            }
        }
        b"brit" => {
            push(0);
            push(percent(value.contrast));
            push(127);
            push(0);
        }
        b"hue2" => {
            for v in [2, 0, 0, 0, 0, 0, percent(value.saturation), 0] {
                push(v);
            }
            for start in [315, 15, 75, 135, 195, 255] {
                for v in [start, (start + 30) % 360, (start + 60) % 360, (start + 90) % 360, 0, 0, 0] {
                    push(v);
                }
            }
        }
        b"curv" => {
            let mask = (0..4).fold(0u32, |m, c| {
                m | u32::from(value.curves[c].len() >= 2) << c
            });
            out.push(0);
            out.extend_from_slice(&1u16.to_be_bytes());
            out.extend_from_slice(&mask.to_be_bytes());
            for curve in value.curves.iter().filter(|c| c.len() >= 2) {
                let curve = &curve[..curve.len().min(19)];
                out.extend_from_slice(&(curve.len() as u16).to_be_bytes());
                for &(input, output) in curve {
                    out.extend_from_slice(&u16::from(output).to_be_bytes());
                    out.extend_from_slice(&u16::from(input).to_be_bytes());
                }
            }
        }
        _ => return None,
    }
    Some(out)
}

/// Flat form used across JNI: exposure, contrast, saturation, invert, then 4 x (n, x, y ...).
pub fn to_floats(value: &Adjustment) -> Vec<f32> {
    let mut out = vec![
        value.exposure,
        value.contrast,
        value.saturation,
        f32::from(u8::from(value.invert)),
    ];
    for curve in &value.curves {
        out.push(curve.len() as f32);
        for &(x, y) in curve {
            out.extend([f32::from(x) / 255.0, f32::from(y) / 255.0]);
        }
    }
    out
}

pub fn from_floats(values: &[f32]) -> Option<Adjustment> {
    let mut it = values.iter().copied();
    let mut out = Adjustment {
        exposure: it.next()?,
        contrast: it.next()?,
        saturation: it.next()?,
        invert: it.next()? != 0.0,
        curves: Default::default(),
    };
    let byte = |v: f32| (v.clamp(0.0, 1.0) * 255.0).round() as u8;
    for curve in &mut out.curves {
        for _ in 0..it.next()?.clamp(0.0, 64.0) as usize {
            curve.push((byte(it.next()?), byte(it.next()?)));
        }
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_supported_kind_round_trips() {
        let mut value = Adjustment::default();
        value.exposure = 0.5;
        assert_eq!(decode(b"expA", &encode(b"expA", &value).unwrap()), Some(value));
        let value = Adjustment { contrast: -0.25, ..Default::default() };
        assert_eq!(decode(b"brit", &encode(b"brit", &value).unwrap()), Some(value));
        let value = Adjustment { saturation: 0.4, ..Default::default() };
        assert_eq!(decode(b"hue2", &encode(b"hue2", &value).unwrap()), Some(value));
        let mut value = Adjustment::default();
        value.curves[0] = vec![(0, 0), (128, 150), (255, 255)];
        value.curves[3] = vec![(0, 10), (255, 240)];
        assert_eq!(decode(b"curv", &encode(b"curv", &value).unwrap()), Some(value.clone()));
        assert_eq!(from_floats(&to_floats(&value)), Some(value));
    }

    #[test]
    fn unrepresentable_settings_are_not_guessed() {
        assert_eq!(decode(b"levl", &[0; 40]), None);
        assert_eq!(decode(b"brit", &[0, 20, 0, 0]), None);
        assert_eq!(decode(b"curv", &[1, 0, 1]), None);
        assert_eq!(decode(b"hue2", &[]), None);
    }
}
