package com.autohub.common.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenProviderTest {

    private static final String TEST_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    private JwtTokenProvider jwtTokenProvider;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider();
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtSecret", TEST_SECRET);
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtExpirationInMs", 86400000L);
    }

    @Test
    @DisplayName("Sinh JWT hợp lệ và giải mã chính xác userId, email, role")
    void generateAndParseValidToken() {
        String token = jwtTokenProvider.generateToken(5L, "khachhang@autohub.vn", "Nguyễn Văn A", "ROLE_CUSTOMER");

        assertNotNull(token);
        assertTrue(jwtTokenProvider.validateToken(token));
        assertEquals("khachhang@autohub.vn", jwtTokenProvider.getUsernameFromJWT(token));
        assertEquals("ROLE_CUSTOMER", jwtTokenProvider.getRoleFromJWT(token));
        assertEquals(5L, jwtTokenProvider.getUserIdFromJWT(token));
    }

    @Test
    @DisplayName("Từ chối JWT khi đã hết hạn")
    void rejectExpiredToken() {
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtExpirationInMs", -1000L);
        String expiredToken = jwtTokenProvider.generateToken(5L, "khachhang@autohub.vn", "Nguyễn Văn A", "ROLE_CUSTOMER");

        assertFalse(jwtTokenProvider.validateToken(expiredToken));
        assertNull(jwtTokenProvider.getRoleFromJWT(expiredToken));
    }

    @Test
    @DisplayName("Từ chối JWT sai chữ ký hoặc định dạng không hợp lệ")
    void rejectTamperedOrMalformedToken() {
        String token = jwtTokenProvider.generateToken(1L, "admin@autohub.vn", "Admin", "ROLE_ADMIN");
        String tamperedToken = token.substring(0, token.length() - 4) + "xxxx";

        assertFalse(jwtTokenProvider.validateToken(tamperedToken));
        assertFalse(jwtTokenProvider.validateToken("not.a.jwt"));
        assertNull(jwtTokenProvider.getUserIdFromJWT("not.a.jwt"));
    }
}
