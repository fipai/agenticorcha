package com.fip.agenticorcha.console.api.v1.tasks;

import com.fip.agenticorcha.console.api.v1.tasks.domain.DeliverableType;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskStatus;
import com.fip.agenticorcha.console.api.v1.tasks.domain.TaskType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TaskModelTest {

    @Test
    void exposesBusinessTaskTypesAndRunStatuses() {
        assertThat(TaskType.values()).contains(TaskType.GENERATION, TaskType.REVIEW, TaskType.COMPOSITE);
        assertThat(TaskStatus.values()).contains(TaskStatus.DRAFT, TaskStatus.RUNNING, TaskStatus.PARTIAL_SUCCESS);
        assertThat(DeliverableType.values()).contains(DeliverableType.REPORT, DeliverableType.DATASET, DeliverableType.API_RESPONSE);
    }
}
