package com.lesofn.archforge.common.utils.ip;

import com.google.common.base.Splitter;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

/**
 * IP工具类
 *
 * @author sofn
 */
@Slf4j
public class IpUtil {

    /** dedicated RNG for port probing (instance-free, shared) */
    private static final java.util.Random RANDOM = new java.util.Random();

    public static final String INNER_IP_REGEX = "^(127\\.0\\.0\\.\\d{1,3})|(localhost)|(10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3})|(172\\.((1[6-9])|(2\\d)|" +
            "(3[01]))\\.\\d{1,3}\\.\\d{1,3})|(192\\.168\\.\\d{1,3}\\.\\d{1,3})$";
    public static final Pattern INNER_IP_PATTERN = Pattern.compile(INNER_IP_REGEX);
    public static final String IPV4 = "^(25[0-5]|2[0-4]\\d|[0-1]?\\d?\\d)\\.(25[0-5]|2[0-4]\\d|[0-1]?\\d?\\d)\\.(25[0-5]|2[0-4]\\d|" +
            "[0-1]?\\d?\\d)\\.(25[0-5]|2[0-4]\\d|[0-1]?\\d?\\d)$";
    public static final Pattern IPV4_PATTERN = Pattern.compile(IPV4);
    public static final String IPV6 = "(([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}|([0-9a-fA-F]{1,4}:){1,7}:|([0-9a-fA-F]{1,4}:){1,6}:[0-9a-fA-F]{1,4}|" +
            "([0-9a-fA-F]{1,4}:){1,5}(:[0-9a-fA-F]{1,4}){1,2}|([0-9a-fA-F]{1,4}:){1,4}(:[0-9a-fA-F]{1,4}){1,3}|" +
            "([0-9a-fA-F]{1,4}:){1,3}(:[0-9a-fA-F]{1,4}){1,4}|([0-9a-fA-F]{1,4}:){1,2}(:[0-9a-fA-F]{1,4}){1,5}|" +
            "[0-9a-fA-F]{1,4}:((:[0-9a-fA-F]{1,4}){1,6})|:((:[0-9a-fA-F]{1,4}){1,7}|:)|" +
            "fe80:(:[0-9a-fA-F]{0,4}){0,4}%[0-9a-zA-Z]+|::(ffff(:0{1,4})?:)?((25[0-5]|(2[0-4]|" +
            "1?[0-9])?[0-9])\\.){3}(25[0-5]|(2[0-4]|1?[0-9])?[0-9])|([0-9a-fA-F]{1,4}:){1,4}:((25[0-5]|(2[0-4]|" +
            "1?[0-9])?[0-9])\\.){3}(25[0-5]|(2[0-4]|1?[0-9])?[0-9]))";
    public static final Pattern IPV6_PATTERN = Pattern.compile(IPV6);

    private static final long[][] INTRANET_IP_RANGES = new long[][] {
            {
                    ipToInt("10.0.0.0"), ipToInt("10.255.255.255")
            },
            {
                    ipToInt("172.16.0.0"), ipToInt("172.31.255.255")
            },
            {
                    ipToInt("192.168.0.0"), ipToInt("192.168.255.255")
            }
    };

    public static boolean isInnerIp(String ip) {
        return INNER_IP_PATTERN.matcher(ip).matches() || isLocalHost(ip);
    }

    public static boolean isLocalHost(String ipAddress) {
        InetAddress ia = null;
        try {
            InetAddress ad = InetAddress.getByName(ipAddress);
            byte[] ip = ad.getAddress();
            ia = InetAddress.getByAddress(ip);
        } catch (UnknownHostException e) {
            log.error("解析Ip失败", e);
        }
        if (ia == null) {
            return false;
        }
        return ia.isSiteLocalAddress() || ia.isLoopbackAddress();
    }

    public static boolean isValidIpv4(String inetAddress) {
        return IPV4_PATTERN.matcher(inetAddress).matches();
    }

    public static boolean isValidIpv6(String inetAddress) {
        return IPV6_PATTERN.matcher(inetAddress).matches();
    }

