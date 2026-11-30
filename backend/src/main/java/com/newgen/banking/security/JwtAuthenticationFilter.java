package com.newgen.banking.security;

import com.newgen.banking.model.AppUser;
import com.newgen.banking.repository.AppUserRepository;
import com.newgen.banking.repository.RevokedJwtRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Validates incoming Bearer JWTs, checks revocation, active user status, and token version,
 * and populates the stateless Spring SecurityContext.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final AppUserRepository appUserRepository;
    private final RevokedJwtRepository revokedJwtRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            AppUserRepository appUserRepository,
            RevokedJwtRepository revokedJwtRepository) {
        this.jwtService = jwtService;
        this.appUserRepository = appUserRepository;
        this.revokedJwtRepository = revokedJwtRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            log.warn("Rejected empty Bearer token");
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        }

        try {
            Claims claims = jwtService.parseAndValidate(token);
            Long userId = jwtService.extractUserId(claims);
            String jti = jwtService.extractJti(claims);
            String tokenRole = jwtService.extractRole(claims);
            long tokenVersion = jwtService.extractTokenVersion(claims);

            if (revokedJwtRepository.existsByJti(jti)) {
                log.warn("Rejected revoked JWT userId={}", userId);
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            AppUser user = appUserRepository.findById(userId).orElse(null);
            if (user == null) {
                log.warn("Rejected JWT for non-existent userId={}", userId);
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            if (!"ACTIVE".equals(user.getStatus())) {
                log.warn("Rejected JWT for inactive userId={} status={}", userId, user.getStatus());
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            if (user.getTokenVersion() != tokenVersion) {
                log.warn("Rejected JWT with stale token version userId={}", userId);
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            Long customerId = user.getCustomer() != null ? user.getCustomer().getId() : null;
            String authorityRole = user.getRole() != null ? user.getRole() : tokenRole;
            AuthenticatedUserPrincipal principal =
                    new AuthenticatedUserPrincipal(user.getId(), customerId, authorityRole);

            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    principal,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + authorityRole))
            );
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            log.debug("Authenticated JWT context userId={} role={}", user.getId(), authorityRole);
        } catch (ExpiredJwtException ex) {
            log.warn("Rejected expired JWT");
            SecurityContextHolder.clearContext();
        } catch (JwtException | IllegalArgumentException ex) {
            log.warn("Rejected invalid JWT");
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}
