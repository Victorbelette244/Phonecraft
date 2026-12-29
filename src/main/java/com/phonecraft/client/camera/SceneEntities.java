package com.phonecraft.client.camera;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;

/** The creatures around a camera. They are never part of the world of this game, so they only move as the server says. */
final class SceneEntities {
    /** The name of a creature closer than this would cover much of the picture. */
    private static final double NAME_DISTANCE = 2.5;
    /** The one that is being drawn while it is that close, or null. */
    private static Entity nameless;

    static void register(IEventBus bus) {
        bus.addListener((RenderNameTagEvent event) -> {
            if (event.getEntity() == nameless) {
                event.setCanRender(TriState.FALSE);
            }
        });
    }

    private static final class Shown {
        final Entity entity;
        int group;
        Vec3 before;
        Vec3 position;
        float bodyYaw;
        float headYaw;
        float attack;
        float yaw;
        float pitch;

        Shown(Entity entity) {
            this.entity = entity;
            position = entity.position();
            before = position;
            yaw = entity.getYRot();
            pitch = entity.getXRot();
        }

        /** Makes what it was the start of the next movement. */
        void settle() {
            before = position;
            entity.tickCount++;
            entity.yRotO = entity.getYRot();
            entity.xRotO = entity.getXRot();
            if (entity instanceof LivingEntity living) {
                living.yBodyRotO = living.yBodyRot;
                living.yHeadRotO = living.yHeadRot;
                living.oAttackAnim = living.attackAnim;
            }
        }

        void move() {
            entity.setPos(position);
            entity.setYRot(yaw);
            entity.setXRot(pitch);
            if (entity instanceof LivingEntity living) {
                living.yBodyRot = bodyYaw;
                living.yHeadRot = headYaw;
                living.attackAnim = attack;
                living.walkAnimation.update((float) Math.min(1, position.subtract(before).horizontalDistance() * 4), 0.4F);
            }
        }
    }

    private final Map<Integer, Shown> all = new HashMap<>();
    private final Set<EntityType<?>> broken = new HashSet<>();

    /** Reads what the server sends every tick. */
    void read(RegistryFriendlyByteBuf data, ClientLevel level) {
        for (int count = data.readVarInt(); count > 0; count--) {
            all.remove(data.readVarInt());
        }
        for (int count = data.readVarInt(); count > 0; count--) {
            ClientboundAddEntityPacket packet = ClientboundAddEntityPacket.STREAM_CODEC.decode(data);
            Entity entity = create(packet, level);
            if (entity != null) {
                all.put(packet.getId(), new Shown(entity));
            }
        }
        for (int count = data.readVarInt(); count > 0; count--) {
            ClientboundSetEntityDataPacket packet = ClientboundSetEntityDataPacket.STREAM_CODEC.decode(data);
            if (all.containsKey(packet.id())) {
                all.get(packet.id()).entity.getEntityData().assignValues(packet.packedItems());
            }
        }
        for (int count = data.readVarInt(); count > 0; count--) {
            ClientboundSetEquipmentPacket packet = ClientboundSetEquipmentPacket.STREAM_CODEC.decode(data);
            if (all.containsKey(packet.getEntity()) && all.get(packet.getEntity()).entity instanceof LivingEntity living) {
                packet.getSlots().forEach(pair -> living.setItemSlot(pair.getFirst(), pair.getSecond()));
            }
        }
        all.values().forEach(Shown::settle);
        for (int count = data.readVarInt(); count > 0; count--) {
            Shown shown = all.get(data.readVarInt());
            int group = data.readVarInt();
            Vec3 position = data.readVec3();
            float yaw = data.readFloat();
            float pitch = data.readFloat();
            float bodyYaw = data.readFloat();
            float headYaw = data.readFloat();
            float attack = data.readFloat();
            int hurt = data.readVarInt();
            int death = data.readVarInt();
            int vehicle = data.readVarInt();
            if (shown == null) {
                continue;
            }
            if (shown.group != group || shown.position.distanceToSqr(position) > 64) {
                shown.before = position;
            }
            shown.group = group;
            shown.position = position;
            shown.yaw = yaw;
            shown.pitch = pitch;
            shown.bodyYaw = bodyYaw;
            shown.headYaw = headYaw;
            shown.attack = attack;
            if (shown.entity instanceof LivingEntity living) {
                living.hurtTime = hurt;
                living.deathTime = death;
            }
            ride(shown.entity, all.containsKey(vehicle) ? all.get(vehicle).entity : null);
        }
        all.values().forEach(Shown::move);
    }

    private static void ride(Entity entity, Entity vehicle) {
        if (entity.getVehicle() != vehicle) {
            entity.stopRiding();
            if (vehicle != null) {
                entity.startRiding(vehicle, true);
            }
        }
    }

    private Entity create(ClientboundAddEntityPacket packet, ClientLevel level) {
        if (broken.contains(packet.getType())) {
            return null;
        }
        try {
            Entity entity;
            if (packet.getType() == EntityType.PLAYER) {
                PlayerInfo info = Minecraft.getInstance().getConnection().getPlayerInfo(packet.getUUID());
                entity = new RemotePlayer(level, info == null ? new GameProfile(packet.getUUID(), "") : info.getProfile());
            } else {
                entity = packet.getType().create(level);
            }
            if (entity != null) {
                entity.recreateFromPacket(packet);
            }
            return entity;
        } catch (RuntimeException e) { // from another mod
            broken.add(packet.getType());
            return null;
        }
    }

    /** Draws those of one group. The poses have the camera at the origin, which is at the eye among the blocks of the group. */
    void render(int group, SceneGroup blocks, Vec3 eye, float part, PoseStack poses, MultiBufferSource buffers) {
        EntityRenderDispatcher renderers = Minecraft.getInstance().getEntityRenderDispatcher();
        for (Shown shown : all.values()) {
            Entity entity = shown.entity;
            if (shown.group != group || broken.contains(entity.getType()) || entity.isInvisible() && !(entity instanceof LivingEntity)) {
                continue;
            }
            Vec3 at = shown.before.lerp(shown.position, part);
            int light = entity.isOnFire() ? LightTexture.FULL_BRIGHT : blocks.light(BlockPos.containing(at.add(0, entity.getEyeHeight(), 0)));
            Vec3 offset = at.subtract(eye);
            // A copy, because a renderer that fails can leave the poses in disorder.
            PoseStack own = new PoseStack();
            own.last().pose().set(poses.last().pose());
            own.last().normal().set(poses.last().normal());
            nameless = offset.length() < NAME_DISTANCE ? entity : null;
            try {
                renderers.render(entity, offset.x, offset.y, offset.z, Mth.rotLerp(part, entity.yRotO, entity.getYRot()), part, own, buffers, light);
            } catch (RuntimeException e) {
                broken.add(entity.getType()); // One from another mod that needs to be in the world.
            } finally {
                nameless = null;
            }
        }
    }

    /** Whether the skins of all players have loaded. */
    boolean haveSkins() {
        return all.values().stream().allMatch(shown -> !(shown.entity instanceof RemotePlayer player)
                || Minecraft.getInstance().getSkinManager().getOrLoad(player.getGameProfile()).isDone());
    }

    void clear() {
        all.clear();
    }
}
