//! Photoshop Type Engine "EngineData" codec (the `tdta` blob inside a `TySh` descriptor).
//!
//! EngineData is a PostScript-like tree of dictionaries (`<< /Key value >>`), arrays,
//! numbers, booleans and UTF-16BE strings in parentheses. This module parses it with
//! hard limits (depth, node count, input size) and writes a minimal single-style block.

/// Largest EngineData blob accepted. Real documents are usually well under 1 MiB.
pub const MAX_ENGINE_DATA_BYTES: usize = 16 * 1024 * 1024;
const MAX_DEPTH: usize = 48;
const MAX_NODES: usize = 200_000;

#[derive(Debug, Clone, PartialEq)]
pub enum Value {
    Dict(Vec<(String, Value)>),
    Array(Vec<Value>),
    Text(String),
    Number(f64),
    Bool(bool),
    Name(String),
}

impl Value {
    pub fn get(&self, key: &str) -> Option<&Value> {
        match self {
            Value::Dict(entries) => entries.iter().find(|(k, _)| k == key).map(|(_, v)| v),
            _ => None,
        }
    }

    fn path(&self, keys: &[&str]) -> Option<&Value> {
        keys.iter().try_fold(self, |node, key| node.get(key))
    }

    fn items(&self) -> &[Value] {
        match self {
            Value::Array(items) => items,
            _ => &[],
        }
    }

    fn number(&self) -> Option<f64> {
        match self {
            Value::Number(n) if n.is_finite() => Some(*n),
            _ => None,
        }
    }

    fn boolean(&self) -> Option<bool> {
        match self {
            Value::Bool(b) => Some(*b),
            _ => None,
        }
    }

    fn text(&self) -> Option<&str> {
        match self {
            Value::Text(s) => Some(s),
            _ => None,
        }
    }
}

struct Parser<'a> {
    src: &'a [u8],
    pos: usize,
    nodes: usize,
}

impl Parser<'_> {
    fn skip_space(&mut self) {
        while self
            .src
            .get(self.pos)
            .is_some_and(|b| b.is_ascii_whitespace() || *b == 0)
        {
            self.pos += 1;
        }
    }

    fn starts_with(&self, token: &[u8]) -> bool {
        self.src[self.pos..].starts_with(token)
    }

    fn word(&mut self) -> String {
        let start = self.pos;
        while let Some(&b) = self.src.get(self.pos) {
            if b.is_ascii_whitespace() || b == 0 || b"<>[]()/".contains(&b) {
                break;
            }
            self.pos += 1;
        }
        String::from_utf8_lossy(&self.src[start..self.pos]).into_owned()
    }

    fn value(&mut self, depth: usize) -> Option<Value> {
        self.nodes += 1;
        if depth > MAX_DEPTH || self.nodes > MAX_NODES {
            return None;
        }
        self.skip_space();
        if self.starts_with(b"<<") {
            self.pos += 2;
            let mut entries = Vec::new();
            loop {
                self.skip_space();
                if self.starts_with(b">>") {
                    self.pos += 2;
                    return Some(Value::Dict(entries));
                }
                if self.src.get(self.pos) != Some(&b'/') {
                    return None;
                }
                self.pos += 1;
                let key = self.word();
                entries.push((key, self.value(depth + 1)?));
            }
        }
        match *self.src.get(self.pos)? {
            b'[' => {
                self.pos += 1;
                let mut items = Vec::new();
                loop {
                    self.skip_space();
                    if self.src.get(self.pos) == Some(&b']') {
                        self.pos += 1;
                        return Some(Value::Array(items));
                    }
                    items.push(self.value(depth + 1)?);
                }
            }
            b'(' => self.string(),
            b'/' => {
                self.pos += 1;
                Some(Value::Name(self.word()))
            }
            _ => match self.word().as_str() {
                "true" => Some(Value::Bool(true)),
                "false" => Some(Value::Bool(false)),
                "" => None,
                other => other.parse::<f64>().ok().map(Value::Number),
            },
        }
    }

    fn string(&mut self) -> Option<Value> {
        self.pos += 1;
        let mut raw = Vec::new();
        loop {
            let b = *self.src.get(self.pos)?;
            self.pos += 1;
            match b {
                b')' => break,
                b'\\' => {
                    raw.push(*self.src.get(self.pos)?);
                    self.pos += 1;
                }
                _ => raw.push(b),
            }
        }
        let text = if let Some(body) = raw.strip_prefix(&[0xFE, 0xFF]) {
            let units: Vec<u16> = body
                .chunks_exact(2)
                .map(|c| u16::from_be_bytes([c[0], c[1]]))
                .collect();
            String::from_utf16_lossy(&units)
        } else {
            String::from_utf8_lossy(&raw).into_owned()
        };
        Some(Value::Text(text))
    }
}

