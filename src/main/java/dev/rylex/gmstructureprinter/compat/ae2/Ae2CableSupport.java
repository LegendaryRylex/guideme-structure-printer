package dev.rylex.gmstructureprinter.compat.ae2;

import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.orientation.IOrientationStrategy;
import appeng.api.parts.IFacadePart;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.IPartItem;
import appeng.api.util.AEColor;
import appeng.block.crafting.PatternProviderBlock;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.items.parts.FacadeItem;
import dev.rylex.gmstructureprinter.print.BlockDataSupport;
import dev.rylex.gmstructureprinter.print.PartEntry;
import dev.rylex.gmstructureprinter.print.StateRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.jspecify.annotations.Nullable;

/** Slots 0 to 5 are the parts by side, 6 is the cable, and 7 to 12 are the facades by side. */
public final class Ae2CableSupport implements BlockDataSupport {
    private static final int CABLE = 6;
    private static final int FACADES = 7;
    private static final int SLOTS = 13;

    public static void register() {
        BlockDataSupport.Registry.register(new Ae2CableSupport());
        StateRules.keep(IOrientationStrategy.SPIN);
        StateRules.keep(PatternProviderBlock.PUSH_DIRECTION);
    }

    @Override
    public boolean handles(Block block) {
        return block == AEBlocks.CABLE_BUS.block();
    }

    @Override
    public List<PartEntry> read(BlockEntity blockEntity) {
        if (!(blockEntity instanceof IPartHost host)) {
            return List.of();
        }
        List<PartEntry> parts = new ArrayList<>();
        for (Direction side : Direction.values()) {
            add(parts, side.ordinal(), host.getPart(side));
        }
        add(parts, CABLE, host.getPart(null));
        for (Direction side : Direction.values()) {
            IFacadePart facade = host.getFacadeContainer().getFacade(side);
            if (facade != null && !facade.getTextureItem().isEmpty()) {
                parts.add(new PartEntry(
                        FACADES + side.ordinal(), facade.getTextureItem().getItem()));
            }
        }
        return List.copyOf(parts);
    }

    private static void add(List<PartEntry> parts, int slot, @Nullable IPart part) {
        if (part != null) {
            parts.add(new PartEntry(slot, part.getPartItem().asItem()));
        }
    }

    @Override
    public Optional<List<ItemStack>> price(List<PartEntry> parts) {
        List<ItemStack> price = new ArrayList<>();
        Set<Integer> slots = new HashSet<>();
        for (PartEntry part : parts) {
            if (part.slot() < 0 || part.slot() >= SLOTS || !slots.add(part.slot())) {
                return Optional.empty();
            }
            ItemStack cost = part.slot() >= FACADES
                    ? facade(part.item())
                    : part.item() instanceof IPartItem<?> ? new ItemStack(part.item()) : ItemStack.EMPTY;
            if (cost.isEmpty()) {
                return Optional.empty();
            }
            price.add(cost);
        }
        return Optional.of(price);
    }

    private static ItemStack facade(Item texture) {
        return AEItems.FACADE.asItem().createFacadeForItem(new ItemStack(texture), false);
    }

    @Override
    public List<PartEntry> transform(List<PartEntry> parts, Mirror mirror, Rotation rotation) {
        List<PartEntry> turned = new ArrayList<>(parts.size());
        for (PartEntry part : parts) {
            if (part.slot() == CABLE) {
                turned.add(part);
                continue;
            }
            int base = part.slot() >= FACADES ? FACADES : 0;
            Direction side = rotation.rotate(mirror.mirror(Direction.values()[part.slot() - base]));
            turned.add(new PartEntry(base + side.ordinal(), part.item()));
        }
        turned.sort(Comparator.comparingInt(PartEntry::slot));
        return List.copyOf(turned);
    }

    @Override
    public boolean apply(BlockEntity blockEntity, List<PartEntry> parts, @Nullable Player owner) {
        if (!(blockEntity instanceof IPartHost host)) {
            return false;
        }
        for (PartEntry part : parts) {
            if (part.slot() == CABLE && !addPart(host, part, null, owner)) {
                return false;
            }
        }
        for (PartEntry part : parts) {
            if (part.slot() < CABLE && !addPart(host, part, Direction.values()[part.slot()], owner)) {
                return false;
            }
        }
        for (PartEntry part : parts) {
            if (part.slot() >= FACADES) {
                var facade = AEItems.FACADE
                        .asItem()
                        .createPartFromItemStack(facade(part.item()), Direction.values()[part.slot() - FACADES]);
                if (facade == null
                        || !FacadeItem.canPlaceFacade(host, facade)
                        || !host.getFacadeContainer().addFacade(facade)) {
                    return false;
                }
            }
        }
        host.markForSave();
        host.markForUpdate();
        return true;
    }

    @Override
    public void joinPreview(BlockEntity blockEntity) {
        if (!(blockEntity instanceof IPartHost host) || host.getPart(null) == null) {
            return;
        }
        TagValueOutput visual = TagValueOutput.createWithoutContext(ProblemReporter.DISCARDING);
        var joined = visual.list("connections", Direction.CODEC);
        for (Direction side : Direction.values()) {
            BlockEntity neighbour = blockEntity
                    .getLevel()
                    .getBlockEntity(blockEntity.getBlockPos().relative(side));
            if (host.getPart(side) == null && joins(host, neighbour, side.getOpposite())) {
                joined.add(side);
            }
        }
        host.getPart(null)
                .readVisualStateFromNBT(TagValueInput.create(
                        ProblemReporter.DISCARDING, blockEntity.getLevel().registryAccess(), visual.buildResult()));
    }

    private static boolean joins(IPartHost host, @Nullable BlockEntity neighbour, Direction towards) {
        if (neighbour instanceof IPartHost other) {
            AEColor mine = host.getColor();
            AEColor theirs = other.getColor();
            return other.getPart(null) != null
                    && other.getPart(towards) == null
                    && (mine == theirs || mine == AEColor.TRANSPARENT || theirs == AEColor.TRANSPARENT);
        }
        return neighbour instanceof IInWorldGridNodeHost;
    }

    private static boolean addPart(IPartHost host, PartEntry part, @Nullable Direction side, @Nullable Player owner) {
        return part.item() instanceof IPartItem<?> item && host.addPart(item, side, owner) != null;
    }
}
