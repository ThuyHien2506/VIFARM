package vn.vifarm.core.auth;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final CurrentManager currentManager;
    private final AppUserRepository users;
    private final AuthenticationManager authenticationManager;
    private final HttpSessionSecurityContextRepository securityContexts =
        new HttpSessionSecurityContextRepository();

    AuthController(CurrentManager currentManager, AppUserRepository users,
                   AuthenticationManager authenticationManager) {
        this.currentManager = currentManager;
        this.users = users;
        this.authenticationManager = authenticationManager;
    }

    record ManagerView(UUID id, String email, String fullName, String role) {}
    record LoginRequest(String email, String password) {}
    record CsrfView(String token) {}

    @GetMapping("/csrf")
    @Operation(summary = "Get a CSRF token for browser requests")
    CsrfView csrf(CsrfToken token) {
        return new CsrfView(token.getToken());
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in a Manager using a server-side session")
    ManagerView login(@RequestBody LoginRequest credentials, HttpServletRequest request,
                      HttpServletResponse response) {
        if (credentials == null || credentials.email() == null || credentials.password() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email and password are required");
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(credentials.email(), credentials.password()));
        } catch (AuthenticationException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        HttpSession session = request.getSession(false);
        if (session == null) request.getSession(true);
        else request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContexts.saveContext(context, request, response);
        return managerView(authentication);
    }

    @PostMapping("/logout")
    @Operation(summary = "Invalidate the Manager session")
    void logout(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        response.addHeader(HttpHeaders.SET_COOKIE,
            ResponseCookie.from("JSESSIONID", "").path("/").httpOnly(true)
                .sameSite("Lax").maxAge(0).build().toString());
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    @Operation(summary = "Get the authenticated Manager")
    ManagerView me(Principal principal) {
        return managerView(principal);
    }

    private ManagerView managerView(Principal principal) {
        UUID id = currentManager.id(principal);
        AppUser user = users.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return new ManagerView(user.id, user.email, user.fullName, "MANAGER");
    }
}
