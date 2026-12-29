package com.thinklab.infrastructure.adapter.in.event;

import com.thinklab.kit.events.EventConsumers;
import com.thinklab.kit.events.EventHandler;
import io.micronaut.context.event.StartupEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JetStreamNotificationSubscriberTest {

    @Test
    @DisplayName("subscribes at startup, under the name the broker already knows, and hands the message over")
    void subscribes() {
        EventConsumers consumers = mock(EventConsumers.class);
        UserInitiatedEventHandler eventHandler = mock(UserInitiatedEventHandler.class);
        ArgumentCaptor<EventHandler> subscribed = ArgumentCaptor.forClass(EventHandler.class);

        new JetStreamNotificationSubscriber(consumers, eventHandler).onApplicationEvent(mock(StartupEvent.class));

        verify(consumers).subscribe(eq("notification-dispatch-worker"), eq("party-authentication.user.initiated"), subscribed.capture());
        when(eventHandler.handle("{}")).thenReturn(Mono.empty());
        StepVerifier.create(subscribed.getValue().handle("thinklab.x", "{}")).verifyComplete();
        verify(eventHandler).handle("{}");
    }
}
