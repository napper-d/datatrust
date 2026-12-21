package com.example.datatrust.executor.hive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HiveSqlTest {

    @Test
    void rendersEachParameterWithItsSqlType() {
        assertThat(HiveSql.literal(null)).isEqualTo("NULL");
        assertThat(HiveSql.literal(true)).isEqualTo("true");
        assertThat(HiveSql.literal(2010)).isEqualTo("2010");
        assertThat(HiveSql.literal(4.0)).isEqualTo("4.0");
        assertThat(HiveSql.literal(new BigDecimal("4.30"))).isEqualTo("4.30");
        assertThat(HiveSql.literal("month")).isEqualTo("'month'");
        assertThat(HiveSql.literal("Alfred Hitchcock")).isEqualTo("'Alfred Hitchcock'");
    }

    @Test
    void escapesQuotesAndBackslashesSoAParameterCannotBreakOutOfItsLiteral() {
        String rendered = HiveSql.render("SELECT 1 WHERE name = {name}",
                Map.of("name", "x' OR '1'='1"));

        assertThat(rendered).isEqualTo("SELECT 1 WHERE name = 'x\\' OR \\'1\\'=\\'1'");
        assertThat(HiveSql.literal("a\\b")).isEqualTo("'a\\\\b'");
    }

    @Test
    void missingOptionalParametersRenderAsNullAndExtraParametersAreIgnored() {
        String rendered = HiveSql.render(
                "SELECT * FROM t WHERE ({person_id} IS NULL OR id = {person_id}) AND strict = {strict}",
                Map.of("strict", true, "unused", "ignored"));

        assertThat(rendered).isEqualTo(
                "SELECT * FROM t WHERE (NULL IS NULL OR id = NULL) AND strict = true");
    }

    @Test
    void readOnlyGuardAcceptsSelectAndWithWithTrailingSemicolonAndComments() {
        assertThat(HiveSql.readOnlySingleStatement("  -- header\nSELECT 1 AS x;  "))
                .isEqualTo("-- header\nSELECT 1 AS x");
        assertThat(HiveSql.readOnlySingleStatement("WITH t AS (SELECT 1 AS x) SELECT * FROM t"))
                .isEqualTo("WITH t AS (SELECT 1 AS x) SELECT * FROM t");
        // 字符串/注释里的分号和关键字不算语句分隔符
        assertThat(HiveSql.readOnlySingleStatement("SELECT ';DROP TABLE x;' AS s FROM t"))
                .isEqualTo("SELECT ';DROP TABLE x;' AS s FROM t");
        assertThat(HiveSql.readOnlySingleStatement("SELECT 1 /* ; DROP TABLE x; */ AS x"))
                .isEqualTo("SELECT 1 /* ; DROP TABLE x; */ AS x");
    }

    @Test
    void readOnlyGuardRejectsDmlDdlAndMultipleStatements() {
        assertThatThrownBy(() -> HiveSql.readOnlySingleStatement("DROP TABLE movie_dw.review"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HiveSql.readOnlySingleStatement("SELECT 1; DROP TABLE movie_dw.review"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HiveSql.readOnlySingleStatement("SELECT 1; SELECT 2"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HiveSql.readOnlySingleStatement("WITH t AS (SELECT 1 AS x) INSERT INTO x SELECT * FROM t"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HiveSql.readOnlySingleStatement("  "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
