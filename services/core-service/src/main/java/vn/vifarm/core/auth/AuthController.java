package vn.vifarm.core.auth;

import io.swagger.v3.oas.annotations.Operation;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final CurrentManager currentManager;
    private final AppUserRepository users;

    AuthController(CurrentManager currentManager, AppUserRepository users) {
        this.currentManager = currentManager;
        this.users = users;
    }

    record ManagerView(UUID id, String email, String fullName, String role) {}

    @GetMapping("/me")
    @Transactional(readOnly = true)
    @Operation(summary = "Get the authenticated Manager")
    ManagerView me(Principal principal) {
        UUID id = currentManager.id(principal);
        AppUser user = users.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return new ManagerView(user.id, user.email, user.fullName, "MANAGER");
    }
}
