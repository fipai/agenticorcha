package com.nxin.chatbot.common.utils;

import com.nxin.chatbot.llm.dto.message.MessageHtml;
import com.nxin.chatbot.llm.dto.message.MessageHtmlData;
import com.nxin.chatbot.llm.dto.message.MessageHtmlSend;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * @Classname McUtils
 * @Description 消息中心工具类
 * @Date 2022/9/5 10:54
 * @Author WenYongYuan
 */
@Slf4j
public class McUtils {


    /**
     * 发送短信
     *
     * @param url
     * @param message
     * @param businessChannel
     * @param actualSystemId
     * @param certCode
     * @return
     * @throws Exception
     */
    public static String sendSms(String url, String message, String businessChannel, String actualSystemId, String certCode) {
        long timeMillis = System.currentTimeMillis();
        HashMap<String, String> paramMap = new HashMap<>();
        paramMap.put("message", message);
        paramMap.put("smsTileId", Constants.SMS_TITLE_ID);
        paramMap.put("pQueueChannel", "general");
        paramMap.put("actualSystemId", actualSystemId);
        if (StringUtils.isNotBlank(businessChannel)) {
            paramMap.put("businessChannel", businessChannel);
        }
        HashMap<String, String> headerMap = getHeaderMap(timeMillis, Constants.MC_METRICS_SYSTEM_ID, certCode);
        return HttpClientService.doPostForm(url, headerMap, paramMap);
    }

    /**
     * 获取accessToken
     *
     * @param certCode
     * @param timestamp
     * @return
     */
    private static String getAccessToken(String certCode, long timestamp) {
        return MD5.encryption(certCode + timestamp).toLowerCase(Locale.ROOT);
    }


    /**
     * 将 HTML 智农通消息转为消息中心 XML。
     * <p>content 使用 CDATA 包裹，避免 HTML 标签被 XML 转义后在 form 提交时被 {@code &} 截断，
     * 并与消息中心 {@code changeStringToMessageSend} 的解析约定一致。</p>
     *
     * @param mesList   消息体列表
     * @param archiveId 接收人 archiveId，多个逗号分隔
     * @param accountId 公众号 accountId
     * @return MessageSend XML，失败时返回 null
     */
    public static String htmlMessageToXML(List<MessageHtml> mesList, String archiveId, String accountId) {
        MessageHtmlData mesData = new MessageHtmlData(accountId, archiveId, "html", mesList);
        List<MessageHtmlData> mesDataList = new ArrayList<>();
        mesDataList.add(mesData);
        MessageHtmlSend mesSend = new MessageHtmlSend("APP", "PUBLIC_ACCOUNT", archiveId, "type", mesDataList, "dec");
        String objToXml = null;
        try {
            objToXml = XMLUtil.objToXml(mesSend, true);
            objToXml = wrapHtmlContentWithCdata(objToXml, mesList);
        } catch (RuntimeException e) {
            log.error("拼接xml异常", e);
        }
        return objToXml;
    }

    /**
     * 将 JAXB 生成的 {@code <content>} 节点替换为 CDATA 包裹的原始 HTML。
     *
     * @param xml     JAXB 序列化后的 XML
     * @param mesList 原始消息列表，与 XML 中 message 顺序一致
     * @return 替换后的 XML
     */
    static String wrapHtmlContentWithCdata(String xml, List<MessageHtml> mesList) {
        if (StringUtils.isBlank(xml) || mesList == null || mesList.isEmpty()) {
            return xml;
        }
        String result = xml;
        for (MessageHtml messageHtml : mesList) {
            if (messageHtml == null || messageHtml.getContent() == null) {
                continue;
            }
            int begin = result.indexOf("<content>");
            int end = result.indexOf("</content>");
            if (begin < 0 || end <= begin) {
                break;
            }
            String cdataContent = "<content><![CDATA[" + messageHtml.getContent() + "]]></content>";
            result = result.substring(0, begin) + cdataContent + result.substring(end + "</content>".length());
        }
        return result;
    }

    /**
     * 智农通消息
     *
     * @param url
     * @param xml
     * @param certCode
     * @param systemId
     * @return
     */
    public static String postZntMessage(String url, String xml, String certCode, String systemId) {
        log.info("消息推送开始，xml ：【{}】", xml);
        if (null == xml) {
            return null;
        }
        long timeMillis = System.currentTimeMillis();
        HashMap<String, String> paramMap = new HashMap<>();
        paramMap.put("message", xml);
        paramMap.put("pQueueChannel", "general");
        HashMap<String, String> headerMap = getHeaderMap(timeMillis, systemId, certCode);
        return HttpClientService.doPostForm(url, headerMap, paramMap);
    }


    /**
     * 获取headerMap
     *
     * @param timeMillis
     * @param systemId
     * @param certCode
     * @return
     */
    private static HashMap<String, String> getHeaderMap(long timeMillis, String systemId, String certCode) {
        HashMap<String, String> headerMap = new HashMap<>(16);
        headerMap.put("timestamp", timeMillis + "");
        headerMap.put("systemId", systemId);
        headerMap.put("accessToken", getAccessToken(certCode, timeMillis));
        return headerMap;
    }

    @NotNull
    public static String packageParamMessage(String content, String join, String description) {
        return  "<ShortMessage>" +
                "<sendSort>" + "SMS" + "</sendSort>" +
                "<sendType>" + "COMMON_GROUP" + "</sendType>" +
                "<isGroup>" + "1" + "</isGroup>" +
                "<phoneNumberSend>" + "</phoneNumberSend>" +
                "<boIdSend>" + "</boIdSend>" +
                "<phoneNumber>" + join + "</phoneNumber>" +
                "<message>" + content + "</message>" +
                "<messageSendDescribe>" + description + "</messageSendDescribe>" +
                "</ShortMessage>";
    }

}
