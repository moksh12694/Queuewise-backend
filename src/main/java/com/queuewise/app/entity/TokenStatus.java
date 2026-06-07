package com.queuewise.app.entity;

/**
 * Lifecycle states for a Token.
 *
 *  WAITING     - in the queue, not yet being served
 *  IN_PROGRESS - currently being served (admin called "next")
 *  COMPLETED   - service finished successfully  (terminal)
 *  CANCELLED   - user cancelled the token        (terminal)
 *  SKIPPED     - user didn't show up, admin skipped (terminal)
 */
public enum TokenStatus {
    WAITING,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
    SKIPPED
}
