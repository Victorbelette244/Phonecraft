package com.phonecraft.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A conversation between several phones. The first member is its owner, who can remove others. */
public record Group(String name, List<Member> members) {
    public static final int MAX_MEMBERS = 20;
    /** No phone number starts with this, so the id of a group can stand wherever the other number of a conversation does. */
    private static final String ID_START = "#";

    /** A phone, and since when it is in the group, in real time. It does not see older texts. */
    public record Member(String number, long since) {
        static final Codec<Member> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("number").forGetter(Member::number),
                Codec.LONG.fieldOf("since").forGetter(Member::since)
        ).apply(instance, Member::new));
    }

    public static final Codec<Group> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("name").forGetter(Group::name),
            Member.CODEC.listOf().fieldOf("members").forGetter(Group::members)
    ).apply(instance, Group::new));

    public Group {
        members = List.copyOf(members);
    }

    public static boolean isId(String peer) {
        return peer.startsWith(ID_START);
    }

    static String id(int count) {
        return ID_START + count;
    }

    public Optional<Member> member(String number) {
        return members.stream().filter(member -> member.number.equals(number)).findFirst();
    }

    public List<String> numbers() {
        return members.stream().map(Member::number).toList();
    }

    public boolean isOwner(String number) {
        return !members.isEmpty() && members.getFirst().number.equals(number);
    }

    Group named(String newName) {
        return new Group(newName, members);
    }

    Group with(String number, long since) {
        List<Member> more = new ArrayList<>(members);
        more.add(new Member(number, since));
        return new Group(name, more);
    }

    Group without(String number) {
        return new Group(name, members.stream().filter(member -> !member.number.equals(number)).toList());
    }
}
