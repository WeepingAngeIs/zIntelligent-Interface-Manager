package dev.anya.iim.server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Bounded maximum matching so overlapping tags do not consume a uniquely required ingredient. */
public final class IngredientAssignment {
    private IngredientAssignment() {}

    /** Each requirement consumes one unit. There are at most 9 requirements and 36 inventory slots. */
    public static Result assign(boolean[][] accepts, int[] counts) {
        if (accepts.length > 9 || counts.length > 36) throw new IllegalArgumentException("Assignment exceeds crafting bounds");
        for (boolean[] row : accepts) if (row.length != counts.length) throw new IllegalArgumentException("Mismatched input dimensions");
        List<Integer> units = new ArrayList<>();
        for (int slot = 0; slot < counts.length; slot++) {
            if (counts[slot] < 0) throw new IllegalArgumentException("Negative stack size");
            for (int i = 0; i < Math.min(counts[slot], accepts.length); i++) units.add(slot);
        }
        int[] assignedRequirement = new int[units.size()]; Arrays.fill(assignedRequirement, -1);
        for (int requirement = 0; requirement < accepts.length; requirement++)
            augment(requirement, accepts, units, assignedRequirement, new boolean[units.size()]);
        int[] slots = new int[accepts.length]; Arrays.fill(slots, -1);
        for (int unit = 0; unit < assignedRequirement.length; unit++)
            if (assignedRequirement[unit] >= 0) slots[assignedRequirement[unit]] = units.get(unit);
        return new Result(slots);
    }

    private static boolean augment(int requirement, boolean[][] accepts, List<Integer> units, int[] owners, boolean[] seen) {
        for (int unit = 0; unit < units.size(); unit++) {
            if (seen[unit] || !accepts[requirement][units.get(unit)]) continue;
            seen[unit] = true;
            if (owners[unit] < 0 || augment(owners[unit], accepts, units, owners, seen)) {
                owners[unit] = requirement;
                return true;
            }
        }
        return false;
    }

    public record Result(int[] inventorySlots) {
        public Result { inventorySlots = inventorySlots.clone(); }
        public boolean complete() { return Arrays.stream(inventorySlots).allMatch(i -> i >= 0); }
        public List<Integer> missingRequirements() {
            List<Integer> result = new ArrayList<>();
            for (int i = 0; i < inventorySlots.length; i++) if (inventorySlots[i] < 0) result.add(i);
            return List.copyOf(result);
        }
    }
}
