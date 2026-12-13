package vn.vifarm.core.auth;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev")
@Order(1)
class DevManagerSeed implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DevManagerSeed.class);
    private final Environment environment;
    private final AppUserRepository users;
    private final ManagerRepository managers;
    private final PasswordEncoder passwords;

    DevManagerSeed(Environment environment, AppUserRepository users,
                   ManagerRepository managers, PasswordEncoder passwords) {
        this.environment = environment;
        this.users = users;
        this.managers = managers;
        this.passwords = passwords;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        String email = environment.getProperty("VIFARM_DEV_EMAIL", "").trim();
        String password = environment.getProperty("VIFARM_DEV_PASSWORD", "");
        if (email.isEmpty() || password.isEmpty() || users.existsByEmailIgnoreCase(email)) return;
        if (password.length() < 12) throw new IllegalStateException("Dev seed password needs 12 characters");
        UUID id = UUID.randomUUID();
        users.saveAndFlush(new AppUser(id, "dev-manager-" + id.toString().substring(0, 8),
            email, passwords.encode(password), "Demo Manager"));
        managers.save(new ManagerAccount(id));
        log.info("Created local development Manager: {}", email);
    }
}
