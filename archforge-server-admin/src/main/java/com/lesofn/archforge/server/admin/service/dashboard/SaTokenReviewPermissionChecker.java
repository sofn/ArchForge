package com.lesofn.archforge.server.admin.service.dashboard;

import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import org.springframework.stereotype.Component;

@Component
public class SaTokenReviewPermissionChecker implements ReviewPermissionChecker {

    @Override
    public boolean canReviewArticles() {
        return StpAdminUtil.isLogin() && StpAdminUtil.STP_LOGIC.hasPermission("cms:article:publish");
    }
}
