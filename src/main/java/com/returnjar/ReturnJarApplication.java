package com.returnjar;

import com.returnjar.config.DatasourceConfigurationDiagnostics;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ReturnJarApplication {
    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(ReturnJarApplication.class);
        application.addInitializers(new DatasourceConfigurationDiagnostics());
        application.run(args);
    }
}
