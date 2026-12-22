package dev.rylex.gmstructureprinter.block;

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
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

public final class PrinterBlockEntity extends BlockEntity implements MenuProvider {
    private static final int SYNC_TICKS = 10;
    private static final int SHOWN_MISSING = 9;

    public record View(JobStatus status, int done, int total, int denied, String owner, List<ItemTally.Line> missing) {
        public static final View IDLE = new View(JobStatus.IDLE, 0, 0, 0, "", List.of());
    }

    private final ItemStackHandler tool = new ItemStackHandler(1) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final List<ItemStack> leftovers = new ArrayList<>();
    private final Set<UUID> visitors = new HashSet<>();

    @Nullable
    private PrintJob job;

    @Nullable
    private CompoundTag unloadedJob;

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

    public ItemStackHandler toolSlot() {
        return tool;
    }

    public ToolSource tools() {
        return ToolSource.of(() -> List.of(tool.getStackInSlot(0)));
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
        List<IItemHandler> storage = storage(server);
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

    private JobStatus tickJob(ServerLevel server, List<IItemHandler> storage) {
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

    private void store(List<IItemHandler> storage, ItemStack stack) {
        ItemStack left = stack.copy();
        for (IItemHandler handler : storage) {
            left = ItemHandlerHelper.insertItemStacked(handler, left, false);
        }
        if (!left.isEmpty()) {
            leftovers.add(left);
        }
    }

    private void storeLeftovers(List<IItemHandler> storage) {
        List<ItemStack> waiting = List.copyOf(leftovers);
        leftovers.clear();
        waiting.forEach(stack -> store(storage, stack));
        setChanged();
    }

    private List<IItemHandler> storage(ServerLevel server) {
        List<IItemHandler> handlers = new ArrayList<>();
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
            IItemHandler handler = server.getCapability(Capabilities.ItemHandler.BLOCK, at, side.getOpposite());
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

    void spillContents() {
        Containers.dropItemStack(
                level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), tool.getStackInSlot(0));
        tool.setStackInSlot(0, ItemStack.EMPTY);
        leftovers.forEach(stack -> Containers.dropItemStack(
                level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack));
        leftovers.clear();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("tool", tool.serializeNBT(registries));
        ListTag stacks = new ListTag();
        leftovers.forEach(stack -> stacks.add(stack.save(registries)));
        tag.put("leftovers", stacks);
        tag.putBoolean("paused", paused);
        if (job != null) {
            tag.put("job", job.save());
        } else if (unloadedJob != null) {
            tag.put("job", unloadedJob);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("view")) {
            readView(tag.getCompound("view"), registries);
            return;
        }
        tool.deserializeNBT(registries, tag.getCompound("tool"));
        leftovers.clear();
        for (Tag stack : tag.getList("leftovers", Tag.TAG_COMPOUND)) {
            ItemStack.parse(registries, stack).ifPresent(leftovers::add);
        }
        paused = tag.getBoolean("paused");
        job = null;
        unloadedJob = tag.contains("job") ? tag.getCompound("job") : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag shown = new CompoundTag();
        shown.putInt("status", view.status.ordinal());
        shown.putInt("done", view.done);
        shown.putInt("total", view.total);
        shown.putInt("denied", view.denied);
        shown.putString("owner", view.owner);
        ListTag missing = new ListTag();
        for (ItemTally.Line line : view.missing) {
            CompoundTag entry = new CompoundTag();
            entry.put("item", line.item().save(registries));
            entry.putInt("count", line.count());
            missing.add(entry);
        }
        shown.put("missing", missing);
        CompoundTag tag = new CompoundTag();
        tag.put("view", shown);
        return tag;
    }

    private void readView(CompoundTag tag, HolderLookup.Provider registries) {
        List<ItemTally.Line> missing = new ArrayList<>();
        for (Tag entry : tag.getList("missing", Tag.TAG_COMPOUND)) {
            CompoundTag line = (CompoundTag) entry;
            ItemStack.parse(registries, line.getCompound("item"))
                    .ifPresent(item -> missing.add(new ItemTally.Line(item, line.getInt("count"))));
        }
        view = new View(
                JobStatus.values()[tag.getInt("status")],
                tag.getInt("done"),
                tag.getInt("total"),
                tag.getInt("denied"),
                tag.getString("owner"),
                missing);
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
