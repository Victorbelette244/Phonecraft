package com.phonecraft.lua;

import com.phonecraft.libs.luaj.Buffer;
import com.phonecraft.libs.luaj.LuaError;
import com.phonecraft.libs.luaj.LuaString;
import com.phonecraft.libs.luaj.LuaTable;
import com.phonecraft.libs.luaj.LuaValue;
import com.phonecraft.libs.luaj.Varargs;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.function.Function;

/** Replaces the string functions that could run or grow without limit, and string.format, which LuaJ leaves incomplete. */
final class LuaStrings {
    private LuaStrings() {}

    static void install(LuaTable string) {
        string.set("dump", LuaValue.NIL);
        string.set("rep", LuaSandbox.function(args -> repeat(args.checkstring(1), args.checkint(2), args.optstring(3, LuaValue.EMPTYSTRING))));
        string.set("format", LuaSandbox.function(LuaStrings::format));
        string.set("find", LuaSandbox.function(args -> find(args, true)));
        string.set("match", LuaSandbox.function(args -> find(args, false)));
        string.set("gmatch", LuaSandbox.function(args -> gmatch(args.checkstring(1), args.checkstring(2))));
        string.set("gsub", LuaSandbox.function(args -> gsub(args)));
    }

    private static void checkLength(long length) {
        if (length > LuaLimits.MAX_STRING) {
            throw new LuaError("text too long");
        }
    }

