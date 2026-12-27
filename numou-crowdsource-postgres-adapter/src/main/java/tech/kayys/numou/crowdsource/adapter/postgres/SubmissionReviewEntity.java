package tech.kayys.numou.crowdsource.adapter.postgres;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import tech.kayys.numou.crowdsource.domain.SubmissionStatus;

/** Append-only decision history. Application roles should have INSERT/SELECT, not UPDATE/DELETE. */
@Entity
@Table(name = "crowd_submission_review")
public class SubmissionReviewEntity {
    @Id public UUID id;
    @Column(name = "tenant_id", nullable = false) public UUID tenantId;
    @Column(name = "submission_id", nullable = false) public UUID submissionId;
    @Column(name = "revision_number", nullable = false) public int revisionNumber;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32) public SubmissionStatus decision;
    @Column(nullable = false, columnDefinition = "text") public String feedback;
    @Column(name = "reviewer_party_id", nullable = false, length = 160) public String reviewerPartyId;
    @Column(name = "reviewed_at", nullable = false) public Instant reviewedAt;
}
