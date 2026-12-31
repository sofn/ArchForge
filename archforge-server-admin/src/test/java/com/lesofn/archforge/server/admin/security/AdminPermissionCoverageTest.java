package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.lesofn.archforge.server.admin.controller.metatable.MetaTableController;
import com.lesofn.archforge.server.admin.service.metatable.MetaTablePermission;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What an account may do is decided by the permissions of its role, handler by handler. So every handler names its
 * permission, and no controller is gated on the super-admin role — that gate made roles, the permission matrix and
 * data scope unable to grant anything.
 */
@Tag("contract")
class AdminPermissionCoverageTest {

    /** Handlers that are meant to work without a permission. Everything else needs one. */
    private static final Set<String> WITHOUT_PERMISSION = Set.of(
            // before login
            "LoginController#getConfig", "LoginController#getCaptchaImg", "LoginController#login",
            "LoginController#refreshToken", "LoginController#verifyTotp",
            // any logged-in account, about itself (@SaCheckLogin)
            "LoginController#logout", "LoginController#getLoginUserInfo", "LoginController#getRouters",
            "LoginController#getAsyncRoutes", "UserController#changeOwnPassword",
            "TotpController#status", "TotpController#setup", "TotpController#confirm", "TotpController#disable",
            "TotpController#rotateRecoveryCodes",
            // any logged-in account (protected by AdminSaTokenConfig / WebAuthInterceptor)
            "IdempotentTokenController#token");

    @Test
    void everyHandlerNamesItsPermission() throws ClassNotFoundException {
        Set<String> unguarded = new TreeSet<>();
        for (Class<?> controller : controllers()) {
            for (Method method : controller.getDeclaredMethods()) {
                String name = controller.getSimpleName() + "#" + method.getName();
                if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class) || WITHOUT_PERMISSION.contains(
                        name)) {
                    continue;
                }
                if (controller == MetaTableController.class) {
                    // Dynamic runtime permissions are checked by the Admin target-table aspect, not global designer grants.
                    MetaTablePermission runtime = method.getAnnotation(MetaTablePermission.class);
                    SaCheckLogin login = controller.getAnnotation(SaCheckLogin.class);
                    if (runtime == null || login == null || !StpAdminUtil.TYPE.equals(login.type())) {
                        unguarded.add(name);
                    }
                    continue;
                }
                SaCheckPermission permission = AnnotatedElementUtils.findMergedAnnotation(method, SaCheckPermission.class);
                if (permission == null || !StpAdminUtil.TYPE.equals(permission.type()) || permission.value().length == 0) {
                    unguarded.add(name);
                }
            }
        }

        assertEquals(List.of(), List.copyOf(unguarded), "handlers without an admin @SaCheckPermission");
    }

    @Test
    void selfServiceExceptionsAlwaysRequireAdminLogin() throws ClassNotFoundException {
        Set<String> missing = new TreeSet<>();
        Set<String> loggedIn = Set.of("LoginController#logout", "LoginController#getLoginUserInfo",
                "LoginController#getRouters", "LoginController#getAsyncRoutes", "UserController#changeOwnPassword",
                "TotpController#status", "TotpController#setup", "TotpController#confirm", "TotpController#disable",
                "TotpController#rotateRecoveryCodes");
        for (Class<?> controller : controllers()) {
            for (Method method : controller.getDeclaredMethods()) {
                String name = controller.getSimpleName() + "#" + method.getName();
                if (loggedIn.contains(name)) {
                    SaCheckLogin login = AnnotatedElementUtils.findMergedAnnotation(method, SaCheckLogin.class);
                    if (login == null || !StpAdminUtil.TYPE.equals(login.type())) {
                        missing.add(name);
                    }
                }
            }
        }
        assertEquals(List.of(), List.copyOf(missing), "self-service handlers without explicit admin login");
    }

    @Test
    void noControllerIsGatedOnTheSuperAdminRole() throws ClassNotFoundException {
        Set<String> gated = new TreeSet<>();
        for (Class<?> controller : controllers()) {
            if (AnnotatedElementUtils.hasAnnotation(controller, SaCheckRole.class)) {
                gated.add(controller.getSimpleName());
            }
        }

        assertEquals(List.of(), List.copyOf(gated), "controllers with a class-level @SaCheckRole");
    }

    private static List<Class<?>> controllers() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Class<?>> controllers = new java.util.ArrayList<>();
        // the whole product, not only server-admin: module controllers (task) are served by this application too
        for (BeanDefinition definition : scanner.findCandidateComponents("com.lesofn.archforge")) {
            controllers.add(Class.forName(Objects.requireNonNull(definition.getBeanClassName())));
        }
        return controllers;
    }
}
