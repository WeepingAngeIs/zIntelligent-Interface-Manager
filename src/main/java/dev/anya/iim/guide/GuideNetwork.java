package dev.anya.iim.guide;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Optional, bounded protocol; the dedicated server never loads a client screen class. */
public final class GuideNetwork {
    public static final int PAGE_SIZE = 12;
    public static final int MAX_ITEM_SOURCES = 4096;
    public static final int MAX_PAGES = (MAX_ITEM_SOURCES + PAGE_SIZE - 1) / PAGE_SIZE;
    private static Consumer<GuidePage> receiver = ignored -> {};
    private GuideNetwork() {}

    public static void setClientReceiver(Consumer<GuidePage> newReceiver) { receiver = newReceiver; }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(GuideRequest.TYPE, GuideRequest.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) ItemGuideService.request(player, payload);
        });
        registrar.playToClient(GuidePage.TYPE, GuidePage.STREAM_CODEC, (payload, context) -> receiver.accept(payload));
    }

    public record GuideRequest(ResourceLocation itemId, int page, long generation) implements CustomPacketPayload {
        public static final Type<GuideRequest> TYPE = new Type<>(id("guide_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuideRequest> STREAM_CODEC = new StreamCodec<>() {
            public GuideRequest decode(RegistryFriendlyByteBuf buf) {
                return new GuideRequest(ResourceLocation.parse(buf.readUtf(256)), bounded(buf.readVarInt(), MAX_PAGES), buf.readLong());
            }
            public void encode(RegistryFriendlyByteBuf buf, GuideRequest value) {
                buf.writeUtf(value.itemId.toString(), 256); buf.writeVarInt(value.page); buf.writeLong(value.generation);
            }
        };
        public Type<GuideRequest> type() { return TYPE; }
    }

    public record GuidePage(ResourceLocation itemId, long generation, int page, int totalPages,
                            List<GuideSource> sources, String status, String notice) implements CustomPacketPayload {
        public static final Type<GuidePage> TYPE = new Type<>(id("guide_page"));
        public GuidePage { sources = List.copyOf(sources); }
        public static final StreamCodec<RegistryFriendlyByteBuf, GuidePage> STREAM_CODEC = new StreamCodec<>() {
            public GuidePage decode(RegistryFriendlyByteBuf buf) {
                ResourceLocation item = ResourceLocation.parse(buf.readUtf(256));
                long generation = buf.readLong();
                int page = bounded(buf.readVarInt(), MAX_PAGES), total = bounded(buf.readVarInt(), MAX_PAGES);
                int size = bounded(buf.readVarInt(), PAGE_SIZE);
                List<GuideSource> sources = new ArrayList<>(size);
                for (int i = 0; i < size; i++) sources.add(new GuideSource(buf.readUtf(32), buf.readUtf(256),
                    buf.readUtf(256), buf.readUtf(512), buf.readUtf(96)));
                return new GuidePage(item, generation, page, total, sources, buf.readUtf(32), buf.readUtf(1024));
            }
            public void encode(RegistryFriendlyByteBuf buf, GuidePage value) {
                buf.writeUtf(value.itemId.toString(), 256); buf.writeLong(value.generation);
                buf.writeVarInt(value.page); buf.writeVarInt(value.totalPages); buf.writeVarInt(value.sources.size());
                for (GuideSource source : value.sources) {
                    buf.writeUtf(source.kind(), 32); buf.writeUtf(source.sourceId(), 256); buf.writeUtf(source.title(), 256);
                    buf.writeUtf(source.detail(), 512); buf.writeUtf(source.certainty(), 96);
                }
                buf.writeUtf(value.status, 32); buf.writeUtf(value.notice, 1024);
            }
        };
        public Type<GuidePage> type() { return TYPE; }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("iim", path); }
    private static int bounded(int value, int maximum) {
        if (value < 0 || value > maximum) throw new IllegalArgumentException("IIM guide payload value outside bounds");
        return value;
    }
}
