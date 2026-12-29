package com.phonecraft.game.party;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;

/** Reads a message of someone else. All that is wrong with one, such as an early end, is an {@link IllegalArgumentException}. */
public final class Heard {
    private interface Read<T> {
        T from(DataInputStream in) throws IOException;
    }

    private final DataInputStream in;

    public Heard(byte[] data) {
        in = new DataInputStream(new ByteArrayInputStream(data));
    }

    private <T> T read(Read<T> read) {
        try {
            return read.from(in);
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public int number() {
        return read(DataInputStream::readUnsignedByte);
    }

    /** One of these, such as the kind of the message. */
    public <T> T one(T[] all) {
        int number = number();
        if (number >= all.length) {
            throw new IllegalArgumentException("unknown number " + number);
        }
        return all[number];
    }

    public int whole() {
        return read(DataInputStream::readInt);
    }

    public float real() {
        float value = read(DataInputStream::readFloat);
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("not a number");
        }
        return value;
    }

    public float place() {
        return Message.place(read(DataInputStream::readShort));
    }

    public float angle() {
        return Message.angle(read(DataInputStream::readShort));
    }

    public String text() {
        return read(in -> in.readUTF());
    }

    public static boolean flag(int flags, int index) {
        return (flags >> index & 1) != 0;
    }
}
