package com.inacap.fyagobras.infra.security;

import com.inacap.fyagobras.domain.user.repository.UsuarioRepository;
import com.inacap.fyagobras.infra.service.TokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Filtro JWT que valida la identidad del usuario en cada solicitud protegida.
 *
 * <p>Extrae el token Bearer, lo valida, consulta el usuario en la base de datos
 * y carga sus autoridades en el contexto de Spring Security. También aplica
 * las restricciones para cuentas desactivadas o con cambio de contraseña
 * pendiente.</p>
 */
@Component
public class SecurityFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(SecurityFilter.class);

    @Autowired
    private UsuarioRepository repository;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ErrorSeguridadHandler errorSeguridadHandler;

    /**
     * Procesa una solicitud y establece la autenticación si el JWT y el usuario
     * son válidos.
     *
     * @param request solicitud HTTP actual
     * @param response respuesta HTTP que puede recibir un error de seguridad
     * @param filterChain cadena de filtros restante
     * @throws ServletException si falla un filtro posterior
     * @throws IOException si ocurre un error de entrada o salida
     */
// Filtro de autenticación JWT: se ejecuta una vez por request, antes de llegar
// al controlador. Decide si la request queda autenticada en Spring Security
// o se corta con 401/403.
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        // Paso 1: Leer método HTTP y ruta de la request para decidir si se filtra.
        String method = request.getMethod();
        String path = request.getRequestURI();

        // Paso 2: Saltar rutas públicas y preflight CORS.
        // - OPTIONS: los navegadores lo envían sin token antes de la request real.
        // - /login...: incluye login y /login/actualizar-token, que no usan access token.
        // Se continúa la cadena sin autenticar y se corta el método con return.
        if ("OPTIONS".equalsIgnoreCase(method)
                || path.startsWith("/login")) {
            filterChain.doFilter(request, response);
            return;
        }

        // Paso 3: Extraer el token del header (normalmente "Authorization: Bearer ...").
        var tokenJWT = recuperarToken(request);

        // Paso 4: Ruta protegida sin token: responder 401 y cortar la cadena.
        if (tokenJWT == null) {
            errorSeguridadHandler.escribir(response, 401, "No autenticado");
            return;
        }

        try {
            // Paso 5: Validar el token y obtener el subject (username).
            // Aquí se verifican firma, expiración, issuer y tipo; si algo falla,
            // lanza excepción y se va al catch.
            var subject = tokenService.getSubject(tokenJWT);

            // Paso 6: Buscar al usuario en BD en cada request. Más costoso que confiar
            // solo en el token, pero desactivar una cuenta o cambiar su rol
            // se aplica de inmediato.
            var usuarioOpt = repository.findByUsername(subject);

            // Paso 7: Token válido pero usuario inexistente (ej. eliminado): 401.
            if (usuarioOpt.isEmpty()) {
                errorSeguridadHandler.escribir(response, 401, "No autenticado");
                return;
            }
            var usuario = usuarioOpt.get();

            // Paso 8: Cuenta desactivada: 401, aunque el token siga vigente.
            if (!usuario.isEnabled()) {
                errorSeguridadHandler.escribir(response, 401, "No autenticado");
                return;
            }

            // Paso 9: Si tiene contraseña temporal, solo se permiten las rutas de
            // ver perfil y cambiar clave (permitidaConCambioPendiente). El resto: 403.
            // Es 403 y no 401 porque SÍ está autenticado, pero no autorizado aún.
            if (usuario.isDebeCambiarPassword() && !permitidaConCambioPendiente(method, path)) {
                errorSeguridadHandler.escribir(response, 403, "Debe cambiar su contraseña antes de continuar");
                return;
            }

            // Paso 10: Todos los chequeos pasaron: registrar la autenticación en el
            // contexto de Spring Security. Los roles salen de getAuthorities() (BD),
            // por eso @PreAuthorize/hasRole funcionan con el rol actual.
            var authentication = new UsernamePasswordAuthenticationToken(usuario, null, usuario.getAuthorities());
            SecurityContextHolder.getContext().setAuthentication(authentication);

        } catch (Exception e) {
            // Paso 11: Cualquier fallo al validar el token (firma inválida, expirado,
            // issuer o tipo incorrecto, formato malformado) responde 401.
            // Se loguea en nivel debug para no llenar los logs en producción.
            log.debug("Token JWT inválido o expirado: {}", e.getMessage());
            errorSeguridadHandler.escribir(response, 401, "Token inválido o expirado");
            return;
        }

        // Paso 12: Request autenticada: continuar con el siguiente filtro / controlador.
        filterChain.doFilter(request, response);
    }
    // Extrae el token del header "Authorization: Bearer <token>"
    /**
     * Extrae el token desde el encabezado {@code Authorization: Bearer ...}.
     *
     * @param request solicitud cuyo encabezado se consultará
     * @return token JWT sin el prefijo {@code Bearer }, o {@code null} si falta
     */
    private String recuperarToken(HttpServletRequest request) {
        var authorizationHeader = request.getHeader("Authorization");
        if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")) {
            return authorizationHeader.replace("Bearer ", "");
        }
        return null;
    }

    // Únicas rutas permitidas mientras el usuario tenga contraseña temporal
    /**
     * Indica si la ruta está permitida mientras se exige cambiar la contraseña.
     *
     * @param method método HTTP de la solicitud
     * @param path ruta solicitada
     * @return {@code true} para consultar el perfil o actualizar la contraseña
     */
    private boolean permitidaConCambioPendiente(String method, String path) {
        return ("GET".equals(method) && path.equals("/usuarios/me"))
                || ("PATCH".equals(method) && path.equals("/usuarios/me/password"));
    }

}