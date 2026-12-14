//! Offline NIST SP 800-63B-4 password strength evaluation.
//!
//! Combines a zxcvbn-style structural crack-entropy estimator (detecting keyboard spatial walks,
//! alphabetical/numeric sequences, calendar dates, repeated substrings, and dictionary words with
//! leet-speak normalization) with a local offline common/weak password blocklist.

use std::collections::HashSet;

/// Structured result of offline NIST SP 800-63B-4 password evaluation.
#[derive(Debug, Clone, PartialEq)]
pub struct PasswordStrengthReport {
    /// Coarse zxcvbn-aligned score in `0..=4` (0 = very weak/blocklisted, 4 = very strong).
    pub score: u8,
    /// Estimated effective crack entropy in bits after structural pattern penalties.
    pub entropy_bits: f64,
    /// Estimated `log10(guesses)` needed for an offline attacker.
    pub guesses_log10: f64,
    /// True when the password matches the local offline common/weak blocklist.
    pub is_blocklisted: bool,
    /// True when the password is below NIST SP 800-63B-4 acceptability thresholds.
    pub is_weak: bool,
    /// Machine-readable structural findings (e.g. `"blocklisted"`, `"too_short"`, `"keyboard_pattern"`).
    pub warnings: Vec<&'static str>,
}

/// Minimum acceptable length per NIST SP 800-63B-4 for user-chosen secrets.
const NIST_MIN_LENGTH: usize = 8;
/// Effective crack-entropy threshold (bits) below which a password is flagged as weak.
const WEAK_ENTROPY_BITS_THRESHOLD: f64 = 45.0;

/// Curated offline common/weak password blocklist (lowercase, normalized).
const COMMON_BLOCKLIST: &[&str] = &[
    "000000",
    "00000000",
    "111111",
    "11111111",
    "123123",
    "123456",
    "1234567",
    "12345678",
    "123456789",
    "1234567890",
    "123456789a",
    "1q2w3e4r",
    "1q2w3e4r5t",
    "1qaz2wsx",
    "222222",
    "5201314",
    "654321",
    "666666",
    "7777777",
    "888888",
    "88888888",
    "987654321",
    "999999",
    "abc123",
    "abc12345",
    "abcdef",
    "abcdefg",
    "access",
    "admin",
    "admin123",
    "admin1234",
    "administrator",
    "asdfgh",
    "asdfghjkl",
    "ashley",
    "bailey",
    "baseball",
    "basketball",
    "batman",
    "charlie",
    "changeme",
    "chocolate",
    "computer",
    "default",
    "donald",
    "dragon",
    "football",
    "freedom",
    "guest",
    "hello123",
    "iloveyou",
    "jennifer",
    "jessica",
    "jordan",
    "letmein",
    "login123",
    "lovely",
    "master",
    "matrix",
    "michael",
    "monkey",
    "mustang",
    "pass1234",
    "passw0rd",
    "password",
    "password1",
    "password12",
    "password123",
    "password1234",
    "password!",
    "princess",
    "qazwsx",
    "qazwsxedc",
    "qwerty",
    "qwerty123",
    "qwerty1234",
    "qwertyuiop",
    "root",
    "root1234",
    "secret",
    "secret123",
    "shadow",
    "soccer",
    "starwars",
    "summer2024",
    "summer2025",
    "summer2026",
    "sunshine",
    "superman",
    "test123",
    "test1234",
    "testing123",
    "toor",
    "trustno1",
    "welcome",
    "welcome1",
    "welcome123",
    "whatever",
    "winter2024",
    "winter2025",
    "winter2026",
    "woaini",
    "zaq12wsx",
    "zxcvbn",
    "zxcvbnm",
];

