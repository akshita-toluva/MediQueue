package com.mediqueue.entity;

import java.util.List;

// The ONLY departments this hospital runs. One spelling each -> one cache key,
// one dashboard row, no "cardiology" vs "Cardiology" split. Frontend keeps the same list.
public final class Departments {
    public static final List<String> ALL = List.of(
            "Cardiology", "General Medicine", "Gynecology", "Orthopedics");

    private Departments() { }
}