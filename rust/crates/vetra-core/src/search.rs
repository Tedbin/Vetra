use std::collections::{HashMap, HashSet};

use unicode_normalization::UnicodeNormalization;

use crate::models::EntrySummary;
use crate::pinyin_table::pinyin_initials;

/// Sub-millisecond in-memory search index supporting:
/// - Unicode NFKC + case/diacritic folding
/// - CJK Unigram + Bigram matching (e.g. "招行" / "银行" -> "招商银行")
/// - Compact Pinyin initial matching with polyphone expansion (e.g. "zsyh" -> "招商银行")
/// - English / ASCII prefix & substring matching
#[derive(Debug, Default)]
pub struct VaultSearchIndex {
    /// Lowercase normalized token -> set of entry indices
    postings: HashMap<String, Vec<usize>>,
    /// Per-entry normalized full searchable texts & pinyin initial strings for exact substring/prefix verification
    docs: Vec<IndexedDoc>,
}

#[derive(Debug)]
struct IndexedDoc {
    uuid: String,
    normalized_text: String,
    pinyin_initials_variants: Vec<String>,
}

impl VaultSearchIndex {
    pub fn build(entries: &[EntrySummary]) -> Self {
        let mut postings: HashMap<String, Vec<usize>> = HashMap::new();
        let mut docs = Vec::with_capacity(entries.len());

        for (doc_id, entry) in entries.iter().enumerate() {
            let mut combined = String::new();
            combined.push_str(&entry.title);
            combined.push(' ');
            combined.push_str(&entry.subtitle);
            for url in &entry.urls {
                combined.push(' ');
                combined.push_str(url);
            }
            for tag in &entry.tags {
                combined.push(' ');
                combined.push_str(tag);
            }

            let normalized = normalize_text(&combined);
            let pinyin_variants = extract_pinyin_initial_variants(&normalized);
            let mut tokens: HashSet<String> = HashSet::new();

            // 1. ASCII / Latin word tokens & prefixes
            for word in normalized
                .split(|c: char| !c.is_alphanumeric())
                .filter(|w| !w.is_empty())
            {
                if word.is_ascii() {
                    tokens.insert(word.to_owned());
                    let chars: Vec<char> = word.chars().collect();
                    for len in 1..=chars.len().min(8) {
                        tokens.insert(chars[..len].iter().collect());
                    }
                }
            }

            // 2. CJK Unigrams & Bigrams
            let cjk_chars: Vec<char> = normalized.chars().filter(|&c| is_cjk(c)).collect();
            for &ch in &cjk_chars {
                tokens.insert(ch.to_string());
            }
            for win in cjk_chars.windows(2) {
                let mut bg = String::with_capacity(8);
                bg.push(win[0]);
                bg.push(win[1]);
                tokens.insert(bg);
            }

            // 3. Pinyin initial prefixes (length 1..=8)
            for py in &pinyin_variants {
                let bytes = py.as_bytes();
                for len in 1..=bytes.len().min(8) {
                    if let Ok(prefix) = std::str::from_utf8(&bytes[..len]) {
                        tokens.insert(prefix.to_owned());
                    }
                }
            }

            for token in tokens {
                postings.entry(token).or_default().push(doc_id);
            }

            docs.push(IndexedDoc {
                uuid: entry.uuid.clone(),
                normalized_text: normalized,
                pinyin_initials_variants: pinyin_variants,
            });
        }

        Self { postings, docs }
    }

    /// Returns the set of matching entry UUIDs for a query string.
    pub fn search_uuids(&self, query: &str) -> HashSet<String> {
        let norm_query = normalize_text(query);
        let terms: Vec<&str> = norm_query.split_whitespace().collect();
        if terms.is_empty() {
            return self.docs.iter().map(|d| d.uuid.clone()).collect();
        }

        let mut candidate_ids: Option<HashSet<usize>> = None;

        for term in &terms {
            let term_matches = self.match_single_term(term);
            candidate_ids = Some(match candidate_ids {
                None => term_matches,
                Some(prev) => prev.intersection(&term_matches).copied().collect(),
            });
            if candidate_ids.as_ref().is_some_and(HashSet::is_empty) {
                return HashSet::new();
            }
        }

        candidate_ids
            .unwrap_or_default()
            .into_iter()
            .filter_map(|id| self.docs.get(id).map(|d| d.uuid.clone()))
            .collect()
    }

