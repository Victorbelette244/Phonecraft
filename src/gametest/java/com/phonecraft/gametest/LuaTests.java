package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.lua.AppManifest;
import com.phonecraft.lua.DrawCommand;
import com.phonecraft.lua.LuaApp;
import com.phonecraft.lua.LuaAppException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LuaTests {
    private static final class FakeHost implements LuaApp.Host {
        final List<String> notices = new ArrayList<>();

        @Override public int textWidth(String text) { return text.length() * 5; }
        @Override public String number() { return "555-0123"; }
        @Override public long dayTime() { return 1500; }
        @Override public String playerName() { return "Alex"; }
        @Override public double[] position() { return new double[] {1.5, 64, -3}; }
        @Override public String dimension() { return "minecraft:overworld"; }
        @Override public float health() { return 20; }
        @Override public float direction() { return 0; }
        @Override public int mouseX() { return 3; }
        @Override public int mouseY() { return 4; }
        @Override public void notice(String text) { notices.add(text); }
        @Override public void note(String instrument, int note) { notices.add(instrument + note); }
    }

    private static LuaApp start(String source, FakeHost host) throws LuaAppException {
        return new LuaApp(source, 122, 180, Map.of(), host);
    }

    /** Runs a script that reports results through phone.notify. */
    private static List<String> run(String source) {
        FakeHost host = new FakeHost();
        try {
            start(source, host);
        } catch (LuaAppException e) {
            host.notices.add("ERROR " + e.getMessage());
        }
        return host.notices;
    }

    private static void expect(GameTestHelper helper, String source, String... expected) {
        List<String> result = run(source);
        helper.assertTrue(result.equals(List.of(expected)), source + "\n gave " + result);
    }

    private static void expectStopped(GameTestHelper helper, String source, String reason) {
        long start = System.nanoTime();
        List<String> result = run(source);
        long millis = (System.nanoTime() - start) / 1_000_000;
        helper.assertTrue(result.size() == 1 && result.getFirst().startsWith("ERROR") && result.getFirst().contains(reason),
                source + "\n gave " + result);
        helper.assertTrue(millis < 3000, source + "\n took " + millis + " ms");
    }

    @GameTest(template = "empty")
    public static void languageWorks(GameTestHelper helper) {
        expect(helper, "local t = {3,1,2} table.sort(t) phone.notify(table.concat(t, ','))", "1,2,3");
        expect(helper, "phone.notify(('abc'):upper() .. #'xyz' .. math.floor(7/2))", "ABC33");
        expect(helper, "phone.notify(string.format('%05.2f|%3d|%-4s|%x|%%|%s', 3.14159, 7, 'ab', 255, true))", "03.14|  7|ab  |ff|%|true");
        expect(helper, "local ok, e = pcall(error, 'x') phone.notify(tostring(ok) .. e)", "falsex");
        expect(helper, "local f = load('return 1 + 1') phone.notify(f())", "2");
        expect(helper, "local a, b = table.unpack({5, 6}) phone.notify(a .. b)", "56");
        expect(helper, "phone.notify(1.5 + 1)", "2.5");
        expect(helper, "phone.notify(string.format('%.10g|%g|%.3g|%g|%g|%6.2g|%g|%g', 90, 0.1, 1234.5, 1e20, 100000, 0.5, 0, -2.50))",
                "90|0.1|1.23e+03|1e+20|100000|   0.5|0|-2.5");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void patternsWork(GameTestHelper helper) {
        expect(helper, "phone.notify(table.concat({('key = value'):match('^(%w+)%s*=%s*(%w+)$')}, ';'))", "key;value");
        expect(helper, "local s, e, c = ('hello world'):find('o (w)') phone.notify(s .. ',' .. e .. ',' .. c)", "5,7,w");
        expect(helper, "phone.notify(('a.b'):find('.', 1, true))", "2");
        expect(helper, "phone.notify((('hello'):gsub('l', 'L')))", "heLLo");
        expect(helper, "phone.notify((('abc'):gsub('%w', '%0%0', 2)))", "aabbc");
        expect(helper, "phone.notify((('$x $y'):gsub('%$(%w)', {x = '1'})))", "1 $y");
        expect(helper, "phone.notify((('abc'):gsub('', '-')))", "-a-b-c-");
        expect(helper, "phone.notify((('a b'):gsub('%a', function(c) return c:byte() end)))", "97 98");
        expect(helper, "for w in ('one two'):gmatch('%a+') do phone.notify(w) end", "one", "two");
        expect(helper, "phone.notify(('f(a(b)c)d'):match('%b()'))", "(a(b)c)");
        expect(helper, "phone.notify(('THE (quick) fox'):find('%f[%a]%a+%f[%A]', 5))", "6");
        expect(helper, "phone.notify(('x=[[y]]'):match('[%[]+(.-)[%]]+'))", "y");
        expect(helper, "phone.notify(('a-b_c'):gsub('[^%a]', ''))", "abc");
        expect(helper, "phone.notify(tostring(('abc'):match('^b')))", "nil");
        expect(helper, "phone.notify(('  trim  '):match('^%s*(.-)%s*$') .. '|')", "trim|");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sandboxIsClosed(GameTestHelper helper) {
        for (String name : List.of("os", "io", "debug", "package", "require", "luajava", "dofile", "loadfile",
                "collectgarbage", "coroutine", "string.dump")) {
            expect(helper, "phone.notify(tostring(" + name + "))", "nil");
        }
        expect(helper, "phone.notify(tostring(getmetatable('')))", "nil");
        expect(helper, "phone.notify(tostring(load('\\27Lua')))", "nil");
        run("string.upper = function() return 'hacked' end");
        expect(helper, "phone.notify(('a'):upper())", "A");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void badAppsAreStopped(GameTestHelper helper) {
        expectStopped(helper, "while true do end", "too long");
        expectStopped(helper, "while true do pcall(function() while true do end end) end", "too long");
        expectStopped(helper, "local s = 'x' while true do s = s .. s end", "memory");
        expectStopped(helper, "local t = {} while true do t[#t + 1] = {1, 2, 3} end", "");
        expectStopped(helper, "local function f() return f() + 1 end f()", "deeply");
        expectStopped(helper, "string.rep('x', 1e9)", "too long");
        expectStopped(helper, "table.unpack({}, 1, 1e8)", "too many");
        expectStopped(helper, "local s = ('a'):rep(60) s:match(('a?'):rep(60) .. ('a'):rep(60) .. 'b')", "too long");
        expectStopped(helper, "local s = ('a'):rep(5000) s:find('.-.-.-.-b')", "too long");
        expectStopped(helper, "local t = {} for i = 1, 9999 do t[i] = ('x'):rep(9999) end table.concat(t)", "");
        expectStopped(helper, "\n\nlocal x = nil + 1", "line 3");
        expectStopped(helper, "x = = 1", "line 1");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void appsDrawAndSave(GameTestHelper helper) throws LuaAppException {
        FakeHost host = new FakeHost();
        LuaApp app = start("""
                local n = storage.get('n', 0)
                function draw()
                  screen.clear(colors.black)
                  screen.sprite(10, 20, {'.88', '7.7'}, 2)
                  screen.item(3, 4, 'minecraft:diamond')
                  screen.text(1, 2, 'n=' .. n, 0x00FF00, 2)
                end
                function tap(x, y) n = n + x storage.set('n', n) end
                function back() return n > 5 end
                """, host);
        helper.assertTrue(app.picture().size() == 6, "picture " + app.picture());
        helper.assertTrue(app.picture().get(1).equals(new DrawCommand.Rect(12, 20, 4, 2, 0xFFE0485A)), "sprite " + app.picture());
        helper.assertTrue(app.picture().contains(new DrawCommand.Item(3, 4, "minecraft:diamond", 1)), "item " + app.picture());
        helper.assertTrue(app.takeChanges() == null && !app.back(), "changed too early");
        app.tap(7, 1);
        app.tick();
        helper.assertTrue(app.picture().getLast().equals(new DrawCommand.Text(1, 2, "n=7", 0xFF00FF00, 2)), "text " + app.picture());
        Map<String, String> saved = app.takeChanges();
        helper.assertTrue(app.back() && saved.equals(Map.of("n", "n7.0")), "saved " + saved);
        LuaApp again = new LuaApp("phone.notify(storage.get('n') + 1)", 122, 180, saved, host);
        helper.assertTrue(host.notices.equals(List.of("8")), "loaded " + host.notices);
        try {
            start("screen.rect(1, 1, 1, 1)", host);
            helper.fail("drew outside of draw()");
        } catch (LuaAppException e) {
            helper.assertTrue(e.getMessage().contains("inside draw()"), e.getMessage());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void manifestIsRead(GameTestHelper helper) {
        String row = "-- 0123456789abcdef\n";
        AppManifest manifest = AppManifest.parse("-- name: My great application\n-- author: Alex\n-- icon:\n" + row.repeat(16) + "x = 1", "file");
        helper.assertTrue(manifest.name().equals("My great applica") && manifest.author().equals("Alex")
                && manifest.icon().size() == 16, "manifest " + manifest);
        helper.assertTrue(AppManifest.parse("x = 1 -- name: no", "file").equals(new AppManifest("file", "", List.of(), false)), "fallback");
        helper.succeed();
    }
}
