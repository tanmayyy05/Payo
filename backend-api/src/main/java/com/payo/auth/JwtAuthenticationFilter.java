package com.payo.auth;

import com.payo.users.UserAccount;
import com.payo.users.UserAccountRepository;
import com.payo.users.UserStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserAccountRepository userAccountRepository;

    public JwtAuthenticationFilter(JwtService jwtService, UserAccountRepository userAccountRepository) {
        this.jwtService = jwtService;
        this.userAccountRepository = userAccountRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            jwtService.verifyToken(token).ifPresent(authUser -> {
                UserAccount current = userAccountRepository.findById(authUser.userId()).orElse(null);
                if (current != null && current.getStatus() == UserStatus.ACTIVE) {
                    var authority = new SimpleGrantedAuthority("ROLE_" + current.getRole().name());
                    var principal = new AuthenticatedUser(
                            current.getId(),
                            current.getPublicId(),
                            current.getEmailNormalized(),
                            current.getRole()
                    );
                    var authentication = new UsernamePasswordAuthenticationToken(
                            principal,
                            null,
                            List.of(authority)
                    );
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            });
        }
        filterChain.doFilter(request, response);
    }
}
