package com.personal_dashboard.backend.service.connection;

import lombok.Getter;

/** A provider said no. The message is written for the user. */
@Getter
public class ConnectionException extends RuntimeException {

    /** True when only the user can fix it, by connecting again. */
    private final boolean reconnect;

    public ConnectionException(String message, boolean reconnect) {
        super(message);
        this.reconnect = reconnect;
    }
}
