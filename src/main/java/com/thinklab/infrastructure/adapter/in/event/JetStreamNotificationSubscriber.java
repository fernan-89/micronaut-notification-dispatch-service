package com.thinklab.infrastructure.adapter.in.event;

import com.thinklab.kit.events.EventConsumers;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.event.ApplicationEventListener;
import io.micronaut.context.event.StartupEvent;
import jakarta.inject.Singleton;

/**
 * Hands every message of {@value #SUBJECT} to {@link UserInitiatedEventHandler}, which the welcome notification depends on. The subscription, the
 * redelivery and the messages that cannot be processed ({@code parked_events}) are the kit's (kit ADR-009).
 */
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
public class JetStreamNotificationSubscriber implements ApplicationEventListener<StartupEvent> {

    /** The broker remembers how far this consumer read by this name. */
    static final String DURABLE = "notification-dispatch-worker";
    static final String SUBJECT = "party-authentication.user.initiated";

    private final EventConsumers consumers;
    private final UserInitiatedEventHandler eventHandler;

    public JetStreamNotificationSubscriber(EventConsumers consumers, UserInitiatedEventHandler eventHandler) {
        this.consumers = consumers;
        this.eventHandler = eventHandler;
    }

    @Override
    public void onApplicationEvent(StartupEvent event) {
        consumers.subscribe(DURABLE, SUBJECT, (subject, payload) -> eventHandler.handle(payload));
    }
}
