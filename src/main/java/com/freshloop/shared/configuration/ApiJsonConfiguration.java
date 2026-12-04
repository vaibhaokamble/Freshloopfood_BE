package com.freshloop.shared.configuration;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;

@Configuration
public class ApiJsonConfiguration {
    @Bean
    JsonMapperBuilderCustomizer enforceRequestTypes() {
        return builder -> builder.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .withCoercionConfig(LogicalType.Integer, configuration ->
                        configuration.setCoercion(CoercionInputShape.String, CoercionAction.Fail))
                .withCoercionConfig(LogicalType.Textual, configuration -> {
                    configuration.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail);
                    configuration.setCoercion(CoercionInputShape.Float, CoercionAction.Fail);
                    configuration.setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
                });
    }
}
