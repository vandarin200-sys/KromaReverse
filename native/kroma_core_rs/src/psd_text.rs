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
}

/// One character style run; `length` counts UTF-16 code units.
#[derive(Debug, Clone, PartialEq)]
pub struct Run {
    pub length: usize,
    pub style: TextStyle,
}

fn sheet_style(root: &Value, sheet: Option<&Value>) -> TextStyle {
    let field = |key: &str| sheet.and_then(|sheet| sheet.get(key));
    let font_index = field("Font")
        .and_then(Value::number)
        .unwrap_or(0.0)
        .max(0.0) as usize;
    let font = sheet
        .and_then(|_| root.path(&["ResourceDict", "FontSet"]))
        .and_then(|set| set.items().get(font_index))
        .and_then(|entry| entry.get("Name"))
        .and_then(Value::text)
        .filter(|name| !name.is_empty())
        .map(str::to_owned);
    let color = field("FillColor")
        .and_then(|c| c.get("Values"))
        .map(Value::items)
        .filter(|v| v.len() == 4)
        .map(|v| {
            v.iter().fold(0u32, |acc, c| {
                let byte = (c.number().unwrap_or(0.0).clamp(0.0, 1.0) * 255.0).round() as u32;
                (acc << 8) | byte
            })
        });
    let auto_leading = field("AutoLeading")
        .and_then(Value::boolean)
        .unwrap_or(true);
    TextStyle {
        font,
        size: field("FontSize").and_then(Value::number),
        color,
        justification: None,
        bold: field("FauxBold").and_then(Value::boolean),
        italic: field("FauxItalic").and_then(Value::boolean),
        underline: field("Underline").and_then(Value::boolean),
        strikethrough: field("Strikethrough").and_then(Value::boolean),
        all_caps: field("FontCaps")
            .and_then(Value::number)
            .map(|n| n == 2.0),
        tracking: field("Tracking").and_then(Value::number),
        leading: if auto_leading {
            None
        } else {
            field("Leading").and_then(Value::number)
        },
        mixed: false,
    }
}

fn run_array<'a>(root: &'a Value, key: &str) -> &'a [Value] {
    root.path(&["EngineDict", key, "RunArray"])
        .map_or(&[], Value::items)
}

/// Every character style run of the layer.
pub fn extract_runs(root: &Value) -> Vec<Run> {
    let lengths = root
        .path(&["EngineDict", "StyleRun", "RunLengthArray"])
        .map_or(&[][..], Value::items);
    run_array(root, "StyleRun")
        .iter()
        .zip(lengths)
        .map(|(run, length)| Run {
            length: length.number().unwrap_or(0.0).max(0.0) as usize,
            style: sheet_style(root, run.path(&["StyleSheet", "StyleSheetData"])),
        })
        .collect()
}

