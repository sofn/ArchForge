package com.lesofn.archforge.server.admin.service.dashboard;

/** Whether the current admin may review C-end articles; keeps the dashboard independent of sa-token. */
public interface ReviewPermissionChecker {

    boolean canReviewArticles();
}
