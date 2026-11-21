package com.offerdesk.common.security;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * 对外模型地址校验：只允许公网 http/https，拒绝 localhost、私网、链路本地和云元数据地址。
 *
 * <p>只对 IP 字面量做地址分类，不对域名做 DNS 解析，避免配置保存依赖外部 DNS；
 * 域名形式的 SSRF 仍应通过出站代理/防火墙兜底。
 */
public final class OutboundUrlValidator {

    private OutboundUrlValidator() {
    }

    public static void requirePublicHttpUrl(String value) {
        URI uri;
        try {
            uri = new URI(value);
        } catch (Exception ex) {
            throw new IllegalArgumentException("base_url 不是合法 URL");
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("base_url 只支持 http/https");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("base_url 缺少主机名");
        }
        String normalized = host.toLowerCase(java.util.Locale.ROOT);
        if (normalized.equals("localhost") || normalized.endsWith(".local")
                || normalized.endsWith(".internal") || normalized.equals("metadata.google.internal")) {
            throw new IllegalArgumentException("base_url 不能指向本机或内网域名");
        }
        String address = normalized.startsWith("[") && normalized.endsWith("]")
                ? normalized.substring(1, normalized.length() - 1) : normalized;
        if (isIpLiteral(address)) {
            try {
                if (isUnsafe(InetAddress.getByName(address))) {
                    throw new IllegalArgumentException("base_url 不能指向私网、回环或链路本地地址");
                }
            } catch (UnknownHostException ex) {
                throw new IllegalArgumentException("base_url 主机地址非法");
            }
        }
    }

    private static boolean isIpLiteral(String host) {
        return host.indexOf(':') >= 0 || host.matches("\\d{1,3}(\\.\\d{1,3}){3}");
    }

    private static boolean isUnsafe(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc) {
            // IPv6 unique local address fc00::/7
            return true;
        }
        if (bytes.length == 4) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            // 100.64.0.0/10 运营商级 NAT、198.18.0.0/15 基准测试网段。
            return (first == 100 && second >= 64 && second <= 127)
                    || (first == 198 && (second == 18 || second == 19));
        }
        return false;
    }
}
