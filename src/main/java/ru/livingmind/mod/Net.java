package ru.livingmind.mod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

final class Net {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(LivingMindMod.ID, "main"), () -> "1", "1"::equals, "1"::equals);

    record MindPacket(List<String> lines) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(lines.size());
            for (String s : lines) buf.writeUtf(s);
        }

        static MindPacket decode(FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < n; i++) lines.add(buf.readUtf());
            return new MindPacket(lines);
        }

        void handle(Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ru.livingmind.mod.client.MindScreen.open(lines)));
            context.get().setPacketHandled(true);
        }
    }

    record GuiDataPacket(String name, float health, float maxHealth, int hunger, int armor,
                         String goal, String reason, String personality, String relationship,
                         List<String> inventory, List<String> memory) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(name);
            buf.writeFloat(health);
            buf.writeFloat(maxHealth);
            buf.writeVarInt(hunger);
            buf.writeVarInt(armor);
            buf.writeUtf(goal);
            buf.writeUtf(reason);
            buf.writeUtf(personality);
            buf.writeUtf(relationship);
            buf.writeCollection(inventory, FriendlyByteBuf::writeUtf);
            buf.writeCollection(memory, FriendlyByteBuf::writeUtf);
        }

        static GuiDataPacket decode(FriendlyByteBuf buf) {
            return new GuiDataPacket(
                buf.readUtf(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(),
                buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readUtf(),
                buf.readList(FriendlyByteBuf::readUtf), buf.readList(FriendlyByteBuf::readUtf)
            );
        }

        void handle(Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> {
                }));
            context.get().setPacketHandled(true);
        }
    }

    static void register() {
        CHANNEL.registerMessage(0, MindPacket.class, MindPacket::encode, MindPacket::decode, MindPacket::handle);
        CHANNEL.registerMessage(1, GuiDataPacket.class, GuiDataPacket::encode, GuiDataPacket::decode, GuiDataPacket::handle);
    }

    static void send(ServerPlayer player, List<String> lines) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new MindPacket(new ArrayList<>(lines)));
    }

    static void sendGui(ServerPlayer player, CompanionEntity e) {
        Mind mind = e.mind();
        Sense.look(e);
        int armor = 0;
        for (EquipmentSlot s : EquipmentSlot.values())
            if (s.getType() == EquipmentSlot.Type.ARMOR && !e.getItemBySlot(s).isEmpty()) armor++;
        List<String> inv = new ArrayList<>();
        ru.livingmind.brain.Percept p = Sense.look(e);
        p.inv.forEach((k, v) -> inv.add(k + " ×" + v));
        List<String> mem = new ArrayList<>();
        for (Mind.Episode ep : mind.memory.recent(15, 1)) mem.add("День " + ep.day() + ": " + ep.text());
        GuiDataPacket packet = new GuiDataPacket(
            e.mindName,
            e.getHealth(), e.getMaxHealth(),
            e.hunger,
            armor,
            mind.current.title,
            mind.reason,
            mind.personality.describe(),
            mind.relationship.describe(),
            inv,
            mem
        );
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