/// Parses an EngineData blob. Returns `None` for malformed or over-limit input.
pub fn parse(data: &[u8]) -> Option<Value> {
    if data.len() > MAX_ENGINE_DATA_BYTES {
        return None;
    }
    let mut parser = Parser {
        src: data,
        pos: 0,
        nodes: 0,
    };
    match parser.value(0)? {
        root @ Value::Dict(_) => Some(root),
        _ => None,
    }
}

/// One style run inside `StyleRun`: `length` UTF-16 code units with optional overrides.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct TextStyleRun {
    pub length: usize,
    /// 0xAARRGGBB
    pub color: Option<u32>,
    pub size: Option<f64>,
    pub bold: Option<bool>,
    pub italic: Option<bool>,
    pub underline: Option<bool>,
    pub strikethrough: Option<bool>,
}

/// Character style of a text layer. `None` means "not specified by the file".
#[derive(Debug, Clone, Default, PartialEq)]
pub struct TextStyle {
    pub font: Option<String>,
    pub size: Option<f64>,
    /// 0xAARRGGBB
    pub color: Option<u32>,
    /// Photoshop paragraph justification: 0 left, 1 right, 2 center, 3..=6 justified.
    pub justification: Option<u32>,
    pub bold: Option<bool>,
    pub italic: Option<bool>,
    pub underline: Option<bool>,
    pub strikethrough: Option<bool>,
    pub all_caps: Option<bool>,
    /// Thousandths of an em.
    pub tracking: Option<f64>,
    /// Explicit line leading in pixels; `None` when Photoshop uses auto leading.
    pub leading: Option<f64>,
    /// True when style runs differ, so the fields above describe only the first run.
    pub mixed: bool,
    /// Per-run overrides in visual order (lengths are UTF-16 code units).
    pub runs: Vec<TextStyleRun>,
}

fn parse_color(sheet: Option<&Value>, key: &str) -> Option<u32> {
    sheet
        .and_then(|s| s.get(key))
        .and_then(|c| c.get("Values"))
        .map(Value::items)
        .filter(|v| v.len() == 4)
        .map(|v| {
            v.iter().fold(0u32, |acc, c| {
                let byte = (c.number().unwrap_or(0.0).clamp(0.0, 1.0) * 255.0).round() as u32;
                (acc << 8) | byte
            })
        })
}

