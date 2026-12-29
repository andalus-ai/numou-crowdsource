package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Append-only snapshot of participant content; never updated when the current submission changes. */
@Entity
@Table(name = "crowd_submission_revision")
public class SubmissionRevisionEntity {
    @Id public UUID id;
    @Column(name = "tenant_id", nullable = false) public UUID tenantId;
    @Column(name = "submission_id", nullable = false) public UUID submissionId;
    @Column(name = "revision_number", nullable = false) public int revisionNumber;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "evidence_document_ids", nullable = false, columnDefinition = "jsonb")
    public List<String> evidenceDocumentIds;
    @Column(name = "response_text", nullable = false, columnDefinition = "text") public String responseText;
    @Column(name = "submitted_at", nullable = false) public Instant submittedAt;
}
