package tech.kayys.numou.crowdsource.domain;
/** Review state, distinct from the eventual Finance payout state. */
public enum SubmissionStatus { SUBMITTED, UNDER_REVIEW, REVISION_REQUESTED, APPROVED, REJECTED, WITHDRAWN }
