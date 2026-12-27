package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tech.kayys.numou.crowdsource.domain.SubmissionStatus;

@Entity
@Table(name = "crowd_submission")
public class SubmissionEntity {
    @EmbeddedId public TenantScopedId key;
    @Column(name = "task_id", nullable = false) public UUID taskId;
    @Column(name = "participant_party_id", nullable = false, length = 160) public String participantPartyId;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "evidence_document_ids", nullable = false, columnDefinition = "jsonb")
    public List<String> evidenceDocumentIds;
    @Column(name = "response_text", nullable = false, columnDefinition = "text") public String responseText;
    @Column(name = "submitted_at", nullable = false) public Instant submittedAt;
    @Column(name = "updated_at", nullable = false) public Instant updatedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32) public SubmissionStatus status;
    @Column(name = "review_note", columnDefinition = "text") public String reviewNote;
    @Column(name = "reviewer_party_id", length = 160) public String reviewerPartyId;
    @Column(name = "revision_number", nullable = false) public int revisionNumber;
    @Version
    @Column(name = "row_version", nullable = false) public long rowVersion;
}
