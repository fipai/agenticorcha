package com.fip.agenticorcha.console.api.v1.tasks;

import com.fip.agenticorcha.console.api.v1.tasks.dto.BusinessDeliverableListItemDto;
import com.fip.agenticorcha.console.api.v1.tasks.service.TaskService;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/business-deliverables")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
@ConditionalOnBean(TaskService.class)
public class BusinessDeliverableController {
    private final TaskService taskService;

    @GetMapping
    public PageResponse<BusinessDeliverableListItemDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageRequest,
            @RequestParam(required = false) UUID taskId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        return taskService.listDeliverables(principal, pageRequest, taskId, type, status, keyword);
    }
}
