package com.luckgoose.goosecurios.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.List;

import static com.luckgoose.goosecurios.util.LovinsWrathMilestones.*;
import static org.junit.jupiter.api.Assertions.*;

class LovinsWrathMilestonesTest {
    @Test
    void rewardsOnlyAtThresholdAndNeverRepeats() {
        CompoundTag progress = new CompoundTag();
        List<Milestone> milestones = List.of(new Milestone(3, 7));
        assertEquals(0, advance(progress, "minecraft:zombie", milestones));
        assertEquals(0, advance(progress, "minecraft:zombie", milestones));
        assertEquals(7, advance(progress, "minecraft:zombie", milestones));
        for (int i = 0; i < 100; i++) {
            assertEquals(0, advance(progress, "minecraft:zombie", milestones));
        }
        assertEquals(3, kills(progress, "minecraft:zombie"));
        assertTrue(isClaimed(progress, "minecraft:zombie", 3));
    }

    @Test
    void differentTargetsAndMultipleThresholdsAreIndependent() {
        CompoundTag progress = new CompoundTag();
        List<Milestone> milestones = List.of(new Milestone(1, 2), new Milestone(3, 5));
        assertEquals(2, advance(progress, "minecraft:zombie", milestones));
        assertEquals(0, advance(progress, "minecraft:zombie", milestones));
        assertEquals(2, advance(progress, "minecraft:skeleton", milestones));
        assertEquals(5, advance(progress, "minecraft:zombie", milestones));
        assertEquals(1, kills(progress, "minecraft:skeleton"));
    }

    @Test
    void savedStateKeepsClaimsAndRewardEditsDoNotClaimAgain() throws Exception {
        CompoundTag progress = new CompoundTag();
        assertEquals(3, advance(progress, "minecraft:zombie", List.of(new Milestone(1, 3))));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(progress, new DataOutputStream(bytes));
        CompoundTag restored = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assertEquals(0, advance(restored, "minecraft:zombie", List.of(new Milestone(1, 99))));
        assertEquals(0, advance(restored, "minecraft:zombie", List.of(new Milestone(3, 7))));
        assertEquals(7, advance(restored, "minecraft:zombie", List.of(new Milestone(3, 7))));
        assertEquals(0, advance(restored, "minecraft:zombie", List.of(new Milestone(1, 3))));
    }

    @Test
    void countsAndRewardsDoNotOverflow() {
        CompoundTag progress = new CompoundTag();
        CompoundTag state = new CompoundTag();
        state.putInt("kills", Integer.MAX_VALUE);
        progress.put("target", state);
        assertEquals(Integer.MAX_VALUE, advance(progress, "target",
                List.of(new Milestone(1, Integer.MAX_VALUE), new Milestone(2, Integer.MAX_VALUE))));
        assertEquals(Integer.MAX_VALUE, kills(progress, "target"));
        assertEquals(Integer.MAX_VALUE, saturatingAdd(Integer.MAX_VALUE - 1, 10));
        assertThrows(IllegalArgumentException.class, () -> new Milestone(0, 1));
    }

    @Test
    void emptyAndCompletedMilestonesDoNotMutateTheirNbt() {
        CompoundTag progress = new CompoundTag();
        assertFalse(advanceWithResult(progress, "empty", List.of()).changed());
        assertTrue(progress.isEmpty());
        var milestones = List.of(new Milestone(1, 5));
        assertTrue(advanceWithResult(progress, "target", milestones).changed());
        CompoundTag saved = progress.copy();
        CompoundTag state = progress.getCompound("target");
        assertFalse(advanceWithResult(progress, "target", milestones).changed());
        assertSame(state, progress.getCompound("target"));
        assertEquals(saved, progress);
    }
}
