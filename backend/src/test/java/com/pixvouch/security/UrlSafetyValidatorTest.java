package com.pixvouch.security;

import com.pixvouch.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlSafetyValidatorTest {

    private final UrlSafetyValidator stubbedPublicValidator = new UrlSafetyValidator(host -> {
        if (host.equals("example.com") || host.equals("app.pixvouch.io")) {
            return new InetAddress[]{InetAddress.getByName("93.184.216.34")};
        }
        if (host.equals("dual-dns.evil.test")) {
            return new InetAddress[]{
                    InetAddress.getByName("93.184.216.34"),
                    InetAddress.getByName("10.0.0.42")
            };
        }
        return InetAddress.getAllByName(host);
    });

    @Test
    void validateAndNormalize_validPublicUrls_succeed() {
        assertThat(stubbedPublicValidator.validateAndNormalize("https://example.com/landing"))
                .isEqualTo("https://example.com/landing");
        assertThat(stubbedPublicValidator.validateAndNormalize("http://93.184.216.34/page?v=1"))
                .isEqualTo("http://93.184.216.34/page?v=1");
        assertThat(stubbedPublicValidator.validateAndNormalize("  https://app.pixvouch.io:8443/checkout  "))
                .isEqualTo("https://app.pixvouch.io:8443/checkout");
        assertThat(stubbedPublicValidator.isSafeUrl("https://example.com")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://127.0.0.1",
            "http://127.0.0.1:8080/api/v1/projects",
            "http://127.255.0.1/internal",
            "http://localhost",
            "http://localhost:8080/swagger-ui.html",
            "http://api.localhost/secret",
            "http://169.254.169.254/latest/meta-data/",
            "http://metadata.google.internal/computeMetadata/v1/",
            "file:///etc/passwd",
            "ftp://example.com/archive.zip",
            "javascript:alert(1)",
            "http://10.0.0.1/admin",
            "http://10.255.255.254/",
            "http://172.16.0.1/",
            "http://172.31.255.1/",
            "http://192.168.0.1/router",
            "http://192.168.1.100:3000/",
            "http://0.0.0.0/",
            "http://100.64.0.1/",
            "http://224.0.0.1/",
            "http://[::1]:8080/",
            "http://[fe80::1]/",
            "http://[fd00::1]/",
            "http://user:pass@example.com/",
            "https://dual-dns.evil.test/sneaky"
    })
    void validateAndNormalize_unsafeOrForbiddenUrls_throwBadRequest(String unsafeUrl) {
        assertThatThrownBy(() -> stubbedPublicValidator.validateAndNormalize(unsafeUrl))
                .isInstanceOf(BadRequestException.class);
        assertThat(stubbedPublicValidator.isSafeUrl(unsafeUrl)).isFalse();
    }

    @Test
    void validateAndNormalize_blankOrUnresolvableHost_throwsBadRequest() {
        UrlSafetyValidator failingDns = new UrlSafetyValidator(host -> {
            throw new UnknownHostException(host);
        });

        assertThatThrownBy(() -> failingDns.validateAndNormalize("   "))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> failingDns.validateAndNormalize("https://does-not-exist.invalid"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Could not resolve");
    }
}
