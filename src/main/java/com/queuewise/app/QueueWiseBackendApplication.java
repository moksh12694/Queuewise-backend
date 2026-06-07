package com.queuewise.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the QueueWise backend.
 *
 * @SpringBootApplication is a meta-annotation that bundles three things:
 *   1. @Configuration          - marks this class as a source of bean definitions.
 *   2. @EnableAutoConfiguration- tells Spring Boot to auto-configure beans
 *                                based on the libraries it finds on the classpath
 *                                (e.g. it sees the Postgres driver and wires up
 *                                a DataSource, sees Web jar and starts Tomcat).
 *   3. @ComponentScan          - scans this package and all sub-packages
 *                                for @Component / @Service / @Controller / @Repository
 *                                classes and registers them as Spring beans.
 *
 * Because this class lives in com.queuewise.app, Spring will scan
 * com.queuewise.app.controller, .service, .repository, etc. automatically.
 */
@SpringBootApplication
public class QueueWiseBackendApplication {

    public static void main(String[] args) {
        // SpringApplication.run() does a LOT under the hood:
        //  - reads application.properties
        //  - creates the ApplicationContext (the bean container)
        //  - scans the classpath and instantiates beans
        //  - starts the embedded Tomcat server on the configured port
        SpringApplication.run(QueueWiseBackendApplication.class, args);
    }
}