    fn match_single_term(&self, term: &str) -> HashSet<usize> {
        let mut results = HashSet::new();
        let cjk_chars: Vec<char> = term.chars().filter(|&c| is_cjk(c)).collect();

        if !cjk_chars.is_empty() {
            // Intersect CJK bigram postings when >= 2 CJK chars, else unigram
            let mut candidates: Option<HashSet<usize>> = None;
            if cjk_chars.len() >= 2 {
                for win in cjk_chars.windows(2) {
                    let mut bg = String::with_capacity(8);
                    bg.push(win[0]);
                    bg.push(win[1]);
                    let set: HashSet<usize> = self
                        .postings
                        .get(&bg)
                        .map(|v| v.iter().copied().collect())
                        .unwrap_or_default();
                    candidates = Some(match candidates {
                        None => set,
                        Some(prev) => prev.intersection(&set).copied().collect(),
                    });
                }
            } else if let Some(ch) = cjk_chars.first()
                && let Some(list) = self.postings.get(&ch.to_string())
            {
                candidates = Some(list.iter().copied().collect());
            }

            // Fallback: also allow non-contiguous CJK subsequence (e.g. "招行" matching "招商银行")
            if candidates.as_ref().is_none_or(HashSet::is_empty) && cjk_chars.len() >= 2 {
                let mut subseq_candidates: Option<HashSet<usize>> = None;
                for &ch in &cjk_chars {
                    let set: HashSet<usize> = self
                        .postings
                        .get(&ch.to_string())
                        .map(|v| v.iter().copied().collect())
                        .unwrap_or_default();
                    subseq_candidates = Some(match subseq_candidates {
                        None => set,
                        Some(prev) => prev.intersection(&set).copied().collect(),
                    });
                }
                for id in subseq_candidates.unwrap_or_default() {
                    if let Some(doc) = self.docs.get(id)
                        && is_ordered_subsequence(&doc.normalized_text, &cjk_chars)
                    {
                        results.insert(id);
                    }
                }
                return results;
            }

            for id in candidates.unwrap_or_default() {
                if let Some(doc) = self.docs.get(id)
                    && (doc.normalized_text.contains(term)
                        || is_ordered_subsequence(&doc.normalized_text, &cjk_chars))
                {
                    results.insert(id);
                }
            }
            return results;
        }

        // Pure ASCII / Latin / Pinyin initial query: union prefix postings with substring matches
        // so searching "hub" matches both "hubspot" (prefix) and "github" (mid-word substring).
        let key_prefix: String = term.chars().take(8).collect();
        if let Some(list) = self.postings.get(&key_prefix) {
            for &id in list {
                if let Some(doc) = self.docs.get(id)
                    && (doc.normalized_text.contains(term)
                        || doc
                            .pinyin_initials_variants
                            .iter()
                            .any(|py| py.contains(term)))
                {
                    results.insert(id);
                }
            }
        }
        for (id, doc) in self.docs.iter().enumerate() {
            if !results.contains(&id)
                && (doc.normalized_text.contains(term)
                    || doc
                        .pinyin_initials_variants
                        .iter()
                        .any(|py| py.contains(term)))
            {
                results.insert(id);
            }
        }
        results
    }
}

/// Normalizes text using Unicode NFKC + NFD diacritic stripping + lowercase folding.
pub fn normalize_text(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for ch in input.nfkc() {
        if is_cjk(ch) {
            out.push(ch);
        } else {
            // Strip combining diacritical marks (e.g. café -> cafe) and lowercase
            for decomposed in ch.nfd() {
                if !is_combining_mark(decomposed) {
                    for lower in decomposed.to_lowercase() {
                        out.push(lower);
                    }
                }
            }
        }
    }
    out
}

