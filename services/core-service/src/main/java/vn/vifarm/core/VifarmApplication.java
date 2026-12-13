package vn.vifarm.core;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
public class VifarmApplication {
    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(VifarmApplication.class, args);
        if (context.getEnvironment().getProperty(
                "vifarm.database.setup-and-exit", Boolean.class, false)) {
            context.close();
        }
    }
}
