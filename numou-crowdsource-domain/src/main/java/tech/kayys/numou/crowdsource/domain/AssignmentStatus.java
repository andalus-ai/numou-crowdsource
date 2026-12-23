package tech.kayys.numou.crowdsource.domain;
/** Participation lifecycle; reward payment is deliberately outside this state machine. */
public enum AssignmentStatus { CLAIMED, SUBMITTED, COMPLETED, RELEASED, EXPIRED }
