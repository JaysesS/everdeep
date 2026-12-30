package dev.jayse.everdeep.siege;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

public record BaseAssets(long coins, Set<String> shop, Map<Cell, String> builderWorks) {
    public static final BaseAssets EMPTY = new BaseAssets(0, Set.of(), Map.of());

    public BaseAssets {
        shop = Set.copyOf(shop);
        builderWorks = Map.copyOf(builderWorks);
    }

    public void removeWorks(Function<Cell, String> current, Consumer<Cell> remove) {
        builderWorks.forEach((pos, block) -> {
            if (block.equals(current.apply(pos))) remove.accept(pos);
        });
    }
}
