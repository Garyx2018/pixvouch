package com.pixvouch.security;

import com.pixvouch.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Validates external target URLs against Server-Side Request Forgery (SSRF).
 * Enforces http/https schemes and blocks loopback, private/RFC1918, link-local
 * (including cloud IMDS 169.254.169.254), IPv6 ULA, multicast, and unspecified IPs.
 */
@Component
public class UrlSafetyValidator {

    @FunctionalInterface
    public interface DnsResolver {
        InetAddress[] resolveAll(String host) throws UnknownHostException;
    }

    private final DnsResolver dnsResolver;

    @Autowired
    public UrlSafetyValidator() {
        this(InetAddress::getAllByName);
    }

    public UrlSafetyValidator(DnsResolver dnsResolver) {
        this.dnsResolver = dnsResolver;
    }

    public String validateAndNormalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BadRequestException("targetUrl is required");
        }

        String trimmed = rawUrl.trim();
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw new BadRequestException("Invalid targetUrl syntax: " + ex.getReason());
        }

        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new BadRequestException("targetUrl must use http or https protocol");
        }

        if (uri.getRawUserInfo() != null) {
            throw new BadRequestException("targetUrl must not contain embedded credentials");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BadRequestException("targetUrl must include a valid hostname");
        }

        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw new BadRequestException("targetUrl port is out of valid range");
        }

        String normalizedHost = stripBrackets(host).toLowerCase(Locale.ROOT);
        if (isBlockedHostname(normalizedHost)) {
            throw new BadRequestException("Access to local or internal hostnames is not allowed: " + host);
        }

        InetAddress[] addresses;
        try {
            addresses = dnsResolver.resolveAll(normalizedHost);
        } catch (UnknownHostException ex) {
            throw new BadRequestException("Could not resolve target host: " + host);
        }

        if (addresses == null || addresses.length == 0) {
            throw new BadRequestException("Could not resolve target host: " + host);
        }

        for (InetAddress address : addresses) {
            if (isUnsafeAddress(address)) {
                throw new BadRequestException(
                        "Target URL resolves to a restricted or private network address and is not allowed"
                );
            }
        }

        return uri.toASCIIString();
    }

    public boolean isSafeUrl(String rawUrl) {
        try {
            validateAndNormalize(rawUrl);
            return true;
        } catch (BadRequestException ex) {
            return false;
        }
    }

    private boolean isBlockedHostname(String host) {
        return host.equals("localhost")
                || host.endsWith(".localhost")
                || host.endsWith(".local")
                || host.endsWith(".internal")
                || host.equals("metadata.google.internal");
    }

    private boolean isUnsafeAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            return isUnsafeIpv4(bytes);
        }
        if (bytes.length == 16) {
            return isUnsafeIpv6(bytes);
        }
        return true;
    }

    private boolean isUnsafeIpv4(byte[] bytes) {
        int b0 = bytes[0] & 0xFF;
        int b1 = bytes[1] & 0xFF;

        if (b0 == 0) return true;                                  // 0.0.0.0/8 (unspecified / this network)
        if (b0 == 10) return true;                                 // 10.0.0.0/8 (RFC1918)
        if (b0 == 100 && (b1 >= 64 && b1 <= 127)) return true;     // 100.64.0.0/10 (CGNAT / shared address space)
        if (b0 == 127) return true;                                // 127.0.0.0/8 (loopback)
        if (b0 == 169 && b1 == 254) return true;                   // 169.254.0.0/16 (link-local & cloud IMDS)
        if (b0 == 172 && (b1 >= 16 && b1 <= 31)) return true;      // 172.16.0.0/12 (RFC1918)
        if (b0 == 192 && b1 == 168) return true;                   // 192.168.0.0/16 (RFC1918)
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return true;      // 198.18.0.0/15 (benchmarking)
        return b0 >= 224;                                          // 224.0.0.0/4 multicast + 240.0.0.0/4 reserved/broadcast
    }

    private boolean isUnsafeIpv6(byte[] bytes) {
        int first = bytes[0] & 0xFF;
        int second = bytes[1] & 0xFF;

        // Unique Local Addresses fc00::/7 (fc00:: - fdff::)
        if ((first & 0xFE) == 0xFC) {
            return true;
        }
        // Link-local fe80::/10
        if (first == 0xFE && (second & 0xC0) == 0x80) {
            return true;
        }
        // IPv4-mapped IPv6 ::ffff:a.b.c.d
        boolean ipv4Mapped = true;
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                ipv4Mapped = false;
                break;
            }
        }
        if (ipv4Mapped && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF) {
            byte[] v4 = new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
            return isUnsafeIpv4(v4);
        }
        return false;
    }

    private String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }
}