/// Reads the first style run and paragraph of a parsed EngineData tree.
pub fn extract_style(root: &Value) -> TextStyle {
    let sheets: Vec<Option<&Value>> = run_array(root, "StyleRun")
        .iter()
        .map(|run| run.path(&["StyleSheet", "StyleSheetData"]))
        .collect();
    let mut style = sheet_style(root, sheets.first().copied().flatten());
    style.justification = run_array(root, "ParagraphRun")
        .first()
        .and_then(|run| run.path(&["ParagraphSheet", "Properties", "Justification"]))
        .and_then(Value::number)
        .map(|n| n.max(0.0) as u32);
    style.mixed = sheets.windows(2).any(|pair| pair[0] != pair[1]);
    style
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

fn run_json(run: &Run) -> String {
    let s = &run.style;
    let mut out = format!(
        "{{\"length\":{},\"bold\":{},\"italic\":{}",
        run.length,
        s.bold.unwrap_or(false),
        s.italic.unwrap_or(false)
    );
    if let Some(size) = s.size {
        out.push_str(&format!(",\"size\":{size}"));
    }
    if let Some(color) = s.color {
        out.push_str(&format!(",\"color\":{color}"));
    }
    if let Some(font) = &s.font {
        out.push_str(",\"font\":");
        json_string(&mut out, font);
    }
    out.push('}');
    out
}

/// Parses `data` and renders the style as a flat JSON object for the Kotlin adapter.
pub fn style_json(data: &[u8]) -> Option<String> {
    let root = parse(data)?;
    let style = extract_style(&root);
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
    if style.mixed {
        let runs: Vec<String> = extract_runs(&root).iter().map(run_json).collect();
        fields.push(format!("\"runs\":[{}]", runs.join(",")));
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

fn style_sheet(style: &TextStyle, font_index: usize) -> String {
    let size = style
        .size
        .filter(|s| s.is_finite() && *s > 0.0)
        .unwrap_or(12.0);
    let color = style.color.unwrap_or(0xFF00_0000);
    let channel = |shift: u32| f64::from((color >> shift) & 0xFF) / 255.0;
    let flag = |v: Option<bool>| v.unwrap_or(false);
    let leading = style.leading.filter(|l| l.is_finite() && *l > 0.0);
    format!(
        "<< /StyleSheet << /StyleSheetData << /Font {font_index} \
         /FontSize {size:.4} /FauxBold {} /FauxItalic {} /AutoLeading {} /Leading {:.4} \
         /Tracking {} /Underline {} /Strikethrough {} /FontCaps {} \
         /FillColor << /Type 1 /Values [ {:.6} {:.6} {:.6} {:.6} ] >> >> >> >>",
        flag(style.bold),
        flag(style.italic),
        leading.is_none(),
        leading.unwrap_or(size * 1.2),
        style
            .tracking
            .filter(|t| t.is_finite())
            .unwrap_or(0.0)
            .round() as i64,
        flag(style.underline),
        flag(style.strikethrough),
        if flag(style.all_caps) { 2 } else { 0 },
        channel(24),
        channel(16),
        channel(8),
        channel(0),
    )
}

/// Writes EngineData with one style run covering the whole text.
pub fn build(text: &str, style: &TextStyle) -> Vec<u8> {
    let run = Run {
        length: usize::MAX,
        style: style.clone(),
    };
    build_runs(text, style.justification.unwrap_or(0), &[run])
}

/// Writes EngineData with one paragraph run. Run lengths are clamped to the text and the last
/// run absorbs the remainder. Unset fields fall back to Arial, 12 px, opaque black.
pub fn build_runs(text: &str, justification: u32, runs: &[Run]) -> Vec<u8> {
    // Photoshop separates paragraphs with CR and always terminates the last one.
    let mut body = text.replace("\r\n", "\r").replace('\n', "\r");
    body.push('\r');
    let total = body.encode_utf16().count();

    let mut fonts: Vec<&str> = Vec::new();
    let mut sheets = Vec::new();
    let mut lengths = Vec::new();
    let mut used = 0;
    for (i, run) in runs.iter().enumerate() {
        let length = if i + 1 == runs.len() {
            total - used
        } else {
            run.length.min(total - used)
        };
        if length == 0 {
            continue;
        }
        used += length;
        let name = run.style.font.as_deref().unwrap_or("ArialMT");
        let index = fonts.iter().position(|f| *f == name).unwrap_or_else(|| {
            fonts.push(name);
            fonts.len() - 1
        });
        sheets.push(style_sheet(&run.style, index));
        lengths.push(length.to_string());
    }

    let mut out = Vec::new();
    out.extend_from_slice(b"\n\n<<\n/EngineDict <<\n/Editor << /Text ");
    push_string(&mut out, &body);
    out.extend_from_slice(
        format!(
            " >>\n/ParagraphRun <<\n/RunArray [ << /ParagraphSheet << /DefaultStyleSheet 0 \
             /Properties << /Justification {} >> >> >> ]\n/RunLengthArray [ {total} ]\n\
             /IsJoinable 1\n>>\n/StyleRun <<\n/RunArray [ {} ]\n\
             /RunLengthArray [ {} ]\n/IsJoinable 2\n>>\n>>\n",
            justification.min(6),
            sheets.join(" "),
            lengths.join(" "),
        )
        .as_bytes(),
    );
    out.extend_from_slice(b"/ResourceDict <<\n/FontSet [");
    for font in fonts {
        out.extend_from_slice(b" << /Name ");
        push_string(&mut out, font);
        out.extend_from_slice(b" /Script 0 /FontType 1 /Synthetic 0 >>");
    }
    out.extend_from_slice(b" ]\n>>\n>>");
    out
}

/// Case- and punctuation-insensitive font key, without the "Regular"/"MT" suffixes.
fn font_key(name: &str) -> String {
    let mut key: String = name
        .chars()
        .filter(|c| c.is_alphanumeric())
        .flat_map(char::to_lowercase)
        .collect();
    for suffix in ["psmt", "mt", "regular"] {
        if key.len() > suffix.len() && key.ends_with(suffix) {
            key.truncate(key.len() - suffix.len());
        }
    }
    key
}

/// Index of the installed font with the same family and style. Never picks a near miss.
pub fn match_font(wanted: &str, installed: &[&str]) -> Option<usize> {
    let wanted = font_key(wanted);
    installed
        .iter()
        .position(|name| !wanted.is_empty() && font_key(name) == wanted)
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
        };
        // Includes parentheses, a backslash, CJK, Arabic, Hangul and a surrogate pair.
        let text = "a(b)\\ 漢字 العربية 한글 😀\nbaris dua";
        let data = build(text, &style);
        let root = parse(&data).unwrap();
        assert_eq!(extract_style(&root), style);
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
    fn style_json_escapes_font_names() {
        let style = TextStyle {
            font: Some("A\"B\\C".into()),
            ..TextStyle::default()
        };
        let json = style_json(&build("x", &style)).unwrap();
        assert!(json.contains(r#""font":"A\"B\\C""#), "{json}");
        assert!(style_json(b"garbage").is_none());
    }

    #[test]
    fn mixed_runs_round_trip_with_fonts_and_lengths() {
        let red = TextStyle {
            font: Some("A-Bold".into()),
            size: Some(20.0),
            color: Some(0xFFFF_0000),
            bold: Some(true),
            ..TextStyle::default()
        };
        let blue = TextStyle {
            font: Some("B".into()),
            size: Some(30.0),
            color: Some(0xFF00_00FF),
            ..TextStyle::default()
        };
        let data = build_runs(
            "ab😀cd",
            2,
            &[Run { length: 2, style: red }, Run { length: 1, style: blue }],
        );
        let root = parse(&data).unwrap();
        let runs = extract_runs(&root);
        // 6 UTF-16 units of text plus the closing CR.
        assert_eq!(runs.iter().map(|r| r.length).collect::<Vec<_>>(), [2, 5]);
        assert_eq!(runs[0].style.font.as_deref(), Some("A-Bold"));
        assert_eq!(runs[1].style.font.as_deref(), Some("B"));
        assert_eq!(runs[1].style.color, Some(0xFF00_00FF));
        assert!(extract_style(&root).mixed);
        assert!(style_json(&data).unwrap().contains("\"runs\":[{\"length\":2,"));
    }

    #[test]
    fn font_matching_requires_same_family_and_style() {
        let installed = ["Comic Neue Bold", "Arial", "Noto Sans Regular"];
        assert_eq!(match_font("ComicNeue-Bold", &installed), Some(0));
        assert_eq!(match_font("ArialMT", &installed), Some(1));
        assert_eq!(match_font("NotoSans", &installed), Some(2));
        assert_eq!(match_font("ComicNeue-Italic", &installed), None);
        assert_eq!(match_font("", &installed), None);
    }
}
