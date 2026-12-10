package mx.itson.invernaderos.common.security;

import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Utilidades criptográficas: HMAC-SHA256 (integridad/autenticidad), comparación
 * en tiempo constante (anti timing-attacks) y PBKDF2WithHmacSHA256 para contraseñas.
 */
public final class CryptoUtil {
    private static final String HMAC_ALG = "HmacSHA256";
    private static final String PBKDF2_ALG = "PBKDF2WithHmacSHA256";
    private static final int PBKDF2_ITERATIONS = 65536;
    private static final int PBKDF2_KEY_BITS = 256;
    private static final SecureRandom RNG = new SecureRandom();

    private CryptoUtil() {
    }

    public static byte[] hmacSha256Bytes(byte[] data, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALG));
            return mac.doFinal(data);
        } catch (Exception e) {
            throw new RuntimeException("Error calculando HMAC-SHA256", e);
        }
    }

    public static String hmacSha256Hex(String data, String secret) {
        return toHexCompact(hmacSha256Bytes(data.getBytes(StandardCharsets.UTF_8), secret));
    }

    public static boolean verifyHmacBytes(byte[] data, byte[] expectedMac, String secret) {
        if (data == null || expectedMac == null) return false;
        byte[] actual = hmacSha256Bytes(data, secret);
        return MessageDigest.isEqual(actual, expectedMac);
    }

    public static boolean verifyHmacHex(String data, String expectedHex, String secret) {
        if (data == null || expectedHex == null) return false;
        byte[] actual = hmacSha256Hex(data, secret).getBytes(StandardCharsets.UTF_8);
        byte[] expected = expectedHex.toLowerCase().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(actual, expected);
    }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    public static String hashPassword(String password) {
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);
        byte[] hash = pbkdf2(password, salt);
        return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
    }

    public static boolean verifyPassword(String password, String storedSaltAndHash) {
        if (password == null || storedSaltAndHash == null || !storedSaltAndHash.contains(":")) return false;
        String[] parts = storedSaltAndHash.split(":", 2);
        byte[] salt = Base64.getDecoder().decode(parts[0]);
        byte[] expected = Base64.getDecoder().decode(parts[1]);
        byte[] actual = pbkdf2(password, salt);
        return MessageDigest.isEqual(actual, expected);
    }

    private static byte[] pbkdf2(String password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS);
            SecretKeyFactory skf = SecretKeyFactory.getInstance(PBKDF2_ALG);
            return skf.generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new RuntimeException("Error derivando clave PBKDF2", e);
        }
    }

    public static String toHexCompact(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
