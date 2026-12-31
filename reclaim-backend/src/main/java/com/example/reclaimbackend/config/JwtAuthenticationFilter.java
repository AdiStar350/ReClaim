package com.example.reclaimbackend.config;

import com.example.reclaimbackend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

/**
 * Reads the Bearer token on each request and, if it is good, sets the user id.
 * A token stops working when its account is deleted or its password is reset.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String token = extractTokenFromHeader(request);

        if (token != null && jwtUtil.validateToken(token) && isCurrent(token)) {
            String userId = jwtUtil.getUserIdFromToken(token);

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                            userId,       // the user id
                            null,         // no password here
                            Collections.emptyList()  // no roles
                    );

            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }

    /** True if the account still exists and the password was not reset since. */
    private boolean isCurrent(String token) {
        int version = jwtUtil.getTokenVersion(token);
        return userRepository.findById(jwtUtil.getUserIdFromToken(token))
                .map(user -> user.getTokenVersion() == version)
                .orElse(false);
    }

    /**
     * Reads the Bearer token from the Authorization header.
     *
     * @param request the request
     * @return the token, or {@code null} if missing
     */
    private String extractTokenFromHeader(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
