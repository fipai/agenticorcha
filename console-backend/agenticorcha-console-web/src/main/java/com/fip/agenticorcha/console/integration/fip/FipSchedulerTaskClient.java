package com.fip.agenticorcha.console.integration.fip;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 调度任务读写 —— 落在 fip gateway 的 {@code tasks} 表上。
 *
 * <p>Console 自己不建调度表：gateway 的 {@code tasks} 表本来就有
 * type / name / description / schedule / status 这几列，语义就是"agent 定时任务"，
 * 跟调度器页面的表单一一对应。Console PG 那边的 {@code task_definitions}
 * 是"任务实例"的定义表（UUID 主键、带 run 生命周期），跟 cron 调度不是一回事，
 * 硬塞到一起会得到一个既不能编辑也不能删除的空列表。
 *
 * <p>gateway 的写端点要 {@code X-Internal-Token}，由
 * {@link InternalTokenInterceptor} 自动注入（{@code fipUnifiedRestTemplate} 上）。
 */
@Component
public class FipSchedulerTaskClient {

    private final RestTemplate rest;

    public FipSchedulerTaskClient(@Qualifier("fipUnifiedRestTemplate") RestTemplate rest) {
        this.rest = rest;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "listTasksFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listTasks() {
        List<Map<String, Object>> body = rest.getForObject("/api/v1/tasks", List.class);
        return body == null ? Collections.emptyList() : body;
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "createTaskFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> createTask(Map<String, Object> body) {
        return rest.postForObject("/api/v1/tasks", body, Map.class);
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "updateTaskFallback")
    @Retry(name = "fip-unified")
    @SuppressWarnings("unchecked")
    public Map<String, Object> updateTask(String id, Map<String, Object> body) {
        return rest.exchange("/api/v1/tasks/{id}", HttpMethod.PUT,
                new HttpEntity<>(body), Map.class, id).getBody();
    }

    @CircuitBreaker(name = "fip-unified", fallbackMethod = "deleteTaskFallback")
    @Retry(name = "fip-unified")
    public void deleteTask(String id) {
        rest.delete("/api/v1/tasks/{id}", id);
    }

    @SuppressWarnings("unused")
    private List<Map<String, Object>> listTasksFallback(Throwable t) {
        throw FipFallbacks.translate("listSchedulerTasks", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> createTaskFallback(Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("createSchedulerTask", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> updateTaskFallback(String id, Map<String, Object> body, Throwable t) {
        throw FipFallbacks.translate("updateSchedulerTask(" + id + ")", t);
    }

    @SuppressWarnings("unused")
    private void deleteTaskFallback(String id, Throwable t) {
        throw FipFallbacks.translate("deleteSchedulerTask(" + id + ")", t);
    }
}
