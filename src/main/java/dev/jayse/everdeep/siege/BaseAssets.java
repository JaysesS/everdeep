package dev.jayse.everdeep.siege;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

public record BaseAssets(long coins, Set<String> shop, Map<Cell, String> builderWorks,
                         Map<String, BigInteger> stock) {
    public static final BaseAssets EMPTY = new BaseAssets(0, Set.of(), Map.of());

    public BaseAssets(long coins, Set<String> shop, Map<Cell, String> builderWorks) {
        this(coins, shop, builderWorks, Map.of());
    }

    public BaseAssets {
        shop = Set.copyOf(shop);
        builderWorks = Map.copyOf(builderWorks);
        stock = Map.copyOf(stock);
    }

    BaseAssets withCoins(long balance) {
        return new BaseAssets(balance, shop, builderWorks, stock);
    }

    BaseAssets withWork(Cell part, boolean present) {
        var works = new HashMap<>(builderWorks);
        if (present) works.put(part, Builder.BLOCK_ID);
        else works.remove(part);
        return new BaseAssets(coins, shop, works, stock);
    }

    BaseAssets changeStock(String item, int delta) {
        var updated = new HashMap<>(stock);
        var total = updated.merge(item, BigInteger.valueOf(delta), BigInteger::add);
        if (total.signum() == 0) updated.remove(item);
        return new BaseAssets(coins, shop, builderWorks, updated);
    }

    public void removeWorks(Function<Cell, String> current, Consumer<Cell> remove) {
        builderWorks.forEach((pos, block) -> {
            if (block.equals(current.apply(pos))) remove.accept(pos);
        });
    }
}
