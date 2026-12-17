package com.freshloop.auth.configuration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.annotation.Configuration;
import static org.assertj.core.api.Assertions.assertThat;

class MailConfigurationTest {
    @TempDir Path directory;

    @Test void backendFolderLoadsMailSettingsFromLocalEnvFile() throws Exception {
        Files.writeString(directory.resolve(".env"),
                "FRESHLOOP_MAIL_USERNAME=sender@example.test\nFRESHLOOP_MAIL_PASSWORD=test-only-password\n");
        runProbe(false);
    }
    @Test void workspaceFolderLoadsBackendEnvFile() throws Exception {
        Files.createDirectory(directory.resolve("Freshloopfood_BE"));
        Files.writeString(directory.resolve("Freshloopfood_BE/.env"),
                "FRESHLOOP_MAIL_USERNAME=sender@example.test\nFRESHLOOP_MAIL_PASSWORD=test-only-password\n");
        runProbe(false);
    }
    @Test void processSettingsTakePrecedenceOverEnvFile() throws Exception {
        Files.writeString(directory.resolve(".env"),
                "FRESHLOOP_MAIL_USERNAME=old@example.test\nFRESHLOOP_MAIL_PASSWORD=old-test-password\n");
        runProbe(true);
    }

    private void runProbe(boolean override) throws Exception {
        var command = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(),
                "-cp", System.getProperty("java.class.path"), Probe.class.getName());
        command.directory(directory.toFile()).redirectErrorStream(true);
        for (String key : List.of("FRESHLOOP_MAIL_USERNAME", "FRESHLOOP_MAIL_PASSWORD",
                "SPRING_MAIL_USERNAME", "SPRING_MAIL_PASSWORD", "SPRING_CONFIG_IMPORT", "SPRING_CONFIG_LOCATION",
                "SPRING_CONFIG_ADDITIONAL_LOCATION", "SPRING_APPLICATION_JSON")) command.environment().remove(key);
        if (override) {
            command.environment().put("FRESHLOOP_MAIL_USERNAME", "sender@example.test");
            command.environment().put("FRESHLOOP_MAIL_PASSWORD", "test-only-password");
        }
        var process = command.start();
        assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
        var output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(process.exitValue()).withFailMessage(output).isZero();
        assertThat(output).contains("MAIL_CONFIGURATION_OK");
    }

    @Configuration(proxyBeanMethods = false)
    public static class Probe {
        public static void main(String[] args) {
            var application = new SpringApplication(Probe.class);
            application.setWebApplicationType(WebApplicationType.NONE);
            try (var context = application.run("--spring.main.banner-mode=off", "--logging.level.root=ERROR")) {
                var environment = context.getEnvironment();
                boolean valid = "sender@example.test".equals(environment.getProperty("spring.mail.username"))
                        && "test-only-password".equals(environment.getProperty("spring.mail.password"))
                        && "sender@example.test".equals(environment.getProperty("freshloop.mail.from"));
                if (!valid) throw new IllegalStateException("MAIL_SETTINGS_NOT_LOADED");
                System.out.println("MAIL_CONFIGURATION_OK");
            }
        }
    }
}
