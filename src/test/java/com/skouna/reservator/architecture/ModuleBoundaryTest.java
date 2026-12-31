package com.skouna.reservator.architecture;

import com.skouna.reservator.reservation.booking.ReservationLifecycle;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.File;
import java.io.IOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.AttributedElement;
import java.lang.classfile.ClassFile;
import java.lang.classfile.attribute.AnnotationDefaultAttribute;
import java.lang.classfile.attribute.RecordAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleTypeAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleTypeAnnotationsAttribute;
import java.lang.classfile.attribute.SignatureAttribute;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MethodTypeEntry;
import java.lang.classfile.constantpool.NameAndTypeEntry;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModuleBoundaryTest {

    private static final Path MAIN_SOURCE = Path.of("src", "main", "java");
    private static final Path MAIN_CLASSES = Path.of("build", "classes", "java", "main");
    private static final Path CHANGELOGS =
            Path.of("src", "main", "resources", "db", "changelog");
    private static final String BASE_PACKAGE = "com.skouna.reservator.";
    private static final Map<String, Set<String>> FORBIDDEN_MODULES = Map.of(
            "identity", Set.of("catalog", "reservation"),
            "catalog", Set.of("reservation"),
            "reservation", Set.of("identity"));
    private static final Pattern REFERENCE_TYPE = Pattern.compile("L([\\w/$]+)(?=[;<.])");

    @Test
    @DisplayName("GIVEN identity catalog and reservation modules WHEN dependencies are analyzed THEN module and persistence boundaries are enforced")
    void enforcesModuleBoundaries() throws Exception {
        var featureTypes = featureTypes();
        var violations = new ArrayList<String>();
        for (var type : featureTypes.values()) {
            var dependencies = classDependencies(type);
            var module = moduleOf(type.getName());
            for (var dependency : dependencies) {
                var targetModule = moduleOf(dependency);
                if (FORBIDDEN_MODULES.get(module).contains(targetModule)) {
                    violations.add(type.getName() + " has a forbidden module dependency on " + dependency);
                }
                var target = featureTypes.get(dependency);
                if (target != null && !module.equals(targetModule) && isPersistenceInternal(target)) {
                    violations.add(type.getName() + " accesses persistence in another module: " + dependency);
                }
            }

            if (isPersistenceInternal(type)
                    && (Modifier.isPublic(type.getModifiers()) || Modifier.isProtected(type.getModifiers()))) {
                violations.add(type.getName() + " must remain internal to its feature package");
            }
            violations.addAll(databaseViolations(type, dependencies));
        }
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a package-private feature service with direct database dependencies WHEN bytecode is checked THEN the service and its database types are reported")
    void rejectsDirectDatabaseBypasses() {
        assertThatThrownBy(() -> assertNoDirectDatabaseAccess(DatabaseBypass.class))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(DatabaseBypass.class.getName())
                .hasMessageContaining(EntityManager.class.getName())
                .hasMessageContaining(DataSource.class.getName())
                .hasMessageContaining(Connection.class.getName())
                .hasMessageContaining(JdbcTemplate.class.getName())
                .hasMessageContaining(JdbcClient.class.getName());
    }

    @Test
    @DisplayName("GIVEN a feature service using its repository WHEN bytecode is checked THEN the service passes")
    void acceptsFeatureRepositoryDependency() throws Exception {
        assertNoDirectDatabaseAccess(RepositoryBackedService.class);
    }

    @Test
    @DisplayName("GIVEN a type referenced only by an annotation WHEN bytecode is checked THEN the reference counts as a dependency")
    void detectsAnnotationOnlyDependencies() throws Exception {
        assertThat(classDependencies(ImportsReservationLifecycle.class)).contains(ReservationLifecycle.class.getName());
    }

    @Import(ReservationLifecycle.class)
    static class ImportsReservationLifecycle {
    }

    private void assertNoDirectDatabaseAccess(Class<?> type) throws IOException {
        assertThat(databaseViolations(type, classDependencies(type))).isEmpty();
    }

    private List<String> databaseViolations(Class<?> type, Set<String> dependencies) {
        if (isRepositoryOrStore(type)
                && !AnnotatedElementUtils.hasAnnotation(type, Service.class)
                && !AnnotatedElementUtils.hasAnnotation(type, Controller.class)) {
            return List.of();
        }
        return dependencies.stream()
                .filter(name -> name.startsWith("org.springframework.jdbc.")
                        || name.startsWith("java.sql.")
                        || name.startsWith("javax.sql.")
                        || name.equals("jakarta.persistence.EntityManager")
                        || name.equals("jakarta.persistence.EntityManagerFactory"))
                .map(dependency -> type.getName() + " accesses the database directly through " + dependency)
                .toList();
    }

    private Set<String> classDependencies(Class<?> type) throws IOException {
        var resource = "/" + type.getName().replace('.', '/') + ".class";
        try (var bytes = type.getResourceAsStream(resource)) {
            var model = ClassFile.of().parse(bytes.readAllBytes());
            var dependencies = new TreeSet<String>();
            for (var entry : model.constantPool()) {
                switch (entry) {
                    case ClassEntry reference -> {
                        if (reference.asInternalName().startsWith("[")) {
                            addDescriptorTypes(reference.asInternalName(), dependencies);
                        } else {
                            dependencies.add(reference.asInternalName().replace('/', '.'));
                        }
                    }
                    case NameAndTypeEntry member -> addDescriptorTypes(member.type().stringValue(), dependencies);
                    case MethodTypeEntry method -> addDescriptorTypes(method.descriptor().stringValue(), dependencies);
                    default -> {
                    }
                }
            }
            addAttributeTypes(model, dependencies);
            for (var field : model.fields()) {
                addDescriptorTypes(field.fieldType().stringValue(), dependencies);
                addAttributeTypes(field, dependencies);
            }
            for (var method : model.methods()) {
                addDescriptorTypes(method.methodType().stringValue(), dependencies);
                addAttributeTypes(method, dependencies);
                method.code().ifPresent(code -> addAttributeTypes(code, dependencies));
            }
            dependencies.remove(type.getName());
            return dependencies;
        }
    }

    private void addAttributeTypes(AttributedElement element, Set<String> dependencies) {
        for (var attribute : element.attributes()) {
            switch (attribute) {
                case SignatureAttribute signature -> addDescriptorTypes(signature.signature().stringValue(), dependencies);
                case RuntimeVisibleAnnotationsAttribute visible ->
                        visible.annotations().forEach(annotation -> addAnnotationTypes(annotation, dependencies));
                case RuntimeInvisibleAnnotationsAttribute invisible ->
                        invisible.annotations().forEach(annotation -> addAnnotationTypes(annotation, dependencies));
                case RuntimeVisibleParameterAnnotationsAttribute visible -> visible.parameterAnnotations().stream()
                        .flatMap(List::stream).forEach(annotation -> addAnnotationTypes(annotation, dependencies));
                case RuntimeInvisibleParameterAnnotationsAttribute invisible -> invisible.parameterAnnotations().stream()
                        .flatMap(List::stream).forEach(annotation -> addAnnotationTypes(annotation, dependencies));
                case RuntimeVisibleTypeAnnotationsAttribute visible ->
                        visible.annotations().forEach(annotation -> addAnnotationTypes(annotation.annotation(), dependencies));
                case RuntimeInvisibleTypeAnnotationsAttribute invisible ->
                        invisible.annotations().forEach(annotation -> addAnnotationTypes(annotation.annotation(), dependencies));
                case AnnotationDefaultAttribute defaults -> addAnnotationValueTypes(defaults.defaultValue(), dependencies);
                case RecordAttribute record ->
                        record.components().forEach(component -> addAttributeTypes(component, dependencies));
                default -> {
                }
            }
        }
    }

    private void addAnnotationTypes(Annotation annotation, Set<String> dependencies) {
        addDescriptorTypes(annotation.className().stringValue(), dependencies);
        annotation.elements().forEach(element -> addAnnotationValueTypes(element.value(), dependencies));
    }

    private void addAnnotationValueTypes(AnnotationValue value, Set<String> dependencies) {
        switch (value) {
            case AnnotationValue.OfClass type -> addDescriptorTypes(type.className().stringValue(), dependencies);
            case AnnotationValue.OfEnum constant -> addDescriptorTypes(constant.className().stringValue(), dependencies);
            case AnnotationValue.OfAnnotation nested -> addAnnotationTypes(nested.annotation(), dependencies);
            case AnnotationValue.OfArray array ->
                    array.values().forEach(item -> addAnnotationValueTypes(item, dependencies));
            default -> {
            }
        }
    }

    private void addDescriptorTypes(String descriptor, Set<String> dependencies) {
        var matches = REFERENCE_TYPE.matcher(descriptor);
        while (matches.find()) {
            dependencies.add(matches.group(1).replace('/', '.'));
        }
    }

    static class DatabaseBypass {
        private EntityManager entityManager;

        private JdbcClient jdbc(DataSource dataSource) {
            return JdbcClient.create(new JdbcTemplate(dataSource));
        }

        private Connection connection(DataSource dataSource) throws java.sql.SQLException {
            return dataSource.getConnection();
        }
    }

    static class RepositoryBackedService {
        private FeatureRepository repository;
    }

    interface FeatureRepository {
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

    private Map<String, Class<?>> featureTypes() throws IOException, ClassNotFoundException {
        var types = new TreeMap<String, Class<?>>();
        for (var module : FORBIDDEN_MODULES.keySet()) {
            var moduleClasses = MAIN_CLASSES.resolve(Path.of("com", "skouna", "reservator", module));
            try (Stream<Path> paths = Files.walk(moduleClasses)) {
                var classNames = paths.filter(path -> path.toString().endsWith(".class"))
                        .map(this::toClassName)
                        .toList();
                for (var name : classNames) {
                    types.put(name, Class.forName(name, false, getClass().getClassLoader()));
                }
            }
        }
        return types;
    }

    private String moduleOf(String type) {
        if (!type.startsWith(BASE_PACKAGE)) {
            return "";
        }
        var moduleAndType = type.substring(BASE_PACKAGE.length());
        var separator = moduleAndType.indexOf('.');
        return separator < 0 ? "" : moduleAndType.substring(0, separator);
    }

    private boolean isPersistenceInternal(Class<?> type) {
        return type.isAnnotationPresent(Entity.class) || isRepositoryOrStore(type);
    }

    private boolean isRepositoryOrStore(Class<?> type) {
        return type.getSimpleName().endsWith("Repository")
                || type.getSimpleName().endsWith("Store")
                || AnnotatedElementUtils.hasAnnotation(type, Repository.class)
                || org.springframework.data.repository.Repository.class.isAssignableFrom(type);
    }

    private String toClassName(Path classFile) {
        var relative = MAIN_CLASSES.relativize(classFile).toString();
        return relative.substring(0, relative.length() - ".class".length())
                .replace(File.separatorChar, '.');
    }
}
