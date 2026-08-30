package com.nxin.chatbot.common.client;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.common.utils.HttpClientService;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 第三方技能标准流程（process_desc）生成、沙箱文件写入与状态查询客户端。
 * <p>
 * 查询 URL 由 {@code chatbot.skill.process-desc.query-url} 配置；未配置时查询返回 {@code NOT_FOUND}，由上层超时兜底。
 * 沙箱写文件 POST {@code /files}：基址与 {@code Authorization} 取自 Apollo {@code zty.channel.config} JSON。
 */
@Component
public class ProcessDescGenerateClient {

    private static final Logger logger = LoggerFactory.getLogger(ProcessDescGenerateClient.class);

    private static final String STATUS_RUNNING = "RUNNING";
    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final String STATUS_FAILED = "FAILED";

    private static final String PATH_FILES = "/files";

    /** 用户技能元数据：{@code /var/users/{userid}/files/skills/{skill-name}/skill-meta.json} */
    private static final String SKILL_META_PATH_TEMPLATE = "/var/node/users/%s/files/skills/%s/skill-meta.json";
    /** 个人技能包：{@code /app/skills/{userid}_{skill-name}.tar} */
    private static final String SKILL_TAR_PATH_USER_TEMPLATE = "/app/skills/%s_%s.tar";
    /** 系统技能包（不含 userid）：{@code /app/skills/{skill-name}.tar} */
    private static final String SKILL_TAR_PATH_SYSTEM_TEMPLATE = "/app/skills/%s.tar";
    /** 用户空间的tar的路径 */
    private static final String SKILL_USER_SPACE_TAR_PATH = "/var/node/users/%s/files/skills/%s.tar";

    @Value("${zty.channel.config:}")
    private String ztyChannelConfigStr;

    /**
     * 构建沙箱内 skill-meta.json 绝对路径。
     *
     * @param userId    用户 id；系统级技能为 {@code "0"}
     * @param skillName 技能英文名称（englishName）
     */
    public static String buildSkillMetaPath(Long loginBoId, String skillName) {
        return String.format(SKILL_META_PATH_TEMPLATE, loginBoId, skillName);
    }
    /**
     * 构建用户空间内技能 tar 包绝对路径：{@code /var/node/users/{userid}/files/skills/{skill-name}.tar}。
     */
    public static String buildSkillUserSpaceTarPath(Long loginBoId, String skillName) {
        return String.format(SKILL_USER_SPACE_TAR_PATH, loginBoId, skillName);
    }

    /**
     * 构建沙箱内技能 tar 包绝对路径。系统技能不含 userid。
     *
     * @param userId       用户 id；系统级为 {@code "0"}（系统路径不使用该参数）
     * @param skillName    技能英文名称
     * @param systemSkill  是否系统级技能
     */
    public static String  buildSkillTarPath(String userId, String skillName, boolean systemSkill) {
        if (systemSkill) {
            return String.format(SKILL_TAR_PATH_SYSTEM_TEMPLATE, skillName);
        }
        return String.format(SKILL_TAR_PATH_USER_TEMPLATE, userId, skillName);
    }

    /**
     * 按归属类型构建技能 tar 包路径。
     */
    public static String buildSkillTarPath(String ownerId, String skillName, Integer ownerType) {
        return buildSkillTarPath(ownerId, skillName, ConstantsSystem.isFunctionOwnerSystem(ownerType));
    }

    /**
     * 向沙箱写入 skill-meta.json（POST {@code /files}）。
     *
     * @return true=已写入；false=未配置 zty.channel.config 或参数无效
     */
    public boolean writeSkillMetaJson(Long loginBoId, String skillName, String jsonContent) {
        logger.info("[process-desc-client] writeSkillMetaJson loginBoId={}, skillName={}, jsonContent={}",
                loginBoId, skillName, jsonContent);
        if (null == loginBoId){
            throw new RuntimeException("loginBoId is null");
        }
        if (StringUtils.isAnyBlank(skillName, jsonContent)) {
            logger.warn("[process-desc-client] writeSkillMetaJson skipped, invalid params loginBoId={}, skillName={}",
                loginBoId, skillName);
            return false;
        }
        String path = buildSkillMetaPath(loginBoId, skillName);
        return writeSandboxFile(path, jsonContent).isOk();
    }
    /**
     * 向用户空间写入技能 tar 包（POST {@code /files}）。
     */
    public WriteFileResult writeSkillUserSpaceTarFile(Long loginBoId, String skillName, String processDesc) {
        if (loginBoId == null) {
            throw new RuntimeException("loginBoId is null");
        }
        if (StringUtils.isAnyBlank(skillName, processDesc)) {
            logger.warn("[process-desc-client] writeSkillUserSpaceTarFile skipped, invalid params loginBoId={}, skillName={}",
                loginBoId, skillName);
            return WriteFileResult.skipped();
        }
        String path = buildSkillUserSpaceTarPath(loginBoId, skillName);
        return writeSandboxFile(path, processDesc);
    }



