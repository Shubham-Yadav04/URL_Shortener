package com.example.Url_Shortener.Filter;

import com.example.Url_Shortener.Services.CustomUserDetailService;
import com.example.Url_Shortener.Services.JwtService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class AuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
private final  CustomUserDetailService customUserDetailService;

    public AuthFilter(JwtService jwtService,
                   CustomUserDetailService customUserDetailService) {
            this.jwtService = jwtService;
            this.customUserDetailService=customUserDetailService;
        }
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return HttpMethod.OPTIONS.matches(request.getMethod())
                || path.equals("/user/signup")
                || path.equals("/user/login")
                || path.equals("/user/csrf")
                || path.equals("/user/refresh")
                || path.startsWith("/oauth2/")
                || path.startsWith("/login/oauth2/")
                || path.startsWith("/r/")
                || (path.equals("/verify") && HttpMethod.POST.matches(request.getMethod()));
    }
        @Override
        protected void doFilterInternal(HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain)
            throws ServletException, IOException {

            String accessToken = null;
            if (request.getCookies() != null) {
                for (Cookie cookie : request.getCookies()) {
                    if ("accessToken".equals(cookie.getName())) {
                        accessToken = cookie.getValue();
                    }
                }
            }
            if (accessToken != null) {
                String email = null;
                try {
                    if ("access".equals(jwtService.extractTokenType(accessToken))) {
                        email = jwtService.extractEmail(accessToken);
                    }
                } catch (JwtException | IllegalArgumentException invalidToken) {
                    SecurityContextHolder.clearContext();
                }
                if (email != null) {
                    setAuthentication(email, request);
                    filterChain.doFilter(request, response);
                    return;
                }
            }

            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized: Invalid or expired tokens");
        }
        private void setAuthentication(String email, HttpServletRequest request) {
            UserDetails userDetails =
                    customUserDetailService.loadUserByUsername(email);
            UsernamePasswordAuthenticationToken authToken =
                    new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            userDetails.getAuthorities()
                    );

            authToken.setDetails(new org.springframework.security.web.authentication.WebAuthenticationDetailsSource()
                    .buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authToken);
        }
}
