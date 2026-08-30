package com.nxin.chatbot.digital.service.function;

import java.util.Optional;

/**
 * 技能标准流程（process_desc）异步生成与 state 懒检查。
 */
public interface ProcessDescCallbackService {

    /**
     * 处理第三方 HTTP 推送的生成结果：status 1→createState=1、2→createState=2、3→createState=3、4→createState=4；不修改 lifecycle state。
     *
     * @return 空=成功；有值=失败文案
     */
    Optional<String> handleThirdPartyCallback(String code, String status, String processDesc);

}
