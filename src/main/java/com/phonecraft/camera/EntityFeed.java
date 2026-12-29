package com.phonecraft.camera;

import com.mojang.datafixers.util.Pair;
import com.phonecraft.tv.MovingStructures;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The creatures and other entities around a camera, of which only what changed is sent each tick. */
final class EntityFeed {
    private static final int MAX_ENTITIES = 96;
    private static final double RANGE = 64;

    /** What the client knows about one. */
    private static final class Known {
        List<SynchedEntityData.DataValue<?>> data = List.of();
        List<Pair<EquipmentSlot, ItemStack>> equipment = List.of();
        Motion motion;
    }

    /** The group is the structure that it is stored on, or 0. The vehicle is -1 for none. */
    private record Motion(int group, Vec3 position, float yaw, float pitch, float bodyYaw, float headYaw, float attack, int hurt, int death, int vehicle) {
        static Motion of(Entity entity, int group) {
            int vehicle = entity.getVehicle() == null ? -1 : entity.getVehicle().getId();
            return entity instanceof LivingEntity living
                    ? new Motion(group, entity.position(), entity.getYRot(), entity.getXRot(), living.yBodyRot, living.yHeadRot, living.getAttackAnim(1),
                            living.hurtTime, living.deathTime, vehicle)
                    : new Motion(group, entity.position(), entity.getYRot(), entity.getXRot(), 0, 0, 0, 0, 0, vehicle);
        }

        void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeVarInt(group);
            buffer.writeVec3(position);
            buffer.writeFloat(yaw);
            buffer.writeFloat(pitch);
            buffer.writeFloat(bodyYaw);
            buffer.writeFloat(headYaw);
            buffer.writeFloat(attack);
            buffer.writeVarInt(hurt);
            buffer.writeVarInt(death);
            buffer.writeVarInt(vehicle);
        }
    }

    private final Map<Integer, Known> known = new HashMap<>();

    void clear() {
        known.clear();
    }

    /** Writes those that left, those that are new, those with other data or equipment, and those that moved. */
    void write(RegistryFriendlyByteBuf buffer, ServerLevel level, Vec3 eye, Entity hidden, List<MovingStructures.Structure> structures, Map<UUID, Integer> groups) {
        Map<Entity, Integer> present = find(level, eye, hidden, structures, groups);
        Map<Integer, Entity> byId = present.keySet().stream().collect(Collectors.toMap(Entity::getId, entity -> entity));

        List<Integer> gone = new ArrayList<>(known.keySet().stream().filter(id -> !byId.containsKey(id)).toList());
        List<Entity> fresh = new ArrayList<>();
        List<ClientboundSetEntityDataPacket> data = new ArrayList<>();
        List<ClientboundSetEquipmentPacket> equipment = new ArrayList<>();
        Map<Integer, Motion> motions = new LinkedHashMap<>();
        present.forEach((entity, group) -> {
            Known before = known.get(entity.getId());
            List<SynchedEntityData.DataValue<?>> values = values(entity);
            // Values that went back to normal are not among these, so then the client starts anew.
            if (before != null && !before.data.stream().allMatch(old -> values.stream().anyMatch(value -> value.id() == old.id()))) {
                gone.add(entity.getId());
                before = null;
            }
            if (before == null) {
                before = new Known();
                fresh.add(entity);
                known.put(entity.getId(), before);
            }
            if (!values.equals(before.data)) {
                before.data = values;
                data.add(new ClientboundSetEntityDataPacket(entity.getId(), values));
            }
            List<Pair<EquipmentSlot, ItemStack>> worn = equipment(entity);
            if (!same(worn, before.equipment)) {
                before.equipment = worn;
                equipment.add(new ClientboundSetEquipmentPacket(entity.getId(), worn));
            }
            Motion motion = Motion.of(entity, group);
            if (!motion.equals(before.motion)) {
                before.motion = motion;
                motions.put(entity.getId(), motion);
            }
        });
        known.keySet().retainAll(byId.keySet());

        buffer.writeCollection(gone, (to, id) -> to.writeVarInt(id));
        buffer.writeVarInt(fresh.size());
        fresh.forEach(entity -> ClientboundAddEntityPacket.STREAM_CODEC.encode(buffer, describe(level, entity)));
        buffer.writeVarInt(data.size());
        data.forEach(packet -> ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buffer, packet));
        buffer.writeVarInt(equipment.size());
        equipment.forEach(packet -> ClientboundSetEquipmentPacket.STREAM_CODEC.encode(buffer, packet));
        buffer.writeVarInt(motions.size());
        motions.forEach((id, motion) -> {
            buffer.writeVarInt(id);
            motion.write(buffer);
        });
    }

    /** Each with the group that it belongs to, the nearest ones if there are many. */
    private static Map<Entity, Integer> find(ServerLevel level, Vec3 eye, Entity hidden, List<MovingStructures.Structure> structures, Map<UUID, Integer> groups) {
        Map<Entity, Integer> found = new LinkedHashMap<>();
        List<AABB> areas = new ArrayList<>(List.of(AABB.ofSize(eye, RANGE * 2, RANGE * 2, RANGE * 2)));
        structures.forEach(structure -> areas.add(structure.blocks()));
        for (AABB area : areas) {
            for (Entity entity : level.getEntities(hidden, area, entity -> !entity.isSpectator())) {
                MovingStructures.Structure on = MovingStructures.at(level, entity.position());
                if (on == null || groups.containsKey(on.id())) {
                    found.put(entity, on == null ? 0 : groups.get(on.id()));
                }
            }
        }
        if (found.size() <= MAX_ENTITIES) {
            return found;
        }
        return found.entrySet().stream()
                .sorted(Comparator.comparingDouble(entry -> MovingStructures.toWorld(level, entry.getKey().position()).distanceToSqr(eye)))
                .limit(MAX_ENTITIES).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (first, second) -> first, LinkedHashMap::new));
    }

    private static ClientboundAddEntityPacket describe(ServerLevel level, Entity entity) {
        return entity.getAddEntityPacket(new ServerEntity(level, entity, 0, false, packet -> {})) instanceof ClientboundAddEntityPacket packet
                ? packet : new ClientboundAddEntityPacket(entity, 0, entity.blockPosition());
    }

    private static List<SynchedEntityData.DataValue<?>> values(Entity entity) {
        List<SynchedEntityData.DataValue<?>> values = entity.getEntityData().getNonDefaultValues();
        return values == null ? List.of() : values;
    }

    private static List<Pair<EquipmentSlot, ItemStack>> equipment(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return List.of();
        }
        List<Pair<EquipmentSlot, ItemStack>> worn = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            worn.add(Pair.of(slot, living.getItemBySlot(slot).copy()));
        }
        return worn;
    }

    private static boolean same(List<Pair<EquipmentSlot, ItemStack>> worn, List<Pair<EquipmentSlot, ItemStack>> before) {
        if (before.isEmpty()) {
            return worn.stream().allMatch(pair -> pair.getSecond().isEmpty());
        }
        for (int i = 0; i < worn.size(); i++) {
            if (!ItemStack.matches(worn.get(i).getSecond(), before.get(i).getSecond())) {
                return false;
            }
        }
        return true;
    }
}
