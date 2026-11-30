package com.inacap.fyagobras.infra.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limita por dirección IP las solicitudes de inicio de sesión para reducir
 * ataques de fuerza bruta.
 *
 * <p>Aplica un bucket independiente a cada IP y permite como máximo cinco
 * solicitudes cada 15 minutos en la ruta {@code /login}.</p>
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    /** Buckets de consumo asociados a las direcciones IP observadas. */
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /**
     * Crea el limitador para una nueva dirección IP.
     *
     * @return bucket con capacidad para cinco solicitudes cada 15 minutos
     */
    private Bucket crearBucket() {
        Bandwidth limite = Bandwidth.builder()
                .capacity(5)
                .refillIntervally(5, Duration.ofMinutes(15))
                .build();
        return Bucket.builder().addLimit(limite).build();
    }

    /**
     * Obtiene el bucket existente o crea uno para la IP indicada.
     *
     * @param ip dirección IP del cliente
     * @return bucket asociado a la IP
     */
    private Bucket obtenerBucket(String ip) {
        return buckets.computeIfAbsent(ip, k -> crearBucket());
    }

    /**
     * Aplica el límite únicamente a {@code /login}; las demás solicitudes
     * continúan por la cadena sin consumir tokens.
     *
     * @param request solicitud HTTP actual
     * @param response respuesta HTTP que puede recibir el rechazo
     * @param filterChain cadena de filtros restante
     * @throws ServletException si falla un filtro posterior
     * @throws IOException si ocurre un error de entrada o salida
     */
    // Filtro de rate limiting: limita los intentos de login por IP para frenar
// ataques de fuerza bruta. Se ejecuta una vez por request, antes del controlador.
    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        // Paso 1: Obtener la ruta de la request (sin contexto ni query params).
        String path = request.getServletPath();

        // Paso 2: Aplicar el límite SOLO a /login. Cualquier otra ruta pasa directo
        // al siguiente filtro y se corta el método con return.
        // Nota: equals exacto, así /login/actualizar-token NO tiene rate limit.
        if (!path.equals("/login")) {
            filterChain.doFilter(request, response);
            return;
        }

        // Paso 3: Identificar al cliente por su IP. Detrás de un proxy (ej. Nginx),
        // getRemoteAddr() devolvería la IP del proxy, así que primero se mira
        // el header X-Forwarded-For, que lleva la IP original del cliente.
        String ip = request.getHeader("X-Forwarded-For");

        // Paso 4: Si no hay header (conexión directa, sin proxy), usar la IP
        // de la conexión.
        if (ip == null || ip.isEmpty()) {
            ip = request.getRemoteAddr();
        }

        // Paso 5: Obtener el "bucket" de esta IP (algoritmo token bucket de Bucket4j).
        // Cada IP tiene su propio cubo de tokens que se recarga con el tiempo.
        Bucket bucket = obtenerBucket(ip);

        // Paso 6: Intentar consumir 1 token. Cada intento de login cuesta un token.
        if (bucket.tryConsume(1)) {
            // Paso 7: Había token disponible: dejar pasar la request al login.
            filterChain.doFilter(request, response);
        } else {
            // Paso 8: Cubo vacío: responder 429 (Too Many Requests) y NO continuar
            // la cadena, así la request nunca llega al controlador de login.
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());

            // Paso 9: Mismo formato (problem+json) que el resto de errores de la API,
            // para que el frontend maneje todos los errores igual.
            response.setContentType("application/problem+json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"status\":429,\"detail\":\"Demasiados intentos. Espera 15 minutos.\"}");
        }
    }
}