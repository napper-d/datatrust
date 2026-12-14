package com.example.datatrust.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 未指定 packId 时的选择规则：只有唯一候选才替用户选。
 */
class PackLocatorTest {

    @Test
    void picksTheOnlyCandidateWhenNoneIsGiven() {
        assertThat(PackLocator.choosePackId(null, List.of("movie-dw"))).isEqualTo("movie-dw");
        assertThat(PackLocator.choosePackId("  ", List.of("movie-dw"))).isEqualTo("movie-dw");
    }

    @Test
    void refusesToGuessWhenSeveralCandidatesExist() {
        assertThatThrownBy(() -> PackLocator.choosePackId(null, List.of("alpha", "beta")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("alpha")
                .hasMessageContaining("beta");
    }

    @Test
    void returnsNullWhenNothingIsAvailable() {
        assertThat(PackLocator.choosePackId(null, List.of())).isNull();
    }

    @Test
    void explicitIdWinsOverDiscovery() {
        assertThat(PackLocator.choosePackId("beta", List.of("alpha", "beta"))).isEqualTo("beta");
    }

    @Test
    void rejectsPathTraversalInExplicitId() {
        assertThatThrownBy(() -> PackLocator.choosePackId("../..", List.of("alpha")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("非法 packId");
    }
}
