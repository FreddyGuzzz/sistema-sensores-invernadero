package mx.itson.invernaderos.common.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CryptoYJwtTest {

    @Test
    void hmacSha256ValidaIntegridadYDetectaAlteraciones() {
        String clave = "clave-prueba-unitaria";
        String mensaje = "medicion.recibida|{\"sensorId\":\"AGRO-01\"}";
        String firma = CryptoUtil.hmacSha256Hex(mensaje, clave);

        assertTrue(CryptoUtil.verifyHmacHex(mensaje, firma, clave));
        assertFalse(CryptoUtil.verifyHmacHex(mensaje + "x", firma, clave));
        assertFalse(CryptoUtil.verifyHmacHex(mensaje, firma, "otra-clave"));
    }

    @Test
    void pbkdf2GeneraHashesSalteadosYVerificaCorrectamente() {
        String hash1 = CryptoUtil.hashPassword("miClaveSegura");
        String hash2 = CryptoUtil.hashPassword("miClaveSegura");

        assertNotEquals(hash1, hash2, "Cada hash debe usar un salt aleatorio distinto");
        assertTrue(CryptoUtil.verifyPassword("miClaveSegura", hash1));
        assertTrue(CryptoUtil.verifyPassword("miClaveSegura", hash2));
        assertFalse(CryptoUtil.verifyPassword("claveIncorrecta", hash1));
    }

    @Test
    void jwtValidaFirmaRolYExpiracion() {
        String secret = "llave-firma-jwt-prueba-unitaria-256bits";
        String token = JwtUtil.generarToken("admin", "ADMIN", 60, secret);

        JwtUtil.JwtClaims claims = JwtUtil.validarToken(token, secret);
        assertEquals("admin", claims.subject());
        assertEquals("ADMIN", claims.role());

        // Alterar payload invalida firma
        String[] partes = token.split("\\.");
        assertThrows(SecurityException.class, () ->
                JwtUtil.validarToken(partes[0] + "." + partes[1] + "A." + partes[2], secret));

        // Token expirado
        String expirado = JwtUtil.generarToken("admin", "ADMIN", -5, secret);
        assertThrows(SecurityException.class, () -> JwtUtil.validarToken(expirado, secret));
    }
}
