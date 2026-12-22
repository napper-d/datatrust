package com.example.datatrust.agent;

import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import java.util.UUID;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Service;

/** Shared submission path for manual runs and the analysis loop. */
@Service
class AgentRuns {
    private final AgentRepository store;
    private final JmsTemplate queue;

    AgentRuns(AgentRepository store, JmsTemplate queue) {
        this.store=store;
        this.queue=queue;
    }

    AgentRepository.Run submit(UUID planId, Boolean adaptive, UUID id) {
        if (store.queue(id,planId,adaptive)) {
            try { queue.convertAndSend(AgentWorker.QUEUE,id.toString()); }
            catch (RuntimeException ex) { store.stop(id,"FAILED"); throw ex; }
        }
        var run=store.run(id);
        if (!run.planId().equals(planId)) throw new ApiException(ErrorCode.STATE_CONFLICT,"请求编号已用于另一个计划。");
        return run;
    }

    record View(@com.fasterxml.jackson.annotation.JsonUnwrapped AgentRepository.Run run, ResultAnswer.View answer) {}

    View present(AgentRepository.Run run) {
        var answer="DONE".equals(run.status()) ? new ResultAnswer(store.plan(run.planId()).plan(),run).view() : null;
        return new View(run,answer);
    }
}
