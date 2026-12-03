package com.shadowbase.backend.service;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.DockerClientFactory;

import com.shadowbase.backend.TestcontainersConfiguration;
import com.shadowbase.backend.dto.MigrationAnalysisRequest;
import com.shadowbase.backend.dto.MigrationAnalysisResponse;

/**
 * Checks that Spring builds MigrationAnalysisServiceImpl with its real helpers
 * (ColumnUsageTracker and SqlAstAnalysisService), not with the empty no-argument
 * constructor that unit tests use. If the wrong constructor were chosen, the
 * "heavily queried column" check would silently stop working.
 *
 * Starts the whole application like BackendApplicationTests (MySQL in a Testcontainer),
 * so it only runs when Docker is available.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@EnabledIf("isDockerAvailable")
class MigrationAnalysisWiringTest {

    @Autowired
    private MigrationAnalysisService migrationAnalysisService;

    @Autowired
    private ColumnUsageTracker columnUsageTracker;

    static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Exception e) {
            return false;
        }
    }

    // The tracker is shared by the whole application; clear our 100 fake usages so other
    // tests that reuse the same Spring context start clean.
    @AfterEach
    void resetUsage() {
        columnUsageTracker.reset();
    }

    @Test
    void springInjectsTheRealHelpers() {
        // Unwrap a possible Spring proxy, then read the private fields set by the constructor.
        Object target = AopTestUtils.getTargetObject(migrationAnalysisService);
        assertNotNull(ReflectionTestUtils.getField(target, "columnUsageTracker"),
                "ColumnUsageTracker was not injected: Spring used the wrong constructor");
        assertNotNull(ReflectionTestUtils.getField(target, "sqlAstAnalysisService"),
                "SqlAstAnalysisService (JSqlParser) was not injected: Spring used the wrong constructor");
    }

    @Test
    void droppingAHeavilyQueriedColumnIsCritical() {
        // Pretend live traffic used customers.email 100 times (above the default threshold of 10).
        columnUsageTracker.recordColumnAccess("customers", "email", 100);

        MigrationAnalysisResponse response = migrationAnalysisService.analyzeMigration(
                new MigrationAnalysisRequest("ALTER TABLE customers DROP COLUMN email;"));

        assertTrue(response.getFindings().stream()
                        .anyMatch(f -> "DROPPED_HEAVILY_QUERIED_COLUMN".equals(f.getRule())),
                "Expected a DROPPED_HEAVILY_QUERIED_COLUMN finding, got: " + response.getFindings());
    }
}
