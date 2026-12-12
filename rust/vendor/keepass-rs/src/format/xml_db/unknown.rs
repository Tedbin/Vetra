//! DOM-preserving extraction and re-injection of unknown XML elements and custom attributes.
//!
//! KeePassXC, KeePassDX, and third-party plugins may attach custom attributes or non-standard
//! child elements to `<KeePassFile>`, `<Meta>`, `<Root>`, `<Group>`, or `<Entry>`.
//! Because `quick-xml` serde deserialization drops unrecognized fields, this module captures
//! unknown XML fragments on parse and re-injects them losslessly on serialization.

use std::collections::HashMap;

use base64::{engine::general_purpose as base64_engine, Engine as _};
use quick_xml::{
    events::{BytesEnd, BytesStart, Event},
    Reader, Writer,
};
use uuid::Uuid;
use zeroize::{Zeroize, Zeroizing};

/// Preserved unknown XML elements and attributes attached to KDBX structural nodes.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub(crate) struct UnknownXmlStore {
    pub keepass_file_attrs: Vec<(String, String)>,
    pub keepass_file_children: Vec<String>,
    pub meta_attrs: Vec<(String, String)>,
    pub meta_children: Vec<String>,
    pub root_attrs: Vec<(String, String)>,
    pub root_children: Vec<String>,
    pub group_attrs: HashMap<Uuid, Vec<(String, String)>>,
    pub group_children: HashMap<Uuid, Vec<String>>,
    pub entry_attrs: HashMap<Uuid, Vec<(String, String)>>,
    pub entry_children: HashMap<Uuid, Vec<String>>,
}


impl Drop for UnknownXmlStore {
    fn drop(&mut self) {
        for (k, v) in &mut self.keepass_file_attrs {
            k.zeroize();
            v.zeroize();
        }
        for c in &mut self.keepass_file_children {
            c.zeroize();
        }
        for (k, v) in &mut self.meta_attrs {
            k.zeroize();
            v.zeroize();
        }
        for c in &mut self.meta_children {
            c.zeroize();
        }
        for (k, v) in &mut self.root_attrs {
            k.zeroize();
            v.zeroize();
        }
        for c in &mut self.root_children {
            c.zeroize();
        }
        for attrs in self.group_attrs.values_mut() {
            for (k, v) in attrs {
                k.zeroize();
                v.zeroize();
            }
        }
        for children in self.group_children.values_mut() {
            for c in children {
                c.zeroize();
            }
        }
        for attrs in self.entry_attrs.values_mut() {
            for (k, v) in attrs {
                k.zeroize();
                v.zeroize();
            }
        }
        for children in self.entry_children.values_mut() {
            for c in children {
                c.zeroize();
            }
        }
    }
}

struct ZeroizingWriterBuf(Zeroizing<Vec<u8>>);

impl std::io::Write for ZeroizingWriterBuf {
    fn write(&mut self, buf: &[u8]) -> std::io::Result<usize> {
        self.0.extend_from_slice(buf);
        Ok(buf.len())
    }
    fn flush(&mut self) -> std::io::Result<()> {
        Ok(())
    }
}

