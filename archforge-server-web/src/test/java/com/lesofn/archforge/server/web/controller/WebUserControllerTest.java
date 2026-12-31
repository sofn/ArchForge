package com.lesofn.archforge.server.web.controller;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class WebUserControllerTest {

    @Mock
    private SysUserService sysUserService;

    @Mock
    private PasswordEncoder passwordEncoderPort;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        WebUserController controller = new WebUserController(sysUserService, passwordEncoderPort, org.mockito.Mockito.mock(
                com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker.class), org.mockito.Mockito.mock(
                        com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        LoginContext.setWebUser(7L, "alice");
    }

    @AfterEach
    void tearDown() {
        LoginContext.clearWebUser();
    }

    @Test
    void profileReturnsCurrentUser() throws Exception {
        SysUser user = new SysUser();
        user.setUserId(7L);
        user.setUsername("alice");
        user.setNickname("Alice");
        user.setAvatar("avatar.png");
        when(sysUserService.findById(7L)).thenReturn(Optional.of(user));

        mockMvc.perform(get("/web/user/profile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.nickname").value("Alice"));
    }

    @Test
    void profileUpdateTargetsOnlyCaller() throws Exception {
        mockMvc.perform(put("/web/user/profile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"New name\",\"avatar\":\"/web/file/42\"}"))
                .andExpect(status().isOk());
        verify(sysUserService).updateOwnProfile(7L, "New name", "/web/file/42");
    }

    @Test
    void profileUpdateRejectsDangerousAvatarProtocol() throws Exception {
        mockMvc.perform(put("/web/user/profile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"New name\",\"avatar\":\"javascript:alert(1)\"}"))
                .andExpect(status().isBadRequest());
        verify(sysUserService, never()).updateOwnProfile(any(), any(), any());
    }

}
