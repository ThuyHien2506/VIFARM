package vn.vifarm.core.farm;

import javax.sql.DataSource;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.DatabasePopulatorUtils;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev")
@Order(2)
class DevDemoDataSeed implements ApplicationRunner {
    private final DataSource dataSource;

    DevDemoDataSeed(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        ResourceDatabasePopulator seed = new ResourceDatabasePopulator(
            new ClassPathResource("db/dev/seed.sql"));
        DatabasePopulatorUtils.execute(seed, dataSource);
    }
}
