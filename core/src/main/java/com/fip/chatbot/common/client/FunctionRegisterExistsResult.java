package com.nxin.chatbot.common.client;

import java.util.List;

/**
 * UniSphere「功能注册批量存在性查询」接口 {@code POST /api/function-register/exists} 的 {@code data} 结构。
 *
 * @param existingIds 在 UniSphere 中已存在的功能 id
 * @param missingIds  在 UniSphere 中不存在的功能 id
 */
public record FunctionRegisterExistsResult(List<Long> existingIds, List<Long> missingIds) {
}
