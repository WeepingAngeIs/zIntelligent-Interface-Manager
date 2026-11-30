package dev.anya.iim.network;

import dev.anya.iim.recipe.DisplayIngredient;
import dev.anya.iim.recipe.DisplayRecipe;
import dev.anya.iim.server.SafeRecipeFill;
import dev.anya.iim.server.ServerCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Optional protocol: no dependency on client classes is loaded on a dedicated server. */
public final class IimNetwork {
    public static final int MAX_PAGE_RECIPES = 32;
    public static final int MAX_PAGE_BYTES = 192 * 1024;
    public static final int MAX_PAGES = 4096;
    private static Consumer<CatalogPage> catalogReceiver = ignored -> {};
    private static Consumer<FillResult> fillReceiver = ignored -> {};
    private IimNetwork() {}

    public static void setClientReceiver(Consumer<CatalogPage> catalogs, Consumer<FillResult> fills) {
        catalogReceiver = catalogs;
        fillReceiver = fills;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(CatalogRequest.TYPE, CatalogRequest.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) ServerCatalog.request(player, payload);
        });
        registrar.playToClient(CatalogPage.TYPE, CatalogPage.STREAM_CODEC, (payload, context) -> catalogReceiver.accept(payload));
        registrar.playToServer(FillRequest.TYPE, FillRequest.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) context.reply(SafeRecipeFill.fill(player, payload));
        });
        registrar.playToClient(FillResult.TYPE, FillResult.STREAM_CODEC, (payload, context) -> fillReceiver.accept(payload));
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("iim", path); }

    public record CatalogRequest(int page, long generation) implements CustomPacketPayload {
        public static final Type<CatalogRequest> TYPE = new Type<>(id("catalog_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CatalogRequest> STREAM_CODEC = new StreamCodec<>() {
            public CatalogRequest decode(RegistryFriendlyByteBuf buf) { return new CatalogRequest(bounded(buf.readVarInt(), 0, MAX_PAGES), buf.readLong()); }
            public void encode(RegistryFriendlyByteBuf buf, CatalogRequest value) { buf.writeVarInt(value.page); buf.writeLong(value.generation); }
        };
        public Type<CatalogRequest> type() { return TYPE; }
    }

    /** totalPages=0 and empty hash invalidate the prior catalog while a new snapshot is built. */
    public record CatalogPage(long generation, String contentHash, int page, int totalPages,
                              List<DisplayRecipe> recipes, String note) implements CustomPacketPayload {
        public static final Type<CatalogPage> TYPE = new Type<>(id("catalog_page"));
        public CatalogPage { recipes = List.copyOf(recipes); }
        public static final StreamCodec<RegistryFriendlyByteBuf, CatalogPage> STREAM_CODEC = new StreamCodec<>() {
            public CatalogPage decode(RegistryFriendlyByteBuf buf) {
                long generation = buf.readLong();
                String hash = buf.readUtf(64);
                int page = bounded(buf.readVarInt(), 0, MAX_PAGES);
                int total = bounded(buf.readVarInt(), 0, MAX_PAGES);
                int count = bounded(buf.readVarInt(), 0, MAX_PAGE_RECIPES);
                List<DisplayRecipe> recipes = new ArrayList<>(count);
                for (int i = 0; i < count; i++) recipes.add(readRecipe(buf));
                return new CatalogPage(generation, hash, page, total, recipes, buf.readUtf(1024));
            }
            public void encode(RegistryFriendlyByteBuf buf, CatalogPage value) {
                buf.writeLong(value.generation); buf.writeUtf(value.contentHash, 64);
                buf.writeVarInt(value.page); buf.writeVarInt(value.totalPages); buf.writeVarInt(value.recipes.size());
                for (DisplayRecipe recipe : value.recipes) writeRecipe(buf, recipe);
                buf.writeUtf(value.note, 1024);
            }
        };
        public Type<CatalogPage> type() { return TYPE; }
    }

    public record FillRequest(int containerId, ResourceLocation recipeId, long generation) implements CustomPacketPayload {
        public static final Type<FillRequest> TYPE = new Type<>(id("fill_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FillRequest> STREAM_CODEC = new StreamCodec<>() {
            public FillRequest decode(RegistryFriendlyByteBuf buf) {
                return new FillRequest(bounded(buf.readVarInt(), 0, 255), ResourceLocation.parse(buf.readUtf(256)), buf.readLong());
            }
            public void encode(RegistryFriendlyByteBuf buf, FillRequest value) {
                buf.writeVarInt(value.containerId); buf.writeUtf(value.recipeId.toString(), 256); buf.writeLong(value.generation);
            }
        };
        public Type<FillRequest> type() { return TYPE; }
    }

    public record FillResult(boolean success, String message, List<String> missing) implements CustomPacketPayload {
        public static final Type<FillResult> TYPE = new Type<>(id("fill_result"));
        public FillResult { missing = List.copyOf(missing); }
        public static final StreamCodec<RegistryFriendlyByteBuf, FillResult> STREAM_CODEC = new StreamCodec<>() {
            public FillResult decode(RegistryFriendlyByteBuf buf) {
                boolean success = buf.readBoolean(); String message = buf.readUtf(1024);
                int count = bounded(buf.readVarInt(), 0, 9); List<String> missing = new ArrayList<>(count);
                for (int i = 0; i < count; i++) missing.add(buf.readUtf(512));
                return new FillResult(success, message, missing);
            }
            public void encode(RegistryFriendlyByteBuf buf, FillResult value) {
                buf.writeBoolean(value.success); buf.writeUtf(value.message, 1024); buf.writeVarInt(value.missing.size());
                value.missing.forEach(s -> buf.writeUtf(s, 512));
            }
        };
        public Type<FillResult> type() { return TYPE; }
    }

    public static void writeRecipe(RegistryFriendlyByteBuf buf, DisplayRecipe recipe) {
        buf.writeUtf(recipe.id().toString(), 256); buf.writeUtf(recipe.category(), 256);
        buf.writeVarInt(recipe.inputs().size());
        for (DisplayIngredient input : recipe.inputs()) {
            buf.writeVarInt(input.alternatives().size());
            for (ItemStack stack : input.alternatives()) ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
            buf.writeUtf(input.note(), 512);
        }
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, recipe.output());
        buf.writeVarInt(recipe.width()); buf.writeVarInt(recipe.height());
        buf.writeBoolean(recipe.transferable()); buf.writeUtf(recipe.note(), 1024);
    }

    private static DisplayRecipe readRecipe(RegistryFriendlyByteBuf buf) {
        ResourceLocation id = ResourceLocation.parse(buf.readUtf(256)); String category = buf.readUtf(256);
        int count = bounded(buf.readVarInt(), 0, DisplayRecipe.MAX_INPUTS);
        List<DisplayIngredient> inputs = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int alternatives = bounded(buf.readVarInt(), 0, DisplayIngredient.MAX_ALTERNATIVES);
            List<ItemStack> stacks = new ArrayList<>(alternatives);
            for (int a = 0; a < alternatives; a++) stacks.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
            inputs.add(new DisplayIngredient(stacks, buf.readUtf(512)));
        }
        ItemStack output = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        int width = bounded(buf.readVarInt(), 0, 8), height = bounded(buf.readVarInt(), 0, 8);
        return new DisplayRecipe(id, category, inputs, output, width, height, buf.readBoolean(), buf.readUtf(1024));
    }

    private static int bounded(int n, int min, int max) {
        if (n < min || n > max) throw new IllegalArgumentException("IIM payload value outside bounds");
        return n;
    }
}
