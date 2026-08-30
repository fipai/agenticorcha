package com.nxin.chatbot.digital.vo;

import cn.afterturn.easypoi.excel.annotation.Excel;
import cn.afterturn.easypoi.excel.annotation.ExcelTarget;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.llm.support.ReplyTimingStatus;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

@Data
@ExcelTarget("replyTimingExport")
public class ReplyTimingExportVo implements Serializable {

    @Excel(name = "questionId", orderNum = "0", width = 36)
    private String questionId;

    @Excel(name = "会话Id", orderNum = "1", width = 36)
    private String conversationId;

    @Excel(name = "用户Id", orderNum = "2", width = 14)
    private Long userId;

    @Excel(name = "数字人编码", orderNum = "3", width = 16)
    private String humanCode;

    @Excel(name = "系统Id", orderNum = "4", width = 10)
    private Integer systemId;

    @Excel(name = "入口", orderNum = "5", width = 12)
    private String entryPointLabel;

    @Excel(name = "通道名", orderNum = "6", width = 18)
    private String channelName;

    @Excel(name = "通道源", orderNum = "7", width = 12)
    private String channelSource;

    @Excel(name = "通道实现", orderNum = "8", width = 14)
    private String channelImpl;

    @Excel(name = "Channel前(ms)", orderNum = "9", width = 14)
    private Integer preChannelMs;

    @Excel(name = "首包(ms)", orderNum = "10", width = 12)
    private Integer firstWaitMs;

    @Excel(name = "末包等待(ms)", orderNum = "11", width = 14)
    private Integer lastWaitMs;

    @Excel(name = "首包合计(ms)", orderNum = "12", width = 14)
    private Integer firstWaitTotalMs;

    @Excel(name = "总耗时(ms)", orderNum = "13", width = 12)
    private Integer totalMs;

    @Excel(name = "状态", orderNum = "14", width = 10)
    private String timingStatusLabel;

    @Excel(name = "首事件", orderNum = "15", width = 14)
    private String firstEvent;

    @Excel(name = "末事件", orderNum = "16", width = 14)
    private String endEvent;

    @Excel(name = "记录时间", orderNum = "17", width = 20, format = "yyyy-MM-dd HH:mm:ss")
    private Date createTime;

    public static ReplyTimingExportVo from(ReplyTimingDetailVo detail) {
        if (detail == null) {
            return null;
        }
        ReplyTimingExportVo vo = new ReplyTimingExportVo();
        vo.setQuestionId(detail.getQuestionId());
        vo.setConversationId(detail.getConversationId());
        vo.setUserId(detail.getUserId());
        vo.setHumanCode(detail.getHumanCode());
        vo.setSystemId(detail.getSystemId());
        vo.setEntryPointLabel(resolveEntryPointLabel(detail.getEntryPoint()));
        vo.setChannelName(detail.getChannelName());
        vo.setChannelSource(detail.getChannelSource());
        vo.setChannelImpl(detail.getChannelImpl());
        vo.setPreChannelMs(detail.getPreChannelMs());
        vo.setFirstWaitMs(detail.getFirstWaitMs());
        vo.setLastWaitMs(detail.getLastWaitMs());
        vo.setFirstWaitTotalMs(detail.getFirstWaitTotalMs());
        vo.setTotalMs(detail.getTotalMs());
        vo.setTimingStatusLabel(resolveTimingStatusLabel(detail.getTimingStatus()));
        vo.setFirstEvent(detail.getFirstEvent());
        vo.setEndEvent(detail.getEndEvent());
        vo.setCreateTime(detail.getCreateTime());
        return vo;
    }

    private static String resolveEntryPointLabel(String entryPoint) {
        if (entryPoint == null || entryPoint.isBlank()) {
            return "";
        }
        return switch (entryPoint) {
            case ReplyTimingEntryPoint.CHAT_BOT -> "Chat同步";
            case ReplyTimingEntryPoint.CHAT_BOT_ASYNC -> "Chat异步";
            case ReplyTimingEntryPoint.ZNT -> "智农通";
            case ReplyTimingEntryPoint.BYPASS -> "Bypass";
            case ReplyTimingEntryPoint.SCHEDULE -> "定时任务";
            default -> entryPoint;
        };
    }

    private static String resolveTimingStatusLabel(Integer status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case ReplyTimingStatus.IN_PROGRESS -> "进行中";
            case ReplyTimingStatus.SUCCESS -> "成功";
            case ReplyTimingStatus.NO_FIRST_RESPONSE -> "无首包";
            case ReplyTimingStatus.TIMEOUT -> "超时";
            case ReplyTimingStatus.ABORT -> "中断";
            default -> String.valueOf(status);
        };
    }
}
