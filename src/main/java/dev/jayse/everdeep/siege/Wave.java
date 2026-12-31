package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.IntUnaryOperator;

public record Wave(int number, int participants, List<Group> groups) {
    public enum Enemy { ZOMBIE, SKELETON, SPIDER }
    public enum From { NORTH, SOUTH }
    public record Group(Enemy enemy, int count, From direction) {}

    public Wave {
        groups = List.copyOf(groups);
    }

    public static Wave announce(int number, int participants, Cell center) {
        return announce(number, participants, center, bound -> 0);
    }

    public static Wave announce(int number, int participants, Cell center, IntUnaryOperator draw) {
        int budget = (number + 3) * (participants + 1);
        var types = Enemy.values();
        var counts = new EnumMap<Enemy, Integer>(Enemy.class);
        for (int point = 0; point < budget; point++) {
            counts.merge(types[draw.applyAsInt(types.length)], 1, Integer::sum);
        }
        var from = center.z() < 0 ? From.SOUTH : From.NORTH;
        var groups = new ArrayList<Group>();
        counts.forEach((type, count) -> groups.add(new Group(type, count, from)));
        return new Wave(number, participants, groups);
    }

    public int count() {
        return groups.stream().mapToInt(Group::count).sum();
    }

    public int preparationTicks() {
        return (number % 10 == 1 ? 30 : 15) * 60 * 20;
    }
}
