package dev.anya.iim.server;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class IngredientAssignmentTest {
    @Test void overlappingTagsUseAnAugmentingAssignment() {
        // Broad plank tag first, then oak-only: the oak must be reassigned to the second requirement.
        var plan = IngredientAssignment.assign(new boolean[][] {{true, true}, {true, false}}, new int[] {1, 1});
        assertTrue(plan.complete());
        assertArrayEquals(new int[] {1, 0}, plan.inventorySlots());
    }
    @Test void identicalSlotsConsumeActualCounts() {
        var plan = IngredientAssignment.assign(new boolean[][] {{true}, {true}, {true}}, new int[] {2});
        assertFalse(plan.complete());
        assertEquals(1, plan.missingRequirements().size());
    }
    @Test void rejectsUnboundedOrMalformedRequests() {
        assertThrows(IllegalArgumentException.class, () -> IngredientAssignment.assign(new boolean[10][1], new int[] {64}));
        assertThrows(IllegalArgumentException.class, () -> IngredientAssignment.assign(new boolean[][] {{true}}, new int[] {-1}));
        assertThrows(IllegalArgumentException.class, () -> IngredientAssignment.assign(new boolean[][] {{true, false}}, new int[] {1}));
    }
    @Test void missingKindsAreReportedWithoutChangingInputs() {
        int[] counts = {64, 0};
        var plan = IngredientAssignment.assign(new boolean[][] {{true, false}, {false, true}}, counts);
        assertEquals(java.util.List.of(1), plan.missingRequirements());
        assertArrayEquals(new int[] {64, 0}, counts);
    }
}
