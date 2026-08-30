package com.nxin.chatbot.digital.support;

import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 从 {@code function_property.process_desc}（Base64 tar）解析 SKILL.md：
 * frontmatter {@code description}、门户展示用 {@code processSummary}（仅 SKILL.md，不含 tar 内 scripts/ 脚本文件）。
 */
public final class SkillMdDescriptionSupport {

    private static final Logger logger = LoggerFactory.getLogger(SkillMdDescriptionSupport.class);

    private static final String SKILL_MD_ENTRY = "SKILL.md";

    /** GNU tar 扩展头标识；SKILL.md 与后续 scripts/ 条目之间的分界 */
    private static final String PAX_HEADER_MARKER = "././@PaxHeader";

    private static final Pattern BASE64_LIKE = Pattern.compile("^[A-Za-z0-9+/=\\s]+$");

    private SkillMdDescriptionSupport() {
    }

    /**
     * 从 process_desc 提取 SKILL.md frontmatter 的 description。
     *
     * @param processDesc process_desc 原文
     * @param functionId  日志用，可 null
     * @param code        日志用，可 null
     * @return 解析成功时返回 description；非 base64 tar 或缺少字段时 empty
     */
    public static Optional<String> extractDescription(String processDesc, Long functionId, String code) {
        Optional<String> skillMd = extractSkillMdFromProcessDesc(processDesc, functionId, code);
        if (skillMd.isEmpty()) {
            return Optional.empty();
        }
        Optional<String> description = parseFrontmatterDescription(skillMd.get());
        if (description.isEmpty()) {
            logger.warn("[skill-md-desc] description missing in SKILL.md frontmatter, functionId={}, code={}",
                functionId, code);
            return Optional.empty();
        }
        return description;
    }

    /**
     * 从 process_desc 提取 SKILL.md frontmatter 的 name（标准技能英文名）。
     */
    public static Optional<String> extractEnglishName(String processDesc, Long functionId, String code) {
        Optional<String> skillMd = extractSkillMdFromProcessDesc(processDesc, functionId, code);
        if (skillMd.isEmpty()) {
            return Optional.empty();
        }
        Optional<String> name = parseFrontmatterName(skillMd.get());
        if (name.isEmpty()) {
            logger.warn("[skill-md-desc] name missing in SKILL.md frontmatter, functionId={}, code={}",
                functionId, code);
        }
        return name;
    }

    /**
     * 从 process_desc（Base64 tar）提取 SKILL.md 正文：仅读 tar 内 SKILL.md，不读 scripts/ 脚本文件；供门户展示。
     *
     * @param processDesc process_desc 原文
     * @param functionId  日志用，可 null
     * @param code        日志用，可 null
     * @return 解析成功时返回 Markdown（去掉 frontmatter）；非 base64 tar 或 SKILL.md 缺失时 empty
     */
    public static Optional<String> extractProcessSummary(String processDesc, Long functionId, String code) {
        Optional<String> skillMd = extractSkillMdFromProcessDesc(processDesc, functionId, code);
        if (skillMd.isEmpty()) {
            return Optional.empty();
        }
        String summary = buildProcessSummaryFromSkillMd(skillMd.get());
        return StringUtils.isBlank(summary) ? Optional.empty() : Optional.of(summary);
    }

    private static Optional<String> extractSkillMdFromProcessDesc(String processDesc, Long functionId, String code) {
        if (StringUtils.isBlank(processDesc)) {
            return Optional.empty();
        }
        String normalized = normalizeBase64(processDesc);
        if (!looksLikeBase64Tar(normalized)) {
            logger.warn("[skill-md-desc] skip non-base64-tar process_desc, functionId={}, code={}",
                functionId, code);
            return Optional.empty();
        }
        byte[] tarBytes;
        try {
            tarBytes = Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException ex) {
            logger.warn("[skill-md-desc] skip invalid base64, functionId={}, code={}", functionId, code);
            return Optional.empty();
        }
        return readSkillMdFromTar(tarBytes, functionId, code);
    }

    static String buildProcessSummaryFromSkillMd(String skillMdContent) {
        if (StringUtils.isBlank(skillMdContent)) {
            return "";
        }
        return stripFrontmatter(sanitizeSkillMdRawContent(skillMdContent)).trim();
    }

    /**
     * 截断 tar 块填充或误读进来的后续条目头（{@code @PaxHeader}、{@code scripts/} 等）。
     */
    static String sanitizeSkillMdRawContent(String raw) {
        if (StringUtils.isBlank(raw)) {
            return raw;
        }
        String text = raw;
        int nul = text.indexOf('\0');
        if (nul >= 0) {
            text = text.substring(0, nul);
        }
        int pax = text.indexOf(PAX_HEADER_MARKER);
        if (pax >= 0) {
            text = text.substring(0, pax);
        }
        int scriptsEntry = text.indexOf("scripts/");
        if (scriptsEntry >= 0 && isLikelyTarEntryHeader(text, scriptsEntry)) {
            text = text.substring(0, scriptsEntry);
        }
        return text.trim();
    }

    /** {@code scripts/} 出现在 tar 512 字节块对齐处时视为下一文件条目，而非 Markdown 正文引用 */
    private static boolean isLikelyTarEntryHeader(String text, int scriptsIndex) {
        if (scriptsIndex <= 0) {
            return false;
        }
        int lineStart = text.lastIndexOf('\n', scriptsIndex - 1);
        String line = text.substring(lineStart + 1, Math.min(scriptsIndex + 40, text.length())).trim();
        return line.startsWith("scripts/") && !line.contains("`");
    }