impl UnknownXmlStore {
    pub(crate) fn is_empty(&self) -> bool {
        self.keepass_file_attrs.is_empty()
            && self.keepass_file_children.is_empty()
            && self.meta_attrs.is_empty()
            && self.meta_children.is_empty()
            && self.root_attrs.is_empty()
            && self.root_children.is_empty()
            && self.group_attrs.is_empty()
            && self.group_children.is_empty()
            && self.entry_attrs.is_empty()
            && self.entry_children.is_empty()
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ContainerKind {
    KeePassFile,
    Meta,
    Root,
    Group,
    Entry,
}

fn is_known_child(parent: ContainerKind, tag: &str) -> bool {
    match parent {
        ContainerKind::KeePassFile => matches!(tag, "Meta" | "Root"),
        ContainerKind::Meta => matches!(
            tag,
            "Generator"
                | "HeaderHash"
                | "DatabaseName"
                | "DatabaseNameChanged"
                | "DatabaseDescription"
                | "DatabaseDescriptionChanged"
                | "DefaultUserName"
                | "DefaultUserNameChanged"
                | "MaintenanceHistoryDays"
                | "Color"
                | "MasterKeyChanged"
                | "MasterKeyChangeRec"
                | "MasterKeyChangeForce"
                | "MasterKeyChangeForceOnce"
                | "MemoryProtection"
                | "CustomIcons"
                | "RecycleBinEnabled"
                | "RecycleBinUUID"
                | "RecycleBinChanged"
                | "EntryTemplatesGroup"
                | "EntryTemplatesGroupChanged"
                | "LastSelectedGroup"
                | "LastTopVisibleGroup"
                | "HistoryMaxItems"
                | "HistoryMaxSize"
                | "SettingsChanged"
                | "Binaries"
                | "CustomData"
        ),
        ContainerKind::Root => matches!(tag, "Group" | "DeletedObjects"),
        ContainerKind::Group => matches!(
            tag,
            "UUID"
                | "Name"
                | "Notes"
                | "IconID"
                | "CustomIconUUID"
                | "Times"
                | "IsExpanded"
                | "DefaultAutoTypeSequence"
                | "EnableAutoType"
                | "EnableSearching"
                | "LastTopVisibleEntry"
                | "Tags"
                | "PreviousParentGroup"
                | "CustomData"
                | "Group"
                | "Entry"
        ),
        ContainerKind::Entry => matches!(
            tag,
            "UUID"
                | "IconID"
                | "CustomIconUUID"
                | "ForegroundColor"
                | "BackgroundColor"
                | "OverrideURL"
                | "Tags"
                | "PreviousParentGroup"
                | "Times"
                | "String"
                | "Binary"
                | "AutoType"
                | "CustomData"
                | "History"
                | "QualityCheck"
        ),
    }
}

fn collect_attrs(start: &BytesStart<'_>) -> Vec<(String, String)> {
    let mut attrs = Vec::new();
    for attr in start.attributes().flatten() {
        let key = attr.key.as_ref().to_owned();
        let val = attr
            .normalized_value(quick_xml::XmlVersion::Implicit1_0)
            .map(|v| v.into_owned())
            .unwrap_or_else(|_| attr.value.as_ref().to_owned());
        attrs.push((key, val));
    }
    attrs
}

fn has_protected_attr(start: &BytesStart<'_>) -> bool {
    start
        .try_get_attribute("Protected")
        .ok()
        .flatten()
        .is_some_and(|a| a.value.eq_ignore_ascii_case("true") || &*a.value == "1")
}

fn decode_b64_uuid(text: &str) -> Option<Uuid> {
    let bytes = base64_engine::STANDARD.decode(text.trim()).ok()?;
    Uuid::from_slice(&bytes).ok()
}

struct Frame {
    kind: Option<ContainerKind>,
    uuid: Option<Uuid>,
    pending_attrs: Vec<(String, String)>,
    pending_children: Vec<String>,
    in_history: bool,
    expecting_uuid_text: bool,
}

/// Extracts unknown XML child elements and attributes from the decrypted KDBX XML document.
///
/// Any unknown element marked `Protected="True"` is intentionally skipped so unencrypted
/// protected values are never written back in plaintext.
pub(crate) fn extract_unknown_xml(xml: &[u8]) -> (UnknownXmlStore, Zeroizing<Vec<u8>>) {
    let xml = xml.strip_prefix(b"\xEF\xBB\xBF").unwrap_or(xml);
    let mut store = UnknownXmlStore::default();
    let mut strip_ranges: Vec<(usize, usize)> = Vec::new();
    let mut reader = Reader::from_reader(xml);
    let mut stack: Vec<Frame> = Vec::new();
    let mut buf = Vec::new();
    let mut skip_buf = Vec::new();

    loop {
        let event_start = reader.buffer_position() as usize;
        match reader.read_event_into(&mut buf) {
            Ok(Event::Eof) => break,
            Ok(Event::Start(e)) => {
                let tag = e.name().as_ref().to_owned();
                let in_history = stack.last().is_some_and(|f| f.in_history) || tag == "History";

                if !in_history {
                    if let Some(parent_frame) = stack.last_mut() {
                        if let Some(parent_kind) = parent_frame.kind {
                            if tag == "UUID" {
                                parent_frame.expecting_uuid_text = true;
                            } else if !is_known_child(parent_kind, &tag) {
                                let protected = has_protected_attr(&e);
                                skip_buf.clear();
                                if let Ok(span) = reader.read_to_end_into(quick_xml::name::QName(tag.as_str()), &mut skip_buf) {
                                    let end_pos = reader.buffer_position() as usize;
                                    if event_start <= span.start as usize
                                        && end_pos <= xml.len()
                                        && event_start < end_pos
                                    {
                                        strip_ranges.push((event_start, end_pos));
                                        if !protected {
                                            if let Some(raw_slice) = xml.get(event_start..end_pos) {
                                                if let Ok(raw_str) = std::str::from_utf8(raw_slice) {
                                                    parent_frame.pending_children.push(raw_str.to_owned());
                                                }
                                            }
                                        }
                                    }
                                }
                                buf.clear();
                                continue;
                            }
                        }
                    }
                }

                let kind = if in_history {
                    None
                } else {
                    match (stack.last().and_then(|f| f.kind), tag.as_str()) {
                        (None, "KeePassFile") => Some(ContainerKind::KeePassFile),
                        (Some(ContainerKind::KeePassFile), "Meta") => Some(ContainerKind::Meta),
                        (Some(ContainerKind::KeePassFile), "Root") => Some(ContainerKind::Root),
                        (Some(ContainerKind::Root | ContainerKind::Group), "Group") => {
                            Some(ContainerKind::Group)
                        }
                        (Some(ContainerKind::Group), "Entry") => Some(ContainerKind::Entry),
                        _ => None,
                    }
                };

                let pending_attrs = if kind.is_some() {
                    collect_attrs(&e)
                } else {
                    Vec::new()
                };

                stack.push(Frame {
                    kind,
                    uuid: None,
                    pending_attrs,
                    pending_children: Vec::new(),
                    in_history,
                    expecting_uuid_text: false,
                });
            }
            Ok(Event::Empty(e)) => {
                let tag = e.name().as_ref().to_owned();
                let in_history = stack.last().is_some_and(|f| f.in_history);
                if !in_history {
                    if let Some(parent_frame) = stack.last_mut() {
                        if let Some(parent_kind) = parent_frame.kind {
                            if !is_known_child(parent_kind, &tag) {
                                let end_pos = reader.buffer_position() as usize;
                                if event_start < end_pos && end_pos <= xml.len() {
                                    strip_ranges.push((event_start, end_pos));
                                    if !has_protected_attr(&e) {
                                        if let Some(raw_slice) = xml.get(event_start..end_pos) {
                                            if let Ok(raw_str) = std::str::from_utf8(raw_slice) {
                                                parent_frame.pending_children.push(raw_str.to_owned());
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Ok(Event::Text(e)) => {
                let len = stack.len();
                if len >= 2 {
                    if let Some(parent) = stack.get_mut(len - 2) {
                        if parent.expecting_uuid_text {
                            parent.uuid = decode_b64_uuid(e.as_ref());
                            parent.expecting_uuid_text = false;
                        }
                    }
                }
            }
            Ok(Event::End(_)) => {
                if let Some(frame) = stack.pop() {
                    if let Some(parent) = stack.last_mut() {
                        parent.expecting_uuid_text = false;
                    }
                    if let Some(kind) = frame.kind {
                        match kind {
                            ContainerKind::KeePassFile => {
                                store.keepass_file_attrs = frame.pending_attrs;
                                store.keepass_file_children = frame.pending_children;
                            }
                            ContainerKind::Meta => {
                                store.meta_attrs = frame.pending_attrs;
                                store.meta_children = frame.pending_children;
                            }
                            ContainerKind::Root => {
                                store.root_attrs = frame.pending_attrs;
                                store.root_children = frame.pending_children;
                            }
                            ContainerKind::Group => {
                                if let Some(uuid) = frame.uuid {
                                    if !frame.pending_attrs.is_empty() {
                                        store.group_attrs.insert(uuid, frame.pending_attrs);
                                    }
                                    if !frame.pending_children.is_empty() {
                                        store.group_children.insert(uuid, frame.pending_children);
                                    }
                                }
                            }
                            ContainerKind::Entry => {
                                if let Some(uuid) = frame.uuid {
                                    if !frame.pending_attrs.is_empty() {
                                        store.entry_attrs.insert(uuid, frame.pending_attrs);
                                    }
                                    if !frame.pending_children.is_empty() {
                                        store.entry_children.insert(uuid, frame.pending_children);
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Ok(_) => {}
            Err(_) => break,
        }
        buf.clear();
    }

    if strip_ranges.is_empty() {
        return (store, Zeroizing::new(xml.to_vec()));
    }
    let mut cleaned = Zeroizing::new(Vec::with_capacity(xml.len()));
    let mut cursor = 0usize;
    for (start, end) in strip_ranges {
        if start >= cursor && end <= xml.len() {
            if let Some(chunk) = xml.get(cursor..start) {
                cleaned.extend_from_slice(chunk);
            }
            cursor = end;
        }
    }
    if let Some(tail) = xml.get(cursor..) {
        cleaned.extend_from_slice(tail);
    }
    (store, cleaned)
}

struct WriteFrame {
    kind: Option<ContainerKind>,
    uuid: Option<Uuid>,
    in_history: bool,
    expecting_uuid: bool,
    /// When a Group/Entry start tag is deferred until its `<UUID>` is observed so we can attach
    /// preserved attributes to the opening tag.
    deferred_start: Option<Vec<u8>>,
    deferred_events: Vec<Event<'static>>,
}

fn flush_deferred_start(
    frame: &mut WriteFrame,
    store: &UnknownXmlStore,
    writer: &mut Writer<ZeroizingWriterBuf>,
) -> Result<(), quick_xml::Error> {
    if let Some(tag_bytes) = frame.deferred_start.take() {
        let tag_str = String::from_utf8_lossy(&tag_bytes);
        let mut start = BytesStart::new(tag_str.as_ref());
        let attrs = match (frame.kind, frame.uuid) {
            (Some(ContainerKind::Group), Some(uuid)) => store.group_attrs.get(&uuid),
            (Some(ContainerKind::Entry), Some(uuid)) => store.entry_attrs.get(&uuid),
            _ => None,
        };
        if let Some(attrs) = attrs {
            for (k, v) in attrs {
                start.push_attribute((k.as_str(), v.as_str()));
            }
        }
        writer.write_event(Event::Start(start))?;
        for ev in frame.deferred_events.drain(..) {
            writer.write_event(ev)?;
        }
    }
    Ok(())
}

/// Re-injects preserved unknown XML elements and custom attributes into serialized KDBX XML.
#[cfg(feature = "save_kdbx4")]
pub(crate) fn reinject_unknown_xml(
    xml: &[u8],
    store: &UnknownXmlStore,
) -> Result<Zeroizing<Vec<u8>>, quick_xml::Error> {
    if store.is_empty() {
        return Ok(Zeroizing::new(xml.to_vec()));
    }

    let mut reader = Reader::from_reader(xml);
    let mut writer = Writer::new(ZeroizingWriterBuf(Zeroizing::new(Vec::with_capacity(xml.len() + 256))));
    let mut stack: Vec<WriteFrame> = Vec::new();
    let mut buf = Vec::new();

    loop {
        match reader.read_event_into(&mut buf)? {
            Event::Eof => break,
            Event::Start(e) => {
                let tag_name = e.name().as_ref().as_bytes().to_vec();
                let tag_str = String::from_utf8_lossy(&tag_name).into_owned();
                let in_history = stack.last().is_some_and(|f| f.in_history) || tag_str == "History";

                if let Some(parent) = stack.last_mut() {
                    if !in_history && parent.kind.is_some() && tag_str == "UUID" {
                        parent.expecting_uuid = true;
                        if parent.deferred_start.is_some() {
                            parent.deferred_events.push(Event::Start(e.into_owned()));
                            stack.push(WriteFrame {
                                kind: None,
                                uuid: None,
                                in_history,
                                expecting_uuid: false,
                                deferred_start: None,
                                deferred_events: Vec::new(),
                            });
                            buf.clear();
                            continue;
                        }
                    } else if parent.deferred_start.is_some() {
                        // A child other than UUID appeared first; flush start without UUID attrs
                        flush_deferred_start(parent, store, &mut writer)?;
                    }
                }

                let kind = if in_history {
                    None
                } else {
                    match (stack.last().and_then(|f| f.kind), tag_str.as_str()) {
                        (None, "KeePassFile") => Some(ContainerKind::KeePassFile),
                        (Some(ContainerKind::KeePassFile), "Meta") => Some(ContainerKind::Meta),
                        (Some(ContainerKind::KeePassFile), "Root") => Some(ContainerKind::Root),
                        (Some(ContainerKind::Root | ContainerKind::Group), "Group") => {
                            Some(ContainerKind::Group)
                        }
                        (Some(ContainerKind::Group), "Entry") => Some(ContainerKind::Entry),
                        _ => None,
                    }
                };

                match kind {
                    Some(ContainerKind::KeePassFile) => {
                        let mut patched = e.into_owned();
                        for (k, v) in &store.keepass_file_attrs {
                            patched.push_attribute((k.as_str(), v.as_str()));
                        }
                        writer.write_event(Event::Start(patched))?;
                        stack.push(WriteFrame {
                            kind,
                            uuid: None,
                            in_history,
                            expecting_uuid: false,
                            deferred_start: None,
                            deferred_events: Vec::new(),
                        });
                    }
                    Some(ContainerKind::Meta) => {
                        let mut patched = e.into_owned();
                        for (k, v) in &store.meta_attrs {
                            patched.push_attribute((k.as_str(), v.as_str()));
                        }
                        writer.write_event(Event::Start(patched))?;
                        stack.push(WriteFrame {
                            kind,
                            uuid: None,
                            in_history,
                            expecting_uuid: false,
                            deferred_start: None,
                            deferred_events: Vec::new(),
                        });
                    }
                    Some(ContainerKind::Root) => {
                        let mut patched = e.into_owned();
                        for (k, v) in &store.root_attrs {
                            patched.push_attribute((k.as_str(), v.as_str()));
                        }
                        writer.write_event(Event::Start(patched))?;
                        stack.push(WriteFrame {
                            kind,
                            uuid: None,
                            in_history,
                            expecting_uuid: false,
                            deferred_start: None,
                            deferred_events: Vec::new(),
                        });
                    }
                    Some(ContainerKind::Group) if !store.group_attrs.is_empty() => {
                        stack.push(WriteFrame {
                            kind,
                            uuid: None,
                            in_history,
                            expecting_uuid: false,
                            deferred_start: Some(tag_name),
                            deferred_events: Vec::new(),
                        });
                    }
                    Some(ContainerKind::Entry) if !store.entry_attrs.is_empty() => {
                        stack.push(WriteFrame {
                            kind,
                            uuid: None,
                            in_history,
                            expecting_uuid: false,
                            deferred_start: Some(tag_name),
                            deferred_events: Vec::new(),
                        });
                    }
                    _ => {
                        writer.write_event(Event::Start(e.into_owned()))?;
                        stack.push(WriteFrame {
                            kind,
                            uuid: None,
                            in_history,
                            expecting_uuid: false,
                            deferred_start: None,
                            deferred_events: Vec::new(),
                        });
                    }
                }
            }
            Event::Text(e) => {
                // Check if parent of current `<UUID>` frame is expecting UUID text
                let len = stack.len();
                if len >= 2 {
                    if let Some(parent) = stack.get_mut(len - 2) {
                        if parent.expecting_uuid {
                            parent.uuid = decode_b64_uuid(e.as_ref());
                            parent.expecting_uuid = false;
                            if parent.deferred_start.is_some() {
                                parent.deferred_events.push(Event::Text(e.into_owned()));
                                flush_deferred_start(parent, store, &mut writer)?;
                                buf.clear();
                                continue;
                            }
                        }
                    }
                }
                if let Some(frame) = stack.last_mut() {
                    if frame.deferred_start.is_some() {
                        frame.deferred_events.push(Event::Text(e.into_owned()));
                        buf.clear();
                        continue;
                    }
                }
                writer.write_event(Event::Text(e.into_owned()))?;
            }
            Event::End(e) => {
                if let Some(mut frame) = stack.pop() {
                    flush_deferred_start(&mut frame, store, &mut writer)?;
                    if let Some(kind) = frame.kind {
                        let children: Option<&[String]> = match kind {
                            ContainerKind::KeePassFile => Some(&store.keepass_file_children),
                            ContainerKind::Meta => Some(&store.meta_children),
                            ContainerKind::Root => Some(&store.root_children),
                            ContainerKind::Group => frame
                                .uuid
                                .and_then(|u| store.group_children.get(&u))
                                .map(Vec::as_slice),
                            ContainerKind::Entry => frame
                                .uuid
                                .and_then(|u| store.entry_children.get(&u))
                                .map(Vec::as_slice),
                        };
                        if let Some(children) = children {
                            for raw_xml in children {
                                writer.get_mut().0.extend_from_slice(raw_xml.as_bytes());
                            }
                        }
                    }
                }
                let end_tag = BytesEnd::new(e.name().as_ref().to_owned());
                writer.write_event(Event::End(end_tag))?;
            }
            ev => {
                if let Some(frame) = stack.last_mut() {
                    if frame.deferred_start.is_some() {
                        flush_deferred_start(frame, store, &mut writer)?;
                    }
                }
                writer.write_event(ev.into_owned())?;
            }
        }
        buf.clear();
    }

    Ok(writer.into_inner().0)
}

#[cfg(all(test, feature = "save_kdbx4"))]
#[allow(clippy::unwrap_used)]
mod tests {
    use crate::config::InnerCipherConfig;
    use crate::format::xml_db::{parse_xml, to_xml};

    #[test]
    fn round_trips_unknown_xml_nodes_and_custom_attributes() {
        let xml = r#"<KeePassFile vendor="keepassxc">
            <Meta customMeta="v1">
                <DatabaseName>Test</DatabaseName>
                <PluginMeta version="2"><Flag>enabled</Flag></PluginMeta>
            </Meta>
            <Root>
                <Group grpAttr="g1">
                    <UUID>tP/vJ/3uSHyomfPZ4dXVlg==</UUID>
                    <Name>Root</Name>
                    <GroupExt>kept-group-node</GroupExt>
                    <Entry entryAttr="e1">
                        <UUID>AAECAwQFBgcICQoLDA0ODw==</UUID>
                        <String><Key>Title</Key><Value>Demo</Value></String>
                        <ThirdPartyTag foo="bar"><Nested>42</Nested></ThirdPartyTag>
                    </Entry>
                </Group>
            </Root>
        </KeePassFile>"#;

        let mut dec = InnerCipherConfig::Plain.get_cipher(&[]).unwrap();
        let db = parse_xml(xml.as_bytes(), &[], &mut *dec).unwrap();

        let mut enc = InnerCipherConfig::Plain.get_cipher(&[]).unwrap();
        let (out_xml, _) = to_xml(&db, &mut *enc).unwrap();
        let out_str = std::str::from_utf8(&out_xml).unwrap();

        assert!(out_str.contains(r#"vendor="keepassxc""#), "missing KeePassFile attr: {}", out_str);
        assert!(out_str.contains(r#"customMeta="v1""#), "missing Meta attr: {}", out_str);
        assert!(out_str.contains(r#"<PluginMeta version="2"><Flag>enabled</Flag></PluginMeta>"#), "missing Meta child: {}", out_str);
        assert!(out_str.contains(r#"grpAttr="g1""#), "missing Group attr: {}", out_str);
        assert!(out_str.contains(r#"<GroupExt>kept-group-node</GroupExt>"#), "missing Group child: {}", out_str);
        assert!(out_str.contains(r#"entryAttr="e1""#), "missing Entry attr: {}", out_str);
        assert!(out_str.contains(r#"<ThirdPartyTag foo="bar"><Nested>42</Nested></ThirdPartyTag>"#), "missing Entry child: {}", out_str);
    }
}
