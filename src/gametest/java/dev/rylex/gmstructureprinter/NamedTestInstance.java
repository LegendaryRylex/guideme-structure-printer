package dev.rylex.gmstructureprinter;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

final class NamedTestInstance extends GameTestInstance {

    public static final MapCodec<NamedTestInstance> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Identifier.CODEC.fieldOf("name").forGetter(NamedTestInstance::name),
                    TestData.CODEC.forGetter(NamedTestInstance::data))
            .apply(instance, NamedTestInstance::new));

    private final Identifier name;

    public NamedTestInstance(Identifier name, TestData<Holder<TestEnvironmentDefinition<?>>> info) {
        super(info);
        this.name = name;
    }

    @Override
    public void run(GameTestHelper helper) {
        StructurePrinterGameTests.body(name).accept(helper);
    }

    @Override
    public MapCodec<NamedTestInstance> codec() {
        return CODEC;
    }

    @Override
    protected MutableComponent typeDescription() {
        return Component.literal(GuideMeStructurePrinter.MOD_ID);
    }

    private Identifier name() {
        return name;
    }

    private TestData<Holder<TestEnvironmentDefinition<?>>> data() {
        return info();
    }
}
