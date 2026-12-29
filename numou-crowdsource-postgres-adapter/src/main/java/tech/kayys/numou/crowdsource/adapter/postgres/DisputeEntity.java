package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tech.kayys.numou.crowdsource.domain.DisputeOutcome;
import tech.kayys.numou.crowdsource.domain.DisputeStatus;

@Entity
@Table(name = "crowd_submission_dispute")
public class DisputeEntity {
    @EmbeddedId public TenantScopedId key;
    @Column(name = "submission_id", nullable = false) public java.util.UUID submissionId;
    @Column(name = "submission_revision", nullable = false) public int submissionRevision;
    @Column(name = "appellant_party_id", nullable = false, length = 160) public String appellantPartyId;
    @Column(name = "original_reviewer_party_id", nullable = false, length = 160) public String originalReviewerPartyId;
    @Column(nullable = false, columnDefinition = "text") public String reason;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "evidence_document_ids", nullable = false, columnDefinition = "jsonb")
    public List<String> evidenceDocumentIds;
    @Column(name = "opened_at", nullable = false) public Instant openedAt;
    @Column(name = "resolution_deadline", nullable = false) public Instant resolutionDeadline;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) public DisputeStatus status;
    @Column(name = "adjudicator_party_id", length = 160) public String adjudicatorPartyId;
    @Enumerated(EnumType.STRING) @Column(length = 24) public DisputeOutcome outcome;
    @Column(name = "resolution_note", columnDefinition = "text") public String resolutionNote;
    @Column(name = "resolved_at") public Instant resolvedAt;
}
