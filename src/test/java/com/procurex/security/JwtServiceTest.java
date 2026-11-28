package com.procurex.security;

import com.procurex.entity.Role;
import com.procurex.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    // 64-byte secret (512 bits)
    private static final String VALID_64_BYTE_SECRET =
            "1234567890123456789012345678901234567890123456789012345678901234";

    @Test
    void nullSecretShouldThrowIllegalStateException() {
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> new JwtService(null)
        );
        assertEquals("JWT_SECRET environment variable is missing or empty", ex.getMessage());
    }

    @Test
    void blankSecretShouldThrowIllegalStateException() {
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> new JwtService("   ")
        );
        assertEquals("JWT_SECRET environment variable is missing or empty", ex.getMessage());
    }

    @Test
    void emptySecretShouldThrowIllegalStateException() {
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> new JwtService("")
        );
        assertEquals("JWT_SECRET environment variable is missing or empty", ex.getMessage());
    }

    @Test
    void secretUnder64BytesShouldThrowIllegalArgumentException() {
        // 32-byte secret (256 bits)
        String shortSecret32 = "12345678901234567890123456789012";
        IllegalArgumentException ex32 = assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(shortSecret32)
        );
        assertEquals("JWT_SECRET must contain at least 64 bytes for HS512 signing", ex32.getMessage());

        // 63-byte secret (504 bits)
        String shortSecret63 = "123456789012345678901234567890123456789012345678901234567890123";
        IllegalArgumentException ex63 = assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(shortSecret63)
        );
        assertEquals("JWT_SECRET must contain at least 64 bytes for HS512 signing", ex63.getMessage());
    }

    @Test
    void validSecret64BytesOrMoreShouldSucceed() {
        JwtService jwtService = new JwtService(VALID_64_BYTE_SECRET);
        assertNotNull(jwtService.getSecretKey());
        assertEquals("HmacSHA512", jwtService.getSecretKey().getAlgorithm());
    }

    @Test
    void generateTokenShouldProduceValidHs512TokenWithExpectedClaims() {
        JwtService jwtService = new JwtService(VALID_64_BYTE_SECRET);

        User user = new User();
        user.setName("Test Bidder");
        user.setEmail("testbidder@example.com");
        user.setRole(Role.BIDDER);

        String token = jwtService.generateToken(user);
        assertNotNull(token);
        assertFalse(token.isBlank());

        // Validate token structure and claims using the secret key
        Jws<Claims> parsedClaims = Jwts.parser()
                .verifyWith(jwtService.getSecretKey())
                .build()
                .parseSignedClaims(token);

        assertEquals("testbidder@example.com", parsedClaims.getPayload().getSubject());
        assertEquals("ROLE_BIDDER", parsedClaims.getPayload().get("role"));
        assertEquals("HS512", parsedClaims.getHeader().getAlgorithm());
        assertNotNull(parsedClaims.getPayload().getIssuedAt());
        assertNotNull(parsedClaims.getPayload().getExpiration());
    }
}
