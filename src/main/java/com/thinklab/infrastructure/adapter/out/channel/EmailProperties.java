package com.thinklab.infrastructure.adapter.out.channel;

import io.micronaut.context.annotation.ConfigurationProperties;
import io.micronaut.core.annotation.Nullable;

/**
 * Binds {@code thinklab.notifications.email.*}. Off by default: no channel is registered until it is enabled.
 *
 * @param security how the connection is protected; {@code NONE} is only for a relay on the same machine or for a test double
 * @param from     the address the messages come from
 */
@ConfigurationProperties("thinklab.notifications.email")
public record EmailProperties(boolean enabled, String host, int port, Security security, @Nullable String username, @Nullable String password, String from) {

    public enum Security { STARTTLS, TLS, NONE }
}
