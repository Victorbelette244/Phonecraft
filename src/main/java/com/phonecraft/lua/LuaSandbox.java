package com.phonecraft.lua;

import com.phonecraft.libs.luaj.Buffer;
import com.phonecraft.libs.luaj.Globals;
import com.phonecraft.libs.luaj.LoadState;
import com.phonecraft.libs.luaj.LuaError;
import com.phonecraft.libs.luaj.LuaString;
import com.phonecraft.libs.luaj.LuaTable;
import com.phonecraft.libs.luaj.LuaValue;
import com.phonecraft.libs.luaj.Varargs;
import com.phonecraft.libs.luaj.compiler.LuaC;
import com.phonecraft.libs.luaj.lib.BaseLib;
import com.phonecraft.libs.luaj.lib.StringLib;
import com.phonecraft.libs.luaj.lib.TableLib;
import com.phonecraft.libs.luaj.lib.VarArgFunction;
import com.phonecraft.libs.luaj.lib.jse.JseMathLib;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The Lua environment of an app: the language and its pure libraries, without files, Java, coroutines or the system. */
final class LuaSandbox {
    private static final String CHUNK = "app";
    private static final Pattern LINE = Pattern.compile("^(?:@|\\[string \")?app(?:\"\\])?:(\\d+):? ?");
    private static final int MAX_UNPACK = 256;
    private static final LuaValue STRING_METHODS = stringMethods();

    final Globals globals = new Globals();
    final LuaLimits limits = new LuaLimits();

    LuaSandbox() {
        LoadState.install(globals);
        LuaC.install(globals);
        // Precompiled code can break out of the interpreter's checks, so only source text is accepted.
        globals.undumper = (stream, name) -> null;
        globals.debuglib = limits;
        globals.load(new BaseLib());
        // The libraries insist on registering themselves in a package table, which apps do not get.
        globals.set("package", LuaValue.tableOf(new LuaValue[] {LuaValue.valueOf("loaded"), new LuaTable()}));
        globals.load(new TableLib());
        globals.load(new StringLib());
        globals.load(new JseMathLib());
        globals.finder = name -> null;
        for (String name : new String[] {"dofile", "loadfile", "collectgarbage", "print", "package"}) {
            globals.set(name, LuaValue.NIL);
        }

        LuaStrings.install(globals.get("string").checktable());
        LuaTable table = globals.get("table").checktable();
        table.set("concat", function(LuaSandbox::concat));
        table.set("unpack", function(LuaSandbox::unpack));
        globals.set("unpack", table.get("unpack"));

        LuaValue getmetatable = globals.get("getmetatable");
        globals.set("getmetatable", function(args -> args.arg1().istable() ? getmetatable.invoke(args) : LuaValue.NIL));
    }

    /**
     * Methods such as text:upper() look in one table shared by the whole interpreter. It gets a table that no app can
     * reach, or one app could change how texts work in another.
     */
    private static LuaValue stringMethods() {
        LuaTable globals = new LuaTable();
        globals.set("package", LuaValue.tableOf(new LuaValue[] {LuaValue.valueOf("loaded"), new LuaTable()}));
        new StringLib().call(LuaValue.EMPTYSTRING, globals);
        LuaTable string = globals.get("string").checktable();
        LuaStrings.install(string);
        return LuaValue.tableOf(new LuaValue[] {LuaValue.INDEX, string});
    }

    /** Compiles source text. Throws a LuaAppException that names the line of a mistake. */
    LuaValue compile(String source) throws LuaAppException {
        limits.begin(2_000_000_000L);
        return guard(() -> globals.load(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), CHUNK, "t", globals));
    }

    Varargs call(LuaValue function, long nanos, LuaValue... args) throws LuaAppException {
        limits.begin(nanos);
        return guard(() -> function.invoke(LuaValue.varargsOf(args)));
    }

    private interface Action<T> {
        T run();
    }

    private <T> T guard(Action<T> action) throws LuaAppException {
        LuaString.s_metatable = STRING_METHODS;
        try {
            return action.run();
        } catch (LuaError e) {
            throw new LuaAppException(clean(e.getMessage()));
        } catch (LuaLimits.Stop e) {
            throw new LuaAppException(e.getMessage());
        } catch (StackOverflowError e) {
            throw new LuaAppException("functions call each other too deeply");
        } catch (OutOfMemoryError e) {
            throw new LuaAppException("the app used too much memory");
        } catch (RuntimeException e) {
            // The interpreter lets a few mistakes in scripts out as Java exceptions.
            throw new LuaAppException("internal error: " + e);
        }
    }

    /** Turns "app:12 message" into "line 12: message". */
    private static String clean(String message) {
        if (message == null) {
            return "unknown error";
        }
        Matcher matcher = LINE.matcher(message);
        return matcher.find() ? "line " + matcher.group(1) + ": " + message.substring(matcher.end()) : message;
    }

    static LuaValue function(Function<Varargs, Varargs> body) {
        return new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                return body.apply(args);
            }
        };
    }

    /** What tostring gives, without running metamethods. */
    static String toText(LuaValue value) {
        return value.tojstring();
    }

    private static LuaValue concat(Varargs args) {
        LuaTable table = args.checktable(1);
        LuaString separator = args.optstring(2, LuaValue.EMPTYSTRING);
        int from = args.optint(3, 1);
        int to = args.optint(4, table.length());
        Buffer buffer = new Buffer();
        long length = 0;
        for (long i = from; i <= to; i++) {
            LuaValue value = table.get((int) i);
            if (!value.isstring()) {
                throw new LuaError("invalid value (" + value.typename() + ") at index " + i + " in table for 'concat'");
            }
            LuaString text = value.checkstring();
            length += text.length() + separator.length();
            if (length > LuaLimits.MAX_STRING) {
                throw new LuaError("text too long");
            }
            if (i > from) {
                buffer.append(separator);
            }
            buffer.append(text);
        }
        return buffer.tostring();
    }

    private static Varargs unpack(Varargs args) {
        LuaTable table = args.checktable(1);
        int from = args.optint(2, 1);
        long count = (long) args.optint(3, table.length()) - from + 1;
        if (count > MAX_UNPACK) {
            throw new LuaError("too many results to unpack");
        }
        LuaValue[] values = new LuaValue[(int) Math.max(0, count)];
        for (int i = 0; i < values.length; i++) {
            values[i] = table.get(from + i);
        }
        return LuaValue.varargsOf(values);
    }
}
