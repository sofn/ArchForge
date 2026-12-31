package com.lesofn.archforge.server.web.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.user.api.domain.SysConfig;
import com.lesofn.archforge.user.api.service.SysConfigService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RegistrationPolicyTest {
    @Mock
    private SysConfigService configs;

    @Test
    void parameterChangesAreVisibleOnTheNextRequest() {
        SysConfig off = new SysConfig().setConfigValue("false");
        SysConfig on = new SysConfig().setConfigValue("true");
        when(configs.findByConfigKey("sys.account.registerUser")).thenReturn(Optional.of(off)).thenReturn(Optional.of(on));
        RegistrationPolicy policy = new RegistrationPolicy(enabledProperties(), configs);
        assertFalse(policy.isEnabled());
        assertTrue(policy.isEnabled());
    }

    @Test
    void deploymentDisabledCannotBeOverriddenByTheDatabase() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getRegister().setEnabled(false);
        assertFalse(new RegistrationPolicy(properties, configs).isEnabled());
    }

    @Test
    void absentParameterPreservesDeploymentPolicy() {
        when(configs.findByConfigKey("sys.account.registerUser")).thenReturn(Optional.empty());
        assertTrue(new RegistrationPolicy(enabledProperties(), configs).isEnabled());
    }

    private static ArchForgeProperties enabledProperties() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getRegister().setEnabled(true);
        return properties;
    }

}
