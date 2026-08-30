package com.nxin.chatbot.digital.support;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillMdDescriptionSupportTest {

    @Test
    void parseFrontmatterName_quotedValue() {
        Optional<String> name = SkillMdDescriptionSupport.parseFrontmatterName("""
            ---
            name: demo-skill
            description: desc
            ---
            # body
            """);
        assertTrue(name.isPresent());
        assertEquals("demo-skill", name.get());
    }

    @Test
    void extractEnglishName_fromBase64Tar() throws Exception {
        String skillMd = """
            ---
            name: demo-skill
            description: 我的生产组数据；触发：我的生产组数据
            ---
            # 正文
            """;
        String base64Tar = base64TarWithSkillMd(skillMd);
        Optional<String> englishName = SkillMdDescriptionSupport.extractEnglishName(base64Tar, 1L, "code-demo");
        assertTrue(englishName.isPresent());
        assertEquals("demo-skill", englishName.get());
    }

    @Test
    void extractDescription_fromBase64Tar() throws Exception {
        String skillMd = """
            ---
            name: demo-skill
            description: 我的生产组数据；触发：我的生产组数据
            ---
            # 正文
            """;
        String base64Tar = base64TarWithSkillMd(skillMd);
        Optional<String> description = SkillMdDescriptionSupport.extractDescription(base64Tar, 1L, "code-demo");
        assertTrue(description.isPresent());
        assertEquals("我的生产组数据；触发：我的生产组数据", description.get());
    }

    @Test
    void extractDescription_skipPlainMarkdown() {
        Optional<String> description = SkillMdDescriptionSupport.extractDescription(
            "## 标准流程\n\nstub", 2L, "code-stub");
        assertTrue(description.isEmpty());
    }

    @Test
    void extractDescription_skipInvalidBase64() {
        Optional<String> description = SkillMdDescriptionSupport.extractDescription("11111", 3L, "code-bad");
        assertTrue(description.isEmpty());
    }

    @Test
    void parseFrontmatterDescription_quotedValue() {
        Optional<String> description = SkillMdDescriptionSupport.parseFrontmatterDescription("""
            ---
            description: "带引号的描述"
            ---
            """);
        assertTrue(description.isPresent());
        assertEquals("带引号的描述", description.get());
    }

    @Test
    void extractProcessSummary_fromBase64Tar_keepsQueryMethodSection() throws Exception {
        String skillMd = """
            ---
            name: patrol-robot-stop
            description: 巡检机器人停止
            ---

            # 巡检机器人停止

            ## 操作步骤

            1. 获取设备ID

            ### 巡检机器人停止-查询方法

            - 脚本：`scripts/query_robot_stopping.py`

            ```bash
            python scripts/query_robot_stopping.py
            ```

            ## 分析步骤

            1. 调用接口

            ## 错误处理

            - 脚本 stderr 出现 `[ERROR]` 时提示用户
            """;
        String base64Tar = base64TarWithSkillMdAndScript(skillMd, "import argparse\n\ndef main():\n    pass\n");
        Optional<String> summary = SkillMdDescriptionSupport.extractProcessSummary(base64Tar, 1L, "code-demo");
        assertTrue(summary.isPresent());
        assertTrue(summary.get().contains("# 巡检机器人停止"));
        assertTrue(summary.get().contains("### 巡检机器人停止-查询方法"));
        assertTrue(summary.get().contains("```bash"));
        assertTrue(summary.get().contains("## 错误处理"));
        assertFalse(summary.get().contains("import argparse"));
        assertFalse(summary.get().contains("def main()"));
    }

    @Test
    void extractProcessSummary_skipPlainMarkdown() {
        Optional<String> summary = SkillMdDescriptionSupport.extractProcessSummary(
            "## 标准流程\n\nstub", 2L, "code-stub");
        assertTrue(summary.isEmpty());
    }

    @Test
    void buildProcessSummaryFromSkillMd_stripsFrontmatterOnly() {
        String summary = SkillMdDescriptionSupport.buildProcessSummaryFromSkillMd("""
            ---
            name: demo
            ---

            # 标题

            ## 操作步骤

            步骤一

            ### demo-查询方法

            - 脚本：`scripts/run.py`

            ## 输出要求

            自然语言
            """);
        assertTrue(summary.contains("# 标题"));
        assertTrue(summary.contains("### demo-查询方法"));
        assertTrue(summary.contains("`scripts/run.py`"));
        assertTrue(summary.contains("## 输出要求"));
    }

    @Test
    void sanitizeSkillMdRawContent_truncatesAtPaxHeader() {
        String sanitized = SkillMdDescriptionSupport.sanitizeSkillMdRawContent("""
            # 标题

            ## 错误处理

            说明
            \0././@PaxHeader
            scripts/query.py
            import sys
            """);
        assertTrue(sanitized.contains("## 错误处理"));
        assertFalse(sanitized.contains("@PaxHeader"));
        assertFalse(sanitized.contains("import sys"));
    }

    @Test
    void extractProcessSummary_fromMdTextSample() throws Exception {
        Path sample = Path.of("md.text");
        if (!Files.isRegularFile(sample)) {
            sample = Path.of("../md.text");
        }
        if (!Files.isRegularFile(sample)) {
            return;
        }
        String base64Tar = Files.readString(sample).trim();
        Optional<String> summary = SkillMdDescriptionSupport.extractProcessSummary(base64Tar, 1L, "patrol");
        assertTrue(summary.isPresent());
        assertTrue(summary.get().contains("### 巡检机器人停止-查询方法"));
        assertTrue(summary.get().contains("## 错误处理"));
        assertFalse(summary.get().contains("import argparse"));
    }

    private static String base64TarWithSkillMd(String skillMd) throws Exception {
        return base64TarWithSkillMdAndScript(skillMd, null);
    }

    private static String base64TarWithSkillMdAndScript(String skillMd, String scriptBody) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tarOut = new TarArchiveOutputStream(baos)) {
            byte[] bytes = skillMd.getBytes(StandardCharsets.UTF_8);
            TarArchiveEntry entry = new TarArchiveEntry("SKILL.md");
            entry.setSize(bytes.length);
            tarOut.putArchiveEntry(entry);
            tarOut.write(bytes);
            tarOut.closeArchiveEntry();
            if (scriptBody != null) {
                byte[] scriptBytes = scriptBody.getBytes(StandardCharsets.UTF_8);
                TarArchiveEntry scriptEntry = new TarArchiveEntry("scripts/query_robot_stopping.py");
                scriptEntry.setSize(scriptBytes.length);
                tarOut.putArchiveEntry(scriptEntry);
                tarOut.write(scriptBytes);
                tarOut.closeArchiveEntry();
            }
        }
        return Base64.getEncoder().encodeToString(baos.toByteArray());
    }
}
