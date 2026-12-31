package dev.jayse.everdeep.siege;

public record Cell(int x, int y, int z) {
    boolean isPartOfCore(Cell center) {
        return y == center.y && Math.abs(x - center.x) <= 1 && Math.abs(z - center.z) <= 1;
    }
}
