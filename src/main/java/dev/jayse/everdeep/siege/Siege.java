package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public final class Siege {
    public static final int BASE_RADIUS = 32;
    private static final int CORE_HEALTH = 1000;
    private static final int FIRST_PREPARATION = 30 * 60 * 20;

    public record View(Cell center, double health, int wave, int ticksLeft) {}

    public enum Dimension { OVERWORLD, NETHER, END, MINING, OTHER }

    public record Target(Cell center, Cell clicked) {}

    public enum Placement { PREVIEW, NEED_PREVIEW, PLACED, ALREADY_PLACED, WRONG_WORLD, UNSUITABLE }

    public interface Site {
        boolean freeAndSupported(Cell pos);
        boolean install(List<Cell> parts);
    }

    private View current;

    public Siege() {}

    public Siege(View saved) {
        current = saved;
    }

    public boolean canRemoveOrMove(Cell pos) {
        if (current == null) return true;
        Cell center = current.center;
        return pos.y() != center.y() || Math.abs(pos.x() - center.x()) > 1 || Math.abs(pos.z() - center.z()) > 1;
    }

    public void onBlockReplaced(Cell pos, Consumer<Cell> restoreCore) {
        if (!canRemoveOrMove(pos)) restoreCore.accept(pos);
    }

    public Optional<View> view() {
        return Optional.ofNullable(current);
    }

    public Placement placeCore(Target target, Dimension dimension, boolean confirming, Target preview, Site site) {
        if (current != null) return Placement.ALREADY_PLACED;
        if (dimension != Dimension.OVERWORLD) return Placement.WRONG_WORLD;
        if (confirming && !target.equals(preview)) return Placement.NEED_PREVIEW;
        var center = target.center();

        var parts = new ArrayList<Cell>(9);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                var part = new Cell(center.x() + x, center.y(), center.z() + z);
                if (!site.freeAndSupported(part)) return Placement.UNSUITABLE;
                parts.add(part);
            }
        }
        if (!confirming) return Placement.PREVIEW;
        if (!site.install(parts)) return Placement.UNSUITABLE;
        current = new View(center, CORE_HEALTH, 1, FIRST_PREPARATION);
        return Placement.PLACED;
    }

    public void advance(int ticks) {
        if (ticks < 0) throw new IllegalArgumentException("Negative time");
        if (current == null) return;
        current = new View(current.center, current.health, current.wave, Math.max(0, current.ticksLeft - ticks));
    }
}
