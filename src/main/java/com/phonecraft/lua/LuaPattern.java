package com.phonecraft.lua;

import com.phonecraft.libs.luaj.LuaError;
import com.phonecraft.libs.luaj.LuaString;
import com.phonecraft.libs.luaj.LuaValue;

/**
 * Lua pattern matching that can be stopped. A short pattern can take hours on a short text by backtracking, and the
 * interpreter's own matcher never checks the limits. Follows the reference implementation, lstrlib.c.
 */
final class LuaPattern {
    private static final int MAX_CAPTURES = 32;
    private static final int MAX_DEPTH = 200;
    private static final int POSITION = -2;
    private static final int UNCLOSED = -1;
    private static final int STEPS_PER_CHECK = 1024;

    private final LuaString source;
    private final LuaString pattern;
    private final int[] starts = new int[MAX_CAPTURES];
    private final int[] lengths = new int[MAX_CAPTURES];
    private int captures;
    private int depth;
    private int steps;

    LuaPattern(LuaString source, LuaString pattern) {
        this.source = source;
        this.pattern = pattern;
    }

    /** Matches at one position. Returns the end of the match, or -1. */
    int matchAt(int position, int patternStart) {
        captures = 0;
        depth = 0;
        return match(position, patternStart);
    }

    int captureCount() {
        return captures;
    }

    /** A capture, or the whole match when the pattern has none. */
    LuaValue capture(int index, int start, int end) {
        if (index >= captures) {
            if (index == 0) {
                return source.substring(start, end);
            }
            throw new LuaError("invalid capture index");
        }
        if (lengths[index] == POSITION) {
            return LuaValue.valueOf(starts[index] + 1);
        }
        if (lengths[index] == UNCLOSED) {
            throw new LuaError("unfinished capture");
        }
        return source.substring(starts[index], starts[index] + lengths[index]);
    }

    private void step() {
        if (++steps % STEPS_PER_CHECK == 0) {
            LuaLimits.checkCurrent();
        }
    }

    private int at(int index) {
        return pattern.luaByte(index);
    }

    private int match(int s, int p) {
        if (++depth > MAX_DEPTH) {
            throw new LuaError("pattern too complex");
        }
        try {
            while (p < pattern.length()) {
                step();
                switch (at(p)) {
                    case '(' -> {
                        boolean position = p + 1 < pattern.length() && at(p + 1) == ')';
                        return startCapture(s, position ? p + 2 : p + 1, position ? POSITION : UNCLOSED);
                    }
                    case ')' -> {
                        return endCapture(s, p + 1);
                    }
                    case '$' -> {
                        if (p + 1 == pattern.length()) {
                            return s == source.length() ? s : -1;
                        }
                    }
                    case '%' -> {
                        int next = p + 1 < pattern.length() ? at(p + 1) : -1;
                        if (next == 'b') {
                            s = matchBalance(s, p + 2);
                            if (s == -1) {
                                return -1;
                            }
                            p += 4;
                            continue;
                        }
                        if (next == 'f') {
                            p += 2;
                            if (p >= pattern.length() || at(p) != '[') {
                                throw new LuaError("missing '[' after '%f' in pattern");
                            }
                            int end = classEnd(p);
                            int previous = s == 0 ? 0 : source.luaByte(s - 1);
                            int current = s == source.length() ? 0 : source.luaByte(s);
                            if (matchSet(previous, p, end - 1) || !matchSet(current, p, end - 1)) {
                                return -1;
                            }
                            p = end;
                            continue;
                        }
                        if (next >= '0' && next <= '9') {
                            s = matchBackReference(s, next);
                            if (s == -1) {
                                return -1;
                            }
                            p += 2;
                            continue;
                        }
                    }
                    default -> { }
                }
                int end = classEnd(p);
                int suffix = end < pattern.length() ? at(end) : -1;
                boolean single = s < source.length() && matchSingle(source.luaByte(s), p, end);
                switch (suffix) {
                    case '?' -> {
                        if (single) {
                            int result = match(s + 1, end + 1);
                            if (result != -1) {
                                return result;
                            }
                        }
                        p = end + 1;
                    }
                    case '+' -> {
                        return single ? maxExpand(s + 1, p, end) : -1;
                    }
                    case '*' -> {
                        return maxExpand(s, p, end);
                    }
                    case '-' -> {
                        return minExpand(s, p, end);
                    }
                    default -> {
                        if (!single) {
                            return -1;
                        }
                        s++;
                        p = end;
                    }
                }
            }
            return s;
        } finally {
            depth--;
        }
    }

