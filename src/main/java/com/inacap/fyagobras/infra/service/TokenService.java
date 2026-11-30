package com.inacap.fyagobras.infra.service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.inacap.fyagobras.infra.exception.TokenInvalidoException;
import com.inacap.fyagobras.domain.user.Usuario;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class TokenService {
    // Llave de firma del JWT: viene de la variable de entorno JWT_SECRET, nunca del código
    @Value("${api.security.token.secret}")
    private String secret;

    // Emisor del token; si no coincide al verificar, el token se rechaza
    private static final String ISSUER = "FYAG Obras";

    // Al arrancar, falla si la llave es muy corta (mínimo 32 caracteres)
    @PostConstruct
    public void validarSecret() {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET es demasiado corto o no fue configurado (mínimo 32 caracteres). " +
                            "Define la variable de entorno JWT_SECRET con un valor largo y aleatorio."
            );
        }
    }

    // Genera un access token JWT para el usuario dado.
// Vence en 30 min y lleva el rol como claim, para que el backend sepa
// los permisos del usuario sin consultar la BD en cada request.
    public String generarToken(Usuario usuario) {
        try {
            // Paso 1: Crear el algoritmo de firma HMAC-SHA256 con la clave secreta.
            // Es la misma clave que usa verificarToken() para validar la firma.
            var algoritmo = Algorithm.HMAC256(secret);

            // Paso 2: Iniciar la construcción del token.
            return JWT.create()

                    // Paso 3: Claim "iss" (emisor): identifica a nuestra app como
                    // quien emitió el token. verificarToken() lo exige después.
                    .withIssuer(ISSUER)

                    // Paso 4: Claim "sub" (subject): aquí se usa el username del usuario.
                    // Ojo: el refresh token usa el ID como subject; mantén en mente
                    // esa diferencia al leer el subject en cada flujo.
                    .withSubject(usuario.getUsername())

                    // Paso 5: Claim personalizado "type" = "access".
                    // Marca el token como de acceso; verificarToken(token, "access")
                    // rechazará un refresh token usado en un endpoint normal.
                    .withClaim("type", "access")

                    // Paso 6: Claim personalizado "role" con el nombre del rol
                    // (ej. "ADMIN", "USER"). Permite autorizar por rol leyendo
                    // solo el token, sin ir a la BD en cada petición.
                    .withClaim("role", usuario.getRole().name())

                    // Paso 7: Claim "exp" (expiración): fecha límite de validez (30 min).
                    // Pasado ese momento, la verificación falla automáticamente.
                    .withExpiresAt(fechaExpiracionAcceso())

                    // Paso 8: Firmar el token y devolver el JWT final en formato
                    // String (header.payload.firma).
                    .sign(algoritmo);

        } catch (JWTCreationException exception) {
            // Paso 9: Si falla la creación (firma o configuración inválida),
            // se lanza una RuntimeException con la causa original para depuración.
            throw new RuntimeException("error al generar el token JWT", exception);
        }
    }
    // Genera un refresh token JWT para el usuario dado.
// Vence en 8 h y solo debe aceptarse en /login/actualizar-token
// (el claim "type" = "refresh" lo distingue del access token).
    public String generarRefreshToken(Usuario usuario) {
        try {
            // Paso 1: Crear el algoritmo de firma HMAC-SHA256 con la clave secreta.
            // Es la misma clave que usa verificarToken() para validar la firma.
            var algoritmo = Algorithm.HMAC256(secret);

            // Paso 2: Iniciar la construcción del token.
            return JWT.create()

                    // Paso 3: Claim "iss" (emisor): identifica a nuestra app como
                    // quien emitió el token. verificarToken() lo exige después.
                    .withIssuer(ISSUER)

                    // Paso 4: Claim "sub" (subject): el ID del usuario dueño del token.
                    // Se guarda como String porque el estándar JWT lo define así.
                    .withSubject(usuario.getId().toString())

                    // Paso 5: Claim personalizado "type" = "refresh".
                    // Marca el token como de refresco; verificarToken(token, "refresh")
                    // rechazará cualquier token con otro valor (ej. "access").
                    .withClaim("type", "refresh")

                    // Paso 6: Claim "exp" (expiración): fecha límite de validez (8 h).
                    // Pasado ese momento, la verificación falla automáticamente.
                    .withExpiresAt(fechaExpiracionRefresh())

                    // Paso 7: Firmar el token con el algoritmo y devolver el JWT
                    // final en formato String (header.payload.firma).
                    .sign(algoritmo);

        } catch (JWTCreationException exception) {
            // Paso 8: Si falla la creación (por ejemplo, firma o configuración
            // inválida), se lanza una RuntimeException con la causa original
            // para facilitar la depuración.
            throw new RuntimeException("Error al generar el refresh token JWT", exception);
        }
    }

    // Verifica un token JWT: firma, expiración, issuer y tipo de token
// (access o refresh). Retorna el token decodificado si todo es válido.
    public DecodedJWT verificarToken(String tokenJWT, String tipoEsperado) {
        try {
            // Paso 1: Crear el algoritmo de firma HMAC-SHA256 con la clave secreta.
            // Debe ser la MISMA clave con la que se firmó el token al generarlo;
            // si no coincide, la verificación de firma falla.
            var algoritmo = Algorithm.HMAC256(secret);

            // Paso 2: Construir el verificador con las reglas que el token debe cumplir.
            return JWT.require(algoritmo)

                    // Paso 3: Exigir que el claim "iss" (emisor) sea el de nuestra app.
                    // Descarta tokens firmados por otro sistema, aunque la firma sea válida.
                    .withIssuer(ISSUER)

                    // Paso 4: Exigir que el claim personalizado "type" sea el esperado
                    // ("access" o "refresh"). Evita usar un refresh token como access
                    // token (o al revés) en un endpoint que no corresponde.
                    .withClaim("type", tipoEsperado)

                    // Paso 5: Construir el verificador con todas las reglas anteriores.
                    // La expiración ("exp") se valida automáticamente por defecto.
                    .build()

                    // Paso 6: Ejecutar la verificación sobre el token recibido.
                    // Comprueba: firma, expiración, issuer y claim "type".
                    // Si todo es correcto, devuelve el token decodificado
                    // (permite leer subject, claims, etc.).
                    .verify(tokenJWT);

        } catch (JWTVerificationException exception) {
            // Paso 7: Si falla cualquier validación (firma inválida, token expirado,
            // issuer incorrecto, tipo distinto o formato malformado), la librería
            // lanza JWTVerificationException. La envolvemos en nuestra excepción
            // propia para que el manejador global responda 401/403 de forma
            // consistente, conservando la causa original para depuración.
            throw new TokenInvalidoException("Token JWT inválido o expirado", exception);
        }
    }

    // Devuelve el username del token de acceso (lanza excepción si es inválido)
    public String getSubject(String tokenJWT) {
        return verificarToken(tokenJWT, "access").getSubject();
    }

    private Instant fechaExpiracionAcceso() {
        return Instant.now().plus(30, ChronoUnit.MINUTES);
    }

    private Instant fechaExpiracionRefresh() {
        return Instant.now().plus(8, ChronoUnit.HOURS);
    }
}