/// Curated offline dictionary of high-frequency base words used for zxcvbn-style token matching.
const COMMON_DICTIONARY_WORDS: &[&str] = &[
    "access",
    "account",
    "admin",
    "apple",
    "august",
    "autumn",
    "backup",
    "batman",
    "bridge",
    "butter",
    "castle",
    "change",
    "cheese",
    "cipher",
    "client",
    "coffee",
    "cookie",
    "crypto",
    "december",
    "default",
    "dollar",
    "dragon",
    "family",
    "flower",
    "football",
    "forest",
    "friday",
    "friend",
    "garden",
    "github",
    "golden",
    "google",
    "helper",
    "hockey",
    "hunter",
    "january",
    "killer",
    "knight",
    "legend",
    "letmein",
    "login",
    "lovely",
    "manage",
    "market",
    "master",
    "matrix",
    "member",
    "mobile",
    "monday",
    "monkey",
    "october",
    "office",
    "orange",
    "passwd",
    "password",
    "planet",
    "player",
    "portal",
    "princess",
    "purple",
    "qwerty",
    "ranger",
    "rocket",
    "school",
    "secret",
    "secure",
    "server",
    "shadow",
    "silver",
    "simple",
    "soccer",
    "spring",
    "strong",
    "summer",
    "sunday",
    "sunshine",
    "superman",
    "system",
    "tennis",
    "unlock",
    "update",
    "verify",
    "wallet",
    "welcome",
    "window",
    "winner",
    "winter",
    "wizard",
];

/// QWERTY keyboard adjacency rows and column diagonals for spatial walk detection.
const KEYBOARD_PATTERNS: &[&str] = &[
    "`1234567890-=",
    "qwertyuiop[]\\",
    "asdfghjkl;'",
    "zxcvbnm,./",
    "1qaz",
    "2wsx",
    "3edc",
    "4rfv",
    "5tgb",
    "6yhn",
    "7ujm",
    "8ik,",
    "9ol.",
    "0p;/",
    "qazwsxedc",
    "zaq12wsx",
    "1q2w3e4r5t6y7u8i9o0p",
];

/// Returns `true` when `password` fails NIST SP 800-63B-4 offline blocklist or crack-entropy checks.
pub fn is_weak_password_nist(password: &str) -> bool {
    evaluate_password_strength(password).is_weak
}

