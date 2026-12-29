package com.phonecraft.client.light;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The light of one phone or tablet in this frame. The angles are from the middle to where it starts to fade and to where it ends, in degrees. */
record Beam(Player holder, Vec3 from, Vec3 direction, float inner, float outer) {
    /** How far it reaches, in blocks. */
    static final float RANGE = 36;

    /** Whether a ball around a place can be in the light. */
    boolean reaches(Vec3 place, double radius) {
        Vec3 there = place.subtract(from);
        double along = there.dot(direction);
        if (along < -radius || there.lengthSqr() > (RANGE + radius) * (RANGE + radius)) {
            return false;
        }
        double beside = Math.sqrt(Math.max(0, there.lengthSqr() - along * along));
        double angle = Math.toRadians(outer);
        return beside * Math.cos(angle) - along * Math.sin(angle) < radius;
    }
}
