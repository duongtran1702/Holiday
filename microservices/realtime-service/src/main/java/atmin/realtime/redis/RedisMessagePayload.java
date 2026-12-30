package atmin.realtime.redis;

import java.io.Serializable;

public record RedisMessagePayload(
        String destination,
        Object payload
) implements Serializable {}
