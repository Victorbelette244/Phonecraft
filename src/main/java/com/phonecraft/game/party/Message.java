package com.phonecraft.game.party;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** Puts together a message for the others. It begins with its kind. */
public final class Message {
    /** What a place or a speed is multiplied with to fit in two bytes. */
    private static final float FINE = 32;
    private static final float TURNS = 32767 / (float) Math.PI;

    private interface Write {
        void to(DataOutputStream out) throws IOException;
    }

    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final DataOutputStream out = new DataOutputStream(bytes);

    public Message(Enum<?> kind) {
        number(kind.ordinal());
    }

    private Message add(Write write) {
        try {
            write.to(out);
            return this;
        } catch (IOException e) {
            throw new IllegalStateException(e); // It only goes into memory.
        }
    }

    /** From 0 to 255. */
    public Message number(int value) {
        return add(out -> out.writeByte(value));
    }

    public Message whole(int value) {
        return add(out -> out.writeInt(value));
    }

    public Message real(float value) {
        return add(out -> out.writeFloat(value));
    }

    /** A place or a speed, to a thirtieth of a meter, up to a kilometer. */
    public Message place(float value) {
        return add(out -> out.writeShort(Math.clamp(Math.round(value * FINE), Short.MIN_VALUE, Short.MAX_VALUE)));
    }

    public Message angle(float radians) {
        return add(out -> out.writeShort(Math.round((float) Math.IEEEremainder(radians, Math.PI * 2) * TURNS)));
    }

    public Message flags(boolean... flags) {
        int all = 0;
        for (int i = 0; i < flags.length; i++) {
            all |= flags[i] ? 1 << i : 0;
        }
        return number(all);
    }

    public Message text(String text) {
        return add(out -> out.writeUTF(text));
    }

    public byte[] bytes() {
        return bytes.toByteArray();
    }

    static float place(short sent) {
        return sent / FINE;
    }

    static float angle(short sent) {
        return sent / TURNS;
    }
}
