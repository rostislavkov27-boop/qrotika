package ru.livingmind.mod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Отправка содержимого меню Living Mind на клиент. */
final class Net {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(LivingMindMod.ID, "main"), () -> "2", "2"::equals, "2"::equals);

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

    record PanelPacket(int containerId, List<String> info, List<String> memory) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(containerId);
            new MindPacket(info).encode(buf);
            new MindPacket(memory).encode(buf);
        }

        static PanelPacket decode(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            return new PanelPacket(id, MindPacket.decode(buf).lines(), MindPacket.decode(buf).lines());
        }

        void handle(Supplier<NetworkEvent.Context> context) {
            context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ru.livingmind.mod.client.CompanionScreen.receive(containerId, info, memory)));
            context.get().setPacketHandled(true);
        }
    }

    static void sendPanel(ServerPlayer player, int containerId, ru.livingmind.brain.Mind.Panel panel) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new PanelPacket(containerId, panel.info(), panel.memory()));
    }

    static void register() {
        CHANNEL.registerMessage(1, PanelPacket.class, PanelPacket::encode, PanelPacket::decode, PanelPacket::handle);
        CHANNEL.registerMessage(0, MindPacket.class, MindPacket::encode, MindPacket::decode, MindPacket::handle);
    }

    static void send(ServerPlayer player, List<String> lines) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new MindPacket(new ArrayList<>(lines)));
    }
}
