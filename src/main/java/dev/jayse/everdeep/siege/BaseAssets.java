package dev.jayse.everdeep.siege;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

public record BaseAssets(long coins, Set<String> shop, Map<Cell, String> builderWorks,
                         Map<String, BigInteger> stock, long earned) {
    public static final BaseAssets EMPTY = new BaseAssets(0, Set.of(), Map.of());

    public BaseAssets(long coins, Set<String> shop, Map<Cell, String> builderWorks) {
        this(coins, shop, builderWorks, Map.of());
    }

    public BaseAssets(long coins, Set<String> shop, Map<Cell, String> builderWorks, Map<String, BigInteger> stock) {
        this(coins, shop, builderWorks, stock, coins);
    }

    public BaseAssets {
        shop = Set.copyOf(shop);
        builderWorks = Map.copyOf(builderWorks);
        stock = Map.copyOf(stock);
    }

    BaseAssets withCoins(long balance) {
        return new BaseAssets(balance, shop, builderWorks, stock, earned);
    }

    BaseAssets afterProduction(String item) {
        if (shop.contains(item) || !Shop.additional(item)) return this;
        var unlocked = new HashSet<>(shop);
        unlocked.add(item);
        return new BaseAssets(coins, unlocked, builderWorks, stock, earned);
    }

    BaseAssets earn(long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative income");
        return new BaseAssets(credit(coins, amount), shop, builderWorks, stock, credit(earned, amount));
    }

    private static long credit(long previous, long amount) {
        return previous > Long.MAX_VALUE - amount ? Long.MAX_VALUE : previous + amount;
    }

    BaseAssets withWork(Cell part, boolean present) {
        var works = new HashMap<>(builderWorks);
        if (present) works.put(part, Builder.BLOCK_ID);
        else works.remove(part);
        return new BaseAssets(coins, shop, works, stock, earned);
    }

    BaseAssets changeStock(String item, int delta) {
        var updated = new HashMap<>(stock);
        var total = updated.merge(item, BigInteger.valueOf(delta), BigInteger::add);
        if (total.signum() == 0) updated.remove(item);
        return new BaseAssets(coins, shop, builderWorks, updated, earned);
    }

    public void removeWorks(Function<Cell, String> current, Consumer<Cell> remove) {
        builderWorks.forEach((pos, block) -> {
            if (block.equals(current.apply(pos))) remove.accept(pos);
        });
    }
}
