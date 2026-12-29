package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.NoteBook;
import com.phonecraft.data.NoteBook.Note;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NoteTests {
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID BEA = UUID.randomUUID();

    private NoteTests() {}

    private static Note note(String text, long changedAt) {
        return new Note(UUID.randomUUID(), text, changedAt);
    }

    @GameTest(template = "empty")
    public static void everyPlayerHasTheirOwnNotes(GameTestHelper helper) {
        NoteBook book = new NoteBook();
        Note old = note("Shopping\n\n3 iron\n- coal é", 10);
        Note recent = note("Base", 20);
        Note bea = note("Secret", 15);
        book.save(ALEX, recent);
        book.save(ALEX, old);
        book.save(BEA, bea);
        NoteBook loaded = NoteBook.load(book.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.notes(ALEX).equals(List.of(recent, old)), "wrong notes: " + loaded.notes(ALEX));
        helper.assertTrue(loaded.notes(BEA).equals(List.of(bea)), "wrong notes: " + loaded.notes(BEA));
        loaded.save(BEA, new Note(old.id(), "", 30));
        helper.assertTrue(loaded.notes(ALEX).size() == 2, "Bea removed a note of Alex");
        loaded.save(ALEX, new Note(old.id(), "Changed", 30));
        helper.assertTrue(loaded.notes(ALEX).getFirst().text().equals("Changed") && loaded.notes(ALEX).size() == 2, "not changed");
        loaded.save(ALEX, new Note(old.id(), " \n ", 40));
        helper.assertTrue(loaded.notes(ALEX).equals(List.of(recent)), "an empty note stays");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aFullNoteBookCanStillBeChanged(GameTestHelper helper) {
        NoteBook book = new NoteBook();
        Note first = note("0", 0);
        book.save(ALEX, first);
        for (int i = 1; i < NoteBook.MAX_NOTES; i++) {
            helper.assertTrue(book.save(ALEX, note("" + i, i)), "full too early");
        }
        helper.assertTrue(!book.save(ALEX, note("too many", 999)), "no limit");
        helper.assertTrue(book.save(ALEX, new Note(first.id(), "changed", 999)), "an old note cannot be changed");
        helper.assertTrue(book.save(BEA, note("hers", 1)), "the limit is not per player");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theFirstLineIsTheTitle(GameTestHelper helper) {
        Note note = note("\n  Shopping \n\n 3 iron\n coal", 0);
        helper.assertTrue(note.title().equals("Shopping") && note.preview().equals("3 iron coal"), note.title() + "/" + note.preview());
        helper.succeed();
    }
}
