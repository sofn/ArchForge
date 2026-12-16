package com.lesofn.archforge.infrastructure.frame.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.common.utils.ip.IpUtil;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** A proxy in a container has no fixed address, so the trusted list has to take networks, not only single IPs. */
class TrustedProxyCidrTest {

    @Test
    void aPeerInsideATrustedNetworkMaySetTheClientIp() {
        assertEquals("203.0.113.9", clientIp("10.1.2.3", "203.0.113.9", List.of("10.0.0.0/8")));
        assertEquals("203.0.113.9", clientIp("172.18.0.5", "203.0.113.9", List.of("127.0.0.1", "172.16.0.0/12")));
        assertEquals("2001:db8::9", clientIp("fd00::5", "2001:db8::9", List.of("fd00::/8")));
    }

    @Test
    void aPeerOutsideEveryTrustedNetworkIsTheClient() {
        assertEquals("11.0.0.1", clientIp("11.0.0.1", "203.0.113.9", List.of("10.0.0.0/8")));
        assertEquals("172.32.0.1", clientIp("172.32.0.1", "203.0.113.9", List.of("172.16.0.0/12")));
    }

    @Test
    void anEntryThatDoesNotParseTrustsNobody() {
        assertEquals("10.1.2.3", clientIp("10.1.2.3", "203.0.113.9", List.of("10.0.0.0/99", "nonsense/8", "/8")));
    }

    private static String clientIp(String peer, String forwardedFor, List<String> trusted) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.setRemoteAddr(peer);
        request.addHeader("X-Forwarded-For", forwardedFor);
        return IpUtil.getClientIp(request, trusted);
    }
}
