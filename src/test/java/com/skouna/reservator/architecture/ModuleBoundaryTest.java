package com.skouna.reservator.architecture;

import jakarta.persistence.Entity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ModuleBoundaryTest {

    private static final Path MAIN_SOURCE = Path.of("src", "main", "java");
    private static final Path MAIN_CLASSES = Path.of("build", "classes", "java", "main");
    private static final Path CHANGELOGS =
            Path.of("src", "main", "resources", "db", "changelog");

    @Test
    @DisplayName("GIVEN identity catalog and reservation modules WHEN dependencies are analyzed THEN module and persistence boundaries are enforced")
    void enforcesModuleBoundaries() throws Exception {
        assertSourceHasNoDependency(
                "identity",
                List.of(
                        "com.skouna.reservator.catalog",
                        "com.skouna.reservator.reservation"));
        assertSourceHasNoDependency(
                "catalog",
                List.of("com.skouna.reservator.reservation"));
        assertSourceHasNoDependency(
                "reservation",
                List.of("com.skouna.reservator.identity"));

        assertFeaturePersistenceInternalsArePackagePrivate("identity");
        assertFeaturePersistenceInternalsArePackagePrivate("catalog");
        assertFeaturePersistenceInternalsArePackagePrivate("reservation");
    }

    @Test
    @DisplayName("GIVEN the accepted modular domain WHEN source and migrations are analyzed THEN legacy APIs and persistence models are absent")
    void rejectsLegacyApisAndPersistenceModels() throws IOException {
        assertThat(List.of(
                        MAIN_SOURCE.resolve(
                                Path.of("com", "skouna", "reservator", "vendor")),
                        MAIN_SOURCE.resolve(
                                Path.of("com", "skouna", "reservator", "court")),
                        MAIN_SOURCE.resolve(
                                Path.of("com", "skouna", "reservator", "schedule"))))
                .noneMatch(this::containsJavaSource);
        assertThat(List.of(
                        MAIN_SOURCE.resolve(Path.of(
                                "com",
                                "skouna",
                                "reservator",
                                "reservation",
                                "ReservationController.java")),
                        CHANGELOGS.resolve("001-create-vendor-table.sql"),
                        CHANGELOGS.resolve("002-create-schedule-tables.sql"),
                        CHANGELOGS.resolve("003-create-court-table.sql"),
                        CHANGELOGS.resolve("004-create-reservation-table.sql"),
                        Path.of("docker", "docker-compose.loadtest.yml"),
                        Path.of("docker", "prometheus", "prometheus.yml")))
                .noneMatch(Files::exists);
        assertThat(containsFile(Path.of("load-tests"))).isFalse();
        assertThat(Files.readString(Path.of("settings.gradle")))
                .doesNotContain("load-tests");
    }

    private boolean containsJavaSource(Path directory) {
        if (Files.notExists(directory)) {
            return false;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            return paths.anyMatch(path -> path.toString().endsWith(".java"));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to inspect " + directory, exception);
        }
    }

    private boolean containsFile(Path directory) {
        if (Files.notExists(directory)) {
            return false;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            return paths.anyMatch(Files::isRegularFile);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to inspect " + directory, exception);
        }
    }

    private void assertSourceHasNoDependency(
            String module,
            List<String> forbiddenPackages) throws IOException {
        var moduleSource = MAIN_SOURCE.resolve(
                Path.of("com", "skouna", "reservator", module));
        try (Stream<Path> paths = Files.walk(moduleSource)) {
            var violations = paths
                    .filter(path -> path.toString().endsWith(".java"))
                    .flatMap(path -> forbiddenReferences(path, forbiddenPackages))
                    .toList();
            assertThat(violations)
                    .as("%s module must not depend on downstream modules", module)
                    .isEmpty();
        }
    }

    private Stream<String> forbiddenReferences(
            Path source,
            List<String> forbiddenPackages) {
        try {
            var content = Files.readString(source);
            return forbiddenPackages.stream()
                    .filter(content::contains)
                    .map(forbidden -> source + " -> " + forbidden);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to inspect " + source, exception);
        }
    }

    private void assertFeaturePersistenceInternalsArePackagePrivate(String module)
            throws IOException, ClassNotFoundException {
        var moduleClasses = MAIN_CLASSES.resolve(
                Path.of("com", "skouna", "reservator", module));
        try (Stream<Path> paths = Files.walk(moduleClasses)) {
            var classFiles = paths
                    .filter(path -> path.toString().endsWith(".class"))
                    .filter(path -> !path.getFileName().toString().contains("$"))
                    .filter(path -> !path.getParent().equals(moduleClasses))
                    .toList();
            for (var classFile : classFiles) {
                var type = Class.forName(toClassName(classFile));
                if (type.isAnnotationPresent(Entity.class)
                        || type.getSimpleName().endsWith("Repository")) {
                    assertThat(Modifier.isPublic(type.getModifiers()))
                            .as("%s must remain internal to its feature package", type.getName())
                            .isFalse();
                }
            }
        }
    }

    private String toClassName(Path classFile) {
        var relative = MAIN_CLASSES.relativize(classFile).toString();
        return relative
                .substring(0, relative.length() - ".class".length())
                .replace('\\', '.')
                .replace('/', '.');
    }
}
