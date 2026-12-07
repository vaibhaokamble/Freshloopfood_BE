package com.freshloop.settings.entity;

import java.sql.Types;
import org.hibernate.annotations.JdbcTypeCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StoreSchemaMappingTest {
    @Test
    void currencyMatchesTheDatabaseCharColumn() throws NoSuchFieldException {
        var currency = Store.class.getDeclaredField("currency");
        var jdbcType = currency.getAnnotation(JdbcTypeCode.class);

        assertThat(jdbcType).isNotNull();
        assertThat(jdbcType.value()).isEqualTo(Types.CHAR);
    }
}
