package com.mediqueue.entity;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

// Fixed yes/no questions asked at booking. Ticking ANY one = EMERGENCY.
// Structured answers can't be misspelled or worded differently, unlike free text.
public enum RedFlag {
    SEVERE_PAIN("Severe pain right now"),
    HEAVY_BLEEDING("Heavy or non-stop bleeding"),
    PREGNANT_PAIN_OR_BLEEDING("Pregnant, with pain or bleeding"),
    CHEST_PAIN_OR_BREATHLESS("Chest pain or trouble breathing"),
    FAINTED_OR_CONFUSED("Fainted, very drowsy or confused");

    private final String label;

    RedFlag(String label) { this.label = label; }

    public String label() { return label; }

    // Stored in ONE column: "HEAVY_BLEEDING,SEVERE_PAIN" (sorted, so same answers = same text)
    public static String toColumn(Set<RedFlag> flags) {
        if (flags == null || flags.isEmpty()) return null;
        return flags.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    // Column -> human labels for the doctor's screen
    public static List<String> labelsOf(String column) {
        if (column == null || column.isBlank()) return List.of();
        return Arrays.stream(column.split(",")).map(RedFlag::valueOf).map(RedFlag::label).toList();
    }
}