    static String stripFrontmatter(String skillMdContent) {
        String trimmed = skillMdContent.trim();
        if (!trimmed.startsWith("---")) {
            return trimmed;
        }
        int secondDelimiter = trimmed.indexOf("---", 3);
        if (secondDelimiter < 0) {
            return trimmed;
        }
        return trimmed.substring(secondDelimiter + 3).trim();
    }

    private static String normalizeBase64(String raw) {
        String trimmed = raw.trim();
        int comma = trimmed.indexOf(',');
        if (trimmed.regionMatches(true, 0, "data:", 0, 5) && comma > 0) {
            return trimmed.substring(comma + 1).trim();
        }
        return trimmed;
    }

    private static boolean looksLikeBase64Tar(String normalized) {
        return normalized.length() >= 100 && BASE64_LIKE.matcher(normalized).matches();
    }

    private static Optional<String> readSkillMdFromTar(byte[] tarBytes, Long functionId, String code) {
        try (TarArchiveInputStream tarIn = new TarArchiveInputStream(new ByteArrayInputStream(tarBytes))) {
            ArchiveEntry entry;
            String bestContent = null;
            int bestNameLen = Integer.MAX_VALUE;
            while ((entry = tarIn.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String entryName = normalizeTarEntryName(entry.getName());
                if (!isSkillMdEntry(entryName)) {
                    continue;
                }
                byte[] contentBytes = tarIn.readAllBytes();
                if (contentBytes.length == 0) {
                    continue;
                }
                String content = sanitizeSkillMdRawContent(new String(contentBytes, StandardCharsets.UTF_8));
                if (entryName.length() < bestNameLen) {
                    bestContent = content;
                    bestNameLen = entryName.length();
                }
            }
            if (bestContent == null) {
                bestContent = extractSkillMdByPaxHeaderFallback(tarBytes);
            }
            if (bestContent == null) {
                logger.warn("[skill-md-desc] SKILL.md not found in tar, functionId={}, code={}", functionId, code);
                return Optional.empty();
            }
            return Optional.of(bestContent);
        } catch (IOException ex) {
            logger.warn("[skill-md-desc] tar parse failed, functionId={}, code={}", functionId, code, ex);
            return Optional.empty();
        }
    }

    private static String normalizeTarEntryName(String name) {
        if (name == null) {
            return "";
        }
        return name.replace('\\', '/').replaceAll("^\\./+", "");
    }

    private static boolean isSkillMdEntry(String entryName) {
        if (StringUtils.isBlank(entryName)) {
            return false;
        }
        if (SKILL_MD_ENTRY.equalsIgnoreCase(entryName)) {
            return true;
        }
        return entryName.toLowerCase(Locale.ROOT).endsWith("/" + SKILL_MD_ENTRY.toLowerCase(Locale.ROOT));
    }

    /**
     * tar 流解析未命中 SKILL.md 时，按 {@code @PaxHeader} 分界从原始字节中提取 SKILL.md 正文。
     */
    private static String extractSkillMdByPaxHeaderFallback(byte[] tarBytes) {
        String raw = new String(tarBytes, StandardCharsets.UTF_8);
        int frontmatter = raw.indexOf("---\nname:");
        if (frontmatter < 0) {
            frontmatter = raw.indexOf("---\r\nname:");
        }
        if (frontmatter < 0) {
            return null;
        }
        int pax = raw.indexOf(PAX_HEADER_MARKER, frontmatter);
        String segment = pax >= 0 ? raw.substring(frontmatter, pax) : raw.substring(frontmatter);
        String sanitized = sanitizeSkillMdRawContent(segment);
        return StringUtils.isBlank(sanitized) ? null : sanitized;
    }

    static Optional<String> parseFrontmatterDescription(String skillMdContent) {
        if (StringUtils.isBlank(skillMdContent)) {
            return Optional.empty();
        }
        String trimmed = skillMdContent.trim();
        if (!trimmed.startsWith("---")) {
            return Optional.empty();
        }
        int secondDelimiter = trimmed.indexOf("---", 3);
        if (secondDelimiter < 0) {
            return Optional.empty();
        }
        String frontmatter = trimmed.substring(3, secondDelimiter);
        for (String line : frontmatter.split("\n")) {
            String normalizedLine = line.trim();
            if (!normalizedLine.toLowerCase(Locale.ROOT).startsWith("description:")) {
                continue;
            }
            String value = normalizedLine.substring("description:".length()).trim();
            value = stripYamlQuotes(value);
            return StringUtils.isBlank(value) ? Optional.empty() : Optional.of(value);
        }
        return Optional.empty();
    }

    static Optional<String> parseFrontmatterName(String skillMdContent) {
        if (StringUtils.isBlank(skillMdContent)) {
            return Optional.empty();
        }
        String trimmed = skillMdContent.trim();
        if (!trimmed.startsWith("---")) {
            return Optional.empty();
        }
        int secondDelimiter = trimmed.indexOf("---", 3);
        if (secondDelimiter < 0) {
            return Optional.empty();
        }
        String frontmatter = trimmed.substring(3, secondDelimiter);
        for (String line : frontmatter.split("\n")) {
            String normalizedLine = line.trim();
            if (!normalizedLine.toLowerCase(Locale.ROOT).startsWith("name:")) {
                continue;
            }
            String value = normalizedLine.substring("name:".length()).trim();
            value = stripYamlQuotes(value);
            return StringUtils.isBlank(value) ? Optional.empty() : Optional.of(value);
        }
        return Optional.empty();
    }

    private static String stripYamlQuotes(String value) {
        if (StringUtils.isBlank(value)) {
            return value;
        }
        if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }
}
