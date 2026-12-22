package dev.rylex.gmstructureprinter.client;

import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.print.BlockDataSupport;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.Cell;
import guideme.Guide;
import guideme.GuidePage;
import guideme.Guides;
import guideme.compiler.ParsedGuidePage;
import guideme.document.block.LytDocument;
import guideme.document.block.LytNode;
import guideme.document.block.LytVisitor;
import guideme.internal.screen.GuideScreen;
import guideme.libs.mdast.MdAstVisitor;
import guideme.libs.mdast.mdx.model.MdxJsxElementFields;
import guideme.libs.mdast.model.MdAstHeading;
import guideme.libs.mdast.model.MdAstNode;
import guideme.scene.LytGuidebookScene;
import guideme.scene.level.GuidebookLevel;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

public final class GuideScenes {
    private static final long INDEX_NANOS_PER_TICK = 4_000_000;

    private record PendingPage(Guide guide, ParsedGuidePage page) {}

    private static Deque<PendingPage> pending;
    private static int totalPages;
    private static final List<SceneRef> INDEX = new ArrayList<>();

    private GuideScenes() {}

    public static Blueprint read(LytGuidebookScene scene) {
        GuidebookLevel level = scene.getScene().getLevel();
        List<Cell> cells = new ArrayList<>();
        level.getFilledBlocks().forEach(cursor -> {
            BlockPos pos = cursor.immutable();
            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) {
                cells.add(new Cell(
                        pos, state, BlockDataSupport.Registry.readParts(state.getBlock(), level.getBlockEntity(pos))));
            }
        });
        return Blueprint.of(cells);
    }

    private static List<LytGuidebookScene> scenesIn(LytDocument document) {
        List<LytGuidebookScene> scenes = new ArrayList<>();
        document.visit(
                new LytVisitor() {
                    @Override
                    public Result beforeNode(LytNode node) {
                        if (node instanceof LytGuidebookScene scene
                                && scene.getScene() != null
                                && scene.getScene().getLevel().hasFilledBlocks()) {
                            scenes.add(scene);
                        }
                        return Result.CONTINUE;
                    }
                },
                true);
        return scenes;
    }

    public static Optional<SceneRef> locate(LytGuidebookScene scene) {
        if (!(Minecraft.getInstance().screen instanceof GuideScreen screen)
                || !(screen.getGuide() instanceof Guide guide)
                || scene.getDocument() == null) {
            return Optional.empty();
        }
        int index = scenesIn(scene.getDocument()).indexOf(scene);
        ParsedGuidePage page = guide.getParsedPage(screen.getCurrentPageId());
        return index < 0 || page == null
                ? Optional.empty()
                : Optional.of(new SceneRef(guide.getId(), page.getId(), index, titleOf(page, index)));
    }

    public static Optional<Blueprint> load(SceneRef ref) {
        Guide guide = Guides.getById(ref.guide());
        if (guide == null || !guide.pageExists(ref.page())) {
            return Optional.empty();
        }
        List<LytGuidebookScene> scenes = compile(guide, ref.page());
        return ref.index() < scenes.size() ? Optional.of(read(scenes.get(ref.index()))) : Optional.empty();
    }

    private static List<LytGuidebookScene> compile(Guide guide, ResourceLocation id) {
        try {
            GuidePage page = guide.getPage(id);
            return page == null ? List.of() : scenesIn(page.document());
        } catch (RuntimeException e) {
            GuideMeStructurePrinter.LOGGER.warn("Could not read guide page {}", id, e);
            return List.of();
        }
    }

    private static String titleOf(ParsedGuidePage page, int index) {
        String title = null;
        if (page.getFrontmatter() != null && page.getFrontmatter().navigationEntry() != null) {
            title = page.getFrontmatter().navigationEntry().title();
        }
        if (title == null || title.isBlank()) {
            for (Object child : page.getAstRoot().children()) {
                if (child instanceof MdAstHeading heading) {
                    title = heading.toText();
                    break;
                }
            }
        }
        if (title == null || title.isBlank()) {
            title = page.getId().getPath();
        }
        return index == 0 ? title : title + " #" + (index + 1);
    }

    private static boolean mentionsScene(ParsedGuidePage page) {
        boolean[] found = new boolean[1];
        page.getAstRoot().visit(new MdAstVisitor() {
            @Override
            public Result beforeNode(MdAstNode node) {
                if (node instanceof MdxJsxElementFields element
                        && element.name() != null
                        && element.name().contains("Scene")) {
                    found[0] = true;
                    return Result.STOP;
                }
                return Result.CONTINUE;
            }
        });
        return found[0];
    }

    public static void forgetIndex() {
        pending = null;
        totalPages = 0;
        INDEX.clear();
    }

    /** Compiling every page of every guide takes seconds in a big pack, so each tick only gets a slice of it. */
    public static void indexSome() {
        if (pending == null) {
            pending = new ArrayDeque<>();
            for (Guide guide : Guides.getAll()) {
                for (ParsedGuidePage page : guide.getPages()) {
                    if (mentionsScene(page)) {
                        pending.add(new PendingPage(guide, page));
                    }
                }
            }
            totalPages = pending.size();
        }
        long end = Util.getNanos() + INDEX_NANOS_PER_TICK;
        while (!pending.isEmpty() && Util.getNanos() < end) {
            PendingPage next = pending.poll();
            int count = compile(next.guide(), next.page().getId()).size();
            for (int i = 0; i < count; i++) {
                INDEX.add(new SceneRef(next.guide().getId(), next.page().getId(), i, titleOf(next.page(), i)));
            }
        }
    }

    public static List<SceneRef> index() {
        return INDEX;
    }

    public static int totalPages() {
        return totalPages;
    }

    public static int readPages() {
        return pending == null ? 0 : totalPages - pending.size();
    }
}
