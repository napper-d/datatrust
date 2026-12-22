package com.example.datatrust.executor.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryRequest;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.neo4j.driver.AccessMode;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.TransactionConfig;
import org.neo4j.driver.exceptions.ServiceUnavailableException;

class Neo4jQueryExecutorTest {
    private final Neo4jConnections connections = mock(Neo4jConnections.class);
    private final Driver driver = mock(Driver.class);
    private final Neo4jQueryExecutor executor =
            new Neo4jQueryExecutor(connections, new ExecutorProperties(0, 0));

    @Test
    void passesReadModeAndTimeoutToDriverAndClosesSessionOnFailure() {
        when(connections.driver("neo4j")).thenReturn(driver);
        Session session = mock(Session.class);
        when(driver.session(any(SessionConfig.class))).thenReturn(session);
        when(session.beginTransaction(any(TransactionConfig.class))).thenThrow(new ServiceUnavailableException("offline"));
        var request = new QueryRequest("B01", "neo4j", "CYPHER", "RETURN 1", Map.of(), 2345, 1);
        assertThatThrownBy(() -> executor.execute(request)).isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("B01").hasMessageContaining("NEO4J_CONNECTION").hasCauseInstanceOf(ServiceUnavailableException.class);
        var mode = ArgumentCaptor.forClass(SessionConfig.class);
        var config = ArgumentCaptor.forClass(TransactionConfig.class);
        verify(driver).session(mode.capture());
        verify(session).beginTransaction(config.capture());
        verify(session).close();
        assertThat(mode.getValue().defaultAccessMode()).isEqualTo(AccessMode.READ);
        assertThat(config.getValue().timeout()).isEqualTo(Duration.ofMillis(2345));
    }

    @Test
    void rejectsWrongLanguageBeforeOpeningSession() {
        var request = new QueryRequest("X", "neo4j", "SQL", "SELECT 1", Map.of(), 0, 0);
        assertThatThrownBy(() -> executor.execute(request)).isInstanceOf(QueryExecutionException.class);
        verifyNoInteractions(connections);
        verifyNoInteractions(driver);
    }
}
