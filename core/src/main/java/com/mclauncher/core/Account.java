package com.mclauncher.core;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Player identity passed to the game. Only offline mode exists for now;
 * Microsoft login will add a second factory method that fills in a real access token.
 */
public final class Account {
    public final String name;
    public final String uuid;
    public final String accessToken;
    public final String userType;

    public Account(String name, String uuid, String accessToken, String userType) {
        this.name = name;
        this.uuid = uuid;
        this.accessToken = accessToken;
        this.userType = userType;
    }

    public static Account offline(String name) {
        UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        return new Account(name, id.toString(), "0", "legacy");
    }
}