/// Reads the first style run and paragraph of a parsed EngineData tree.
pub fn extract_style(root: &Value) -> TextStyle {
    let runs: &[Value] = root
        .path(&["EngineDict", "StyleRun", "RunArray"])
        .map_or(&[], Value::items);
    let sheets: Vec<Option<&Value>> = runs
        .iter()
        .map(|run| run.path(&["StyleSheet", "StyleSheetData"]))
        .collect();
    let first = sheets.first().copied().flatten();
    let field = |key: &str| first.and_then(|sheet| sheet.get(key));

    let font_index = field("Font").and_then(Value::number).unwrap_or(0.0).max(0.0) as usize;
    let font = first
        .and_then(|_| root.path(&["ResourceDict", "FontSet"]))
        .and_then(|set| set.items().get(font_index))
        .and_then(|entry| entry.get("Name"))
        .and_then(Value::text)
        .filter(|name| !name.is_empty())
        .map(str::to_owned);

    let color = parse_color(first, "FillColor");

    let lengths: Vec<usize> = root
        .path(&["EngineDict", "StyleRun", "RunLengthArray"])
        .map(|arr| {
            arr.items()
                .iter()
                .map(|v| v.number().unwrap_or(0.0).max(0.0) as usize)
                .collect()
        })
        .unwrap_or_default();
    let runs: Vec<TextStyleRun> = sheets
        .iter()
        .enumerate()
        .map(|(i, sheet)| {
            let sheet = *sheet;
            let field = |key: &str| sheet.and_then(|s| s.get(key));
            TextStyleRun {
                length: lengths.get(i).copied().unwrap_or(0),
                color: parse_color(sheet, "FillColor"),
                size: field("FontSize").and_then(Value::number),
                bold: field("FauxBold").and_then(Value::boolean),
                italic: field("FauxItalic").and_then(Value::boolean),
                underline: field("Underline").and_then(Value::boolean),
                strikethrough: field("Strikethrough").and_then(Value::boolean),
            }
        })
        .collect();

    let justification = root
        .path(&["EngineDict", "ParagraphRun", "RunArray"])
        .and_then(|runs| runs.items().first())
        .and_then(|run| run.path(&["ParagraphSheet", "Properties", "Justification"]))
        .and_then(Value::number)
        .map(|n| n.max(0.0) as u32);

    let auto_leading = field("AutoLeading").and_then(Value::boolean).unwrap_or(true);

    TextStyle {
        font,
        size: field("FontSize").and_then(Value::number),
        color,
        justification,
        bold: field("FauxBold").and_then(Value::boolean),
        italic: field("FauxItalic").and_then(Value::boolean),
        underline: field("Underline").and_then(Value::boolean),
        strikethrough: field("Strikethrough").and_then(Value::boolean),
        all_caps: field("FontCaps").and_then(Value::number).map(|n| n == 2.0),
        tracking: field("Tracking").and_then(Value::number),
        leading: if auto_leading {
            None
        } else {
            field("Leading").and_then(Value::number)
        },
        mixed: sheets.windows(2).any(|pair| pair[0] != pair[1]),
        runs,
    }
}

fn json_string(out: &mut String, value: &str) {
    out.push('"');
    for c in value.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out.push('"');
}

/// Parses `data` and renders the style as a flat JSON object for the Kotlin adapter.
pub fn style_json(data: &[u8]) -> Option<String> {
    let style = extract_style(&parse(data)?);
    let mut fields = vec![format!("\"mixed\":{}", style.mixed)];
    if let Some(font) = &style.font {
        let mut s = String::from("\"font\":");
        json_string(&mut s, font);
        fields.push(s);
    }
    let numbers = [
        ("size", style.size),
        ("color", style.color.map(f64::from)),
        ("justification", style.justification.map(f64::from)),
        ("tracking", style.tracking),
        ("leading", style.leading),
    ];
    for (key, value) in numbers {
        if let Some(v) = value {
            fields.push(format!("\"{key}\":{v}"));
        }
    }
    let flags = [
        ("bold", style.bold),
        ("italic", style.italic),
        ("underline", style.underline),
        ("strikethrough", style.strikethrough),
        ("allCaps", style.all_caps),
    ];
    for (key, value) in flags {
        if let Some(v) = value {
            fields.push(format!("\"{key}\":{v}"));
        }
    }
    if !style.runs.is_empty() {
        let items: Vec<String> = style
            .runs
            .iter()
            .map(|r| {
                let mut fs = vec![format!("\"length\":{}", r.length)];
                if let Some(c) = r.color {
                    fs.push(format!("\"color\":{c}"));
                }
                if let Some(s) = r.size {
                    fs.push(format!("\"size\":{s}"));
                }
                for (key, value) in [
                    ("bold", r.bold),
                    ("italic", r.italic),
                    ("underline", r.underline),
                    ("strikethrough", r.strikethrough),
                ] {
                    if let Some(v) = value {
                        fs.push(format!("\"{key}\":{v}"));
                    }
                }
                format!("{{{}}}", fs.join(","))
            })
            .collect();
        fields.push(format!("\"runs\":[{}]", items.join(",")));
    }
    Some(format!("{{{}}}", fields.join(",")))
}