    /**
     * 获取本机所有ip
     *
     * @return map key为网卡名 value为对应ip
     */
    public static Map<String, String> getLocalIps() {
        try {
            Map<String, String> result = new HashMap<String, String>();
            Enumeration<NetworkInterface> netInterfaces = NetworkInterface.getNetworkInterfaces();
            while (netInterfaces.hasMoreElements()) {
                NetworkInterface ni = netInterfaces.nextElement();
                String name = ni.getName();
                String ip = "";
                Enumeration<InetAddress> ips = ni.getInetAddresses();
                while (ips.hasMoreElements()) {
                    InetAddress address = ips.nextElement();
                    if (address instanceof Inet4Address) {
                        ip = address.getHostAddress();
                        break;
                    }
                }
                result.put(name, ip);
            }
            return result;
        } catch (SocketException e) {
            log.error("getLocalIP error", e);
            return new HashMap<>();
        }
    }

    /** 获取服务器ip 判断规则 eth0 > eth1 > ... ethN > wlan > lo */
    public static String getLocalIp() {

        Map<String, String> ips = getLocalIps();
        List<String> faceNames = new ArrayList<String>(ips.keySet());
        Collections.sort(faceNames);

        for (String name : faceNames) {
            if ("lo".equals(name)) {
                continue;
            }
            String ip = ips.get(name);
            if (!StringUtils.isBlank(ip)) {
                return ip;
            }
        }
        return "127.0.0.1";
    }

    private static @Nullable String localIp = null;

    /** 只获取一次ip */
    public static String getSingleLocalIp() {
        if (localIp == null) {
            localIp = getLocalIp();
        }
        return localIp;
    }

    private static final int MIN_USER_PORT_NUMBER = 1024;
    private static final int MAX_USER_PORT_NUMBER = 65536;

    /**
     * 随机返回可用端口
     *
     * @return 端口号
     */
    public static int randomAvailablePort() {
        int port;
        do {
            port = RANDOM.nextInt(MAX_USER_PORT_NUMBER - MIN_USER_PORT_NUMBER) + MIN_USER_PORT_NUMBER;
        } while (!availablePort(port));
        return port;
    }

    /**
     * 检测该端口是否可用 <br>
     * 端口必须大于 0 小于 {@value #MAX_USER_PORT_NUMBER}
     *
     * @param port 端口号
     * @return 是否可用
     */
    public static boolean availablePort(int port) {
        if (port < 0 || port > MAX_USER_PORT_NUMBER) {
            throw new IllegalArgumentException("Invalid port: " + port);
        }

        ServerSocket ss = null;
        DatagramSocket ds = null;
        try {
            ss = new ServerSocket(port);
            ss.setReuseAddress(true);
            ds = new DatagramSocket(port);
            ds.setReuseAddress(true);
            return true;
        } catch (IOException e) {
            // ignore
        } finally {
            if (ds != null) {
                ds.close();
            }

            if (ss != null) {
                try {
                    ss.close();
                } catch (IOException e) {
                    /* should not be thrown */
                }
            }
        }

        return false;
    }

    /**
     * 获取客户端真实 IP，仅信任配置的反向代理列表中的 X-Forwarded-For。
     *
     * <p>
     * 从 X-Forwarded-For 右侧向左侧遍历，跳过受信任的代理，返回第一个非受信任 IP，
     * 防止客户端伪造 X-Forwarded-For 前缀绕过 IP 限流。
     *
     * @param request 请求
     * @param trustedProxies 可信反向代理 IP 列表
     * @return 客户端 IP
     */
    public static String getClientIp(HttpServletRequest request, List<String> trustedProxies) {
        if (request == null) {
            return "127.0.0.1";
        }
        String remoteAddr = request.getRemoteAddr();
        if (trustedProxies == null || trustedProxies.isEmpty()) {
            return remoteAddr;
        }
        if (!isTrustedProxy(remoteAddr, trustedProxies)) {
            return remoteAddr;
        }

        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.isNotBlank(forwarded)) {
            List<String> ips = Splitter.on(',').splitToList(forwarded);
            for (int i = ips.size() - 1; i >= 0; i--) {
                String candidate = ips.get(i).trim();
                if (StringUtils.isNotBlank(candidate) && !isTrustedProxy(candidate, trustedProxies)) {
                    return candidate;
                }
            }
            return ips.get(0).trim();
        }

