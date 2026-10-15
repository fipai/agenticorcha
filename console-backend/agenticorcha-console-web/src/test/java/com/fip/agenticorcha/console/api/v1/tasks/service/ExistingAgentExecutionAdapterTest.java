package com.fip.agenticorcha.console.api.v1.tasks.service;

import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskDefinition;
import com.fip.chatbot.schedule.service.StructuredTaskExecutionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExistingAgentExecutionAdapterTest {
    @Mock StructuredTaskExecutionService executionService;
    @InjectMocks ExistingAgentExecutionAdapter adapter;

    @Test
    void mapsLegacyExecutionExceptionToFailedTaskResult() {
        TaskDefinition task = new TaskDefinition();
        task.setTenantId("default-tenant");
        task.setName("销售日报");
        task.setGoal("生成日报");
        task.setAgentId("sales-agent");
        when(executionService.execute(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new IllegalStateException("runtime unavailable"));

        var result = adapter.execute(task, UUID.randomUUID());

        assertEquals("FAILED", result.status());
        assertEquals("EXECUTION_ERROR", result.errorCode());
    }
}
