package com.nxin.chatbot.schedule.e2e;

import com.nxin.chatbot.schedule.dao.ScheduleOutboxDao;
import com.nxin.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleCompanySyncOutbox;
import com.nxin.chatbot.schedule.domain.ScheduleTaskDef;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Date;
import java.util.List;

@Testcontainers
@SpringBootTest(
        classes = ScheduleMySqlE2ETest.TestApp.class,
        properties = {
                "mybatis.mapper-locations=classpath*:sqlmap/**/*.xml",
                "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver"
        }
)
@SuppressWarnings("resource")
class ScheduleMySqlE2ETest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.39")
            .withDatabaseName("chatbot")
            .withUsername("chatbot")
            .withPassword("chatbot");

    @DynamicPropertySource
    static void registerMysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("com.nxin.chatbot.schedule.dao")
    @ComponentScan("com.nxin.chatbot.schedule")
    static class TestApp {
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @Autowired
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Autowired
    private ScheduleOutboxDao scheduleOutboxDao;

    @BeforeEach
    void resetSchema() {
        jdbcTemplate.execute("drop table if exists schedule_company_sync_outbox");
        jdbcTemplate.execute("drop table if exists schedule_task_instance");
        jdbcTemplate.execute("drop table if exists schedule_task_def");

        jdbcTemplate.execute("""
                create table schedule_task_def (
                  id bigint not null auto_increment,
                  task_code varchar(64) not null,
                  task_name varchar(128) not null,
                  task_desc_md text null,
                  execute_mode varchar(16) not null default 'AGENT',
                  task_source varchar(32) null,
                  digital_human_code varchar(64) null,
                  task_type varchar(32) null,
                  system_id int not null default 1,
                  cron_expr varchar(64) null,
                  once_trigger_time datetime null,
                  payload_json text null,
                  executor_user_id bigint not null,
                  skill_id varchar(50) null,
                  push_type tinyint not null default 1,
                  email_to varchar(1024) null,
                  route_strategy varchar(32) null,
                  retry_max int null default 3,
                  retry_backoff varchar(64) null,
                  status tinyint not null default 1,
                  is_deleted tinyint not null default 0,
                  deleted_by bigint null,
                  deleted_time datetime null,
                  tenant_id varchar(64) null,
                  created_by bigint null,
                  created_time datetime null default current_timestamp,
                  updated_by bigint null,
                  updated_time datetime null default current_timestamp on update current_timestamp,
                  primary key (id),
                  unique key uk_task_code (task_code)
                ) engine=InnoDB default charset=utf8mb4
                """);

        jdbcTemplate.execute("""
                create table schedule_task_instance (
                  id bigint not null auto_increment,
                  task_def_id bigint not null,
                  plan_trigger_time datetime not null,
                  actual_trigger_time datetime null,
                  status tinyint not null default 0,
                  retry_count int not null default 0,
                  worker_id varchar(64) null,
                  executor_user_id bigint null,
                  skill_id varchar(50) null,
                  push_type tinyint null,
                  email_to varchar(1024) null,
                  payload_json text null,
                  execute_mode varchar(16) null,
                  task_source varchar(32) null,
                  digital_human_code varchar(64) null,
                  system_id int not null default 1,
                  result_code varchar(32) null,
                  result_msg text null,
                  cost_ms bigint null,
                  trace_id varchar(64) null,
                  company_work_task_id varchar(64) null,
                  company_sync_status tinyint null default 0,
                  company_sync_msg varchar(512) null,
                  company_status_seq bigint null default 0,
                  result_conversation_id varchar(64) null,
                  created_time datetime null default current_timestamp,
                  updated_time datetime null default current_timestamp on update current_timestamp,
                  primary key (id),
                  key idx_def (task_def_id),
                  key idx_status (status),
                  key idx_exec_user (executor_user_id)
                ) engine=InnoDB default charset=utf8mb4
                """);

        jdbcTemplate.execute("""
                create table schedule_company_sync_outbox (
                  id bigint not null auto_increment,
                  task_instance_id bigint not null,
                  op_type varchar(32) not null,
                  idempotency_key varchar(128) not null,
                  status_seq bigint null,
                  payload_json text null,
                  status tinyint not null default 0,
                  retry_count int not null default 0,
                  last_error varchar(512) null,
                  created_time datetime null default current_timestamp,
                  updated_time datetime null default current_timestamp on update current_timestamp,
                  primary key (id),
                  unique key uk_idem (idempotency_key)
                ) engine=InnoDB default charset=utf8mb4
                """);
    }

    @Test
    void taskDefAndInstanceDao_shouldRoundTripWithRealMySql() {
        ScheduleTaskDef def = new ScheduleTaskDef();
        def.setTaskCode("T-E2E-001");
        def.setTaskName("mysql e2e");
        def.setExecuteMode("AGENT");
        def.setExecutorUserId(10001L);
        def.setSystemId(55);
        def.setPushType(1);
        def.setStatus(1);
        def.setIsDeleted(0);
        def.setCreatedBy(10001L);
        def.setCreatedTime(new Date());
        scheduleTaskDefDao.insertSelective(def);
        Assertions.assertNotNull(def.getId());

        int up = scheduleTaskDefDao.updateStatusById(def.getId(), 0, 10001L, new Date());
        Assertions.assertEquals(1, up);
        ScheduleTaskDef db = scheduleTaskDefDao.selectByPrimaryKey(def.getId());
        Assertions.assertEquals(0, db.getStatus());

        ScheduleTaskInstance inst = new ScheduleTaskInstance();
        inst.setTaskDefId(def.getId());
        inst.setPlanTriggerTime(new Date());
        inst.setStatus(0);
        inst.setRetryCount(0);
        inst.setExecutorUserId(10001L);
        inst.setSystemId(55);
        inst.setTraceId("trace-e2e");
        scheduleTaskInstanceDao.insertSelective(inst);
        Assertions.assertNotNull(inst.getId());

        int cas = scheduleTaskInstanceDao.casUpdateStatus(inst.getId(), 0, 1, new Date(), null);
        Assertions.assertEquals(1, cas);
        ScheduleTaskInstance dbInst = scheduleTaskInstanceDao.selectByPrimaryKey(inst.getId());
        Assertions.assertEquals(1, dbInst.getStatus());
    }

    @Test
    void outboxDao_shouldListAndUpdateWithRealMySql() {
        ScheduleCompanySyncOutbox outbox = new ScheduleCompanySyncOutbox();
        outbox.setTaskInstanceId(90001L);
        outbox.setOpType("CREATE");
        outbox.setIdempotencyKey("idem-e2e-001");
        outbox.setStatusSeq(1L);
        outbox.setStatus(0);
        scheduleOutboxDao.insertSelective(outbox);
        Assertions.assertNotNull(outbox.getId());

        List<ScheduleCompanySyncOutbox> list = scheduleOutboxDao.listRetryable(10);
        Assertions.assertFalse(list.isEmpty());

        int fail = scheduleOutboxDao.markRetryFailed(outbox.getId(), "mock err", new Date());
        Assertions.assertEquals(1, fail);
        Integer retryCount = jdbcTemplate.queryForObject(
                "select retry_count from schedule_company_sync_outbox where id = ?",
                Integer.class,
                outbox.getId()
        );
        Assertions.assertEquals(1, retryCount);

        int ok = scheduleOutboxDao.markSuccess(outbox.getId(), new Date());
        Assertions.assertEquals(1, ok);
        Integer status = jdbcTemplate.queryForObject(
                "select status from schedule_company_sync_outbox where id = ?",
                Integer.class,
                outbox.getId()
        );
        Assertions.assertEquals(1, status);
    }
}