    /**
     * 向沙箱写入技能 tar 包（POST {@code /files}）。
     */
    public WriteFileResult writeTarFile(String ownerId, String skillName, boolean systemSkill, String processDesc) {
        String path = buildSkillTarPath(ownerId, skillName, systemSkill);
        return writeSandboxFile(path, processDesc);
    }
    /**
     * 向沙箱写入单个 {@code .md} 或 {@code .json} 文件（不经 Agent，POST {@code /files}）。
     *
     * @param path    沙箱内绝对路径
     * @param content 文件内容
     * @return 写入结果；未配置 zty.channel.config 时 {@link WriteFileResult#skipped()}
     */
    public WriteFileResult writeSandboxFile(String path, String content) {
        if (StringUtils.isAnyBlank(path, content)) {
            logger.warn("[process-desc-client] writeSandboxFile skipped, path or content blank");
            return WriteFileResult.skipped();
        }
        Optional<String[]> channelEndpoint = resolveZtyChannelFilesEndpoint();
        if (channelEndpoint.isEmpty()) {
            logger.debug("[process-desc-client] zty.channel.config not configured, skip write path={}", path);
            return WriteFileResult.skipped();
        }
        String filesUrl = channelEndpoint.get()[0];
        String authorization = channelEndpoint.get()[1];
        try {
            JSONObject body = new JSONObject();
            body.put("path", path.trim());
            body.put("content", content);
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", "application/json");
            headers.put("Authorization", authorization);
            String response = HttpClientService.doPostJson(
                    filesUrl, headers, body.toJSONString(), 10000);
            WriteFileResult result = parseWriteFileResponse(response);
            logger.info("[process-desc-client] writeSandboxFile path={}, ok={}, response={}",
                    path, result.isOk(), abbreviate(response));
            if (!result.isOk()) {
                throw new RuntimeException("沙箱写文件失败: " + abbreviate(response));
            }
            return result;
        } catch (Exception e) {
            logger.error("[process-desc-client] writeSandboxFile failed path={}", path, e);
            throw new RuntimeException("沙箱写文件失败", e);
        }
    }



    /**
     * 解析 POST {@code /files} 响应。约定：{@code {"ok":true,"path":"/path/in/sandbox/file.md"}}。
     */
    private WriteFileResult parseWriteFileResponse(String responseBody) {
        if (StringUtils.isBlank(responseBody)) {
            return WriteFileResult.failed();
        }
        JSONObject root = JSONObject.parseObject(responseBody.trim());
        if (root == null || root.isEmpty()) {
            return WriteFileResult.failed();
        }
        JSONObject payload = root;
        if (root.containsKey("data") && root.get("data") instanceof JSONObject dataObj) {
            payload = dataObj;
        }
        Boolean ok = payload.getBoolean("ok");
        if (ok == null) {
            ok = payload.getBoolean("success");
        }
        if (!Boolean.TRUE.equals(ok)) {
            return WriteFileResult.failed();
        }
        return WriteFileResult.success(payload.getString("path"));
    }

    /**
     * 解析 Apollo {@code zty.channel.config}，返回 {@code [filesUrl, authorization]}。
     */
    private Optional<String[]> resolveZtyChannelFilesEndpoint() {
        if (StringUtils.isBlank(ztyChannelConfigStr)) {
            return Optional.empty();
        }
        JSONObject config = JSONObject.parseObject(ztyChannelConfigStr.trim());
        if (config == null || config.isEmpty()) {
            logger.warn("[process-desc-client] zty.channel.config 解析为空");
            return Optional.empty();
        }
        String host = StringUtils.trimToEmpty(config.getString("host"));
        if (StringUtils.isBlank(host)) {
            logger.warn("[process-desc-client] zty.channel.config 未配置 host");
            return Optional.empty();
        }
        String authorization = StringUtils.trimToEmpty(config.getString("Authorization"));
        if (StringUtils.isBlank(authorization)) {
            logger.warn("[process-desc-client] zty.channel.config 未配置 Authorization");
            return Optional.empty();
        }
        return Optional.of(new String[] {buildFilesUrl(host), ensureBearerAuthorization(authorization)});
    }

    /** 配置值无 {@code Bearer } 前缀时自动补齐。 */
    private static String ensureBearerAuthorization(String authorization) {
        String trimmed = authorization.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return trimmed;
        }
        return "Bearer " + trimmed;
    }

    private static String buildFilesUrl(String host) {
        String base = host.trim();
        if (base.endsWith("/")) {
            return base + "files";
        }
        return base + PATH_FILES;
    }


    /**
     * 沙箱写文件结果（POST {@code /files}）。
     */
    public static class WriteFileResult {
        private final boolean ok;
        private final String path;
        private final boolean skipped;

        private WriteFileResult(boolean ok, String path, boolean skipped) {
            this.ok = ok;
            this.path = path;
            this.skipped = skipped;
        }

        public static WriteFileResult success(String path) {
            return new WriteFileResult(true, path, false);
        }

        public static WriteFileResult failed() {
            return new WriteFileResult(false, null, false);
        }

        public static WriteFileResult skipped() {
            return new WriteFileResult(false, null, true);
        }

        public boolean isOk() {
            return ok;
        }

        public boolean isSkipped() {
            return skipped;
        }

        public String getPath() {
            return path;
        }
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 200 ? text : text.substring(0, 200) + "...";
    }
}
