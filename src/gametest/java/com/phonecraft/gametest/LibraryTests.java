package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.data.Photo;
import com.phonecraft.data.PhotoLibrary;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LibraryTests {
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID BEA = UUID.randomUUID();

    private LibraryTests() {}

    private static PhotoLibrary.Entry photo(long takenAt, boolean screenshot) {
        return new PhotoLibrary.Entry(UUID.randomUUID(), takenAt, screenshot);
    }

    @GameTest(template = "empty")
    public static void everyPlayerHasTheirOwnLibrary(GameTestHelper helper) {
        PhotoLibrary library = new PhotoLibrary();
        PhotoLibrary.Entry middle = photo(20, false);
        PhotoLibrary.Entry newest = photo(30, true);
        PhotoLibrary.Entry oldest = photo(10, true);
        List.of(middle, newest, oldest, middle).forEach(entry -> library.add(ALEX, entry));
        library.add(BEA, middle);
        library.setBackup(BEA, false);
        PhotoLibrary loaded = PhotoLibrary.load(library.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.photos(ALEX).equals(List.of(newest, middle, oldest)), "wrong photos: " + loaded.photos(ALEX));
        helper.assertTrue(loaded.photos(BEA).equals(List.of(middle)) && !loaded.contains(BEA, newest.photo()), "a photo of someone else");
        helper.assertTrue(loaded.backsUp(ALEX) && !loaded.backsUp(BEA), "wrong backup setting");
        loaded.remove(ALEX, middle.photo());
        helper.assertTrue(loaded.isPhotoUsed(middle.photo()), "file dropped while Bea still has it");
        loaded.remove(BEA, middle.photo());
        helper.assertTrue(!loaded.isPhotoUsed(middle.photo()), "file kept for nobody");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void removedPhotosAreNotOfferedAgain(GameTestHelper helper) {
        PhotoLibrary library = new PhotoLibrary();
        PhotoLibrary.Entry had = photo(1, false);
        PhotoLibrary.Entry removed = photo(2, false);
        UUID other = UUID.randomUUID();
        library.add(ALEX, had);
        library.add(ALEX, removed);
        library.remove(ALEX, removed.photo());
        List<UUID> onPhone = List.of(had.photo(), removed.photo(), other);
        PhotoLibrary loaded = PhotoLibrary.load(library.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.missing(ALEX, onPhone).equals(List.of(other)), "wrong offer: " + loaded.missing(ALEX, onPhone));
        helper.assertTrue(loaded.missing(BEA, onPhone).size() == 3, "Bea is offered too little");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLibraryHasALimit(GameTestHelper helper) {
        PhotoLibrary library = new PhotoLibrary();
        PhotoLibrary.Entry first = photo(0, false);
        library.add(ALEX, first);
        for (int i = 1; i < PhotoLibrary.MAX_PHOTOS; i++) {
            helper.assertTrue(library.add(ALEX, photo(i, false)), "full too early");
        }
        helper.assertTrue(!library.add(ALEX, photo(9999, false)) && library.add(ALEX, first), "wrong limit");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theSameScreenshotIsAddedOnce(GameTestHelper helper) {
        byte[] shot = new byte[Photo.oldBytes(Photo.WIDTH)];
        byte[] other = new byte[Photo.oldBytes(Photo.WIDTH)];
        other[5] = 1;
        helper.assertTrue(Photo.screenshotId(ALEX, shot).equals(Photo.screenshotId(ALEX, shot.clone())), "two ids");
        helper.assertTrue(!Photo.screenshotId(ALEX, shot).equals(Photo.screenshotId(ALEX, other))
                && !Photo.screenshotId(ALEX, shot).equals(Photo.screenshotId(BEA, shot)), "shared id");
        helper.succeed();
    }
}
