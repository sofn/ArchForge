package com.lesofn.archforge.infrastructure.security.datascope;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Expands a department into itself plus all of its descendants. The kernel cannot see the department table, so the
 * application that owns it provides the implementation.
 */
public interface DeptTreeProvider {

    /** The department and every descendant; empty when {@code rootDeptId} is null. */
    Set<Long> resolveTree(@Nullable Long rootDeptId);
}
