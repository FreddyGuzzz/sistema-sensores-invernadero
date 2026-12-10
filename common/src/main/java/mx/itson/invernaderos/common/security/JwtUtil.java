package mx.itson.invernaderos.common.security;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * Implementación estándar RFC 7519 de JSON Web Tokens (JWT) firmados con HS256 (HMAC-SHA256).
 */
public final class JwtUtil {
    private static final Base64.Encoder B64_URL_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_URL_DEC = Base64.getUrlDecoder();

    private JwtUtil() {
    }

    public record JwtClaims(String subject, String role, long expiresAtEpochSec) {}

    public static String generarToken(String username, String role, long ttlSeconds, String secret) {
        long now = Instant.now().getEpochSecond();
        long exp = now + ttlSeconds;

        String headerJson = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
        JsonObject payload = new JsonObject();
        payload.addProperty("sub", username);
        payload.addProperty("role", role);
        payload.addProperty("iat", now);
        payload.addProperty("exp", exp);

        String headerB64 = B64_URL_ENC.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
        String payloadB64 = B64_URL_ENC.encodeToString(payload.toString().getBytes(StandardCharsets.UTF_8));
        String signingInput = headerB64 + "." + payloadB64;

        byte[] sigBytes = CryptoUtil.hmacSha256Bytes(signingInput.getBytes(StandardCharsets.UTF_8), secret);
        String sigB64 = B64_URL_ENC.encodeToString(sigBytes);
        return signingInput + "." + sigB64;
    }

    public static JwtClaims validarToken(String token, String secret) {
        if (token == null || token.isBlank()) {
            throw new SecurityException("Token JWT ausente");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new SecurityException("Formato JWT inválido");
        }
        String signingInput = parts[0] + "." + parts[1];
        byte[] expectedSig = CryptoUtil.hmacSha256Bytes(signingInput.getBytes(StandardCharsets.UTF_8), secret);
        byte[] providedSig;
        try {
            providedSig = B64_URL_DEC.decode(parts[2]);
        } catch (IllegalArgumentException e) {
            throw new SecurityException("Firma Base64URL corrupta");
        }
        if (!MessageDigest.isEqual(expectedSig, providedSig)) {
            throw new SecurityException("Firma JWT inválida (posible manipulación)");
        }

        String payloadJson = new String(B64_URL_DEC.decode(parts[1]), StandardCharsets.UTF_8);
        JsonObject payload = JsonParser.parseString(payloadJson).getAsJsonObject();
        long exp = payload.get("exp").getAsLong();
        if (Instant.now().getEpochSecond() > exp) {
            throw new SecurityException("Token JWT expirado");
        }
        return new JwtClaims(payload.get("sub").getAsString(), payload.get("role").getAsString(), exp);
    }
}
