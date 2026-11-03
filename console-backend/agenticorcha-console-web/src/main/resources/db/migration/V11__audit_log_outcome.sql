-- 审计日志补 outcome 列:记录写操作是成功还是失败。
--
-- 之前 audit_logs 只有"谁在什么时候动了什么",没有结果 —— 失败与成功混在一起,
-- 排查时无法区分"没执行"和"执行了但报错"。拦截器在响应完成后落库,
-- 只能拿到 HTTP 状态码,所以用一个可空的小列承载 success/failure。

ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS outcome VARCHAR(16);

COMMENT ON COLUMN audit_logs.outcome IS '写操作结果: success / failure(基于 HTTP 状态码)';