fn is_cjk(ch: char) -> bool {
    let cp = ch as u32;
    (0x4E00..=0x9FFF).contains(&cp) || (0x3400..=0x4DBF).contains(&cp)
}

fn is_combining_mark(ch: char) -> bool {
    let cp = ch as u32;
    (0x0300..=0x036F).contains(&cp)
}

fn is_ordered_subsequence(haystack: &str, needle: &[char]) -> bool {
    let mut needle_iter = needle.iter().copied();
    let Some(mut target) = needle_iter.next() else {
        return true;
    };
    for ch in haystack.chars() {
        if ch == target {
            match needle_iter.next() {
                Some(next) => target = next,
                None => return true,
            }
        }
    }
    false
}

/// Extracts Pinyin initial strings for CJK segments (with bounded polyphone expansion, max 16 variants).
fn extract_pinyin_initial_variants(normalized: &str) -> Vec<String> {
    let mut variants = vec![String::new()];
    for ch in normalized.chars() {
        if is_cjk(ch) {
            let initials = pinyin_initials(ch);
            if initials.is_empty() {
                continue;
            }
            if initials.len() == 1 || variants.len() >= 16 {
                let letter = initials[0] as char;
                for v in &mut variants {
                    v.push(letter);
                }
            } else {
                let mut next = Vec::with_capacity(variants.len() * initials.len());
                for v in &variants {
                    for &b in initials {
                        let mut clone = v.clone();
                        clone.push(b as char);
                        next.push(clone);
                        if next.len() >= 16 {
                            break;
                        }
                    }
                    if next.len() >= 16 {
                        break;
                    }
                }
                variants = next;
            }
        }
    }
    variants.retain(|v| !v.is_empty());
    variants
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::EntryKind;

    fn sample_entry(uuid: &str, title: &str, subtitle: &str) -> EntrySummary {
        EntrySummary {
            uuid: uuid.to_owned(),
            group_uuid: "g1".to_owned(),
            kind: EntryKind::Login,
            title: title.to_owned(),
            subtitle: subtitle.to_owned(),
            urls: vec![],
            tags: vec![],
            is_favorite: false,
            has_totp: false,
            has_passkey: false,
            has_attachments: false,
            icon_key: None,
            updated_at_epoch_sec: 0,
            expires: false,
            expiry_time_epoch_sec: None,
        }
    }

    #[test]
    fn matches_chinese_bigram_subsequence_and_pinyin_initials() {
        let entries = vec![
            sample_entry("1", "招商银行", "cmb@example.com"),
            sample_entry("2", "支付宝", "alipay"),
            sample_entry("3", "Café GitHub", "octocat"),
        ];
        let index = VaultSearchIndex::build(&entries);

        // Bigram substring
        assert!(index.search_uuids("银行").contains("1"));
        // Non-contiguous Chinese abbreviation
        assert!(index.search_uuids("招行").contains("1"));
        // Polyphone Pinyin initial: 招商银行 -> zsyh & zsyx
        assert!(index.search_uuids("zsyh").contains("1"));
        assert!(index.search_uuids("zsyx").contains("1"));
        assert!(index.search_uuids("zfb").contains("2"));
        // Diacritic folding + ASCII prefix
        assert!(index.search_uuids("cafe").contains("3"));
        assert!(index.search_uuids("git").contains("3"));
    }

    #[test]
    fn unions_prefix_and_midword_substring_matches() {
        let entries = vec![
            sample_entry("e-gh", "GitHub", "octocat"),
            sample_entry("e-hs", "HubSpot", "crm"),
        ];
        let index = VaultSearchIndex::build(&entries);
        let hits = index.search_uuids("hub");
        assert!(hits.contains("e-gh"), "expected mid-word match GitHub");
        assert!(hits.contains("e-hs"), "expected prefix match HubSpot");
        assert_eq!(hits.len(), 2);
    }
}