        String proxyClientIp = request.getHeader("Proxy-Client-IP");
        if (StringUtils.isNotBlank(proxyClientIp)) {
            return proxyClientIp.trim();
        }
        String wlProxyClientIp = request.getHeader("WL-Proxy-Client-IP");
        if (StringUtils.isNotBlank(wlProxyClientIp)) {
            return wlProxyClientIp.trim();
        }
        return remoteAddr;
    }

    private static boolean isTrustedProxy(String ip, List<String> trustedProxies) {
        if (StringUtils.isBlank(ip)) {
            return false;
        }
        for (String trusted : trustedProxies) {
            String entry = StringUtils.trimToEmpty(trusted);
            if (ip.equals(entry) || inCidr(ip, entry)) {
                return true;
            }
        }
        return false;
    }

    /** {@code 10.0.0.0/8} or {@code fd00::/8}. An entry that does not parse trusts nobody. */
    private static boolean inCidr(String ip, String cidr) {
        int slash = cidr.indexOf('/');
        // literals only: getByName would resolve a host name, and the address may come from a request header
        if (slash <= 0 || !isIpLiteral(ip) || !isIpLiteral(cidr.substring(0, slash))) {
            return false;
        }
        try {
            byte[] network = InetAddress.getByName(cidr.substring(0, slash)).getAddress();
            byte[] address = InetAddress.getByName(ip).getAddress();
            int prefix = Integer.parseInt(cidr.substring(slash + 1));
            if (network.length != address.length || prefix < 0 || prefix > network.length * 8) {
                return false;
            }
            for (int bit = 0; bit < prefix; bit++) {
                int mask = 0x80 >> (bit % 8);
                if ((network[bit / 8] & mask) != (address[bit / 8] & mask)) {
                    return false;
                }
            }
            return true;
        } catch (UnknownHostException | NumberFormatException e) {
            return false;
        }
    }

    private static boolean isIpLiteral(String value) {
        return isValidIpv4(value) || isValidIpv6(value);
    }

    /**
     * 是否为内网ip A类 10.0.0.0-10.255.255.255 B类 172.16.0.0-172.31.255.255 C类
     * 192.168.0.0-192.168.255.255 不包括回环ip
     *
     * @param ip 需要判断的ip地址
     * @return 是否是内网ip
     */
    public static boolean isIntranetIP(String ip) {
        if (!isValidIpv4(ip) && !isValidIpv6(ip)) {
            return false;
        }
        long ipNum = ipToInt(ip);
        for (long[] range : INTRANET_IP_RANGES) {
            if (ipNum >= range[0] && ipNum <= range[1]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Convert IP to Int.
     *
     * @param address ip地址
     * @param isSegment true IP segment, false full IP.
     * @return 数字
     */
    public static int ipToInt(final String address, final boolean isSegment) {
        final List<String> addressBytes = Splitter.on('.').splitToList(address);
        int length = addressBytes.size();
        int ip = 0;
        if (length >= 3) {
            try {
                for (int i = 0; i < 3; i++) {
                    ip <<= 8;
                    ip |= Integer.parseInt(addressBytes.get(i));
                }
                ip <<= 8;
                if (!isSegment && length != 3) {
                    ip |= Integer.parseInt(addressBytes.get(3));
                }
            } catch (Exception e) {
                log.warn("Warn ipToInt address is wrong: address=" + address);
            }
        }

        return ip;
    }

    /**
     * 将ip转化为数字，并且保持ip的大小顺序不变 如 ipToInt("10.75.0.1") > ipToInt("10.75.0.0") 如果ip不合法则返回 0
     *
     * @param addr ip地址
     * @return 数字
     */
    public static int ipToInt(final String addr) {
        return ipToInt(addr, false);
    }
}
