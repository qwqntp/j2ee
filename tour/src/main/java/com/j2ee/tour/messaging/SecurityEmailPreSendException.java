package com.j2ee.tour.messaging;

/** Guaranteed to have occurred before invoking SMTP. Never retains sensitive causes. */
public class SecurityEmailPreSendException extends RuntimeException {
    public SecurityEmailPreSendException() { super("Security email preparation failed"); }
}
