package vn.vifarm.core.auth;

import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CurrentManager {
    private final AppUserRepository users;
    private final ManagerRepository managers;

    CurrentManager(AppUserRepository users, ManagerRepository managers) {
        this.users = users;
        this.managers = managers;
    }

    public UUID id(Principal principal) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        AppUser user = users.findByEmailIgnoreCase(principal.getName())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!managers.existsById(user.id)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return user.id;
    }
}
