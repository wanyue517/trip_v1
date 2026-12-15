package com.qinglv.trip.infrastructure.gateway;

import java.util.Optional;

/**
 * Extension point implemented by the database-backed admin config service so
 * OpenAiCompatibleModelGateway can hot-swap models without restarting the JVM.
 */
public interface AiModelRuntimeConfigProvider {
    Optional<AiModelRuntimeConfig> getActiveConfig();
}
