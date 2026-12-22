package dev.rylex.gmstructureprinter.client;

import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.PrintPlan;
import dev.rylex.gmstructureprinter.print.PrintRequest;
import dev.rylex.gmstructureprinter.print.PrintService;
import dev.rylex.gmstructureprinter.print.PrintSettings;
import dev.rylex.gmstructureprinter.print.SiteScan;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class Ghost implements AutoCloseable {
    private static final double AIM_RANGE = 48;
    private static final double AIR_DISTANCE = 8;
    private static final int RESCAN_TICKS = 10;

    private final Blueprint blueprint;

    @Nullable
    private final BlockPos printer;

    private PrintPlan plan;
    private StructureMesh mesh;
    private BlockPos origin = BlockPos.ZERO;
    private boolean locked;
    private List<BlockPos> obstacles = List.of();
    private int ticks;

    public Ghost(Blueprint blueprint, @Nullable BlockPos printer) {
        this.blueprint = blueprint;
        this.printer = printer;
        rebuild();
    }

    private void rebuild() {
        PrintSettings settings = ClientSettings.settings();
        plan = PrintPlan.of(blueprint, settings.rotation(), settings.mirror());
        if (mesh != null) {
            mesh.close();
        }
        mesh = new StructureMesh(plan);
        ticks = 0;
    }

    public boolean isForBlock() {
        return printer != null;
    }

    public boolean isLocked() {
        return locked;
    }

    public void lock() {
        locked = true;
        ticks = 0;
    }

    public BlockPos origin() {
        return origin;
    }

    public PrintPlan plan() {
        return plan;
    }

    public StructureMesh mesh() {
        return mesh;
    }

    public List<BlockPos> obstacles() {
        return obstacles;
    }

    public PrintRequest request() {
        return PrintService.request(Optional.ofNullable(printer), blueprint, origin, ClientSettings.settings());
    }

    public void rotate() {
        PrintSettings settings = ClientSettings.settings();
        ClientSettings.setSettings(
                settings.withTurn(settings.rotation().getRotated(Rotation.CLOCKWISE_90), settings.mirror()));
        turned();
    }

    public void mirror() {
        PrintSettings settings = ClientSettings.settings();
        ClientSettings.setSettings(settings.withTurn(
                settings.rotation(), settings.mirror() == Mirror.NONE ? Mirror.FRONT_BACK : Mirror.NONE));
        turned();
    }

    private void turned() {
        Vec3i before = plan.size();
        rebuild();
        Vec3i after = plan.size();
        origin = origin.offset((before.getX() - after.getX()) / 2, 0, (before.getZ() - after.getZ()) / 2);
    }

    public void nudge(Direction direction) {
        lock();
        origin = origin.relative(direction);
    }

    public void tick(LocalPlayer player) {
        if (!locked) {
            follow(player);
        }
        if (ticks++ % RESCAN_TICKS == 0) {
            Level level = player.level();
            SiteScan scan = SiteScan.of(level, plan, origin, ClientSettings.settings(), printer, null);
            Set<BlockPos> found = new LinkedHashSet<>(scan.protectedBlocks());
            found.addAll(scan.inTheWay());
            found.addAll(scan.blockEntities());
            obstacles = List.copyOf(found);
        }
    }

    private void follow(LocalPlayer player) {
        HitResult hit = player.pick(AIM_RANGE, 1, false);
        Vec3i size = plan.size();
        BlockPos next;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos target = blockHit.getBlockPos();
            Direction face = blockHit.getDirection();
            boolean replaces = SiteScan.isReplaceable(player.level().getBlockState(target));
            BlockPos base = replaces ? target : target.relative(face);
            int x = base.getX() - size.getX() / 2;
            int z = base.getZ() - size.getZ() / 2;
            int y = face == Direction.DOWN ? base.getY() - size.getY() + 1 : base.getY();
            if (!replaces && face.getAxis() == Direction.Axis.X) {
                x = face == Direction.EAST ? base.getX() : base.getX() - size.getX() + 1;
            }
            if (!replaces && face.getAxis() == Direction.Axis.Z) {
                z = face == Direction.SOUTH ? base.getZ() : base.getZ() - size.getZ() + 1;
            }
            next = new BlockPos(x, y, z);
        } else {
            double distance = AIR_DISTANCE + Math.max(size.getX(), size.getZ()) / 2.0;
            Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(distance));
            next = BlockPos.containing(at.x - size.getX() / 2.0, at.y - size.getY() / 2.0, at.z - size.getZ() / 2.0);
        }
        if (!next.equals(origin)) {
            origin = next;
            ticks = 1;
            obstacles = List.of();
        }
    }

    public boolean isShown() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && (isForBlock() || PrinterClient.isHoldingPrinter(player));
    }

    @Override
    public void close() {
        mesh.close();
    }
}
