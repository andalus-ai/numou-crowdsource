package tech.kayys.numou.crowdsource.adapter.postgres;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Exercises the versioned schema against a real PostgreSQL engine.
 * These tests validate database constraints and transaction semantics;
 * Hibernate Reactive adapter behavior is covered by a separate test layer.
 */
@Testcontainers(disabledWithoutDocker = true)
class CrowdsourcePostgresSchemaTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("crowdsource")
                    .withUsername("crowdsource")
                    .withPassword("crowdsource");

    private static final UUID TENANT_A = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID TENANT_B = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeAll
    static void migrate() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    @Test
    void compositeForeignKeyRejectsCrossTenantTaskCampaignReference() throws Exception {
        UUID campaignId = UUID.randomUUID();
        insertCampaign(TENANT_A, campaignId);
        try (Connection connection = connection()) {
            SQLException failure = assertThrows(SQLException.class, () -> {
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO crowd_task
                        (id, tenant_id, campaign_id, title, description, capacity, reward_policy_id,
                         opens_at, closes_at, status)
                        VALUES (?, ?, ?, 'Task', '', 1, 'policy-v1', ?, ?, 'OPEN')
                        """)) {
                    statement.setObject(1, UUID.randomUUID());
                    statement.setObject(2, TENANT_B);
                    statement.setObject(3, campaignId);
                    statement.setObject(4, NOW);
                    statement.setObject(5, NOW.plusSeconds(3600));
                    statement.executeUpdate();
                }
            });
            assertEquals("23503", failure.getSQLState());
        }
    }

    @Test
    void activeParticipantAndTenantIdempotencyAreUnique() throws Exception {
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        insertCampaign(TENANT_A, campaignId);
        insertTask(TENANT_A, taskId, campaignId, 2);

        insertAssignment(TENANT_A, UUID.randomUUID(), taskId, "party-1", "claim-key-1");
        SQLException activeDuplicate = assertThrows(SQLException.class,
                () -> insertAssignment(TENANT_A, UUID.randomUUID(), taskId, "party-1", "claim-key-2"));
        assertEquals("23505", activeDuplicate.getSQLState());

        SQLException idempotencyDuplicate = assertThrows(SQLException.class,
                () -> insertAssignment(TENANT_A, UUID.randomUUID(), taskId, "party-2", "claim-key-1"));
        assertEquals("23505", idempotencyDuplicate.getSQLState());
    }

    @Test
    void outboxIdempotencyIsTenantScopedAndUnique() throws Exception {
        UUID submissionId = UUID.randomUUID();
        insertOutbox(TENANT_A, UUID.randomUUID(), submissionId,
                "crowdsource:reward-eligibility:submission:" + submissionId);
        SQLException duplicate = assertThrows(SQLException.class,
                () -> insertOutbox(TENANT_A, UUID.randomUUID(), submissionId,
                        "crowdsource:reward-eligibility:submission:" + submissionId));
        assertEquals("23505", duplicate.getSQLState());

        // The same stable key is valid in another tenant; tenant isolation is part of the key.
        insertOutbox(TENANT_B, UUID.randomUUID(), submissionId,
                "crowdsource:reward-eligibility:submission:" + submissionId);
    }

    @Test
    void approvalAndOutboxWritesRollbackAsOneTransaction() throws Exception {
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        insertCampaign(TENANT_A, campaignId);
        insertTask(TENANT_A, taskId, campaignId, 1);

        try (Connection connection = connection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement submission = connection.prepareStatement("""
                        INSERT INTO crowd_submission
                        (id, tenant_id, task_id, participant_party_id, evidence_document_ids,
                         response_text, submitted_at, updated_at, status, reviewer_party_id)
                        VALUES (?, ?, ?, 'party-rollback', '["doc-1"]'::jsonb,
                                '', ?, ?, 'APPROVED', 'reviewer-1')
                        """)) {
                    submission.setObject(1, submissionId);
                    submission.setObject(2, TENANT_A);
                    submission.setObject(3, taskId);
                    submission.setObject(4, NOW);
                    submission.setObject(5, NOW);
                    submission.executeUpdate();
                }
                insertOutbox(connection, TENANT_A, eventId, submissionId,
                        "crowdsource:reward-eligibility:submission:" + submissionId);
            } finally {
                connection.rollback();
            }
        }

        assertEquals(0, count("crowd_submission", TENANT_A, submissionId));
        assertEquals(0, count("crowd_outbox_event", TENANT_A, eventId));
    }

    @Test
    void deadLetterReplayAuditFieldsArePersistedAndConstrained() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        insertOutbox(TENANT_A, eventId, aggregateId, "dead-letter-replay:" + eventId);

        try (Connection connection = connection();
             PreparedStatement update = connection.prepareStatement("""
                     UPDATE crowd_outbox_event
                        SET dead_lettered_at = ?, attempt_count = 12, replay_count = 1,
                            last_replayed_at = ?, last_replayed_by = 'ops-user'
                      WHERE tenant_id = ? AND id = ?
                     """)) {
            update.setObject(1, NOW);
            update.setObject(2, NOW.plusSeconds(30));
            update.setObject(3, TENANT_A);
            update.setObject(4, eventId);
            assertEquals(1, update.executeUpdate());
        }

        try (Connection connection = connection();
             PreparedStatement select = connection.prepareStatement("""
                     SELECT replay_count, last_replayed_at, last_replayed_by
                       FROM crowd_outbox_event WHERE tenant_id = ? AND id = ?
                     """)) {
            select.setObject(1, TENANT_A);
            select.setObject(2, eventId);
            try (var result = select.executeQuery()) {
                result.next();
                assertEquals(1, result.getInt("replay_count"));
                assertEquals("ops-user", result.getString("last_replayed_by"));
                assertEquals(NOW.plusSeconds(30), result.getTimestamp("last_replayed_at").toInstant());
            }
        }

        SQLException auditPairViolation = assertThrows(SQLException.class, () -> {
            try (Connection connection = connection();
                 PreparedStatement update = connection.prepareStatement("""
                         UPDATE crowd_outbox_event SET last_replayed_at = NULL
                          WHERE tenant_id = ? AND id = ?
                         """)) {
                update.setObject(1, TENANT_A);
                update.setObject(2, eventId);
                update.executeUpdate();
            }
        });
        assertEquals("23514", auditPairViolation.getSQLState());
    }
    @Test
    void submissionRevisionSnapshotsAreImmutableAndTenantScoped() throws Exception {
        UUID campaignId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        UUID submissionId = UUID.randomUUID();
        insertCampaign(TENANT_A, campaignId);
        insertTask(TENANT_A, taskId, campaignId, 1);

        try (Connection connection = connection();
             PreparedStatement submission = connection.prepareStatement("""
                     INSERT INTO crowd_submission
                     (id, tenant_id, task_id, participant_party_id, evidence_document_ids,
                      response_text, submitted_at, updated_at, status, revision_number)
                     VALUES (?, ?, ?, 'party-revision', '["doc-v1"]'::jsonb,
                             'first response', ?, ?, 'REVISION_REQUESTED', 1)
                     """)) {
            submission.setObject(1, submissionId);
            submission.setObject(2, TENANT_A);
            submission.setObject(3, taskId);
            submission.setObject(4, NOW);
            submission.setObject(5, NOW);
            submission.executeUpdate();
        }

        insertSubmissionRevision(TENANT_A, submissionId, 1, "[\"doc-v1\"]", "first response", NOW);
        try (Connection connection = connection();
             PreparedStatement update = connection.prepareStatement("""
                     UPDATE crowd_submission
                        SET evidence_document_ids = '["doc-v2"]'::jsonb,
                            response_text = 'revised response', revision_number = 2
                      WHERE tenant_id = ? AND id = ?
                     """)) {
            update.setObject(1, TENANT_A);
            update.setObject(2, submissionId);
            assertEquals(1, update.executeUpdate());
        }
        insertSubmissionRevision(TENANT_A, submissionId, 2, "[\"doc-v2\"]", "revised response", NOW.plusSeconds(60));

        try (Connection connection = connection();
             PreparedStatement query = connection.prepareStatement("""
                     SELECT revision_number, evidence_document_ids::text, response_text
                       FROM crowd_submission_revision
                      WHERE tenant_id = ? AND submission_id = ?
                      ORDER BY revision_number
                     """)) {
            query.setObject(1, TENANT_A);
            query.setObject(2, submissionId);
            try (var rows = query.executeQuery()) {
                rows.next();
                assertEquals(1, rows.getInt("revision_number"));
                assertEquals("[\"doc-v1\"]", rows.getString("evidence_document_ids"));
                assertEquals("first response", rows.getString("response_text"));
                rows.next();
                assertEquals(2, rows.getInt("revision_number"));
                assertEquals("[\"doc-v2\"]", rows.getString("evidence_document_ids"));
                assertEquals("revised response", rows.getString("response_text"));
            }
        }

        SQLException duplicateRevision = assertThrows(SQLException.class,
                () -> insertSubmissionRevision(TENANT_A, submissionId, 2, "[\"doc-other\"]", "duplicate", NOW));
        assertEquals("23505", duplicateRevision.getSQLState());

        SQLException crossTenantReference = assertThrows(SQLException.class,
                () -> insertSubmissionRevision(TENANT_B, submissionId, 1, "[\"doc-x\"]", "wrong tenant", NOW));
        assertEquals("23503", crossTenantReference.getSQLState());
    }

    private static void insertSubmissionRevision(UUID tenant, UUID submissionId, int revision,
            String evidenceJson, String response, Instant submittedAt) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO crowd_submission_revision
                     (id, tenant_id, submission_id, revision_number, evidence_document_ids, response_text, submitted_at)
                     VALUES (?, ?, ?, ?, ?::jsonb, ?, ?)
                     """)) {
            statement.setObject(1, UUID.randomUUID());
            statement.setObject(2, tenant);
            statement.setObject(3, submissionId);
            statement.setInt(4, revision);
            statement.setString(5, evidenceJson);
            statement.setString(6, response);
            statement.setObject(7, submittedAt);
            statement.executeUpdate();
        }
    }

    private static void insertCampaign(UUID tenant, UUID campaignId) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO crowd_campaign
                     (id, tenant_id, owner_party_id, title, description, starts_at, ends_at,
                      created_at, updated_at, status)
                     VALUES (?, ?, 'owner-party', 'Campaign', '', ?, ?, ?, ?, 'PUBLISHED')
                     """)) {
            statement.setObject(1, campaignId);
            statement.setObject(2, tenant);
            statement.setObject(3, NOW);
            statement.setObject(4, NOW.plusSeconds(7200));
            statement.setObject(5, NOW);
            statement.setObject(6, NOW);
            statement.executeUpdate();
        }
    }

    private static void insertTask(UUID tenant, UUID taskId, UUID campaignId, int capacity) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO crowd_task
                     (id, tenant_id, campaign_id, title, description, capacity, reward_policy_id,
                      opens_at, closes_at, status)
                     VALUES (?, ?, ?, 'Task', '', ?, 'policy-v1', ?, ?, 'OPEN')
                     """)) {
            statement.setObject(1, taskId);
            statement.setObject(2, tenant);
            statement.setObject(3, campaignId);
            statement.setInt(4, capacity);
            statement.setObject(5, NOW);
            statement.setObject(6, NOW.plusSeconds(3600));
            statement.executeUpdate();
        }
    }

    private static void insertAssignment(UUID tenant, UUID id, UUID taskId,
            String participant, String idempotencyKey) throws SQLException {
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO crowd_task_assignment
                     (id, tenant_id, task_id, participant_party_id, idempotency_key,
                      claimed_at, expires_at, status, updated_at)
                     VALUES (?, ?, ?, ?, ?, ?, ?, 'CLAIMED', ?)
                     """)) {
            statement.setObject(1, id);
            statement.setObject(2, tenant);
            statement.setObject(3, taskId);
            statement.setString(4, participant);
            statement.setString(5, idempotencyKey);
            statement.setObject(6, NOW);
            statement.setObject(7, NOW.plusSeconds(1800));
            statement.setObject(8, NOW);
            statement.executeUpdate();
        }
    }

    private static void insertOutbox(UUID tenant, UUID eventId, UUID aggregateId,
            String idempotencyKey) throws SQLException {
        try (Connection connection = connection()) {
            insertOutbox(connection, tenant, eventId, aggregateId, idempotencyKey);
        }
    }

    private static void insertOutbox(Connection connection, UUID tenant, UUID eventId,
            UUID aggregateId, String idempotencyKey) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO crowd_outbox_event
                (id, tenant_id, aggregate_type, aggregate_id, event_type, event_version,
                 idempotency_key, payload, occurred_at, available_at)
                VALUES (?, ?, 'CROWD_SUBMISSION', ?, 'crowdsource.reward-eligibility.approved',
                        1, ?, jsonb_build_object('submissionId', ?), ?, ?)
                """)) {
            statement.setObject(1, eventId);
            statement.setObject(2, tenant);
            statement.setObject(3, aggregateId);
            statement.setString(4, idempotencyKey);
            statement.setString(5, aggregateId.toString());
            statement.setObject(6, NOW);
            statement.setObject(7, NOW);
            statement.executeUpdate();
        }
    }

    private static long count(String table, UUID tenant, UUID id) throws SQLException {
        // Table names are test constants, never user-controlled input.
        try (Connection connection = connection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT count(*) FROM " + table + " WHERE tenant_id = ? AND id = ?")) {
            statement.setObject(1, tenant);
            statement.setObject(2, id);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
