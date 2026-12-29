package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * Something for sale in Minemazon. The item is a single one, and a buyer gets a number of them for the price in diamonds.
 * That can be done as many times as there are sales left. The market already has the items.
 */
public record Offer(UUID id, UUID seller, String sellerName, ItemStack item, int each, int price, int sales) {
    static final Codec<Offer> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Offer::id),
            UUIDUtil.CODEC.fieldOf("seller").forGetter(Offer::seller),
            Codec.STRING.fieldOf("seller_name").forGetter(Offer::sellerName),
            ItemStack.SINGLE_ITEM_CODEC.fieldOf("item").forGetter(Offer::item),
            Codec.INT.fieldOf("each").forGetter(Offer::each),
            Codec.INT.fieldOf("price").forGetter(Offer::price),
            Codec.INT.fieldOf("sales").forGetter(Offer::sales)
    ).apply(instance, Offer::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Offer> STREAM_CODEC = StreamCodec.of(Offer::write, Offer::read);

    private static void write(RegistryFriendlyByteBuf buffer, Offer offer) {
        buffer.writeUUID(offer.id);
        buffer.writeUUID(offer.seller);
        buffer.writeUtf(offer.sellerName);
        ItemStack.STREAM_CODEC.encode(buffer, offer.item);
        buffer.writeVarInt(offer.each);
        buffer.writeVarInt(offer.price);
        buffer.writeVarInt(offer.sales);
    }

    private static Offer read(RegistryFriendlyByteBuf buffer) {
        return new Offer(buffer.readUUID(), buffer.readUUID(), buffer.readUtf(), ItemStack.STREAM_CODEC.decode(buffer),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt());
    }

    Offer withSales(int left) {
        return new Offer(id, seller, sellerName, item, each, price, left);
    }

    /** What is paid and written down for a number of sales, such as "32x Oak Log". */
    public String describe(int count) {
        String text = count * each + "x " + item.getHoverName().getString();
        return text.length() > BankLedger.MAX_NOTE ? text.substring(0, BankLedger.MAX_NOTE) : text;
    }
}
