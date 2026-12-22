package dev.rylex.gmstructureprinter.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.rylex.gmstructureprinter.config.PrinterConfig;
import dev.rylex.gmstructureprinter.print.ItemSource;
import dev.rylex.gmstructureprinter.print.ItemTally;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import dev.rylex.gmstructureprinter.print.SiteScan;
import dev.rylex.gmstructureprinter.print.ToolSource;
import dev.rylex.gmstructureprinter.registry.PrinterRegistry;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import org.jspecify.annotations.Nullable;

public final class PrinterBlockEntity extends BlockEntity implements MenuProvider {
    private static final int SYNC_TICKS = 10;
    private static final int SHOWN_MISSING = 9;

    public record View(JobStatus status, int done, int total, int denied, String owner, List<ItemTally.Line> missing) {
        public static final View IDLE = new View(JobStatus.IDLE, 0, 0, 0, "", List.of());

        static final Codec<View> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        JobStatus.CODEC.fieldOf("status").forGetter(View::status),
                        Codec.INT.fieldOf("done").forGetter(View::done),
                        Codec.INT.fieldOf("total").forGetter(View::total),
                        Codec.INT.fieldOf("denied").forGetter(View::denied),
                        Codec.STRING.fieldOf("owner").forGetter(View::owner),
                        ItemTally.Line.CODEC.listOf().fieldOf("missing").forGetter(View::missing))
                .apply(instance, View::new));
    }

    public final class ToolSlot extends ItemStacksResourceHandler {
        private ToolSlot() {
            super(1);
        }

        /** The stack itself rather than a copy, because printing wears the tool down. */
        ItemStack held() {
            return stacks.getFirst();
        }

        @Override
        protected void onContentsChanged(int index, ItemStack previous) {
            setChanged();
        }
    }

    private final ToolSlot tool = new ToolSlot();
    private final List<ItemStack> leftovers = new ArrayList<>();
    private final Set<UUID> visitors = new HashSet<>();

    private @Nullable PrintJob job;

    private @Nullable CompoundTag unloadedJob;

    private boolean paused;
    private View view = View.IDLE;
    private int ticks;

    public PrinterBlockEntity(BlockPos pos, BlockState state) {
        super(PrinterRegistry.PRINTER_BLOCK_ENTITY.get(), pos, state);
    }

    /** Claim mods guard the right-click, so only players who got the menu open may start a job from afar. */
    public void welcome(Player player) {
        visitors.add(player.getUUID());
    }

    public boolean knows(Player player) {
        return visitors.contains(player.getUUID());
    }

    public boolean hasJob() {
        return job != null || unloadedJob != null;
    }

    public ToolSlot toolSlot() {
        return tool;
    }

    public ToolSource tools() {
        return ToolSource.of(() -> List.of(tool.held()));
    }

    public View view() {
        return view;
    }

    public List<ItemStack> leftovers() {
        return leftovers;
    }

    public void start(ServerPlayer player, PrintRequest request, SiteScan scan) {
        job = new PrintJob(player, request, scan);
        paused = false;
        setChanged();
        sync(JobStatus.PRINTING);
    }

    public void setPaused(boolean value) {
        paused = value;
        setChanged();
    }

    public void cancel() {
        if (job != null && level instanceof ServerLevel server) {
            job.settleNow(server);
            JobStatus status = JobStatus.CANCELLED;
            sync(status);
            job = null;
            paused = false;
            showPrinting(false);
            setChanged();
        }
    }

    void serverTick() {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (unloadedJob != null) {
            job = PrintJob.load(unloadedJob, server.registryAccess());
            unloadedJob = null;
        }
        if (job == null) {
            showPrinting(false);
        }
        if (job == null && leftovers.isEmpty()) {
            return;
        }
        List<ResourceHandler<ItemResource>> storage = storage(server);
        if (!leftovers.isEmpty()) {
            storeLeftovers(storage);
        }
        if (job == null) {
            return;
        }
        JobStatus status = tickJob(server, storage);
        showPrinting(status == JobStatus.PRINTING || status == JobStatus.FINISHING);
        setChanged();
        if (status == JobStatus.DONE) {
            sync(status);
            job = null;
        } else if (ticks++ % SYNC_TICKS == 0 || status != view.status()) {
            sync(status);
        }
    }

    private void showPrinting(boolean printing) {
        BlockState state = getBlockState();
        if (state.getValue(PrinterBlock.PRINTING) != printing) {
            level.setBlock(worldPosition, state.setValue(PrinterBlock.PRINTING, printing), Block.UPDATE_CLIENTS);
        }
    }

    private JobStatus tickJob(ServerLevel server, List<ResourceHandler<ItemResource>> storage) {
        if (!PrinterConfig.BLOCK_ENABLED.get()) {
            return JobStatus.DISABLED;
        }
        if (paused) {
            return JobStatus.PAUSED;
        }
        ServerPlayer owner = server.getServer().getPlayerList().getPlayer(job.owner);
        if (owner == null) {
            return JobStatus.OWNER_OFFLINE;
        }
        if (!leftovers.isEmpty()) {
            return JobStatus.STORAGE_FULL;
        }
        return job.tick(
                server,
                owner,
                worldPosition,
                new ItemSource.Storage(storage, stack -> store(storage, stack)),
                tools(),
                stack -> store(storage, stack));
    }

    private void store(List<ResourceHandler<ItemResource>> storage, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemResource item = ItemResource.of(stack);
        int left = stack.getCount();
        for (ResourceHandler<ItemResource> handler : storage) {
            left -= ResourceHandlerUtil.insertStacking(handler, item, left, null);
        }
        if (left > 0) {
            leftovers.add(stack.copyWithCount(left));
        }
    }

    private void storeLeftovers(List<ResourceHandler<ItemResource>> storage) {
        List<ItemStack> waiting = List.copyOf(leftovers);
        leftovers.clear();
        waiting.forEach(stack -> store(storage, stack));
        setChanged();
    }

    private List<ResourceHandler<ItemResource>> storage(ServerLevel server) {
        List<ResourceHandler<ItemResource>> handlers = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (Direction side : Direction.values()) {
            BlockPos at = worldPosition.relative(side);
            if (!server.isLoaded(at) || server.getBlockEntity(at) instanceof PrinterBlockEntity) {
                continue;
            }
            BlockState state = server.getBlockState(at);
            boolean doubleChest =
                    state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
            if (doubleChest && seen.contains(at.relative(ChestBlock.getConnectedDirection(state)))) {
                continue;
            }
            seen.add(at);
            ResourceHandler<ItemResource> handler =
                    server.getCapability(Capabilities.Item.BLOCK, at, side.getOpposite());
            if (handler != null) {
                handlers.add(handler);
            }
        }
        return handlers;
    }

    private void sync(JobStatus status) {
        if (job == null || !(level instanceof ServerLevel server)) {
            return;
        }
        List<ItemTally.Line> missing = List.of();
        if (status == JobStatus.MISSING_ITEMS) {
            ItemTally available = new ItemSource.Storage(storage(server), stack -> {}).contents();
            missing =
                    job.missing(available).lines().stream().limit(SHOWN_MISSING).toList();
        }
        View next = new View(status, job.done(), job.total(), job.denied(), job.ownerName, missing);
        if (!sameView(next, view)) {
            view = next;
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static boolean sameView(View a, View b) {
        if (a.status != b.status
                || a.done != b.done
                || a.total != b.total
                || a.denied != b.denied
                || !a.owner.equals(b.owner)
                || a.missing.size() != b.missing.size()) {
            return false;
        }
        for (int i = 0; i < a.missing.size(); i++) {
            if (a.missing.get(i).count() != b.missing.get(i).count()
                    || !ItemStack.isSameItemSameComponents(
                            a.missing.get(i).item(), b.missing.get(i).item())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        spill(pos, tool.held());
        tool.set(0, ItemResource.EMPTY, 0);
        leftovers.forEach(stack -> spill(pos, stack));
        leftovers.clear();
    }

    private void spill(BlockPos pos, ItemStack stack) {
        Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack.copy());
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        tool.serialize(output.child("tool"));
        output.store("leftovers", ItemStack.CODEC.listOf(), leftovers);
        output.putBoolean("paused", paused);
        output.storeNullable("job", CompoundTag.CODEC, job != null ? job.save() : unloadedJob);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        Optional<View> shown = input.read("view", View.CODEC);
        if (shown.isPresent()) {
            view = shown.get();
            return;
        }
        tool.deserialize(input.childOrEmpty("tool"));
        leftovers.clear();
        input.read("leftovers", ItemStack.CODEC.listOf()).ifPresent(leftovers::addAll);
        paused = input.getBooleanOr("paused", false);
        job = null;
        unloadedJob = input.read("job", CompoundTag.CODEC).orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.store("view", View.CODEC, registries.createSerializationContext(NbtOps.INSTANCE), view);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new PrinterMenu(id, inventory, worldPosition, tool);
    }
}
