package com.j2ee.tour.messaging;

import java.util.UUID;

/** Checks current token and recipient under lock before synchronous SMTP delivery. */
public interface SecurityEmailDelivery {
    void deliver(UUID eventId, UUID claimToken);
}
