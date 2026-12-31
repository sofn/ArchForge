package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaCheckLogin;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.server.admin.controller.metatable.MetaTableController;
import com.lesofn.archforge.server.admin.dto.request.MetaDataListRequest;
import com.lesofn.archforge.server.admin.service.metatable.MetaTablePermission;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * Method-level permission coverage for every admin handler. The class-level ADMIN role is not an authorization model:
 * a handler without its own {@code @SaCheckPermission} is open to every console role (dictionary edits, the config
 * list with its values, role/permission enumeration and data exports all shipped that way).
 *
 * <p>
 * Handlers that are intentionally open to every logged-in console user are listed in {@link #EXEMPT} with the reason —
 * adding to that list is a reviewed decision, not a way to silence the test.
 */
@Tag("contract")
class AdminHandlerPermissionCoverageTest {

    private static final String CONTROLLER_PACKAGE = "com.lesofn.archforge.server.admin.controller";

    /** controller#method → why every logged-in console user may call it. */
    private static final Map<String, String> EXEMPT = Map.ofEntries(
            Map.entry("LoginController#getConfig", "login page bootstrap, login-free"),
            Map.entry("LoginController#getCaptchaImg", "login page, login-free"),
            Map.entry("LoginController#login", "login-free"),
            Map.entry("LoginController#verifyTotp", "password-authenticated, bounded one-use TOTP challenge"),
            Map.entry("TotpController#status", "the caller's own MFA status, explicit admin login"),
            Map.entry("TotpController#setup", "the caller's own MFA enrollment with password reauthentication"),
            Map.entry("TotpController#confirm", "confirms the caller's recent enrollment and new TOTP"),
            Map.entry("TotpController#disable", "the caller's own MFA with password and second-factor reauthentication"),
            Map.entry("TotpController#rotateRecoveryCodes", "the caller's recovery codes with both-factor reauthentication"),
            Map.entry("LoginController#logout", "ends the caller's own session"),
            Map.entry("LoginController#refreshToken", "login-free token refresh"),
            Map.entry("LoginController#getLoginUserInfo", "the caller's own profile and permissions"),
            Map.entry("LoginController#getRouters", "the caller's own menu routes"),
            Map.entry("LoginController#getAsyncRoutes", "the caller's own menu routes"),
            Map.entry("UserController#changeOwnPassword", "verified old-password change of only the current user"));

    @Test
    void everyAdminHandlerDeclaresAPermissionOrAReviewedExemption() throws ClassNotFoundException {
        Set<String> unguarded = new TreeSet<>();
        for (Class<?> controller : controllers()) {
            boolean classGuarded = AnnotatedElementUtils.hasAnnotation(controller, SaCheckPermission.class);
            for (Method method : controller.getDeclaredMethods()) {
                if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    continue;
                }
                String key = controller.getSimpleName() + "#" + method.getName();
                if (Set.of("UserController#changeOwnPassword", "TotpController#status", "TotpController#setup",
                        "TotpController#confirm", "TotpController#disable", "TotpController#rotateRecoveryCodes").contains(
                                key)) {
                    SaCheckLogin login = AnnotatedElementUtils.findMergedAnnotation(method, SaCheckLogin.class);
                    if (login == null || !StpAdminUtil.TYPE.equals(login.type())) {
                        unguarded.add(key + " lacks the required Admin login check");
                    }
                }
                if (!classGuarded && !AnnotatedElementUtils.hasAnnotation(method, SaCheckPermission.class) &&
                        !usesRuntimePermission(controller, method) && !EXEMPT.containsKey(key)) {
                    unguarded.add(key);
                }
            }
        }

        assertEquals(List.of(), new ArrayList<>(unguarded), "admin handlers without @SaCheckPermission");
    }

    @Test
    void runtimeRecognitionRequiresTheExactControllerMarkerAndAdminLogin() throws ReflectiveOperationException {
        Method guarded = MetaTableController.class.getDeclaredMethod("listData", String.class, MetaDataListRequest.class);
        assertTrue(usesRuntimePermission(MetaTableController.class, guarded));
        Method missingMarker = MetaTableController.class.getDeclaredMethod("resolveUserName", Long.class);
        assertFalse(usesRuntimePermission(MetaTableController.class, missingMarker));
        Method unrelated = UnrelatedController.class.getDeclaredMethod("handler");
        assertFalse(usesRuntimePermission(UnrelatedController.class, unrelated));
        assertFalse(usesRuntimePermission(MetaTableController.class, unrelated));
    }

    private static boolean usesRuntimePermission(Class<?> controller, Method method) {
        if (controller != MetaTableController.class || method.getDeclaringClass() != controller ||
                !AnnotatedElementUtils.hasAnnotation(method, MetaTablePermission.class)) {
            return false;
        }
        SaCheckLogin login = AnnotatedElementUtils.findMergedAnnotation(controller, SaCheckLogin.class);
        return login != null && StpAdminUtil.TYPE.equals(login.type());
    }

    @SaCheckLogin(type = StpAdminUtil.TYPE)
    static class UnrelatedController {
        @MetaTablePermission(MetaTablePermission.Action.LIST)
        public void handler() {
        }
    }

    private static List<Class<?>> controllers() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Class<?>> controllers = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(CONTROLLER_PACKAGE)) {
            controllers.add(Class.forName(Objects.requireNonNull(definition.getBeanClassName())));
        }
        return controllers;
    }
}
