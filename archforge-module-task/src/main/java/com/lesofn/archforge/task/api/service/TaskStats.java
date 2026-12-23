package com.lesofn.archforge.task.api.service;

/** Task counts for other parts of the application (the dashboard). Not data-scoped: these are totals. */
public interface TaskStats {

    /** Tasks that are not deleted, in any state. */
    long countNotDeleted();

    /** Tasks of this owner that are neither completed nor cancelled. */
    long countOpenOwnedBy(long uid);
}
