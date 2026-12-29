package com.phonecraft.gametest;

import com.phonecraft.PhoneCraft;
import com.phonecraft.client.PhotoEncoder;
import com.phonecraft.client.app.gallery.Look;
import com.phonecraft.client.app.gallery.Picture;
import com.phonecraft.data.Jpeg;
import com.phonecraft.data.PhoneStorage;
import com.phonecraft.data.Photo;
import java.util.Arrays;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Editing photos, and photos as wallpapers. */
@GameTestHolder(PhoneCraft.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PictureTests {
    private PictureTests() {}

    /** Every pixel different, so that any mix-up shows. */
    private static Picture picture(int width, int height) {
        int[] pixels = new int[width * height];
        Arrays.setAll(pixels, i -> i);
        return new Picture(width, height, pixels);
    }

    @GameTest(template = "empty")
    public static void turningAndMirroringMovePixels(GameTestHelper helper) {
        Picture turned = new Picture(3, 2, new int[] {1, 2, 3, 4, 5, 6}).turned();
        helper.assertTrue(turned.width() == 2 && turned.height() == 3 && Arrays.equals(turned.pixels(), new int[] {4, 1, 5, 2, 6, 3}),
                "turned wrongly: " + Arrays.toString(turned.pixels()));
        Picture whole = picture(122, 162);
        helper.assertTrue(Arrays.equals(whole.turned().turned().turned().turned().pixels(), whole.pixels()), "four turns change it");
        helper.assertTrue(Arrays.equals(whole.mirrored().mirrored().pixels(), whole.pixels()) && whole.mirrored().pixels()[0] == 121, "mirrored wrongly");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyShapeBecomesAPhoto(GameTestHelper helper) {
        for (int[] size : new int[][] {{122, 162}, {384, 162}, {162, 384}, {288, 162}, {162, 122}, {20, 27}, {900, 20}, {1, 1}, {488, 648}, {1920, 1080}, {1080, 1920}, {367, 487}, {3000, 700}}) {
            Picture photo = picture(size[0], size[1]).asPhoto();
            helper.assertTrue(photo.pixels().length == photo.width() * photo.height()
                    && Photo.isValid(PhotoEncoder.encode(photo.pixels(), photo.width(), photo.height())),
                    size[0] + "x" + size[1] + " gives " + photo.width() + "x" + photo.height());
        }
        Picture same = picture(200, 162);
        helper.assertTrue(Arrays.equals(same.asPhoto().pixels(), same.pixels()), "a photo that fits is changed");
        Picture.Part kept = picture(162, 384).kept();
        helper.assertTrue(kept.width() == 162 && Math.abs(kept.y() * 2 + kept.height() - 384) < 0.01, "not the middle");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void photosKeepTheirColors(GameTestHelper helper) {
        int width = 488;
        int height = Photo.MAX_PIXELS_HIGH;
        int[] pixels = new int[width * height];
        Arrays.setAll(pixels, i -> (i % width * 255 / width) << 16 | (i / width * 255 / height) << 8 | (i % width / 8 % 2 == 0 ? 0xFF : 0));
        byte[] photo = PhotoEncoder.encode(pixels, width, height);
        helper.assertTrue(Photo.size(photo).equals(new Photo.Size(width, height)) && Photo.size(photo).shownWidth() == Photo.WIDTH, "size " + Photo.size(photo));
        int[] decoded = Photo.pixels(photo);
        long off = 0;
        for (int i = 0; i < pixels.length; i++) {
            for (int shift = 0; shift < 24; shift += 8) {
                off += Math.abs((pixels[i] >> shift & 0xFF) - (decoded[i] >> shift & 0xFF));
            }
        }
        helper.assertTrue(off < 4L * 3 * pixels.length, "colors are off by " + (double) off / pixels.length / 3);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void photosAreLimited(GameTestHelper helper) {
        int width = Photo.pixelWidth(9999, Photo.MAX_PIXELS_HIGH);
        int[] noise = new Random(1).ints((long) width * Photo.MAX_PIXELS_HIGH, 0, 0x1000000).toArray();
        byte[] photo = PhotoEncoder.encode(noise, width, Photo.MAX_PIXELS_HIGH);
        helper.assertTrue(photo.length <= Photo.MAX_BYTES && Photo.isValid(photo), "the worst picture takes " + photo.length);
        helper.assertTrue(!Photo.isValid(Arrays.copyOf(photo, 20)), "accepted only a start");
        helper.assertTrue(!Photo.isValid(Jpeg.encode(new int[4000 * 3000], 4000, 3000, 10_000_000)), "accepted a huge picture");
        helper.assertTrue(!Photo.isValid(Jpeg.encode(new int[100 * 648], 100, 648, 10_000_000)), "accepted a narrow picture");
        helper.assertTrue(Photo.pixels(Arrays.copyOf(photo, 700)) == null || Photo.isValid(Arrays.copyOf(photo, 700)), "a damaged photo fails");
        byte[] old = new byte[Photo.oldBytes(200)];
        old[3 * 7 + 1] = (byte) 200;
        Arrays.fill(old, 768, old.length, (byte) 7);
        helper.assertTrue(Photo.size(old).equals(new Photo.Size(200, Photo.HEIGHT)) && Photo.pixels(old)[500] == 200 << 8, "old photos are read wrongly");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cuttingKeepsWhatIsInTheFrame(GameTestHelper helper) {
        Picture cut = picture(300, 162).cut(new Picture.Part(100, 81, 61, 81));
        helper.assertTrue(cut.width() == 122 && cut.height() == Photo.HEIGHT, "wrong size");
        helper.assertTrue(cut.pixels()[0] == 81 * 300 + 100 && cut.pixels()[cut.pixels().length - 1] == 161 * 300 + 160, "wrong part");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void linesAndLooksChangeColors(GameTestHelper helper) {
        Picture black = new Picture(20, 10, new int[200]);
        Picture drawn = black.withLine(2, 5, 18, 5, 1, 0xFF0000);
        helper.assertTrue(drawn.pixels()[5 * 20 + 10] == 0xFF0000 && drawn.pixels()[0] == 0 && black.pixels()[5 * 20 + 10] == 0, "line drawn wrongly");
        black.withLine(-50, -50, 90, 90, 6, 0xFFFFFF); // Partly outside.
        for (int color : new int[] {0, 0x808080, 0x3D6FB4, 0xFFFFFF}) {
            helper.assertTrue(Look.PLAIN.apply(color) == color, "a plain look changes colors");
        }
        int gray = new Look(0, 0, -1, Look.Filter.NONE).apply(0x3D6FB4);
        helper.assertTrue((gray & 0xFF) == (gray >> 8 & 0xFF) && (gray & 0xFF) == (gray >> 16), "no color is not gray");
        helper.assertTrue(new Look(1, 0, 0, Look.Filter.NONE).apply(0xF0F0F0) == 0xFFFFFF, "too bright wraps around");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wallpapersKeepTheirPhoto(GameTestHelper helper) {
        PhoneStorage storage = new PhoneStorage();
        UUID photo = UUID.randomUUID();
        storage.addPhoto("111", photo);
        storage.setWallpaper("111", Optional.of(photo));
        storage.removePhoto("111", photo);
        PhoneStorage loaded = PhoneStorage.load(storage.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(loaded.wallpaper("111").equals(Optional.of(photo)) && loaded.isPhotoUsed(photo), "wallpaper lost");
        loaded.setWallpaper("111", Optional.empty());
        helper.assertTrue(!loaded.isWallpaper(photo) && !loaded.isPhotoUsed(photo), "photo kept for nobody");
        CompoundTag old = storage.save(new CompoundTag(), helper.getLevel().registryAccess());
        old.remove("wallpapers");
        helper.assertTrue(PhoneStorage.load(old, helper.getLevel().registryAccess()).wallpaper("111").isEmpty(), "old world does not load");
        helper.succeed();
    }
}