/// Evaluates `password` using offline NIST SP 800-63B-4 blocklist screening and zxcvbn-style
/// structural pattern analysis.
pub fn evaluate_password_strength(password: &str) -> PasswordStrengthReport {
    let chars: Vec<char> = password.chars().collect();
    let len = chars.len();
    if len == 0 {
        return PasswordStrengthReport {
            score: 0,
            entropy_bits: 0.0,
            guesses_log10: 0.0,
            is_blocklisted: true,
            is_weak: true,
            warnings: vec!["empty"],
        };
    }

    let mut warnings: Vec<&'static str> = Vec::new();
    let lower: String = chars.iter().map(|c| c.to_ascii_lowercase()).collect();
    let deleet = normalize_leet(&lower);
    let trimmed_raw = lower.trim_matches(|c: char| !c.is_ascii_alphanumeric());
    let deleet_trimmed = normalize_leet(trimmed_raw);
    let deleet_keep_suffix = normalize_leet_keep_trailing_digits(trimmed_raw);

    let is_blocklisted = is_in_blocklist(&lower)
        || is_in_blocklist(&deleet)
        || (!trimmed_raw.is_empty() && is_in_blocklist(trimmed_raw))
        || (!deleet_trimmed.is_empty() && is_in_blocklist(&deleet_trimmed))
        || (!deleet_keep_suffix.is_empty() && is_in_blocklist(&deleet_keep_suffix));

    if is_blocklisted {
        warnings.push("blocklisted");
        return PasswordStrengthReport {
            score: 0,
            entropy_bits: 4.0,
            guesses_log10: 1.2,
            is_blocklisted: true,
            is_weak: true,
            warnings,
        };
    }

    if len < NIST_MIN_LENGTH {
        warnings.push("too_short");
    }

    // Track which character positions are covered by low-entropy structural patterns.
    let mut covered = vec![false; len];
    let mut pattern_bits = 0.0_f64;

    // 1. Repeated substring / repeated character runs (e.g. "aaaa", "abcabc")
    let repeat_hits = mark_repeat_patterns(&lower, &mut covered);
    if repeat_hits > 0 {
        warnings.push("repeat_pattern");
        pattern_bits += (repeat_hits as f64) * 5.0;
    }

    // 2. Keyboard spatial walks (QWERTY rows & diagonals, forward/reverse)
    let keyboard_hits = mark_keyboard_patterns(&lower, &mut covered);
    if keyboard_hits > 0 {
        warnings.push("keyboard_pattern");
        pattern_bits += (keyboard_hits as f64) * 6.5;
    }

    // 3. Alphabetical / numeric monotonic sequences (e.g. "abcd", "1234", "9876")
    let seq_hits = mark_sequence_patterns(&chars, &mut covered);
    if seq_hits > 0 {
        warnings.push("sequence_pattern");
        pattern_bits += (seq_hits as f64) * 5.5;
    }

    // 4. Calendar dates & 4-digit years (1900..=2099, YYYYMMDD, MMDDYYYY)
    let date_hits = mark_date_patterns(&chars, &mut covered);
    if date_hits > 0 {
        warnings.push("date_pattern");
        pattern_bits += (date_hits as f64) * 9.0;
    }

    // 5. Offline dictionary word hits (including leet-speak substitutions)
    let dict_hits = mark_dictionary_words(&deleet, &mut covered);
    if dict_hits > 0 {
        warnings.push("dictionary_word");
        // Each matched common dictionary word contributes ~10 bits (top ~1k words + casing/leet).
        pattern_bits += (dict_hits as f64) * 10.5;
    }

    // 6. Compute residual entropy from uncovered characters using effective charset pool.
    let mut residual_chars: Vec<char> = Vec::new();
    for (idx, &ch) in chars.iter().enumerate() {
        if !covered[idx] {
            residual_chars.push(ch);
        }
    }

    let residual_bits = if residual_chars.is_empty() {
        0.0
    } else {
        let pool = charset_pool_size(&residual_chars);
        if pool <= 1 {
            1.0
        } else {
            let unique: HashSet<char> = residual_chars.iter().copied().collect();
            let eff_len = (residual_chars.len() as f64).min((unique.len() as f64) * 2.2);
            eff_len * (pool as f64).log2()
        }
    };

    // Multi-word passphrase bonus (NIST SP 800-63B-4 encourages long passphrases).
    let passphrase_bonus = compute_passphrase_bonus(password, &lower);
    let mut entropy_bits = pattern_bits + residual_bits + passphrase_bonus;

    // Slight bonus for mixed casing/leet only when the password is not pure pattern.
    if !residual_chars.is_empty() && has_mixed_case(&chars) && pattern_bits > 0.0 {
        entropy_bits += 2.0;
    }

    // Length cap for very short passwords so 6-char random passwords never pass as strong.
    if len < NIST_MIN_LENGTH {
        entropy_bits = entropy_bits.min((len as f64) * 4.5);
    }

    let guesses_log10 = entropy_bits / 10.0_f64.log2();
    let score = if len < NIST_MIN_LENGTH || entropy_bits < 28.0 {
        0
    } else if entropy_bits < WEAK_ENTROPY_BITS_THRESHOLD {
        1
    } else if entropy_bits < 60.0 {
        2
    } else if entropy_bits < 80.0 {
        3
    } else {
        4
    };

    let is_weak = len < NIST_MIN_LENGTH || score < 2 || entropy_bits < WEAK_ENTROPY_BITS_THRESHOLD;

    PasswordStrengthReport {
        score,
        entropy_bits,
        guesses_log10,
        is_blocklisted: false,
        is_weak,
        warnings,
    }
}

fn is_in_blocklist(candidate: &str) -> bool {
    COMMON_BLOCKLIST.contains(&candidate)
}

fn normalize_leet(input: &str) -> String {
    input
        .chars()
        .map(|ch| match ch {
            '0' => 'o',
            '1' | '!' | '|' => 'i',
            '3' => 'e',
            '4' | '@' => 'a',
            '5' | '$' => 's',
            '7' => 't',
            _ => ch,
        })
        .collect()
}


fn normalize_leet_keep_trailing_digits(input: &str) -> String {
    let split_idx = input
        .rfind(|c: char| !c.is_ascii_digit())
        .map(|i| i + 1)
        .unwrap_or(0);
    let (prefix, suffix) = input.split_at(split_idx);
    format!("{}{}", normalize_leet(prefix), suffix)
}

