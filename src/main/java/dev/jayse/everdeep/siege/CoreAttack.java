package dev.jayse.everdeep.siege;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

public record CoreAttack(UUID enemy, UUID target, double eyeX, double eyeY, double eyeZ,
                         Predicate<Cell> visible, boolean ranged) {
    public static final int INTERVAL = 20;
    public static final long NEVER_HIT = -1L;
    static final int DAMAGE = 5;
    static final double REACH = 2;

    public CoreAttack(UUID enemy, double eyeX, double eyeY, double eyeZ, Predicate<Cell> visible) {
        this(enemy, null, eyeX, eyeY, eyeZ, visible);
    }

    public CoreAttack(UUID enemy, UUID target, double eyeX, double eyeY, double eyeZ, Predicate<Cell> visible) {
        this(enemy, target, eyeX, eyeY, eyeZ, visible, false);
    }

    public Optional<Cell> nearestPart(Cell center) {
        Cell nearest = null;
        double reach = ranged ? Assault.BOW_RANGE : REACH;
        double best = reach * reach;
        for (int x = center.x() - 1; x <= center.x() + 1; x++) {
            for (int z = center.z() - 1; z <= center.z() + 1; z++) {
                double distance = squaredGap(eyeX, x) + squaredGap(eyeY, center.y()) + squaredGap(eyeZ, z);
                if (distance > best || (nearest != null && distance == best)) continue;
                var part = new Cell(x, center.y(), z);
                if (!visible.test(part)) continue;
                nearest = part;
                best = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }

    private static double squaredGap(double eye, int block) {
        double gap = eye - Math.clamp(eye, block, block + 1);
        return gap * gap;
    }
}
