package com.inacap.fyagobras.infra.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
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
 * <p>Aplica un bucket independiente a cada IP. El máximo de solicitudes y la
 * ventana de tiempo se configuran con las propiedades
 * {@code app.ratelimit.login.max-intentos} y {@code app.ratelimit.login.ventana-minutos}.</p>
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    /** Solicitudes de login permitidas por IP dentro de la ventana. */
    @Value("${app.ratelimit.login.max-intentos:15}")
    private int maxIntentos;

    /** Duración de la ventana en minutos. */
    @Value("${app.ratelimit.login.ventana-minutos:1}")
    private int ventanaMinutos;

    /** Buckets de consumo asociados a las direcciones IP observadas. */
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /** Crea el limitador para una nueva dirección IP. */
    private Bucket crearBucket() {
        Bandwidth limite = Bandwidth.builder()
                .capacity(maxIntentos)
                .refillIntervally(maxIntentos, Duration.ofMinutes(ventanaMinutos))
                .build();
        return Bucket.builder().addLimit(limite).build();
    }

    /** Obtiene el bucket existente o crea uno para la IP indicada. */
    private Bucket obtenerBucket(String ip) {
        return buckets.computeIfAbsent(ip, k -> crearBucket());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        // Solo /login tiene límite; /login/actualizar-token no (equals exacto).
        String path = request.getServletPath();
        if (!path.equals("/login")) {
            filterChain.doFilter(request, response);
            return;
        }

        // IP del cliente: detrás de un proxy viene en X-Forwarded-For.
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty()) {
            ip = request.getRemoteAddr();
        }

        Bucket bucket = obtenerBucket(ip);

        if (bucket.tryConsume(1)) {
            filterChain.doFilter(request, response);
        } else {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("application/problem+json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(
                    "{\"status\":429,\"detail\":\"Demasiados intentos. Espera " + ventanaMinutos + " minutos.\"}");
        }
    }
}