fn charset_pool_size(chars: &[char]) -> usize {
    let mut has_lower = false;
    let mut has_upper = false;
    let mut has_digit = false;
    let mut has_symbol = false;
    let mut has_non_ascii = false;
    for &ch in chars {
        if ch.is_ascii_lowercase() {
            has_lower = true;
        } else if ch.is_ascii_uppercase() {
            has_upper = true;
        } else if ch.is_ascii_digit() {
            has_digit = true;
        } else if ch.is_ascii() {
            has_symbol = true;
        } else {
            has_non_ascii = true;
        }
    }
    let mut pool = 0usize;
    if has_lower {
        pool += 26;
    }
    if has_upper {
        pool += 26;
    }
    if has_digit {
        pool += 10;
    }
    if has_symbol {
        pool += 33;
    }
    if has_non_ascii {
        pool += 64;
    }
    pool
}

fn has_mixed_case(chars: &[char]) -> bool {
    chars.iter().any(|c| c.is_ascii_lowercase()) && chars.iter().any(|c| c.is_ascii_uppercase())
}

fn mark_repeat_patterns(lower: &str, covered: &mut [bool]) -> usize {
    let chars: Vec<char> = lower.chars().collect();
    let n = chars.len();
    let mut hits = 0usize;

    // Single-character runs of length >= 3 (e.g. "aaa", "1111")
    let mut i = 0;
    while i < n {
        let mut j = i + 1;
        while j < n && chars[j] == chars[i] {
            j += 1;
        }
        if j - i >= 3 {
            for slot in covered.iter_mut().take(j).skip(i) {
                *slot = true;
            }
            hits += 1;
        }
        i = j;
    }

    // Repeated substring blocks of length 2..=6 (e.g. "abcabc", "123123", "passpass")
    let max_pat = (n / 2).min(6);
    for pat_len in (2..=max_pat).rev() {
        let mut pos = 0;
        while pos + pat_len * 2 <= n {
            if chars[pos..pos + pat_len] == chars[pos + pat_len..pos + pat_len * 2] {
                let mut end = pos + pat_len * 2;
                while end + pat_len <= n && chars[pos..pos + pat_len] == chars[end..end + pat_len] {
                    end += pat_len;
                }
                let already_covered = covered[pos..end].iter().all(|&c| c);
                if !already_covered {
                    for slot in covered.iter_mut().take(end).skip(pos) {
                        *slot = true;
                    }
                    hits += 1;
                }
                pos = end;
            } else {
                pos += 1;
            }
        }
    }
    hits
}

fn mark_keyboard_patterns(lower: &str, covered: &mut [bool]) -> usize {
    let chars: Vec<char> = lower.chars().collect();
    let n = chars.len();
    if n < 4 {
        return 0;
    }
    let mut hits = 0usize;
    let mut i = 0;
    while i + 4 <= n {
        let mut best_end = i;
        for &row in KEYBOARD_PATTERNS {
            let row_rev: String = row.chars().rev().collect();
            for candidate in [row, row_rev.as_str()] {
                let mut end = i + 4;
                while end <= n {
                    let slice: String = chars[i..end].iter().collect();
                    if candidate.contains(&slice) {
                        if end > best_end {
                            best_end = end;
                        }
                        end += 1;
                    } else {
                        break;
                    }
                }
            }
        }
        if best_end > i {
            let already_covered = covered[i..best_end].iter().all(|&c| c);
            if !already_covered {
                for slot in covered.iter_mut().take(best_end).skip(i) {
                    *slot = true;
                }
                hits += 1;
            }
            i = best_end;
        } else {
            i += 1;
        }
    }
    hits
}

fn mark_sequence_patterns(chars: &[char], covered: &mut [bool]) -> usize {
    let n = chars.len();
    if n < 3 {
        return 0;
    }
    let mut hits = 0usize;
    let mut i = 0;
    while i + 2 < n {
        let c0 = chars[i].to_ascii_lowercase();
        let c1 = chars[i + 1].to_ascii_lowercase();
        if !c0.is_ascii_alphanumeric() || !c1.is_ascii_alphanumeric() {
            i += 1;
            continue;
        }
        let delta = (c1 as i32) - (c0 as i32);
        if delta != 1 && delta != -1 {
            i += 1;
            continue;
        }
        let mut j = i + 2;
        while j < n {
            let prev = chars[j - 1].to_ascii_lowercase();
            let cur = chars[j].to_ascii_lowercase();
            if cur.is_ascii_alphanumeric() && (cur as i32) - (prev as i32) == delta {
                j += 1;
            } else {
                break;
            }
        }
        if j - i >= 3 {
            let already_covered = covered[i..j].iter().all(|&c| c);
            if !already_covered {
                for slot in covered.iter_mut().take(j).skip(i) {
                    *slot = true;
                }
                hits += 1;
            }
            i = j;
        } else {
            i += 1;
        }
    }
    hits
}

