package com.luckgoose.goosecurios.util;

import com.ibm.icu.text.Transliterator;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chinese-to-pinyin conversion helper using Minecraft's bundled ICU4J {@code Han-Latin} transliterator.
 * Adapted from RS Integration's {@code PinyinUtil} with author permission.
 */
public final class PinyinUtil {

    static final int CACHE_LIMIT = 4096;

    private static final ThreadLocal<Transliterator> HAN_TO_LATIN =
            ThreadLocal.withInitial(() -> Transliterator.getInstance("Han-Latin"));
    private static final ConcurrentHashMap<String, SearchForms> CACHE = new ConcurrentHashMap<>(256);
    private static final ArrayDeque<String> CACHE_ORDER = new ArrayDeque<>(256);
    private static final Object CACHE_WRITE_LOCK = new Object();

    private PinyinUtil() {
    }

    /** Returns {@code true} if the text contains any Han (CJK ideograph) code point. */
    public static boolean containsHan(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        int len = text.length();
        for (int offset = 0; offset < len;) {
            char ch = text.charAt(offset);
            // ASCII 与常见拉丁/标点区域（< U+2E80 CJK Radicals Supplement）零 UnicodeScript 二分查找短路
            if (ch < 0x2E80 && !Character.isHighSurrogate(ch)) {
                offset++;
                continue;
            }
            int codePoint = text.codePointAt(offset);
            if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) {
                return true;
            }
            offset += Character.charCount(codePoint);
        }
        return false;
    }

    /** 一次查找同时返回全拼与首字母，避免调用方重复 containsHan 与同步缓存加锁。 */
    public static SearchForms searchForms(String text) {
        return formsFor(text);
    }

    /**
     * 仅在文本含汉字时返回缓存或转写后的拼音形态；纯非汉字文本返回 {@code null} 且零对象分配。
     * 先做无锁缓存命中，避免每次检索重复扫描 {@link #containsHan(String)}。
     */
    public static SearchForms searchFormsIfHan(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        SearchForms cached = CACHE.get(text);
        if (cached != null) {
            return cached;
        }
        if (!containsHan(text)) {
            return null;
        }
        return computeAndCacheHan(text);
    }

    /** 在后台守护线程异步预热 ICU4J Han-Latin 与一批中文条目缓存，彻底消除首次拼音搜索的主线程冻结。 */
    public static void prewarmAsync(java.util.List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return;
        }
        java.util.List<String> pending = null;
        for (int i = 0, n = texts.size(); i < n; i++) {
            String t = texts.get(i);
            if (t != null && !t.isEmpty() && !CACHE.containsKey(t) && containsHan(t)) {
                if (pending == null) {
                    pending = new java.util.ArrayList<>(Math.min(n, 256));
                }
                pending.add(t);
            }
        }
        if (pending == null || pending.isEmpty()) {
            return;
        }
        final java.util.List<String> batch = pending;
        Thread worker = new Thread(() -> {
            for (int i = 0, n = batch.size(); i < n; i++) {
                String t = batch.get(i);
                if (!CACHE.containsKey(t)) {
                    computeAndCacheHan(t);
                }
            }
        }, "goose-curios-pinyin-prewarm");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        worker.start();
    }

    /** Convert Chinese text to pinyin (no tones, lowercase). Non-Chinese chars pass through unchanged. */
    public static String toPinyin(String text) {
        return formsFor(text).full();
    }

    /** Extract pinyin initials (e.g. "僵尸" becomes "js"). Non-Chinese chars pass through. */
    public static String toPinyinInitials(String text) {
        return formsFor(text).initials();
    }

    private static SearchForms formsFor(String text) {
        if (text == null || text.isEmpty()) {
            return SearchForms.EMPTY;
        }
        // 热命中无锁读取：仅含汉字的键会被写入 CACHE，因此命中即可跳过 containsHan 扫描与同步锁
        SearchForms cached = CACHE.get(text);
        if (cached != null) {
            return cached;
        }
        if (!containsHan(text)) {
            String lower = text.toLowerCase(Locale.ROOT);
            return new SearchForms(lower, lower);
        }
        return computeAndCacheHan(text);
    }

    private static SearchForms computeAndCacheHan(String text) {
        SearchForms forms;
        try {
            forms = transliterate(text);
        } catch (Throwable t) {
            String fallback = text.toLowerCase(Locale.ROOT);
            forms = new SearchForms(fallback, fallback);
        }

        synchronized (CACHE_WRITE_LOCK) {
            SearchForms raced = CACHE.putIfAbsent(text, forms);
            if (raced != null) {
                return raced;
            }
            CACHE_ORDER.addLast(text);
            while (CACHE_ORDER.size() > CACHE_LIMIT) {
                String oldest = CACHE_ORDER.pollFirst();
                if (oldest != null) {
                    CACHE.remove(oldest);
                }
            }
            return forms;
        }
    }

    private static SearchForms transliterate(String text) {
        int len = text.length();
        StringBuilder full = new StringBuilder(len * 2);
        StringBuilder initials = new StringBuilder(len);

        for (int offset = 0; offset < len;) {
            char ch = text.charAt(offset);
            if (ch < 0x2E80 && !Character.isHighSurrogate(ch)) {
                char lower = (ch >= 'A' && ch <= 'Z') ? (char) (ch + 32) : Character.toLowerCase(ch);
                full.append(lower);
                initials.append(lower);
                offset++;
                continue;
            }
            int codePoint = text.codePointAt(offset);
            if (Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.HAN) {
                int lowerCp = Character.toLowerCase(codePoint);
                full.appendCodePoint(lowerCp);
                initials.appendCodePoint(lowerCp);
                offset += Character.charCount(codePoint);
                continue;
            }

            int runEnd = offset + Character.charCount(codePoint);
            while (runEnd < len) {
                char nextCh = text.charAt(runEnd);
                if (nextCh < 0x2E80 && !Character.isHighSurrogate(nextCh)) {
                    break;
                }
                int next = text.codePointAt(runEnd);
                if (Character.UnicodeScript.of(next) != Character.UnicodeScript.HAN) {
                    break;
                }
                runEnd += Character.charCount(next);
            }
            appendHanRun(HAN_TO_LATIN.get().transliterate(text.substring(offset, runEnd)), full, initials);
            offset = runEnd;
        }
        return new SearchForms(full.toString(), initials.toString());
    }

    private static void appendHanRun(String transliterated, StringBuilder full, StringBuilder initials) {
        int tokenStart = 0;
        for (int offset = 0; offset <= transliterated.length();) {
            int codePoint = offset < transliterated.length()
                    ? transliterated.codePointAt(offset) : -1;
            if (codePoint == -1 || isSyllableSeparator(codePoint)) {
                if (tokenStart < offset) {
                    appendSyllable(transliterated.substring(tokenStart, offset), full, initials);
                }
                if (codePoint == -1) {
                    break;
                }
                offset += Character.charCount(codePoint);
                tokenStart = offset;
            } else {
                offset += Character.charCount(codePoint);
            }
        }
    }

    private static boolean isSyllableSeparator(int codePoint) {
        return Character.isWhitespace(codePoint)
                || codePoint == '\'' || codePoint == '\u2019' || codePoint == '\u02bc';
    }

    private static void appendSyllable(String syllable, StringBuilder full, StringBuilder initials) {
        String normalized = normalizeSyllable(syllable);
        if (normalized.isEmpty()) {
            return;
        }

        full.append(normalized);
        int first = normalized.codePointAt(0);
        if (first >= 0x2E80 && Character.UnicodeScript.of(first) == Character.UnicodeScript.HAN) {
            // ICU leaves unknown Han characters untouched; retain them instead of losing searchability.
            initials.append(normalized);
        } else {
            initials.appendCodePoint(first);
        }
    }

    private static String normalizeSyllable(String syllable) {
        String decomposed = Normalizer.normalize(syllable, Normalizer.Form.NFD);
        StringBuilder normalized = new StringBuilder(decomposed.length());
        for (int offset = 0; offset < decomposed.length();) {
            int codePoint = decomposed.codePointAt(offset);
            int nextOffset = offset + Character.charCount(codePoint);
            if (isCombiningMark(codePoint)) {
                offset = nextOffset;
                continue;
            }

            boolean hasDiaeresis = false;
            int marksEnd = nextOffset;
            while (marksEnd < decomposed.length()) {
                int mark = decomposed.codePointAt(marksEnd);
                if (!isCombiningMark(mark)) {
                    break;
                }
                if (mark == 0x0308) {
                    hasDiaeresis = true;
                }
                marksEnd += Character.charCount(mark);
            }
            if ((codePoint == 'u' || codePoint == 'U') && hasDiaeresis) {
                normalized.append('v');
            } else if (codePoint >= 'A' && codePoint <= 'Z') {
                normalized.append((char) (codePoint + 32));
            } else {
                normalized.appendCodePoint(Character.toLowerCase(codePoint));
            }
            offset = marksEnd;
        }
        return normalized.toString();
    }

    private static boolean isCombiningMark(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    static int cacheSizeForTesting() {
        return CACHE.size();
    }

    static void clearCacheForTesting() {
        synchronized (CACHE_WRITE_LOCK) {
            CACHE.clear();
            CACHE_ORDER.clear();
        }
    }

    public record SearchForms(String full, String initials) {
        public static final SearchForms EMPTY = new SearchForms("", "");
    }
}