fn push_string(out: &mut Vec<u8>, value: &str) {
    out.push(b'(');
    let mut bytes = vec![0xFE, 0xFF];
    for unit in value.encode_utf16() {
        bytes.extend_from_slice(&unit.to_be_bytes());
    }
    for b in bytes {
        if matches!(b, b'(' | b')' | b'\\') {
            out.push(b'\\');
        }
        out.push(b);
    }
    out.push(b')');
}

/// Writes EngineData with one paragraph run and one style run covering the whole text.
/// Unset fields fall back to Arial, 12 px, opaque black, left aligned.
pub fn build(text: &str, style: &TextStyle) -> Vec<u8> {
    // Photoshop separates paragraphs with CR and always terminates the last one.
    let mut body = text.replace("\r\n", "\r").replace('\n', "\r");
    body.push('\r');
    let length = body.encode_utf16().count();
    let base_size = style.size.filter(|s| s.is_finite() && *s > 0.0).unwrap_or(12.0);
    let base_color = style.color.unwrap_or(0xFF00_0000);
    let flag = |v: Option<bool>| v.unwrap_or(false);
    let leading = style.leading.filter(|l| l.is_finite() && *l > 0.0);

    let sheet_bytes = |run: Option<&TextStyleRun>| -> String {
        let size = run
            .and_then(|r| r.size)
            .filter(|s| s.is_finite() && *s > 0.0)
            .unwrap_or(base_size);
        let color = run.and_then(|r| r.color).unwrap_or(base_color);
        let channel = |shift: u32| f64::from((color >> shift) & 0xFF) / 255.0;
        let bold = run.and_then(|r| r.bold).unwrap_or(flag(style.bold));
        let italic = run.and_then(|r| r.italic).unwrap_or(flag(style.italic));
        let underline = run.and_then(|r| r.underline).unwrap_or(flag(style.underline));
        let strike = run
            .and_then(|r| r.strikethrough)
            .unwrap_or(flag(style.strikethrough));
        format!(
            "/StyleSheet << /StyleSheetData << /Font 0 \
             /FontSize {size:.4} /FauxBold {bold} /FauxItalic {italic} /AutoLeading {} /Leading {:.4} \
             /Tracking {} /Underline {underline} /Strikethrough {strike} /FontCaps {} \
             /FillColor << /Type 1 /Values [ {:.6} {:.6} {:.6} {:.6} ] >> >> >>",
            leading.is_none(),
            leading.unwrap_or(size * 1.2),
            style.tracking.filter(|t| t.is_finite()).unwrap_or(0.0).round() as i64,
            if flag(style.all_caps) { 2 } else { 0 },
            channel(24),
            channel(16),
            channel(8),
            channel(0),
        )
    };

    let mut out = Vec::new();
    out.extend_from_slice(b"\n\n<<\n/EngineDict <<\n/Editor << /Text ");
    push_string(&mut out, &body);
    out.extend_from_slice(
        format!(
            " >>\n/ParagraphRun <<\n/RunArray [ << /ParagraphSheet << /DefaultStyleSheet 0 \
             /Properties << /Justification {} >> >> >> ]\n/RunLengthArray [ {length} ]\n\
             /IsJoinable 1\n>>\n",
            style.justification.unwrap_or(0).min(6),
        )
        .as_bytes(),
    );
    if style.runs.is_empty() {
        out.extend_from_slice(
            format!(
                "/StyleRun <<\n/RunArray [ << {} >> ]\n\
                 /RunLengthArray [ {length} ]\n/IsJoinable 2\n>>\n>>\n",
                sheet_bytes(None),
            )
            .as_bytes(),
        );
    } else {
        let mut adjusted: Vec<(usize, Option<&TextStyleRun>)> = Vec::new();
        let mut rem = length;
        for run in &style.runs {
            if rem == 0 {
                break;
            }
            let take = run.length.min(rem);
            if take > 0 {
                adjusted.push((take, Some(run)));
                rem -= take;
            }
        }
        if rem > 0 {
            if let Some(last) = adjusted.last_mut() {
                last.0 += rem;
            } else {
                adjusted.push((rem, None));
            }
        }
        let mut sheets = String::new();
        let mut lens = Vec::with_capacity(adjusted.len());
        for (len, run) in &adjusted {
            sheets.push_str("<< ");
            sheets.push_str(&sheet_bytes(*run));
            sheets.push_str(" >> ");
            lens.push(len.to_string());
        }
        out.extend_from_slice(
            format!(
                "/StyleRun <<\n/RunArray [ {sheets}]\n\
                 /RunLengthArray [ {} ]\n/IsJoinable 2\n>>\n>>\n",
                lens.join(" "),
            )
            .as_bytes(),
        );
    }
    out.extend_from_slice(b"/ResourceDict <<\n/FontSet [ << /Name ");
    push_string(&mut out, style.font.as_deref().unwrap_or("ArialMT"));
    out.extend_from_slice(b" /Script 0 /FontType 1 /Synthetic 0 >> ]\n>>\n>>");
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Hand-written in the layout Photoshop uses: tabs, names, `.5` numbers, two runs.
    fn photoshop_like(second_size: &str) -> Vec<u8> {
        let mut data = Vec::new();
        data.extend_from_slice(b"\n\n<<\n\t/EngineDict\n\t<<\n\t\t/ParagraphRun << /RunArray [ << /ParagraphSheet << /Properties << /Justification 2 >> >> >> ] >>\n");
        data.extend_from_slice(b"\t\t/StyleRun << /RunArray [\n\t\t<< /StyleSheet << /StyleSheetData << /Font 1 /FontSize 36.0 /AutoLeading false /Leading 40.0 /FauxBold true /FontCaps 2 /Tracking -20 /FillColor << /Type 1 /Values [ 1.0 1.0 .5 0.0 ] >> >> >> >>\n");
        data.extend_from_slice(format!("\t\t<< /StyleSheet << /StyleSheetData << /Font 0 /FontSize {second_size} >> >> >>\n").as_bytes());
        data.extend_from_slice(b"\t\t] /RunLengthArray [ 2 3 ] >>\n\t>>\n\t/ResourceDict << /FontSet [ << /Name ");
        push_string(&mut data, "AdobeInvisFont");
        data.extend_from_slice(b" >> << /Name ");
        push_string(&mut data, "NotoSansJP-Bold (v2)");
        data.extend_from_slice(b" >> ] >>\n>>");
        data
    }

    #[test]
    fn reads_first_run_and_flags_mixed_formatting() {
        let style = extract_style(&parse(&photoshop_like("12.0")).unwrap());
        assert_eq!(style.font.as_deref(), Some("NotoSansJP-Bold (v2)"));
        assert_eq!(style.size, Some(36.0));
        assert_eq!(style.color, Some(0xFFFF_8000));
        assert_eq!(style.justification, Some(2));
        assert_eq!(style.bold, Some(true));
        assert_eq!(style.italic, None);
        assert_eq!(style.all_caps, Some(true));
        assert_eq!(style.tracking, Some(-20.0));
        assert_eq!(style.leading, Some(40.0));
        assert!(style.mixed);
    }

    #[test]
    fn build_then_parse_round_trips_unicode_and_style() {
        let style = TextStyle {
            font: Some("Noto(Sans)\\Test".into()),
            size: Some(40.0),
            color: Some(0x80FF_0040),
            justification: Some(1),
            bold: Some(true),
            italic: Some(false),
            underline: Some(true),
            strikethrough: Some(false),
            all_caps: Some(false),
            tracking: Some(50.0),
            leading: Some(46.0),
            mixed: false,
            runs: vec![],
        };
        // Includes parentheses, a backslash, CJK, Arabic, Hangul and a surrogate pair.
        let text = "a(b)\\ 漢字 العربية 한글 😀\nbaris dua";
        let data = build(text, &style);
        let root = parse(&data).unwrap();
        let mut got = extract_style(&root);
        got.runs.clear();
        assert_eq!(got, style);
        let stored = root.path(&["EngineDict", "Editor", "Text"]).unwrap();
        assert_eq!(stored.text().unwrap(), format!("{}\r", text.replace('\n', "\r")));
        let run_length = root.path(&["EngineDict", "StyleRun", "RunLengthArray"]).unwrap();
        let units = stored.text().unwrap().encode_utf16().count() as f64;
        assert_eq!(run_length.items(), [Value::Number(units)]);
    }

    #[test]
    fn rejects_malformed_input_without_panicking() {
        let valid = build("abc", &TextStyle::default());
        for end in 0..valid.len() - 1 {
            assert!(parse(&valid[..end]).is_none(), "truncated at {end}");
        }
        assert!(parse(b"<< /a [ ] ]").is_none());
        assert!(parse(b"[ 1 ]").is_none());
        assert!(parse("[".repeat(10_000).as_bytes()).is_none());
        assert!(parse(format!("<< /a {}", "[".repeat(10_000)).as_bytes()).is_none());
        assert!(parse(format!("<< /a [ {} ] >>", "1 ".repeat(MAX_NODES)).as_bytes()).is_none());
    }

    #[test]
    fn reads_multiple_style_runs_with_overrides() {
        let data = photoshop_like("12.0");
        let style = extract_style(&parse(&data).unwrap());
        assert_eq!(style.runs.len(), 2);
        assert_eq!(style.runs[0].length, 2);
        assert_eq!(style.runs[0].color, Some(0xFFFF_8000));
        assert_eq!(style.runs[0].size, Some(36.0));
        assert_eq!(style.runs[0].bold, Some(true));
        assert_eq!(style.runs[1].length, 3);
        assert_eq!(style.runs[1].color, None);
        assert_eq!(style.runs[1].size, Some(12.0));
        let json = style_json(&data).unwrap();
        assert!(json.contains(r#""runs":[{"length":2,"color":4294934528,"size":36,"bold":true"#), "{json}");
        assert!(json.contains(r#"{"length":3,"size":12}"#), "{json}");
    }

    #[test]
    fn build_multiple_runs_round_trips_color_and_size() {
        let style = TextStyle {
            size: Some(40.0),
            color: Some(0xFF11_1214),
            runs: vec![
                TextStyleRun { length: 2, color: Some(0xFFFF_0000), size: None, bold: Some(true), ..Default::default() },
                TextStyleRun { length: 3, color: Some(0xFF00_FF00), size: Some(24.0), italic: Some(true), ..Default::default() },
            ],
            ..TextStyle::default()
        };
        let data = build("ab\ncd", &style);
        let root = parse(&data).unwrap();
        let extracted = extract_style(&root);
        let text_len = root.path(&["EngineDict", "Editor", "Text"]).unwrap().text().unwrap().encode_utf16().count();
        // Runs must cover the whole body including trailing CR; "ab\n" is 3 units, so first run keeps 2 and second gets the rest.
        assert_eq!(extracted.runs.len(), 2);
        assert_eq!(extracted.runs[0].length, 2);
        assert_eq!(extracted.runs[1].length, text_len - 2);
        assert_eq!(extracted.runs[0].color, Some(0xFFFF_0000));
        assert_eq!(extracted.runs[0].bold, Some(true));
        assert_eq!(extracted.runs[1].color, Some(0xFF00_FF00));
        assert_eq!(extracted.runs[1].size, Some(24.0));
        assert_eq!(extracted.runs[1].italic, Some(true));
        assert_eq!(extracted.size, Some(40.0));
        assert_eq!(extracted.bold, Some(true));
    }

    #[test]
    fn style_json_escapes_font_names() {
        let style = TextStyle {
            font: Some("A\"B\\C".into()),
            ..TextStyle::default()
        };
        let json = style_json(&build("x", &style)).unwrap();
        assert!(json.contains(r#""font":"A\"B\\C""#), "{json}");
        assert!(style_json(b"garbage").is_none());
    }
}