fn mark_date_patterns(chars: &[char], covered: &mut [bool]) -> usize {
    let n = chars.len();
    let mut hits = 0usize;
    let mut i = 0;
    while i < n {
        if !chars[i].is_ascii_digit() {
            i += 1;
            continue;
        }
        let mut j = i;
        while j < n && chars[j].is_ascii_digit() {
            j += 1;
        }
        let run_len = j - i;
        let run_str: String = chars[i..j].iter().collect();
        let is_date = match run_len {
            4 => matches!(run_str.parse::<u32>(), Ok(1900..=2099)),
            6 => is_plausible_yymmdd(&run_str),
            8 => is_plausible_yyyymmdd_or_mmddyyyy(&run_str),
            _ => false,
        };
        if is_date {
            let already_covered = covered[i..j].iter().all(|&c| c);
            if !already_covered {
                for slot in covered.iter_mut().take(j).skip(i) {
                    *slot = true;
                }
                hits += 1;
            }
        }
        i = j;
    }
    hits
}

fn is_plausible_yymmdd(s: &str) -> bool {
    if s.len() != 6 {
        return false;
    }
    let m = s[2..4].parse::<u32>().unwrap_or(0);
    let d = s[4..6].parse::<u32>().unwrap_or(0);
    (1..=12).contains(&m) && (1..=31).contains(&d)
}

fn is_plausible_yyyymmdd_or_mmddyyyy(s: &str) -> bool {
    if s.len() != 8 {
        return false;
    }
    let first4 = s[0..4].parse::<u32>().unwrap_or(0);
    let mid2 = s[4..6].parse::<u32>().unwrap_or(0);
    let last2 = s[6..8].parse::<u32>().unwrap_or(0);
    if (1900..=2099).contains(&first4) && (1..=12).contains(&mid2) && (1..=31).contains(&last2) {
        return true;
    }
    let last4 = s[4..8].parse::<u32>().unwrap_or(0);
    let p1 = s[0..2].parse::<u32>().unwrap_or(0);
    let p2 = s[2..4].parse::<u32>().unwrap_or(0);
    (1900..=2099).contains(&last4)
        && (((1..=12).contains(&p1) && (1..=31).contains(&p2))
            || ((1..=31).contains(&p1) && (1..=12).contains(&p2)))
}

fn mark_dictionary_words(deleet: &str, covered: &mut [bool]) -> usize {
    let chars: Vec<char> = deleet.chars().collect();
    let n = chars.len();
    let mut hits = 0usize;
    for &word in COMMON_DICTIONARY_WORDS {
        let wlen = word.len();
        if wlen > n {
            continue;
        }
        let mut pos = 0;
        while pos + wlen <= n {
            let candidate: String = chars[pos..pos + wlen].iter().collect();
            if candidate == word {
                let already_covered = covered[pos..pos + wlen].iter().all(|&c| c);
                if !already_covered {
                    for slot in covered.iter_mut().take(pos + wlen).skip(pos) {
                        *slot = true;
                    }
                    hits += 1;
                }
                pos += wlen;
            } else {
                pos += 1;
            }
        }
    }
    hits
}

fn compute_passphrase_bonus(raw: &str, lower: &str) -> f64 {
    let words: Vec<&str> = lower
        .split([' ', '-', '_', '.', '/'])
        .filter(|w| w.len() >= 3 && w.chars().all(|c| c.is_ascii_alphabetic()))
        .collect();
    let unique_words: HashSet<&str> = words.iter().copied().collect();
    // 4+ distinct non-blocklisted words in a separated passphrase: reward length per NIST SP 800-63B-4
    if unique_words.len() >= 4 && raw.chars().count() >= 20 {
        12.0
    } else {
        0.0
    }
}