    private int maxExpand(int s, int p, int end) {
        int count = 0;
        while (s + count < source.length() && matchSingle(source.luaByte(s + count), p, end)) {
            step();
            count++;
        }
        for (; count >= 0; count--) {
            int result = match(s + count, end + 1);
            if (result != -1) {
                return result;
            }
        }
        return -1;
    }

    private int minExpand(int s, int p, int end) {
        while (true) {
            int result = match(s, end + 1);
            if (result != -1) {
                return result;
            }
            if (s >= source.length() || !matchSingle(source.luaByte(s), p, end)) {
                return -1;
            }
            s++;
        }
    }

    private int startCapture(int s, int p, int kind) {
        if (captures >= MAX_CAPTURES) {
            throw new LuaError("too many captures");
        }
        starts[captures] = s;
        lengths[captures] = kind;
        captures++;
        int result = match(s, p);
        if (result == -1) {
            captures--;
        }
        return result;
    }

    private int endCapture(int s, int p) {
        int open = captures - 1;
        while (open >= 0 && lengths[open] != UNCLOSED) {
            open--;
        }
        if (open < 0) {
            throw new LuaError("invalid pattern capture");
        }
        lengths[open] = s - starts[open];
        int result = match(s, p);
        if (result == -1) {
            lengths[open] = UNCLOSED;
        }
        return result;
    }

    private int matchBalance(int s, int p) {
        if (p + 1 >= pattern.length()) {
            throw new LuaError("missing arguments to '%b'");
        }
        if (s >= source.length() || source.luaByte(s) != at(p)) {
            return -1;
        }
        int open = at(p);
        int close = at(p + 1);
        int nesting = 1;
        for (int i = s + 1; i < source.length(); i++) {
            step();
            int c = source.luaByte(i);
            if (c == close) {
                if (--nesting == 0) {
                    return i + 1;
                }
            } else if (c == open) {
                nesting++;
            }
        }
        return -1;
    }

    private int matchBackReference(int s, int digit) {
        int index = digit - '1';
        if (index < 0 || index >= captures || lengths[index] < 0) {
            throw new LuaError("invalid capture index");
        }
        int length = lengths[index];
        if (source.length() - s < length) {
            return -1;
        }
        for (int i = 0; i < length; i++) {
            step();
            if (source.luaByte(starts[index] + i) != source.luaByte(s + i)) {
                return -1;
            }
        }
        return s + length;
    }

    private int classEnd(int p) {
        int c = at(p++);
        if (c == '%') {
            if (p >= pattern.length()) {
                throw new LuaError("malformed pattern (ends with '%')");
            }
            return p + 1;
        }
        if (c == '[') {
            if (p < pattern.length() && at(p) == '^') {
                p++;
            }
            do {
                if (p >= pattern.length()) {
                    throw new LuaError("malformed pattern (missing ']')");
                }
                if (at(p++) == '%') {
                    p++;
                }
            } while (p >= pattern.length() || at(p) != ']');
            return p + 1;
        }
        return p;
    }

    private boolean matchSingle(int c, int p, int end) {
        return switch (at(p)) {
            case '.' -> true;
            case '%' -> matchClass(c, at(p + 1));
            case '[' -> matchSet(c, p, end - 1);
            default -> at(p) == c;
        };
    }

    private boolean matchSet(int c, int p, int close) {
        boolean wanted = true;
        if (at(p + 1) == '^') {
            wanted = false;
            p++;
        }
        while (++p < close) {
            if (at(p) == '%') {
                p++;
                if (matchClass(c, at(p))) {
                    return wanted;
                }
            } else if (p + 2 < close && at(p + 1) == '-') {
                p += 2;
                if (at(p - 2) <= c && c <= at(p)) {
                    return wanted;
                }
            } else if (at(p) == c) {
                return wanted;
            }
        }
        return !wanted;
    }

    private static boolean matchClass(int c, int classLetter) {
        boolean letter = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
        boolean digit = c >= '0' && c <= '9';
        boolean printable = c > 32 && c < 127;
        boolean result;
        switch (classLetter | 0x20) {
            case 'a' -> result = letter;
            case 'c' -> result = c < 32 || c == 127;
            case 'd' -> result = digit;
            case 'g' -> result = printable;
            case 'l' -> result = c >= 'a' && c <= 'z';
            case 'p' -> result = printable && !letter && !digit;
            case 's' -> result = c == ' ' || c >= 9 && c <= 13;
            case 'u' -> result = c >= 'A' && c <= 'Z';
            case 'w' -> result = letter || digit;
            case 'x' -> result = digit || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F';
            default -> {
                return classLetter == c;
            }
        }
        boolean negated = classLetter >= 'A' && classLetter <= 'Z';
        return result != negated;
    }
}