    private static LuaValue repeat(LuaString text, int count, LuaString separator) {
        if (count <= 0) {
            return LuaValue.EMPTYSTRING;
        }
        checkLength((long) count * (text.length() + separator.length()));
        Buffer buffer = new Buffer(count * (text.length() + separator.length()) + 1);
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                buffer.append(separator);
            }
            buffer.append(text);
        }
        return buffer.tostring();
    }

    private static Varargs find(Varargs args, boolean positions) {
        LuaString source = args.checkstring(1);
        LuaString pattern = args.checkstring(2);
        int init = args.optint(3, 1);
        int start = init > 0 ? init - 1 : init < 0 ? Math.max(0, source.length() + init) : 0;
        if (start > source.length()) {
            return LuaValue.NIL;
        }
        if (positions && args.arg(4).toboolean()) {
            int found = source.indexOf(pattern, start);
            return found < 0 ? LuaValue.NIL
                    : LuaValue.varargsOf(LuaValue.valueOf(found + 1), LuaValue.valueOf(found + pattern.length()));
        }
        boolean anchored = pattern.length() > 0 && pattern.luaByte(0) == '^';
        LuaPattern matcher = new LuaPattern(source, pattern);
        for (int s = start; s <= source.length(); s++) {
            int end = matcher.matchAt(s, anchored ? 1 : 0);
            if (end != -1) {
                Varargs captures = captures(matcher, s, end, !positions);
                return positions ? LuaValue.varargsOf(LuaValue.valueOf(s + 1), LuaValue.valueOf(end), captures) : captures;
            }
            if (anchored) {
                break;
            }
        }
        return LuaValue.NIL;
    }

    private static Varargs captures(LuaPattern matcher, int start, int end, boolean wholeIfNone) {
        int count = matcher.captureCount() == 0 && wholeIfNone ? 1 : matcher.captureCount();
        LuaValue[] values = new LuaValue[count];
        for (int i = 0; i < count; i++) {
            values[i] = matcher.capture(i, start, end);
        }
        return LuaValue.varargsOf(values);
    }

    private static LuaValue gmatch(LuaString source, LuaString pattern) {
        LuaPattern matcher = new LuaPattern(source, pattern);
        int[] position = {0};
        return LuaSandbox.function(args -> {
            while (position[0] <= source.length()) {
                int start = position[0];
                int end = matcher.matchAt(start, 0);
                position[0] = end == -1 || end == start ? start + 1 : end;
                if (end != -1) {
                    return captures(matcher, start, end, true);
                }
            }
            return LuaValue.NIL;
        });
    }

    private static Varargs gsub(Varargs args) {
        LuaString source = args.checkstring(1);
        LuaString pattern = args.checkstring(2);
        LuaValue replacement = args.arg(3);
        if (!replacement.isstring() && !replacement.istable() && !replacement.isfunction()) {
            throw new LuaError("bad argument #3 to 'gsub' (string, table or function expected)");
        }
        int max = args.optint(4, source.length() + 1);
        boolean anchored = pattern.length() > 0 && pattern.luaByte(0) == '^';
        LuaPattern matcher = new LuaPattern(source, pattern);
        Buffer result = new Buffer(source.length() + 1);
        int length = 0;
        int position = 0;
        int count = 0;
        while (count < max) {
            int end = matcher.matchAt(position, anchored ? 1 : 0);
            if (end != -1) {
                count++;
                LuaString text = replace(matcher, replacement, source, position, end);
                length += text.length();
                checkLength(length);
                result.append(text);
            }
            if (end > position) {
                position = end;
            } else if (position < source.length()) {
                result.append(source.substring(position, position + 1));
                length++;
                position++;
            } else {
                break;
            }
            if (anchored) {
                break;
            }
        }
        if (position < source.length()) {
            result.append(source.substring(position, source.length()));
        }
        return LuaValue.varargsOf(result.tostring(), LuaValue.valueOf(count));
    }

    private static LuaString replace(LuaPattern matcher, LuaValue replacement, LuaString source, int start, int end) {
        LuaValue value;
        if (replacement.isstring()) {
            LuaString template = replacement.checkstring();
            Buffer buffer = new Buffer(template.length() + 1);
            int length = 0;
            for (int i = 0; i < template.length(); i++) {
                int c = template.luaByte(i);
                if (c != '%') {
                    buffer.append((byte) c);
                    length++;
                    continue;
                }
                int next = ++i < template.length() ? template.luaByte(i) : -1;
                if (next == '%') {
                    buffer.append((byte) '%');
                    length++;
                } else if (next >= '0' && next <= '9') {
                    LuaString part = next == '0' ? source.substring(start, end)
                            : matcher.capture(next - '1', start, end).checkstring();
                    length += part.length();
                    checkLength(length);
                    buffer.append(part);
                } else {
                    throw new LuaError("invalid use of '%' in replacement string");
                }
            }
            return buffer.tostring().checkstring();
        }
        LuaValue first = matcher.capture(0, start, end);
        value = replacement.istable() ? replacement.get(first)
                : replacement.invoke(captures(matcher, start, end, true)).arg1();
        if (!value.toboolean()) {
            return source.substring(start, end);
        }
        if (!value.isstring()) {
            throw new LuaError("invalid replacement value (a " + value.typename() + ")");
        }
        return value.checkstring();
    }

    private static LuaValue format(Varargs args) {
        String template = args.checkjstring(1);
        StringBuilder out = new StringBuilder();
        int argument = 1;
        for (int i = 0; i < template.length(); i++) {
            char c = template.charAt(i);
            if (c != '%') {
                out.append(c);
                continue;
            }
            int start = ++i;
            while (i < template.length() && "-+ #0123456789.".indexOf(template.charAt(i)) >= 0) {
                i++;
            }
            if (i >= template.length() || i - start > 8) {
                throw new LuaError("invalid format");
            }
            char kind = template.charAt(i);
            if (kind == '%') {
                out.append('%');
                continue;
            }
            out.append(formatOne(template.substring(start, i), kind, args, ++argument));
            checkLength(out.length());
        }
        return LuaValue.valueOf(out.toString());
    }

    /** The g format: the shorter of plain and scientific notation, without zeros at the end. Java's own one keeps them. */
    private static String formatShort(String flags, double value) {
        int dot = flags.indexOf('.');
        String width = (dot < 0 ? flags : flags.substring(0, dot)).replace("#", "");
        String digits = dot < 0 ? "6" : flags.substring(dot + 1);
        int precision = Math.max(1, digits.isEmpty() ? 0 : Integer.parseInt(digits));
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return String.format(Locale.ROOT, "%" + width.replace("0", "") + "s", LuaValue.valueOf(value).tojstring());
        }
        BigDecimal rounded = new BigDecimal(value).round(new MathContext(precision, RoundingMode.HALF_EVEN));
        int exponent = rounded.signum() == 0 ? 0 : rounded.precision() - rounded.scale() - 1;
        boolean plain = exponent >= -4 && exponent < precision;
        int decimals = plain ? precision - 1 - exponent : precision - 1;
        String shortest = String.format(Locale.ROOT, "%." + decimals + (plain ? "f" : "e"), value);
        int used = decimals;
        int end = plain ? shortest.length() : shortest.indexOf('e');
        while (used > 0 && shortest.charAt(end - 1 - (decimals - used)) == '0') {
            used--;
        }
        return String.format(Locale.ROOT, "%" + width + "." + used + (plain ? "f" : "e"), value);
    }

    private static String formatOne(String flags, char kind, Varargs args, int index) {
        Function<String, LuaError> bad = reason -> new LuaError("bad argument #" + index + " to 'format' (" + reason + ")");
        if (index > args.narg()) {
            throw bad.apply("no value");
        }
        if (flags.matches(".*\\d{3}.*")) {
            throw new LuaError("invalid format (width or precision too long)");
        }
        try {
            return switch (kind) {
                case 'd', 'i' -> {
                    double value = args.checkdouble(index);
                    if (value != Math.rint(value) || Double.isInfinite(value)) {
                        throw bad.apply("number has no integer representation");
                    }
                    yield String.format(Locale.ROOT, "%" + flags.replaceAll("\\.\\d*", "") + "d", (long) value);
                }
                case 'u' -> String.format(Locale.ROOT, "%" + flags + "d", args.checklong(index));
                case 'x', 'X', 'o' -> String.format(Locale.ROOT, "%" + flags + kind, args.checklong(index));
                case 'c' -> String.valueOf((char) args.checkint(index));
                case 'f', 'F', 'e', 'E' -> String.format(Locale.ROOT, "%" + flags + Character.toLowerCase(kind), args.checkdouble(index));
                case 'g', 'G' -> formatShort(flags, args.checkdouble(index));
                case 's' -> String.format(Locale.ROOT, "%" + flags + "s", LuaSandbox.toText(args.arg(index)));
                case 'q' -> '"' + args.checkjstring(index).replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
                default -> throw new LuaError("invalid option '%" + kind + "' to 'format'");
            };
        } catch (IllegalArgumentException e) {
            throw new LuaError("invalid format '%" + flags + kind + "'");
        }
    }
}
